package com.dressup.feature.garment

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dressup.core.model.GarmentField
import com.dressup.core.model.sizeOrder
import com.dressup.core.ui.PickerItem
import com.dressup.core.ui.PickerSheet
import com.dressup.core.ui.label

/** The picked categories, a few suggestions, and a search for the rest. */
@Composable
internal fun CategorySection(state: GarmentEditorUiState, onAction: (EditorAction) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val byId = state.categories.associateBy { it.id }
    val picked = state.selectedCategoryIds.mapNotNull(byId::get)
    Section(stringResource(R.string.garment_categories_required)) {
        if (picked.size != 1) {
            val hint = if (picked.isEmpty()) R.string.garment_categories_hint else R.string.garment_categories_main_hint
            Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Picks {
            picked.forEachIndexed { index, category ->
                val isMain = index == 0 && picked.size > 1
                PickedChip(
                    label = if (isMain) stringResource(R.string.garment_category_main, category.name) else category.name,
                    isMain = isMain,
                    onClick = { onAction(EditorAction.MakeMain(category.id)) },
                    onRemove = { onAction(EditorAction.ToggleCategory(category.id)) },
                )
            }
            state.suggestedCategories.forEach { category ->
                SuggestedChip(category.name) { onAction(EditorAction.ToggleCategory(category.id)) }
            }
            SearchChip(stringResource(R.string.garment_pick_category)) { picking = true }
        }
    }
    if (picking) {
        PickerSheet(
            title = stringResource(R.string.garment_categories_required),
            items = state.categories.sortedBy { it.name.lowercase() }
                .map { PickerItem(it.id.toString(), it.name, state.categoryCounts[it.id] ?: 0, hidden = it.hidden) },
            selected = state.selectedCategoryIds.map { it.toString() }.toSet(),
            onToggle = { onAction(EditorAction.ToggleCategory(it.toLong())) },
            onDismiss = { picking = false },
            onCreate = { onAction(EditorAction.AddCategory(it)) },
        )
    }
}

/** Size, brand, where it was bought and tags: all optional. */
@Composable
internal fun DetailsSection(state: GarmentEditorUiState, onAction: (EditorAction) -> Unit) {
    var picking by rememberSaveable { mutableStateOf<GarmentField?>(null) }
    Section(stringResource(R.string.garment_details_optional)) {
        GarmentField.entries.forEach { field ->
            Column {
                Text(field.label(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Picks {
                    state.details.values(field).forEach { value ->
                        val remove = { onAction(EditorAction.ToggleValue(field, value)) }
                        PickedChip(value, onClick = if (field.single) ({ picking = field }) else remove, onRemove = remove)
                    }
                    state.fields[field]?.suggested.orEmpty().forEach { value ->
                        SuggestedChip(value) { onAction(EditorAction.ToggleValue(field, value)) }
                    }
                    if (!field.single || state.details.values(field).isEmpty()) {
                        SearchChip(stringResource(R.string.garment_pick_value)) { picking = field }
                    }
                }
            }
        }
    }
    picking?.let { field ->
        val selected = state.details.values(field)
        PickerSheet(
            title = field.label(),
            items = valueItems(field, state.fields[field]?.values.orEmpty(), selected),
            selected = selected.toSet(),
            onToggle = { onAction(EditorAction.ToggleValue(field, it)) },
            onDismiss = { picking = null },
            single = field.single,
            onCreate = { onAction(EditorAction.ToggleValue(field, it)) },
        )
    }
}

/** The values garments have, the ones just picked, and for where it was bought a few to start with. */
@Composable
private fun valueItems(field: GarmentField, used: Map<String, Int>, selected: List<String>): List<PickerItem> {
    val starters = if (field == GarmentField.BOUGHT) stringArrayResource(R.array.garment_bought_starters).toList() else emptyList()
    val order = if (field == GarmentField.SIZE) sizeOrder else compareBy { it.lowercase() }
    return (selected + used.keys + starters).distinctBy { it.lowercase() }.sortedWith(order).map { value ->
        PickerItem(value, value, used.entries.firstOrNull { it.key.equals(value, ignoreCase = true) }?.value ?: 0)
    }
}

@Composable
private fun Picks(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun PickedChip(label: String, isMain: Boolean = false, onClick: () -> Unit, onRemove: () -> Unit) {
    InputChip(
        selected = true,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = if (isMain) ({ Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(16.dp)) }) else null,
        trailingIcon = {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.garment_unpick, label),
                modifier = Modifier.size(24.dp).clickable(onClick = onRemove),
            )
        },
    )
}

@Composable
private fun SuggestedChip(label: String, onClick: () -> Unit) {
    SuggestionChip(
        onClick = onClick,
        label = { Text(label) },
        icon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
    )
}

@Composable
private fun SearchChip(label: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
    )
}
