package com.dressup.feature.garment

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.dressup.core.model.MAX_GARMENT_PHOTOS

/** Where new photos come from: the phone's camera app, or one or several from the gallery. */
internal class PhotoSource(val takePhoto: () -> Unit, val pickPhotos: () -> Unit)

@Composable
internal fun rememberPhotoSource(newCaptureUri: () -> Uri, onPhotos: (List<Uri>) -> Unit, onCameraMissing: () -> Unit): PhotoSource {
    // Saved, because the system may stop the app while the camera is open.
    var pendingCapture by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = pendingCapture
        pendingCapture = null
        if (taken && uri != null) onPhotos(listOf(Uri.parse(uri)))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_GARMENT_PHOTOS)) { uris ->
        if (uris.isNotEmpty()) onPhotos(uris)
    }
    return PhotoSource(
        takePhoto = {
            val uri = newCaptureUri()
            pendingCapture = uri.toString()
            try {
                camera.launch(uri)
            } catch (_: ActivityNotFoundException) {
                pendingCapture = null
                onCameraMissing()
            }
        },
        pickPhotos = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
    )
}

@Composable
internal fun AddPhotoMenu(expanded: Boolean, onDismiss: () -> Unit, onTakePhoto: () -> Unit, onPickPhotos: () -> Unit) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.garment_take_photo)) },
            onClick = { onDismiss(); onTakePhoto() },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.garment_pick_photo)) },
            onClick = { onDismiss(); onPickPhotos() },
        )
    }
}
