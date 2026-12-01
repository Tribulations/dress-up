package com.dressup.core.model

import kotlinx.serialization.Serializable

/** The most photos a garment can have, so storage and exports stay reasonable. */
const val MAX_GARMENT_PHOTOS = 10

/**
 * One of a garment's photos, with its cut-out (the photo with its background removed) when it has one. Both are files
 * in the app's private photo folder; [photo] identifies it within its garment. A garment's first picture is its
 * primary one, shown wherever the garment is.
 */
@Serializable
data class GarmentPicture(val photo: String, val cutout: String? = null) {
    val isCutout: Boolean get() = cutout != null

    /** The cut-out when there is one, otherwise the photo. */
    val shown: String get() = cutout ?: photo
    val files: List<String> get() = listOfNotNull(photo, cutout)
}

sealed interface PictureChange {
    /** New photos go last; those beyond [MAX_GARMENT_PHOTOS] are left out. */
    data class Add(val photos: List<String>) : PictureChange

    /** Deleting the primary one makes the next one primary. */
    data class Delete(val photo: String) : PictureChange

    /** The old primary one comes second. */
    data class MakePrimary(val photo: String) : PictureChange

    /** Sets or (null) takes away a photo's cut-out; nothing happens when the photo is gone. */
    data class SetCutout(val photo: String, val cutout: String?) : PictureChange
}

fun List<GarmentPicture>.changed(change: PictureChange): List<GarmentPicture> = when (change) {
    is PictureChange.Add -> (this + change.photos.map { GarmentPicture(it) }).distinctBy { it.photo }.take(MAX_GARMENT_PHOTOS.coerceAtLeast(size))
    is PictureChange.Delete -> filter { it.photo != change.photo }
    is PictureChange.MakePrimary -> sortedByDescending { it.photo == change.photo } // stable: the others keep their order
    is PictureChange.SetCutout -> map { if (it.photo == change.photo) it.copy(cutout = change.cutout) else it }
}

/** Whether going from [before] to this swaps a primary cut-out for a photo that still has its background. */
fun List<GarmentPicture>.lostPrimaryCutout(before: List<GarmentPicture>): Boolean =
    before.firstOrNull()?.isCutout == true && firstOrNull()?.isCutout == false

/** The files of [before] that are in none of these pictures any more, and so can be deleted. */
fun List<GarmentPicture>.unusedFiles(before: List<GarmentPicture>): Set<String> =
    before.flatMap { it.files }.toSet() - flatMap { it.files }.toSet()
