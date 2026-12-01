package com.dressup.core.data

import android.graphics.Bitmap
import android.util.Log
import androidx.room.withTransaction
import com.dressup.core.data.db.DressUpDatabase
import com.dressup.core.data.db.GarmentEntity
import com.dressup.core.data.photo.BackgroundRemoval
import com.dressup.core.data.photo.BackgroundRemover
import com.dressup.core.data.photo.FilePhotoStorage
import com.dressup.core.data.photo.opaqueBounds
import com.dressup.core.model.Garment
import com.dressup.core.model.GarmentAspect
import com.dressup.core.model.GarmentColour
import com.dressup.core.model.GarmentDraft
import com.dressup.core.model.GarmentPicture
import com.dressup.core.model.MAX_DESCRIPTION_LENGTH
import com.dressup.core.model.MAX_GARMENT_NAME_LENGTH
import com.dressup.core.model.PictureChange
import com.dressup.core.model.RatingChange
import com.dressup.core.model.changed
import com.dressup.core.model.cleanText
import com.dressup.core.model.unusedFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

interface GarmentRepository : RatingStore<GarmentAspect> {
    val garments: Flow<List<Garment>>

    fun garment(id: Long): Flow<Garment?>

    /**
     * Saves a new garment or updates an existing one, and returns its id. [GarmentDraft.categoryIds] must not be empty.
     * Photos that are no longer in it are deleted, with their cut-outs.
     */
    suspend fun save(draft: GarmentDraft): Long

    /** Whether this build can remove backgrounds at all ([BackgroundRemover.isAvailable]). */
    val canCutOut: Boolean

    /** Adds, deletes or rearranges the garment's pictures. Files that are no longer used are deleted. */
    suspend fun changePictures(id: Long, change: PictureChange)

    /** Makes a cut-out of one of the garment's photos (the photo itself is kept, so this can be undone). */
    suspend fun cutOut(id: Long, photo: String): CutoutResult

    /** Deletes the garment, its photo and cut-out files; it also disappears from the outfits it was in. */
    suspend fun delete(id: Long)
}

enum class CutoutResult { DONE, NO_PHOTO, NOTHING_FOUND, UNAVAILABLE, FAILED }

internal class RoomGarmentRepository(
    private val database: DressUpDatabase,
    private val photos: FilePhotoStorage,
    private val backgroundRemover: BackgroundRemover,
    private val clock: () -> Long = System::currentTimeMillis,
) : GarmentRepository {
    private val dao = database.garmentDao()
    private val ratings = RoomRatingStore<GarmentAspect>(dao)

    override val garments: Flow<List<Garment>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    override fun garment(id: Long): Flow<Garment?> = dao.observe(id).map { it?.toModel() }

    override suspend fun save(draft: GarmentDraft): Long {
        require(draft.categoryIds.isNotEmpty()) { "A garment needs a category" }
        val name = cleanText(draft.name, MAX_GARMENT_NAME_LENGTH)
        val description = cleanText(draft.description, MAX_DESCRIPTION_LENGTH)
        val colourKeys = GarmentColour.keysOf(draft.colours)
        var unused = emptySet<String>()
        val id = database.withTransaction {
            val id = draft.id ?: dao.insert(
                GarmentEntity(
                    name = name,
                    description = description,
                    colourKeys = colourKeys,
                    photoFileName = null,
                    ratingHalfStars = null,
                    liked = false,
                    createdAtMillis = clock(),
                ),
            )
            if (draft.id != null) dao.updateDetails(id, name, description, colourKeys)
            dao.setCategories(id, draft.categoryIds)
            dao.setDetails(id, draft.details)
            val before = pictures(id)
            val cutouts = before.associate { it.photo to it.cutout }
            val after = draft.photos.distinct().map { GarmentPicture(it, cutouts[it]) }
            dao.setPictures(id, after)
            unused = after.unusedFiles(before)
            id
        }
        // Only after the row points at the new photos, so a crash in between never loses the garment's pictures.
        unused.forEach { photos.delete(it) }
        return id
    }

    private suspend fun pictures(id: Long): List<GarmentPicture> = dao.getWithDetails(id)?.toModel()?.pictures.orEmpty()

    override suspend fun changePictures(id: Long, change: PictureChange) {
        var unused = emptySet<String>()
        database.withTransaction {
            val exists = dao.get(id) != null
            val before = pictures(id)
            val after = before.changed(change)
            if (exists) dao.setPictures(id, after)
            // New files that didn't make it (over the limit, or the garment or photo is gone) are unused too.
            unused = after.takeIf { exists }.orEmpty().unusedFiles(before) + change.newFiles().filter { file -> !exists || after.none { file in it.files } }
        }
        unused.forEach { photos.delete(it) }
    }

    private fun PictureChange.newFiles(): List<String> = when (this) {
        is PictureChange.Add -> photos
        is PictureChange.SetCutout -> listOfNotNull(cutout)
        is PictureChange.Delete, is PictureChange.MakePrimary -> emptyList()
    }

    override suspend fun rate(id: Long, change: RatingChange<GarmentAspect>) = ratings.rate(id, change)

    override val canCutOut: Boolean get() = backgroundRemover.isAvailable

    override suspend fun cutOut(id: Long, photo: String): CutoutResult {
        if (pictures(id).none { it.photo == photo }) return CutoutResult.NO_PHOTO
        val bitmap = try {
            withContext(Dispatchers.IO) { photos.decode(photo) }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read the photo for a cut-out", e)
            return CutoutResult.FAILED
        }
        val result = when (val removal = backgroundRemover.removeBackground(bitmap)) {
            is BackgroundRemoval.Done -> saveCutout(id, photo, removal.cutout)
            BackgroundRemoval.NothingFound -> CutoutResult.NOTHING_FOUND
            BackgroundRemoval.Unavailable -> CutoutResult.UNAVAILABLE
            is BackgroundRemoval.Failed -> {
                Log.w(TAG, "Background removal failed", removal.cause)
                CutoutResult.FAILED
            }
        }
        bitmap.recycle()
        return result
    }

    private suspend fun saveCutout(id: Long, photo: String, cutout: Bitmap): CutoutResult {
        val fileName = withContext(Dispatchers.Default) {
            val pixels = IntArray(cutout.width * cutout.height)
            cutout.getPixels(pixels, 0, cutout.width, 0, 0, cutout.width, cutout.height)
            val bounds = opaqueBounds(pixels, cutout.width, cutout.height) ?: return@withContext null
            val cropped = Bitmap.createBitmap(cutout, bounds.left, bounds.top, bounds.width, bounds.height)
            withContext(Dispatchers.IO) { photos.saveCutout(cropped) }.also {
                if (cropped !== cutout) cropped.recycle()
                cutout.recycle()
            }
        } ?: return CutoutResult.NOTHING_FOUND
        changePictures(id, PictureChange.SetCutout(photo, fileName))
        return CutoutResult.DONE
    }

    override suspend fun delete(id: Long) {
        val files = pictures(id).flatMap { it.files }
        dao.delete(id)
        files.forEach { photos.delete(it) }
    }

    private companion object {
        const val TAG = "GarmentRepository"
    }
}
