package com.dressup.feature.garment

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.dressup.core.ui.ConfirmDeleteDialog
import com.dressup.core.ui.GarmentPhoto

/** The garment's photos to swipe through, the primary one first, with the actions for the one shown. */
@Composable
internal fun PhotoPager(state: GarmentDetailUiState.Loaded, pager: PagerState, onAction: (DetailAction) -> Unit) {
    val pictures = state.pictures
    val current = pictures.getOrNull(pager.currentPage)
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    ShowChangedPhotos(pictures, pager)

    Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f)) {
        if (pictures.isEmpty()) {
            GarmentPhoto(null, stringResource(R.string.garment_no_photo), contentDescription = null, modifier = Modifier.fillMaxSize())
        }
        // The key keeps the shown photo in view when it moves, e.g. first when it becomes the primary.
        HorizontalPager(pager, key = { pictures.getOrNull(it)?.photo ?: it }, modifier = Modifier.fillMaxSize()) { page ->
            val picture = pictures.getOrNull(page) ?: return@HorizontalPager
            Box(Modifier.fillMaxSize().clickable { fullScreen = true }) {
                GarmentPhoto(
                    photo = picture.file,
                    placeholder = stringResource(R.string.garment_no_photo),
                    contentDescription = photoDescription(state.title, page, pictures.size),
                    isCutout = picture.isCutout,
                    cutoutPadding = 12.dp,
                    modifier = Modifier.fillMaxSize(),
                )
                if (state.cuttingOut == picture.photo) CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
        }
        if (state.importing) CircularProgressIndicator(Modifier.align(Alignment.Center))
        if (pictures.size > 1) {
            PageDots(pictures.size, pager.currentPage, Modifier.align(Alignment.BottomCenter).padding(16.dp))
        }
        Row(Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
            AddPhotoButton(state, onAction)
            current?.let { PhotoMenu(state, it, isPrimary = pager.currentPage == 0, onAction, onDelete = { deleting = it.photo }) }
        }
    }

    if (fullScreen && pictures.isNotEmpty()) {
        FullScreenPhotos(pictures, state.title, startPage = pager.currentPage, onClose = { fullScreen = false })
    }
    deleting?.let { photo ->
        ConfirmDeleteDialog(
            title = stringResource(R.string.garment_delete_photo_title),
            message = stringResource(
                when {
                    pictures.size <= 1 -> R.string.garment_delete_only_message
                    pictures.first().photo == photo -> R.string.garment_delete_primary_message
                    else -> R.string.garment_delete_photo_message
                },
            ),
            onConfirm = { deleting = null; onAction(DetailAction.DeletePhoto(photo)) },
            onDismiss = { deleting = null },
        )
    }
}

/**
 * Goes to the new primary photo when it has changed, or else to the last one when photos were added (they land there).
 * What was seen last is saved, so changes made in the editor or with the camera count too.
 */
@Composable
private fun ShowChangedPhotos(pictures: List<PictureUi>, pager: PagerState) {
    val primary = pictures.firstOrNull()?.photo
    var knownPrimary by rememberSaveable { mutableStateOf(primary) }
    var knownCount by rememberSaveable { mutableIntStateOf(pictures.size) }
    LaunchedEffect(primary, pictures.size) {
        val page = when {
            primary != knownPrimary -> 0
            pictures.size > knownCount -> pictures.lastIndex
            else -> null
        }
        knownPrimary = primary
        knownCount = pictures.size
        page?.let { pager.animateScrollToPage(it) }
    }
}

@Composable
private fun AddPhotoButton(state: GarmentDetailUiState.Loaded, onAction: (DetailAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilledTonalIconButton(
            onClick = { if (state.photosFull) onAction(DetailAction.PhotoLimit) else open = true },
            enabled = !state.importing,
        ) {
            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.garment_add_photo))
        }
        AddPhotoMenu(
            expanded = open,
            onDismiss = { open = false },
            onTakePhoto = { onAction(DetailAction.TakePhoto) },
            onPickPhotos = { onAction(DetailAction.PickPhotos) },
        )
    }
}

@Composable
private fun PhotoMenu(
    state: GarmentDetailUiState.Loaded,
    picture: PictureUi,
    isPrimary: Boolean,
    onAction: (DetailAction) -> Unit,
    onDelete: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilledTonalIconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.garment_photo_actions))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            @Composable
            fun item(text: Int, enabled: Boolean = true, onClick: () -> Unit) = DropdownMenuItem(
                text = { Text(stringResource(text)) },
                onClick = { open = false; onClick() },
                enabled = enabled,
            )
            if (!isPrimary) item(R.string.garment_make_primary) { onAction(DetailAction.MakePrimary(picture.photo)) }
            val idle = state.cuttingOut == null
            when {
                picture.isCutout -> item(R.string.garment_show_original, idle) { onAction(DetailAction.UseOriginalPhoto(picture.photo)) }
                state.canCutOut -> item(R.string.garment_remove_background, idle) { onAction(DetailAction.CutOut(picture.photo)) }
            }
            item(R.string.garment_delete_photo, idle) { onDelete() }
        }
    }
}

/** "Wool sweater", or "Wool sweater, Photo 2 of 3". */
@Composable
internal fun photoDescription(title: String, page: Int, count: Int): String =
    if (count == 1) title else "$title, " + stringResource(R.string.garment_photo_of, page + 1, count)

@Composable
internal fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clearAndSetSemantics {}, // the photo itself says which one it is
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(count) { index ->
            val colour = MaterialTheme.colorScheme.onSurface.copy(alpha = if (index == current) 1f else 0.35f)
            Box(Modifier.size(7.dp).background(colour, CircleShape))
        }
    }
}
