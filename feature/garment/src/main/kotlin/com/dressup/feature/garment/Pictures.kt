package com.dressup.feature.garment

import android.net.Uri
import com.dressup.core.data.photo.PhotoStorage
import com.dressup.core.model.GarmentPicture
import java.io.File

/** A garment's picture as the screens show it: [file] is the cut-out when there is one, otherwise the photo. */
data class PictureUi(val photo: String, val file: File, val isCutout: Boolean)

internal fun GarmentPicture.toUi(photos: PhotoStorage) = PictureUi(photo, photos.file(shown), isCutout)

internal data class ImportedPhotos(val names: List<String>, val failed: Boolean, val overLimit: Boolean)

/** Imports as many of [sources] as there is [room] for. One that can't be read doesn't stop the others. */
internal suspend fun PhotoStorage.importAll(sources: List<Uri>, room: Int): ImportedPhotos {
    val results = sources.take(room.coerceAtLeast(0)).map { import(it) }
    return ImportedPhotos(results.mapNotNull { it.getOrNull() }, failed = results.any { it.isFailure }, overLimit = sources.size > room)
}
