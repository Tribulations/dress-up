package com.dressup.feature.garment

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dressup.core.model.MAX_GARMENT_PHOTOS
import com.dressup.core.ui.GarmentPhoto

/** The editor's photos: one large, all of them as thumbnails, and what can be done with the large one. */
@Composable
internal fun PhotosSection(state: GarmentEditorUiState, onAction: (EditorAction) -> Unit) {
    // Every way to add a photo stops at the limit with a message.
    val add = { action: EditorAction -> onAction(if (state.pictures.size >= MAX_GARMENT_PHOTOS) EditorAction.PhotoLimit else action) }
    val shown = state.shownPicture
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(Modifier.fillMaxWidth(0.6f).aspectRatio(3f / 4f).clip(RoundedCornerShape(8.dp))) {
            GarmentPhoto(
                photo = shown?.file,
                placeholder = stringResource(R.string.garment_no_photo),
                contentDescription = stringResource(R.string.garment_photo),
                isCutout = shown?.isCutout == true,
                modifier = Modifier.fillMaxSize(),
            )
            if (state.importingPhoto) CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
        if (shown != null) {
            Thumbnails(state, shown, add, onAction)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (shown != state.pictures.first()) {
                    TextButton(onClick = { onAction(EditorAction.MakePrimary(shown.photo)) }) { Text(stringResource(R.string.garment_make_primary)) }
                }
                TextButton(onClick = { onAction(EditorAction.RemovePhoto(shown.photo)) }) { Text(stringResource(R.string.garment_remove_photo)) }
            }
        }
        if (state.lostPrimaryCutout) {
            Text(
                stringResource(R.string.garment_primary_background_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { add(EditorAction.TakePhoto) }, enabled = !state.importingPhoto) {
                Text(stringResource(R.string.garment_take_photo))
            }
            OutlinedButton(onClick = { add(EditorAction.PickPhotos) }, enabled = !state.importingPhoto) {
                Text(stringResource(R.string.garment_pick_photo))
            }
        }
    }
}

@Composable
private fun Thumbnails(
    state: GarmentEditorUiState,
    shown: PictureUi,
    add: (EditorAction) -> Unit,
    onAction: (EditorAction) -> Unit,
) {
    val list = rememberLazyListState()
    LaunchedEffect(shown.photo) { list.animateScrollToItem(state.pictures.indexOf(shown).coerceAtLeast(0)) }
    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
        itemsIndexed(state.pictures, key = { _, picture -> picture.photo }) { index, picture ->
            Thumbnail(picture, index, state.pictures.size, selected = picture == shown) { onAction(EditorAction.ShowPhoto(picture.photo)) }
        }
        item { AddThumbnail(enabled = !state.importingPhoto, add) }
    }
}

@Composable
private fun Thumbnail(picture: PictureUi, index: Int, count: Int, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    val description = stringResource(R.string.garment_photo_of, index + 1, count)
    Box(
        Modifier
            .size(width = 54.dp, height = 72.dp)
            .clip(shape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description; this.selected = selected }
            .then(if (selected) Modifier.border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary), shape) else Modifier),
    ) {
        GarmentPhoto(picture.file, placeholder = "", contentDescription = null, isCutout = picture.isCutout, modifier = Modifier.padding(2.dp).fillMaxSize())
        if (index == 0) {
            Icon(
                Icons.Filled.Star,
                contentDescription = stringResource(R.string.garment_primary_photo),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), CircleShape)
                    .padding(2.dp)
                    .size(12.dp),
            )
        }
    }
}

@Composable
private fun AddThumbnail(enabled: Boolean, add: (EditorAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier
            .size(width = 54.dp, height = 72.dp)
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(enabled = enabled) { open = true },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.garment_add_photo))
        AddPhotoMenu(open, { open = false }, onTakePhoto = { add(EditorAction.TakePhoto) }, onPickPhotos = { add(EditorAction.PickPhotos) })
    }
}
