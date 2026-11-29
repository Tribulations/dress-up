package com.dressup.feature.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dressup.core.data.CategoryNameResult
import com.dressup.core.data.CategoryRepository
import com.dressup.core.data.GarmentRepository
import com.dressup.core.model.Category
import com.dressup.core.model.CategoryChange
import com.dressup.core.model.CategoryPlan
import com.dressup.core.model.Garment
import com.dressup.core.model.GarmentField
import com.dressup.core.model.cleanValue
import com.dressup.core.model.planCategoryChange
import com.dressup.core.model.searchByText
import com.dressup.core.model.suggestedField
import com.dressup.core.model.suggestedValue
import com.dressup.core.ui.WhileUiSubscribed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class NameError { BLANK, DUPLICATE }

/** A category and how many garments have it. */
data class CategoryRow(val category: Category, val count: Int)

/** What is open on top of the list. Each change is confirmed in one of these, with its effect spelled out. */
sealed interface CategoriesDialog {
    /** Adding a category when [categoryId] is null, otherwise renaming it. */
    data class Name(val categoryId: Long?, val initialName: String, val error: NameError? = null) : CategoriesDialog

    /** What can be done with one category. */
    data class Actions(val category: Category) : CategoriesDialog

    /** Removing: move the garments, or just take the categories away. */
    data class Remove(val ids: Set<Long>) : CategoriesDialog

    /** Picking where the garments go. */
    data class PickTarget(val ids: Set<Long>) : CategoriesDialog

    data class ConfirmMove(val ids: Set<Long>, val targetId: Long) : CategoriesDialog

    /** Picking a category for the garments that would be left without one. Then [next] is confirmed with it. */
    data class PickReplacement(val ids: Set<Long>, val next: CategoryChange) : CategoriesDialog

    data class ConfirmRemove(val ids: Set<Long>, val replacementId: Long) : CategoriesDialog

    data class TurnInto(val ids: Set<Long>, val change: CategoryChange.TurnInto) : CategoriesDialog
}

/** [plan]: what the open dialog's change would do. [users]: how many garments use its categories. */
data class CategoriesUiState(
    val rows: List<CategoryRow> = emptyList(),
    val total: Int = 0,
    val all: List<CategoryRow> = emptyList(),
    val query: String = "",
    /** Null when not selecting. */
    val selected: Set<Long>? = null,
    val dialog: CategoriesDialog? = null,
    val plan: CategoryPlan? = null,
    val users: Int = 0,
) {
    fun name(id: Long): String = all.firstOrNull { it.category.id == id }?.category?.name.orEmpty()

    fun names(ids: Set<Long>): String = all.filter { it.category.id in ids }.joinToString(", ") { it.category.name }
}

private data class Overlay(val query: String = "", val selected: Set<Long>? = null, val dialog: CategoriesDialog? = null)

class CategoriesViewModel(private val categories: CategoryRepository, garments: GarmentRepository) : ViewModel() {
    private val overlay = MutableStateFlow(Overlay())

    val uiState: StateFlow<CategoriesUiState> = combine(categories.categories, garments.garments, overlay, ::stateOf)
        .stateIn(viewModelScope, WhileUiSubscribed, CategoriesUiState())

    private fun stateOf(all: List<Category>, garments: List<Garment>, o: Overlay): CategoriesUiState {
        val counts = garments.flatMap { it.categoryIds }.groupingBy { it }.eachCount()
        val rows = all.map { CategoryRow(it, counts[it.id] ?: 0) }.sortedBy { it.category.name.lowercase() }
        val found = searchByText(rows, o.query) { it.category.name }
        val ids = o.dialog?.ids.orEmpty()
        return CategoriesUiState(
            // Removed built-in ones go last. While selecting they are left out, and unused ones come first: they are the
            // safest to clean up.
            rows = if (o.selected == null) found.sortedBy { it.category.builtIn && it.category.hidden && it.count == 0 } else found.filterNot { it.category.builtIn && it.category.hidden && it.count == 0 }.sortedBy { it.count > 0 },
            total = all.size,
            all = rows,
            query = o.query,
            selected = o.selected?.intersect(all.map { it.id }.toSet()),
            dialog = o.dialog,
            plan = o.dialog?.change?.let { planCategoryChange(garments, ids, it) },
            users = garments.count { garment -> garment.categoryIds.any { it in ids } },
        )
    }

    fun search(query: String) = overlay.update { it.copy(query = query) }

    fun startSelecting(id: Long? = null) = overlay.update { it.copy(selected = setOfNotNull(id)) }

    fun stopSelecting() = overlay.update { it.copy(selected = null) }

    fun toggleSelected(id: Long) = overlay.update {
        val selected = it.selected.orEmpty()
        it.copy(selected = if (id in selected) selected - id else selected + id)
    }

    fun setHidden(category: Category, hidden: Boolean) {
        closeDialog()
        viewModelScope.launch { categories.setHidden(category.id, hidden) }
    }

    fun open(dialog: CategoriesDialog) = overlay.update { it.copy(dialog = dialog) }

    fun closeDialog() = overlay.update { it.copy(dialog = null) }

    fun startTurnInto(ids: Set<Long>) = open(CategoriesDialog.TurnInto(ids, turnInto(ids, suggestedField(ids.map(uiState.value::name)))))

    /** Another field starts over with the text that fits it ("Size 7" is the size "7"). */
    fun setField(field: GarmentField) = updateTurnInto { ids, change -> turnInto(ids, field).copy(replacementId = change.replacementId) }

    /** Only offered when turning a single category. */
    fun setValue(value: String) = updateTurnInto { ids, change -> change.copy(values = ids.associateWith { value }) }

    fun setOverwrite(overwrite: Boolean) = updateTurnInto { _, change -> change.copy(overwrite = overwrite) }

    private fun updateTurnInto(edit: (Set<Long>, CategoryChange.TurnInto) -> CategoryChange.TurnInto) = overlay.update { o ->
        val dialog = o.dialog as? CategoriesDialog.TurnInto ?: return@update o
        o.copy(dialog = dialog.copy(change = edit(dialog.ids, dialog.change)))
    }

    private fun turnInto(ids: Set<Long>, field: GarmentField): CategoryChange.TurnInto =
        CategoryChange.TurnInto(field, ids.associateWith { suggestedValue(uiState.value.name(it), field) })

    /** "Just remove it": right away when every garment keeps a category, otherwise after picking one for the rest. */
    fun justRemove(ids: Set<Long>) {
        val change = CategoryChange.Remove()
        if (uiState.value.plan?.needCategory.isNullOrEmpty()) apply(ids, change) else open(CategoriesDialog.PickReplacement(ids, change))
    }

    fun pickTarget(id: Long) {
        when (val dialog = overlay.value.dialog) {
            is CategoriesDialog.PickTarget -> open(CategoriesDialog.ConfirmMove(dialog.ids, id))
            is CategoriesDialog.PickReplacement -> when (val next = dialog.next) {
                is CategoryChange.TurnInto -> open(CategoriesDialog.TurnInto(dialog.ids, next.copy(replacementId = id)))
                else -> open(CategoriesDialog.ConfirmRemove(dialog.ids, id))
            }
            else -> Unit
        }
    }

    /** Going back out of a picker: to the dialog it was opened from, or to the list. */
    fun cancelPick(picker: CategoriesDialog?) {
        // A pick has already opened the next dialog; the sheet closing after it must not close that one.
        if (overlay.value.dialog != picker) return
        val next = (picker as? CategoriesDialog.PickReplacement)?.next
        val ids = overlay.value.dialog?.ids.orEmpty()
        if (next is CategoryChange.TurnInto) open(CategoriesDialog.TurnInto(ids, next)) else closeDialog()
    }

    fun confirm() {
        val dialog = overlay.value.dialog ?: return
        val change = dialog.change ?: return
        if (change is CategoryChange.TurnInto && change.values.values.any { cleanValue(it) == null }) return
        // Nothing to turn: going on would only delete the category, which nobody asked for.
        if (change is CategoryChange.TurnInto && uiState.value.plan?.changed.isNullOrEmpty()) return
        apply(dialog.ids, change)
    }

    private fun apply(ids: Set<Long>, change: CategoryChange) {
        overlay.update { it.copy(dialog = null, selected = null) }
        viewModelScope.launch { categories.change(ids, change) }
    }

    fun submitName(name: String) {
        val dialog = overlay.value.dialog as? CategoriesDialog.Name ?: return
        viewModelScope.launch {
            when (dialog.categoryId?.let { categories.rename(it, name) } ?: categories.add(name)) {
                is CategoryNameResult.Saved -> closeDialog()
                CategoryNameResult.Blank -> open(dialog.copy(error = NameError.BLANK))
                CategoryNameResult.Duplicate -> open(dialog.copy(error = NameError.DUPLICATE))
            }
        }
    }
}

/** The categories the dialog is about to change. */
val CategoriesDialog.ids: Set<Long>
    get() = when (this) {
        is CategoriesDialog.Remove -> ids
        is CategoriesDialog.PickTarget -> ids
        is CategoriesDialog.ConfirmMove -> ids
        is CategoriesDialog.PickReplacement -> ids
        is CategoriesDialog.ConfirmRemove -> ids
        is CategoriesDialog.TurnInto -> ids
        is CategoriesDialog.Name, is CategoriesDialog.Actions -> emptySet()
    }

/** The change it would make when confirmed. */
private val CategoriesDialog.change: CategoryChange?
    get() = when (this) {
        is CategoriesDialog.Remove -> CategoryChange.Remove()
        is CategoriesDialog.ConfirmMove -> CategoryChange.MoveTo(targetId)
        is CategoriesDialog.ConfirmRemove -> CategoryChange.Remove(replacementId)
        is CategoriesDialog.TurnInto -> change
        is CategoriesDialog.PickReplacement -> next
        is CategoriesDialog.PickTarget, is CategoriesDialog.Name, is CategoriesDialog.Actions -> null
    }
