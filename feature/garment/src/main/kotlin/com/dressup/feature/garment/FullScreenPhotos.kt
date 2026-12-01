package com.dressup.feature.garment

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage

/** The photos over the whole screen, to swipe through and zoom (pinch, or double tap). */
@Composable
internal fun FullScreenPhotos(pictures: List<PictureUi>, title: String, startPage: Int, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val pager = rememberPagerState(initialPage = startPage) { pictures.size }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest)) {
            HorizontalPager(pager, modifier = Modifier.fillMaxSize()) { page ->
                ZoomablePhoto(pictures[page], photoDescription(title, page, pictures.size), shown = pager.settledPage == page)
            }
            if (pictures.size > 1) PageDots(pictures.size, pager.currentPage, Modifier.align(Alignment.BottomCenter).padding(24.dp))
            FilledTonalIconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).padding(12.dp)) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.garment_close))
            }
        }
    }
}

/** A one-finger drag moves a zoomed photo; on one that isn't zoomed it's left to the pager, which then swipes. */
@Composable
private fun ZoomablePhoto(picture: PictureUi, description: String, shown: Boolean) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(shown) { if (!shown) { scale = 1f; offset = Offset.Zero } }

    /** Zooms around [focus] (from the centre), so what's under the fingers stays there. */
    fun zoom(factor: Float, focus: Offset, pan: Offset, size: Size) {
        val next = (scale * factor).coerceIn(1f, MAX_ZOOM)
        offset = clampOffset((offset - focus) * (next / scale) + focus + pan, next, size)
        scale = next
    }
    AsyncImage(
        model = picture.file,
        contentDescription = description,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { tap ->
                    val bounds = size.toSize()
                    val target = if (scale > 1f) 1f else DOUBLE_TAP_ZOOM
                    zoom(target / scale, tap - Offset(bounds.width / 2, bounds.height / 2), Offset.Zero, bounds)
                })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers > 1 || (fingers == 1 && scale > 1f)) {
                            val bounds = size.toSize()
                            val centre = Offset(bounds.width / 2, bounds.height / 2)
                            zoom(event.calculateZoom(), event.calculateCentroid(useCurrent = false) - centre, event.calculatePan(), bounds)
                            event.changes.forEach { if (it.position != it.previousPosition) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}

/** Keeps a photo zoomed to [scale] from being moved off a screen of [size]. */
internal fun clampOffset(offset: Offset, scale: Float, size: Size): Offset {
    val maxX = size.width * (scale - 1) / 2
    val maxY = size.height * (scale - 1) / 2
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}

private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f
