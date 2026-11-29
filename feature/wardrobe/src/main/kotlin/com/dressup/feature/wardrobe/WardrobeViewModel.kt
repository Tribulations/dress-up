package com.dressup.feature.wardrobe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dressup.core.data.CategoryRepository
import com.dressup.core.data.DiaryRepository
import com.dressup.core.data.GarmentRepository
import com.dressup.core.data.photo.PhotoStorage
import com.dressup.core.model.Category
import com.dressup.core.model.Garment
import com.dressup.core.model.DiaryEntry
import com.dressup.core.model.garmentWears
import com.dressup.core.ui.garmentTitle
import com.dressup.core.ui.WhileUiSubscribed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.io.File

/** [title]: the garment's name or main category. [picture]: its cut-out or photo. */
data class WardrobeTile(val garment: Garment, val title: String, val picture: File?) {
    val isCutout: Boolean get() = garment.cutoutFileName != null
}

/** Part of the grid. Only sorting by category gives several, each with the category's name as its [title]. */
data class WardrobeSection(val title: String?, val tiles: List<WardrobeTile>)

sealed interface WardrobeUiState {
    data object Loading : WardrobeUiState

    data class Loaded(
        val sections: List<WardrobeSection>,
        val totalCount: Int,
        val filter: WardrobeFilter,
        /** Only kinds some garment has something in. */
        val choices: Map<FilterKind, List<FilterChoice>>,
    ) : WardrobeUiState {
        val shownCount: Int get() = sections.sumOf { it.tiles.size }
    }
}

class WardrobeViewModel(
    garments: GarmentRepository,
    categories: CategoryRepository,
    private val photos: PhotoStorage,
    diary: DiaryRepository,
) : ViewModel() {
    private val filter = MutableStateFlow(WardrobeFilter())

    val uiState: StateFlow<WardrobeUiState> =
        combine(garments.garments, categories.categories, filter, diary.entries) { allGarments, allCategories, currentFilter, entries ->
            buildState(allGarments, allCategories, currentFilter, entries)
        }.stateIn(viewModelScope, WhileUiSubscribed, WardrobeUiState.Loading)

    private fun buildState(garments: List<Garment>, categories: List<Category>, filter: WardrobeFilter, entries: List<DiaryEntry>): WardrobeUiState {
        val byId = categories.associateBy { it.id }
        val existing = filter.onlyExisting(garments)
        val tiles = applyFilter(garments, categories, existing, entries.garmentWears()).map { garment ->
            WardrobeTile(garment, garmentTitle(garment, byId), garment.pictureFileName?.let(photos::file))
        }
        val sections = if (existing.sort == WardrobeSort.CATEGORY) {
            tiles.groupBy { it.garment.categoryIds.firstOrNull() }.map { (id, group) -> WardrobeSection(byId[id]?.name.orEmpty(), group) }
        } else {
            listOf(WardrobeSection(null, tiles))
        }
        return WardrobeUiState.Loaded(sections, garments.size, existing, filterChoices(garments, categories, existing))
    }

    fun toggle(kind: FilterKind, key: String) = filter.update { it.select(kind, it.selected(kind).toggle(key)) }

    fun toggleLikedOnly() = filter.update { it.copy(likedOnly = !it.likedOnly) }

    fun setSort(sort: WardrobeSort) = filter.update { it.copy(sort = sort) }

    fun clearFilters() = filter.update { WardrobeFilter(sort = it.sort) }

}

private fun <T> Set<T>.toggle(item: T): Set<T> = if (item in this) this - item else this + item
