package com.dressup.feature.garment

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dressup.core.data.DressUpData
import com.dressup.core.model.GarmentAspect
import com.dressup.core.model.GarmentDetails
import com.dressup.core.model.GarmentField
import com.dressup.core.model.RatingChange
import com.dressup.core.ui.ColourSwatch
import com.dressup.core.ui.AspectRatings
import com.dressup.core.ui.OverallRating
import com.dressup.core.ui.ReviewBlock
import com.dressup.core.ui.WearHistory
import com.dressup.core.ui.label
import com.dressup.core.ui.ConfirmDeleteDialog
import com.dressup.core.ui.SnackbarMessage
import com.dressup.core.ui.formatDate

@Composable
fun GarmentDetailRoute(
    data: DressUpData,
    garmentId: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onLogWear: (garmentId: Long) -> Unit,
    onOpenEntry: (entryId: Long) -> Unit,
) {
    val viewModel: GarmentDetailViewModel = viewModel(
        key = "garment-$garmentId",
        factory = viewModelFactory {
            initializer { GarmentDetailViewModel(garmentId, data.garments, data.categories, data.photos, data.diary) }
        },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state) { if (state == GarmentDetailUiState.Gone) onBack() }
    val photoSource = rememberPhotoSource(viewModel::newCaptureUri, viewModel::addPhotos, viewModel::cameraMissing)
    GarmentDetailScreen(
        state = state,
        onBack = onBack,
        onAction = { action ->
            when (action) {
                DetailAction.Edit -> onEdit(garmentId)
                DetailAction.Delete -> viewModel.delete()
                is DetailAction.Rate -> viewModel.rate(action.change)
                is DetailAction.CutOut -> viewModel.cutOut(action.photo)
                DetailAction.CutOutPrimary -> viewModel.cutOutPrimary()
                is DetailAction.UseOriginalPhoto -> viewModel.useOriginalPhoto(action.photo)
                is DetailAction.MakePrimary -> viewModel.makePrimary(action.photo)
                is DetailAction.DeletePhoto -> viewModel.deletePhoto(action.photo)
                DetailAction.TakePhoto -> photoSource.takePhoto()
                DetailAction.PickPhotos -> photoSource.pickPhotos()
                DetailAction.PhotoLimit -> viewModel.photoLimit()
                DetailAction.MessageShown -> viewModel.messageShown()
                DetailAction.LogWear -> onLogWear(garmentId)
                is DetailAction.OpenEntry -> onOpenEntry(action.entryId)
            }
        },
    )
}

sealed interface DetailAction {
    data object Edit : DetailAction
    data object Delete : DetailAction
    data class Rate(val change: RatingChange<GarmentAspect>) : DetailAction
    data class CutOut(val photo: String) : DetailAction
    data object CutOutPrimary : DetailAction
    data class UseOriginalPhoto(val photo: String) : DetailAction
    data class MakePrimary(val photo: String) : DetailAction
    data class DeletePhoto(val photo: String) : DetailAction
    data object TakePhoto : DetailAction
    data object PickPhotos : DetailAction
    data object PhotoLimit : DetailAction
    data object MessageShown : DetailAction
    data object LogWear : DetailAction
    data class OpenEntry(val entryId: Long) : DetailAction
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GarmentDetailScreen(state: GarmentDetailUiState, onBack: () -> Unit, onAction: (DetailAction) -> Unit) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val message = (state as? GarmentDetailUiState.Loaded)?.message
    SnackbarMessage(
        snackbar = snackbar,
        text = message?.let { stringResource(it.textRes) },
        onShown = { onAction(DetailAction.MessageShown) },
        actionLabel = stringResource(R.string.garment_remove_background).takeIf { message == DetailMessage.PRIMARY_HAS_BACKGROUND },
        onAction = { onAction(DetailAction.CutOutPrimary) },
    )
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.garment_back))
                    }
                },
                actions = {
                    if (state is GarmentDetailUiState.Loaded) {
                        IconButton(onClick = { onAction(DetailAction.Edit) }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.garment_edit))
                        }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.garment_delete))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (state) {
                is GarmentDetailUiState.Loaded -> GarmentDetails(state, onAction)
                else -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
        }
    }
    if (confirmDelete) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.garment_delete_title),
            message = stringResource(R.string.garment_delete_message),
            onConfirm = { confirmDelete = false; onAction(DetailAction.Delete) },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun GarmentDetails(state: GarmentDetailUiState.Loaded, onAction: (DetailAction) -> Unit) {
    val pager = rememberPagerState { state.pictures.size }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PhotoPager(state, pager, onAction)
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CutoutButton(state, primaryShown = pager.currentPage == 0, onAction)
            Heading(state)
            state.garment.description?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
            Details(state.garment.details)
            Text(
                stringResource(R.string.garment_added_on, formatDate(state.garment.createdAtMillis)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            val rate = { change: RatingChange<GarmentAspect> -> onAction(DetailAction.Rate(change)) }
            OverallRating(state.garment.ratings, onChange = rate)
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            WearHistory(
                wears = state.wears,
                onLogWear = { onAction(DetailAction.LogWear) },
                onOpenEntry = { onAction(DetailAction.OpenEntry(it)) },
            )
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            AspectRatings(state.garment.ratings, GarmentAspect.entries, label = { it.label() }, onChange = rate)
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            ReviewBlock(state.garment.ratings, hint = stringResource(R.string.garment_review_hint), onChange = rate)
        }
    }
}

/** Outfits look best with a cut-out, so the primary photo offers one until it has it. The ⋮ menu has it for any photo. */
@Composable
private fun CutoutButton(state: GarmentDetailUiState.Loaded, primaryShown: Boolean, onAction: (DetailAction) -> Unit) {
    val primary = state.pictures.firstOrNull() ?: return
    if (!state.canCutOut || primary.isCutout) return
    AnimatedVisibility(visible = primaryShown) {
        FilledTonalButton(onClick = { onAction(DetailAction.CutOut(primary.photo)) }, enabled = state.cuttingOut == null) {
            val working = state.cuttingOut == primary.photo
            Text(stringResource(if (working) R.string.garment_removing_background else R.string.garment_remove_background))
        }
    }
}

/** The name on top, its categories (and colours) underneath (ARCHITECTURE.md §8). */
@Composable
private fun Heading(state: GarmentDetailUiState.Loaded) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(state.title, style = MaterialTheme.typography.headlineMedium)
        val colours = state.garment.colours
        val showCategories = state.hasNameAsTitle || state.garment.categoryIds.size > 1
        if (showCategories) {
            Text(state.subtitle, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        if (colours.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                colours.forEach { colour ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ColourSwatch(colour)
                        Spacer(Modifier.width(6.dp))
                        Text(colour.label(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** "Size  M", one line per field that is filled in. */
@Composable
private fun Details(details: GarmentDetails) {
    val filled = GarmentField.entries.filter { details.values(it).isNotEmpty() }
    if (filled.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        filled.forEach { field ->
            Row {
                Text(
                    field.label(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(80.dp),
                )
                Text(details.values(field).joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private val DetailMessage.textRes: Int
    get() = when (this) {
        DetailMessage.NO_PHOTO -> R.string.garment_cutout_no_photo
        DetailMessage.NOTHING_FOUND -> R.string.garment_cutout_nothing_found
        DetailMessage.UNAVAILABLE -> R.string.garment_cutout_unavailable
        DetailMessage.FAILED -> R.string.garment_cutout_failed
        DetailMessage.PHOTO_FAILED -> R.string.garment_photo_failed
        DetailMessage.PHOTO_LIMIT -> R.string.garment_photo_limit
        DetailMessage.CAMERA_MISSING -> R.string.garment_camera_missing
        DetailMessage.PRIMARY_HAS_BACKGROUND -> R.string.garment_primary_has_background
    }
