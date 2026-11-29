package com.dressup.feature.categories

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dressup.core.data.DressUpData
import com.dressup.core.ui.SearchField
import com.dressup.core.ui.rememberTypedText

@Composable
fun CategoriesRoute(data: DressUpData, onBack: () -> Unit) {
    val viewModel: CategoriesViewModel = viewModel(
        factory = viewModelFactory { initializer { CategoriesViewModel(data.categories, data.garments) } },
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(enabled = state.selected != null, onBack = viewModel::stopSelecting)
    CategoriesScreen(state, viewModel, onBack)
    CategoriesDialogs(state, viewModel)
}

@Composable
private fun CategoriesScreen(state: CategoriesUiState, viewModel: CategoriesViewModel, onBack: () -> Unit) {
    val selected = state.selected
    var query by rememberTypedText(state.query)
    Scaffold(
        topBar = { if (selected == null) ListBar(viewModel, onBack) else SelectionBar(selected.size, viewModel) },
        bottomBar = { if (!selected.isNullOrEmpty()) SelectionActions(selected, viewModel) },
        floatingActionButton = {
            if (selected == null) {
                FloatingActionButton(
                    onClick = { viewModel.open(CategoriesDialog.Name(null, state.query.trim())) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.categories_add))
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.total > SEARCH_FROM) {
                SearchField(query, { query = it; viewModel.search(it) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
                items(state.rows, key = { it.category.id }) { row ->
                    CategoryItem(row, selected?.contains(row.category.id), viewModel)
                }
                if (state.rows.isEmpty() && state.query.isNotBlank()) {
                    item { Text(stringResource(R.string.categories_none_found), Modifier.padding(16.dp)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListBar(viewModel: CategoriesViewModel, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(stringResource(R.string.categories_title)) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.categories_back))
            }
        },
        actions = { TextButton(onClick = { viewModel.startSelecting() }) { Text(stringResource(R.string.categories_select)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(count: Int, viewModel: CategoriesViewModel) {
    TopAppBar(
        title = { Text(pluralStringResource(R.plurals.categories_selected, count, count)) },
        navigationIcon = {
            IconButton(onClick = viewModel::stopSelecting) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.categories_cancel))
            }
        },
    )
}

@Composable
private fun SelectionActions(selected: Set<Long>, viewModel: CategoriesViewModel) {
    BottomAppBar {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(onClick = { viewModel.open(CategoriesDialog.PickTarget(selected)) }) { Text(stringResource(R.string.categories_merge)) }
            TextButton(onClick = { viewModel.startTurnInto(selected) }) { Text(stringResource(R.string.categories_turn_into)) }
            TextButton(onClick = { viewModel.open(CategoriesDialog.Remove(selected)) }) {
                Text(stringResource(R.string.categories_remove), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** [selected] is null when not selecting. A tap opens what can be done; a long press starts selecting. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoryItem(row: CategoryRow, selected: Boolean?, viewModel: CategoriesViewModel) {
    val category = row.category
    val open = { viewModel.open(CategoriesDialog.Actions(category)) }
    val used = if (row.count == 0) stringResource(R.string.categories_unused) else pluralStringResource(R.plurals.categories_garments, row.count, row.count)
    val notes = listOfNotNull(
        used,
        stringResource(R.string.categories_built_in).takeIf { category.builtIn },
        stringResource(R.string.categories_hidden).takeIf { category.hidden },
    )
    ListItem(
        headlineContent = { Text(category.name) },
        supportingContent = { Text(notes.joinToString(" · ")) },
        leadingContent = selected?.let { { Checkbox(checked = it, onCheckedChange = null) } },
        trailingContent = {
            if (selected == null) {
                IconButton(onClick = open) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.categories_options, category.name))
                }
            }
        },
        modifier = Modifier.combinedClickable(
            onClick = { if (selected == null) open() else viewModel.toggleSelected(category.id) },
            onLongClick = { if (selected == null) viewModel.startSelecting(category.id) },
        ),
    )
}

private const val SEARCH_FROM = 8
