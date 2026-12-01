package com.dressup.feature.garment

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dressup.core.data.CategoryRepository
import com.dressup.core.data.CutoutResult
import com.dressup.core.data.DiaryRepository
import com.dressup.core.data.GarmentRepository
import com.dressup.core.data.photo.PhotoStorage
import com.dressup.core.model.DiaryEntry
import com.dressup.core.model.Garment
import com.dressup.core.model.GarmentAspect
import com.dressup.core.model.MAX_GARMENT_PHOTOS
import com.dressup.core.model.PictureChange
import com.dressup.core.model.RatingChange
import com.dressup.core.model.changed
import com.dressup.core.model.lostPrimaryCutout
import com.dressup.core.model.wearsOfGarment
import com.dressup.core.ui.garmentSubtitle
import com.dressup.core.ui.garmentTitle
import com.dressup.core.ui.WhileUiSubscribed
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface GarmentDetailUiState {
    data object Loading : GarmentDetailUiState
    data object Gone : GarmentDetailUiState
    data class Loaded(
        val garment: Garment,
        /** The garment's own name, or its main category. */
        val title: String,
        /** All its categories, main first. */
        val subtitle: String,
        /** The primary one first. */
        val pictures: List<PictureUi>,
        val canCutOut: Boolean,
        /** The photo whose background is being removed right now. */
        val cuttingOut: String?,
        val importing: Boolean,
        val message: DetailMessage?,
        /** The diary entries it was worn in, newest first. */
        val wears: List<DiaryEntry> = emptyList(),
    ) : GarmentDetailUiState {
        val photosFull: Boolean get() = pictures.size >= MAX_GARMENT_PHOTOS
        val hasNameAsTitle: Boolean get() = garment.name != null
    }
}

enum class DetailMessage { NO_PHOTO, NOTHING_FOUND, UNAVAILABLE, FAILED, PHOTO_FAILED, PHOTO_LIMIT, CAMERA_MISSING, PRIMARY_HAS_BACKGROUND }

private data class DetailStatus(
    val deleted: Boolean = false,
    val cuttingOut: String? = null,
    val importing: Boolean = false,
    val message: DetailMessage? = null,
)

class GarmentDetailViewModel(
    private val garmentId: Long,
    private val garments: GarmentRepository,
    categories: CategoryRepository,
    private val photos: PhotoStorage,
    diary: DiaryRepository,
) : ViewModel() {
    private val status = MutableStateFlow(DetailStatus())

    val uiState: StateFlow<GarmentDetailUiState> =
        combine(garments.garment(garmentId), categories.categories, status, diary.entries) { garment, allCategories, s, entries ->
            if (garment == null || s.deleted) {
                GarmentDetailUiState.Gone
            } else {
                val byId = allCategories.associateBy { it.id }
                GarmentDetailUiState.Loaded(
                    garment = garment,
                    title = garmentTitle(garment, byId),
                    subtitle = garmentSubtitle(garment, byId),
                    pictures = garment.pictures.map { it.toUi(photos) },
                    canCutOut = garments.canCutOut,
                    cuttingOut = s.cuttingOut,
                    importing = s.importing,
                    message = s.message,
                    wears = entries.wearsOfGarment(garmentId),
                )
            }
        }.stateIn(viewModelScope, WhileUiSubscribed, GarmentDetailUiState.Loading)

    fun rate(change: RatingChange<GarmentAspect>) {
        viewModelScope.launch { garments.rate(garmentId, change) }
    }

    fun cutOut(photo: String) {
        if (status.value.cuttingOut != null) return
        status.update { it.copy(cuttingOut = photo) }
        viewModelScope.launch {
            val message = when (garments.cutOut(garmentId, photo)) {
                CutoutResult.DONE -> null
                CutoutResult.NO_PHOTO -> DetailMessage.NO_PHOTO
                CutoutResult.NOTHING_FOUND -> DetailMessage.NOTHING_FOUND
                CutoutResult.UNAVAILABLE -> DetailMessage.UNAVAILABLE
                CutoutResult.FAILED -> DetailMessage.FAILED
            }
            status.update { it.copy(cuttingOut = null, message = message) }
        }
    }

    /** From the message that the new primary photo still has its background. */
    fun cutOutPrimary() {
        (uiState.value as? GarmentDetailUiState.Loaded)?.pictures?.firstOrNull()?.let { cutOut(it.photo) }
    }

    fun useOriginalPhoto(photo: String) = change(PictureChange.SetCutout(photo, null))

    fun makePrimary(photo: String) = change(PictureChange.MakePrimary(photo))

    fun deletePhoto(photo: String) = change(PictureChange.Delete(photo))

    private fun change(change: PictureChange) {
        viewModelScope.launch {
            val before = garments.garment(garmentId).first()?.pictures.orEmpty()
            garments.changePictures(garmentId, change)
            // Taking away the primary's own cut-out is asked for; swapping the primary may lose it unnoticed.
            val noticed = change is PictureChange.MakePrimary || change is PictureChange.Delete
            if (noticed && garments.canCutOut && before.changed(change).lostPrimaryCutout(before)) {
                status.update { it.copy(message = DetailMessage.PRIMARY_HAS_BACKGROUND) }
            }
        }
    }

    fun newCaptureUri(): Uri = photos.newCaptureUri()

    fun cameraMissing() = status.update { it.copy(message = DetailMessage.CAMERA_MISSING) }

    fun photoLimit() = status.update { it.copy(message = DetailMessage.PHOTO_LIMIT) }

    /** Called with the camera's output or the photos picked from the gallery. */
    fun addPhotos(sources: List<Uri>) {
        if (sources.isEmpty() || status.value.importing) return
        status.update { it.copy(importing = true) }
        viewModelScope.launch {
            // Also finishes when the page is left half-way: the user has already picked them.
            val message = withContext(NonCancellable) {
                val room = MAX_GARMENT_PHOTOS - garments.garment(garmentId).first()?.pictures.orEmpty().size
                val imported = photos.importAll(sources, room)
                if (imported.names.isNotEmpty()) garments.changePictures(garmentId, PictureChange.Add(imported.names))
                when {
                    imported.failed -> DetailMessage.PHOTO_FAILED
                    imported.overLimit -> DetailMessage.PHOTO_LIMIT
                    else -> null
                }
            }
            status.update { it.copy(importing = false, message = message ?: it.message) }
        }
    }

    fun messageShown() = status.update { it.copy(message = null) }

    fun delete() {
        status.update { it.copy(deleted = true) }
        viewModelScope.launch { garments.delete(garmentId) }
    }
}
