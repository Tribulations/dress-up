package com.dressup.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.dressup.core.model.GarmentColour
import com.dressup.core.model.searchByText
import com.dressup.core.model.searchKey

/** Something to pick in a [PickerSheet]. [count]: how many garments have it. */
data class PickerItem(
    val key: String,
    val label: String,
    val count: Int = 0,
    val colour: GarmentColour? = null,
    /** Hidden items only turn up when searched for. */
    val hidden: Boolean = false,
)

/**
 * The one way to pick from a list that can grow long (ARCHITECTURE.md §7.1): search, the most used first, then
 * everything. With [single] a pick closes the sheet. [onCreate] offers to add what was searched for.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickerSheet(
    title: String,
    items: List<PickerItem>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
    doneLabel: String = stringResource(R.string.core_ui_gallery_done),
    single: Boolean = false,
    onCreate: ((String) -> Unit)? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val toggle = { key: String ->
        onToggle(key)
        query = ""
        if (single) onDismiss()
    }
    val create = { text: String ->
        onCreate?.invoke(text)
        query = ""
        if (single) onDismiss()
    }
    val visible = items.filter { !it.hidden || it.key in selected }
    val found = if (query.isBlank()) visible else searchByText(items, query) { it.label }
    val canCreate = onCreate != null && query.isNotBlank() && items.none { searchKey(it.label) == searchKey(query) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight(SHEET_HEIGHT).imePadding()) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
            SearchField(
                query,
                onQuery = { query = it },
                onEnter = {
                    val exact = items.firstOrNull { searchKey(it.label) == searchKey(query) }
                    if (exact != null) { if (exact.key !in selected) toggle(exact.key) } else if (canCreate) create(query)
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            )
            LazyColumn(Modifier.weight(1f)) {
                if (query.isBlank()) {
                    val mostUsed = visible.filter { it.count > 0 }.sortedByDescending { it.count }.take(MOST_USED)
                    if (visible.size > SHORT_LIST && mostUsed.isNotEmpty()) {
                        item { MostUsed(mostUsed, selected, toggle) }
                        item { ListHeader(stringResource(R.string.core_ui_picker_all)) }
                    }
                }
                items(found, key = { it.key }) { PickerRow(it, it.key in selected, single) { toggle(it.key) } }
                if (canCreate) {
                    item {
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.core_ui_picker_create, query.trim())) },
                            leadingContent = { Icon(Icons.Filled.Add, contentDescription = null) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent, headlineColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier.clickable { create(query) },
                        )
                    }
                }
                if (found.isEmpty() && !canCreate) {
                    item {
                        Text(
                            stringResource(if (onCreate != null) R.string.core_ui_picker_type else R.string.core_ui_picker_none),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp),
                        )
                    }
                }
            }
            if (!single) {
                Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) { Text(doneLabel) }
            }
        }
    }
}

/** A search box with a button to empty it. */
@Composable
fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier, onEnter: () -> Unit = {}) {
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        placeholder = { Text(stringResource(R.string.core_ui_picker_search)) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (query.isEmpty()) null else {
            { IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.core_ui_picker_clear)) } }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onEnter(); defaultKeyboardAction(ImeAction.Done) }),
        modifier = modifier,
    )
}

@Composable
private fun MostUsed(items: List<PickerItem>, selected: Set<String>, onToggle: (String) -> Unit) {
    Column {
        ListHeader(stringResource(R.string.core_ui_picker_most_used))
        FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { item ->
                FilterChip(
                    selected = item.key in selected,
                    onClick = { onToggle(item.key) },
                    label = { Text(item.label) },
                    leadingIcon = item.colour?.let { { ColourSwatch(it) } },
                )
            }
        }
    }
}

@Composable
private fun PickerRow(item: PickerItem, selected: Boolean, single: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item.colour?.let { ColourSwatch(it) }
                Text(item.label)
            }
        },
        leadingContent = {
            if (single) RadioButton(selected = selected, onClick = null) else Checkbox(checked = selected, onCheckedChange = null)
        },
        trailingContent = { if (item.count > 0) Text(item.count.toString()) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

private const val SHEET_HEIGHT = 0.9f
private const val MOST_USED = 6
private const val SHORT_LIST = 8
