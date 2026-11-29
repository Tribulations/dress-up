package com.dressup.feature.categories

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dressup.core.model.Category
import com.dressup.core.model.GarmentField
import com.dressup.core.model.MAX_VALUE_LENGTH
import com.dressup.core.model.cleanValue
import com.dressup.core.ui.ConfirmDeleteDialog
import com.dressup.core.ui.NameDialog
import com.dressup.core.ui.PickerItem
import com.dressup.core.ui.PickerSheet
import com.dressup.core.ui.label
import com.dressup.core.ui.rememberTypedText

@Composable
internal fun CategoriesDialogs(state: CategoriesUiState, viewModel: CategoriesViewModel) {
    when (val dialog = state.dialog) {
        null -> Unit
        is CategoriesDialog.Name -> NameDialog(
            title = stringResource(if (dialog.categoryId == null) R.string.categories_add else R.string.categories_rename),
            initialName = dialog.initialName,
            error = dialog.error?.let { stringResource(it.textRes) },
            onConfirm = viewModel::submitName,
            onDismiss = viewModel::closeDialog,
        )
        is CategoriesDialog.Actions -> ActionsSheet(dialog.category, viewModel)
        is CategoriesDialog.Remove -> if (state.users == 0) {
            ConfirmDeleteDialog(
                title = stringResource(R.string.categories_remove_title, state.names(dialog.ids)),
                message = stringResource(R.string.categories_remove_unused),
                onConfirm = viewModel::confirm,
                onDismiss = viewModel::closeDialog,
            )
        } else {
            RemoveDialog(state, dialog.ids, viewModel)
        }
        is CategoriesDialog.PickTarget ->
            TargetPicker(state, dialog.ids, stringResource(R.string.categories_move_title), viewModel)
        is CategoriesDialog.PickReplacement -> {
            val count = state.plan?.needCategory?.size ?: 0
            TargetPicker(state, dialog.ids, pluralStringResource(R.plurals.categories_replacement_title, count, count), viewModel)
        }
        is CategoriesDialog.ConfirmMove -> ConfirmChange(
            title = stringResource(R.string.categories_move_confirm_title, state.names(dialog.ids), state.name(dialog.targetId)),
            message = pluralStringResource(R.plurals.categories_move_confirm, state.users, state.users, state.name(dialog.targetId)),
            confirm = stringResource(R.string.categories_move),
            viewModel = viewModel,
        )
        is CategoriesDialog.ConfirmRemove -> ConfirmChange(
            title = stringResource(R.string.categories_remove_title, state.names(dialog.ids)),
            message = pluralStringResource(R.plurals.categories_remove_confirm, state.users, state.users, state.name(dialog.replacementId)),
            confirm = stringResource(R.string.categories_remove),
            viewModel = viewModel,
        )
        is CategoriesDialog.TurnInto -> TurnIntoDialog(state, dialog, viewModel)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionsSheet(category: Category, viewModel: CategoriesViewModel) {
    val ids = setOf(category.id)
    ModalBottomSheet(onDismissRequest = viewModel::closeDialog) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(category.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            if (!category.builtIn) {
                Action(stringResource(R.string.categories_rename)) { viewModel.open(CategoriesDialog.Name(category.id, category.name)) }
            }
            if (category.hidden) {
                Action(stringResource(R.string.categories_show), stringResource(R.string.categories_show_hint)) { viewModel.setHidden(category, false) }
            } else {
                Action(stringResource(R.string.categories_hide), stringResource(R.string.categories_hide_hint)) { viewModel.setHidden(category, true) }
            }
            Action(stringResource(R.string.categories_merge), stringResource(R.string.categories_merge_hint)) {
                viewModel.open(CategoriesDialog.PickTarget(ids))
            }
            Action(stringResource(R.string.categories_turn_into), stringResource(R.string.categories_turn_into_hint)) { viewModel.startTurnInto(ids) }
            Action(
                stringResource(R.string.categories_remove),
                if (category.builtIn) stringResource(R.string.categories_remove_built_in_hint) else null,
                MaterialTheme.colorScheme.error,
            ) { viewModel.open(CategoriesDialog.Remove(ids)) }
        }
    }
}

@Composable
private fun Action(text: String, hint: String? = null, colour: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(text) },
        supportingContent = hint?.let { { Text(it) } },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent, headlineColor = colour),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun RemoveDialog(state: CategoriesUiState, ids: Set<Long>, viewModel: CategoriesViewModel) {
    val needCategory = state.plan?.needCategory?.size ?: 0
    AlertDialog(
        onDismissRequest = viewModel::closeDialog,
        title = { Text(stringResource(R.string.categories_remove_title, state.names(ids))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(pluralStringResource(R.plurals.categories_remove_used, state.users, state.users))
                if (needCategory > 0) Text(pluralStringResource(R.plurals.categories_remove_need, needCategory, needCategory))
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { viewModel.open(CategoriesDialog.PickTarget(ids)) }) { Text(stringResource(R.string.categories_move_to)) }
                TextButton(onClick = { viewModel.justRemove(ids) }) {
                    Text(stringResource(R.string.categories_just_remove), color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = viewModel::closeDialog) { Text(stringResource(R.string.categories_cancel)) }
            }
        },
    )
}

@Composable
private fun TargetPicker(state: CategoriesUiState, ids: Set<Long>, title: String, viewModel: CategoriesViewModel) {
    PickerSheet(
        title = title,
        items = state.all.filter { it.category.id !in ids }
            .map { PickerItem(it.category.id.toString(), it.category.name, it.count, hidden = it.category.hidden) },
        selected = emptySet(),
        // Picking opens the next dialog, so the sheet's own closing must only count when nothing was picked.
        onToggle = { viewModel.pickTarget(it.toLong()) },
        onDismiss = { viewModel.cancelPick(state.dialog) },
        single = true,
    )
}

@Composable
private fun ConfirmChange(title: String, message: String, confirm: String, viewModel: CategoriesViewModel) {
    AlertDialog(
        onDismissRequest = viewModel::closeDialog,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = viewModel::confirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = viewModel::closeDialog) { Text(stringResource(R.string.categories_cancel)) } },
    )
}

@Composable
private fun TurnIntoDialog(state: CategoriesUiState, dialog: CategoriesDialog.TurnInto, viewModel: CategoriesViewModel) {
    val change = dialog.change
    val plan = state.plan ?: return
    val canConfirm = change.values.values.all { cleanValue(it) != null } && plan.changed.isNotEmpty()
    AlertDialog(
        onDismissRequest = viewModel::closeDialog,
        title = { Text(stringResource(R.string.categories_turn_title, state.names(dialog.ids))) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GarmentField.entries.forEach { field ->
                        FilterChip(selected = field == change.field, onClick = { viewModel.setField(field) }, label = { Text(field.label()) })
                    }
                }
                if (dialog.ids.size == 1) {
                    var value by rememberTypedText(change.values.values.single(), key = change.field)
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it.take(MAX_VALUE_LENGTH); viewModel.setValue(value) },
                        label = { Text(change.field.label()) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    if (state.users == 0) {
                        stringResource(R.string.categories_turn_unused)
                    } else {
                        pluralStringResource(R.plurals.categories_turn_changed, plan.changed.size, plan.changed.size)
                    },
                )
                if (plan.needCategory.isNotEmpty()) NeedCategory(plan.needCategory.size, dialog, viewModel)
                change.replacementId?.let { Text(stringResource(R.string.categories_turn_replacement, state.name(it))) }
                if (plan.conflicts.isNotEmpty()) {
                    Text(pluralStringResource(R.plurals.categories_turn_conflicts, plan.conflicts.size, plan.conflicts.size, change.field.label()))
                }
                if (change.field.single && (plan.conflicts.isNotEmpty() || change.overwrite)) Overwrite(change.overwrite, viewModel)
            }
        },
        confirmButton = {
            TextButton(onClick = viewModel::confirm, enabled = canConfirm) { Text(stringResource(R.string.categories_turn)) }
        },
        dismissButton = { TextButton(onClick = viewModel::closeDialog) { Text(stringResource(R.string.categories_cancel)) } },
    )
}

@Composable
private fun NeedCategory(count: Int, dialog: CategoriesDialog.TurnInto, viewModel: CategoriesViewModel) {
    Text(pluralStringResource(R.plurals.categories_turn_need, count, count))
    TextButton(onClick = { viewModel.open(CategoriesDialog.PickReplacement(dialog.ids, dialog.change)) }) {
        Text(stringResource(R.string.categories_turn_pick))
    }
}

@Composable
private fun Overwrite(overwrite: Boolean, viewModel: CategoriesViewModel) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().clickable { viewModel.setOverwrite(!overwrite) }.padding(vertical = 8.dp),
    ) {
        Checkbox(checked = overwrite, onCheckedChange = null)
        Text(stringResource(R.string.categories_turn_overwrite))
    }
}

private val NameError.textRes: Int
    get() = when (this) {
        NameError.BLANK -> R.string.categories_name_blank
        NameError.DUPLICATE -> R.string.categories_name_duplicate
    }
