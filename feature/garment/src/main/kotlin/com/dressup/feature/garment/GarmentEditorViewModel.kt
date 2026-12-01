package com.dressup.feature.garment

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dressup.core.data.CategoryNameResult
import com.dressup.core.data.CategoryRepository
import com.dressup.core.data.GarmentRepository
import com.dressup.core.data.photo.PhotoStorage
import com.dressup.core.model.Category
import com.dressup.core.model.Garment
import com.dressup.core.model.GarmentColour
import com.dressup.core.model.GarmentDetails
import com.dressup.core.model.GarmentDraft
import com.dressup.core.model.GarmentField
import com.dressup.core.model.MAX_DESCRIPTION_LENGTH
import com.dressup.core.model.GarmentPicture
import com.dressup.core.model.MAX_GARMENT_NAME_LENGTH
import com.dressup.core.model.MAX_GARMENT_PHOTOS
import com.dressup.core.model.PictureChange
import com.dressup.core.model.SuggestionContext
import com.dressup.core.model.changed
import com.dressup.core.model.cleanValue
import com.dressup.core.model.lostPrimaryCutout
import com.dressup.core.model.suggestCategories
import com.dressup.core.model.suggestValues
import com.dressup.core.model.valueCounts
import com.dressup.core.ui.SavedDraft
import com.dressup.core.ui.WhileUiSubscribed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** The editor's inputs, kept as a [SavedDraft], so a camera trip that kills the app doesn't lose them. */
@Serializable
private data class EditorFields(
    val loaded: Boolean,
    val name: String = "",
    val description: String = "",
    /** In the order picked: the first is the main category. */
    val categoryIds: List<Long> = emptyList(),
    /** In the order picked: the first is the main colour. */
    val colours: List<GarmentColour> = emptyList(),
    val details: GarmentDetails = GarmentDetails(),
    /** The primary one first. */
    val pictures: List<GarmentPicture> = emptyList(),
    /** The pictures the garment had when the editor opened; their files are never deleted here, only by saving. */
    val originalPictures: List<GarmentPicture> = emptyList(),
    /** The photo shown large; the primary one when it isn't (or no longer) there. */
    val shownPhoto: String? = null,
)

private data class EditorStatus(
    val importingPhoto: Boolean = false,
    val saving: Boolean = false,
    val savedGarmentId: Long? = null,
    val message: EditorMessage? = null,
)

enum class EditorMessage { PHOTO_FAILED, PHOTO_LIMIT, CAMERA_MISSING, SAVE_FAILED }

/** What can be picked in a field: every [values] some garment has (with how many), and the [suggested] ones. */
data class FieldChoices(val values: Map<String, Int> = emptyMap(), val suggested: List<String> = emptyList())

data class GarmentEditorUiState(
    val isNew: Boolean,
    val loaded: Boolean,
    /** All of them; hidden ones are only found by searching. */
    val categories: List<Category>,
    val categoryCounts: Map<Long, Int>,
    val suggestedCategories: List<Category>,
    val details: GarmentDetails,
    val fields: Map<GarmentField, FieldChoices>,
    val name: String,
    val description: String,
    /** In the order picked: the first is the main category. */
    val selectedCategoryIds: List<Long>,
    val colours: List<GarmentColour>,
    /** The primary one first. */
    val pictures: List<PictureUi>,
    /** The one of [pictures] shown large. */
    val shownPicture: PictureUi?,
    /** The garment had a cut-out as its primary picture, and now has a photo with its background. */
    val lostPrimaryCutout: Boolean,
    val importingPhoto: Boolean,
    val saving: Boolean,
    val savedGarmentId: Long?,
    val message: EditorMessage?,
) {
    /** A category is the only required field (ARCHITECTURE.md §5). */
    val canSave: Boolean get() = loaded && selectedCategoryIds.isNotEmpty() && !importingPhoto && !saving
}

class GarmentEditorViewModel(
    private val garmentId: Long?,
    private val savedState: SavedStateHandle,
    private val garments: GarmentRepository,
    private val categories: CategoryRepository,
    private val photos: PhotoStorage,
) : ViewModel() {
    private val draft = SavedDraft(savedState, EditorFields.serializer()) { EditorFields(loaded = false) }
    private val status = MutableStateFlow(EditorStatus())

    val uiState: StateFlow<GarmentEditorUiState> =
        combine(draft.flow, status, categories.categories, garments.garments, ::stateOf)
            .stateIn(viewModelScope, WhileUiSubscribed, stateOf(EditorFields(loaded = false), EditorStatus(), emptyList(), emptyList()))

    private fun stateOf(f: EditorFields, s: EditorStatus, allCategories: List<Category>, allGarments: List<Garment>): GarmentEditorUiState {
        val others = allGarments.filter { it.id != garmentId }.sortedByDescending { it.createdAtMillis }
        val context = SuggestionContext(f.name, f.categoryIds, f.details, others)
        val pictures = f.pictures.map { it.toUi(photos) }
        return GarmentEditorUiState(
            isNew = garmentId == null,
            loaded = f.loaded,
            categories = allCategories,
            categoryCounts = allGarments.flatMap { it.categoryIds }.groupingBy { it }.eachCount(),
            suggestedCategories = suggestCategories(context, allCategories),
            details = f.details,
            fields = GarmentField.entries.associateWith { FieldChoices(allGarments.valueCounts(it), suggestValues(context, it)) },
            name = f.name,
            description = f.description,
            selectedCategoryIds = f.categoryIds,
            colours = f.colours,
            pictures = pictures,
            shownPicture = pictures.firstOrNull { it.photo == f.shownPhoto } ?: pictures.firstOrNull(),
            lostPrimaryCutout = garments.canCutOut && f.pictures.lostPrimaryCutout(f.originalPictures),
            importingPhoto = s.importingPhoto,
            saving = s.saving,
            savedGarmentId = s.savedGarmentId,
            message = s.message,
        )
    }

    init {
        if (!draft.value.loaded) loadExisting()
    }

    private fun loadExisting() {
        if (garmentId == null) {
            draft.update { it.copy(loaded = true) }
            return
        }
        viewModelScope.launch {
            val garment = garments.garment(garmentId).first()
            draft.update {
                EditorFields(
                    loaded = true,
                    name = garment?.name.orEmpty(),
                    description = garment?.description.orEmpty(),
                    categoryIds = garment?.categoryIds.orEmpty(),
                    colours = garment?.colours.orEmpty(),
                    details = garment?.details ?: GarmentDetails(),
                    pictures = garment?.pictures.orEmpty(),
                    originalPictures = garment?.pictures.orEmpty(),
                )
            }
        }
    }

    /** Picks or unpicks a category. A garment can have several; the first picked is its main one. */
    fun toggleCategory(id: Long) = draft.update {
        it.copy(categoryIds = if (id in it.categoryIds) it.categoryIds - id else it.categoryIds + id)
    }

    /** Makes a picked category the main one. */
    fun makeMain(id: Long) = draft.update { it.copy(categoryIds = listOf(id) + (it.categoryIds - id)) }

    /** Picks or unpicks a size, brand, place or tag; a new text is simply a new value. */
    fun toggleValue(field: GarmentField, value: String) = draft.update { it.copy(details = it.details.toggle(field, value)) }

    fun setName(name: String) = draft.update { it.copy(name = name.take(MAX_GARMENT_NAME_LENGTH)) }

    fun setDescription(description: String) = draft.update { it.copy(description = description.take(MAX_DESCRIPTION_LENGTH)) }

    /** Tapping a colour adds it, or takes it away again. */
    fun toggleColour(colour: GarmentColour) = draft.update {
        it.copy(colours = if (colour in it.colours) it.colours - colour else it.colours + colour)
    }

    fun clearColours() = draft.update { it.copy(colours = emptyList()) }

    fun newCaptureUri(): Uri = photos.newCaptureUri()

    fun cameraMissing() = status.update { it.copy(message = EditorMessage.CAMERA_MISSING) }

    fun photoLimit() = status.update { it.copy(message = EditorMessage.PHOTO_LIMIT) }

    /** Called with the camera's output or the photos picked from the gallery. The last one added is shown. */
    fun addPhotos(sources: List<Uri>) {
        status.update { it.copy(importingPhoto = true) }
        viewModelScope.launch {
            val imported = photos.importAll(sources, room = MAX_GARMENT_PHOTOS - draft.value.pictures.size)
            draft.update {
                it.copy(pictures = it.pictures.changed(PictureChange.Add(imported.names)), shownPhoto = imported.names.lastOrNull() ?: it.shownPhoto)
            }
            val message = when {
                imported.failed -> EditorMessage.PHOTO_FAILED
                imported.overLimit -> EditorMessage.PHOTO_LIMIT
                else -> null
            }
            status.update { it.copy(importingPhoto = false, message = message ?: it.message) }
        }
    }

    fun showPhoto(photo: String) = draft.update { it.copy(shownPhoto = photo) }

    fun makePrimary(photo: String) = draft.update {
        it.copy(pictures = it.pictures.changed(PictureChange.MakePrimary(photo)), shownPhoto = photo)
    }

    /** A photo the garment already had is only taken out of the draft: its file is deleted by saving, not before. */
    fun removePhoto(photo: String) {
        val current = draft.value
        // Shows its neighbour next, so removing several in a row doesn't jump back to the first.
        val index = current.pictures.indexOfFirst { it.photo == photo }
        val rest = current.pictures.changed(PictureChange.Delete(photo))
        draft.update { it.copy(pictures = rest, shownPhoto = rest.getOrNull(index.coerceAtMost(rest.lastIndex))?.photo) }
        if (index >= 0 && current.originalPictures.none { it.photo == photo }) viewModelScope.launch { photos.delete(photo) }
    }

    fun save() {
        val current = draft.value
        if (current.categoryIds.isEmpty()) return
        status.update { it.copy(saving = true) }
        viewModelScope.launch {
            runCatching {
                garments.save(
                    GarmentDraft(
                        id = garmentId,
                        name = current.name,
                        description = current.description,
                        categoryIds = current.categoryIds,
                        colours = current.colours,
                        details = current.details,
                        photos = current.pictures.map { it.photo },
                    ),
                )
            }.onSuccess { id ->
                status.update { it.copy(saving = false, savedGarmentId = id) }
            }.onFailure {
                status.update { it.copy(saving = false, message = EditorMessage.SAVE_FAILED) }
            }
        }
    }

    fun messageShown() = status.update { it.copy(message = null) }

    /** Adds a category of the user's own and picks it. One that already exists, perhaps hidden, is picked instead. */
    fun addCategory(name: String) {
        viewModelScope.launch {
            val id = when (val result = categories.add(name)) {
                is CategoryNameResult.Saved -> result.id
                CategoryNameResult.Blank -> null
                CategoryNameResult.Duplicate ->
                    categories.categories.first().firstOrNull { it.name.equals(cleanValue(name), ignoreCase = true) }?.id
            }
            if (id != null && id !in draft.value.categoryIds) toggleCategory(id)
        }
    }
}
