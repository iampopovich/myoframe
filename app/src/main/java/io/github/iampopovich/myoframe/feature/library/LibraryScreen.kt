package io.github.iampopovich.myoframe.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.catalog.model.Muscle
import io.github.iampopovich.myoframe.catalog.model.MuscleRole
import io.github.iampopovich.myoframe.catalog.ui.CatalogLabels
import io.github.iampopovich.myoframe.catalog.ui.catalogLanguage
import io.github.iampopovich.myoframe.catalog.ui.muscleName

@Composable
fun LibraryRoute(
    initialMuscle: Muscle?,
    pick: Boolean,
    onOpenExercise: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel<LibraryViewModel, LibraryViewModel.Factory>(
        creationCallback = { it.create(initialMuscle) },
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LibraryScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onMuscle = viewModel::onMuscle,
        onCategory = viewModel::onCategory,
        onEquipment = viewModel::onEquipment,
        onOpenExercise = if (pick) { id -> viewModel.pick(id); onBack() } else onOpenExercise,
        onBack = onBack,
        onLoadMore = viewModel::onLoadMore,
        modifier = modifier,
    )
}

@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onQueryChange: (String) -> Unit,
    onMuscle: (Muscle?) -> Unit,
    onCategory: (String?) -> Unit,
    onEquipment: (String?) -> Unit,
    onOpenExercise: (String) -> Unit,
    onBack: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val f = state.filters
    Column(modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        OutlinedTextField(
            value = f.query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            singleLine = true,
            leadingIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            },
            trailingIcon = {
                if (f.query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Outlined.Close, null) }
                } else Icon(Icons.Outlined.Search, null)
            },
            placeholder = { Text(stringResource(R.string.library_search_hint)) },
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
            item {
                ChoiceChip(
                    label = f.muscle?.let { muscleName(it) } ?: stringResource(R.string.filter_muscle),
                    selected = f.muscle != null,
                    options = Muscle.entries,
                    optionLabel = { muscleName(it) },
                    onSelect = onMuscle,
                )
            }
            item {
                ChoiceChip(
                    label = f.category?.let { stringResource(CatalogLabels.category(it)) } ?: stringResource(R.string.filter_category),
                    selected = f.category != null,
                    options = CatalogLabels.CATEGORIES,
                    optionLabel = { stringResource(CatalogLabels.category(it)) },
                    onSelect = onCategory,
                )
            }
            item {
                ChoiceChip(
                    label = f.equipment?.let { stringResource(CatalogLabels.equipment(it)) } ?: stringResource(R.string.filter_equipment),
                    selected = f.equipment != null,
                    options = CatalogLabels.EQUIPMENT,
                    optionLabel = { stringResource(CatalogLabels.equipment(it)) },
                    onSelect = onEquipment,
                )
            }
        }
        if (state.loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Column
        }
        Text(
            stringResource(R.string.library_count, state.found, state.total),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        val listState = rememberLazyListState()
        // Ask for the next page when the last loaded item is within 10 rows of the viewport.
        val nearEnd by remember {
            derivedStateOf {
                val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                last >= listState.layoutInfo.totalItemsCount - 10
            }
        }
        LaunchedEffect(nearEnd, state.results.size) { if (nearEnd && state.hasMore) onLoadMore() }
        LaunchedEffect(f) { listState.scrollToItem(0) }
        LazyColumn(Modifier.fillMaxSize(), state = listState) {
            items(state.results, key = { it.id }) { e ->
                ExerciseRow(e, onClick = { onOpenExercise(e.id) })
                HorizontalDivider()
            }
        }
    }
}

/** Filter chip that opens a menu; "any" resets the filter. */
@Composable
private fun <T> ChoiceChip(
    label: String,
    selected: Boolean,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onSelect: (T?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(selected = selected, onClick = { open = true }, label = { Text(label) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.filter_any)) }, onClick = { onSelect(null); open = false })
            options.forEach { o ->
                DropdownMenuItem(text = { Text(optionLabel(o)) }, onClick = { onSelect(o); open = false })
            }
        }
    }
}

@Composable
private fun ExerciseRow(e: Exercise, onClick: () -> Unit) {
    val lang = catalogLanguage()
    val prime = e.musclesWith(MuscleRole.PRIME).ifEmpty { e.musclesWith(MuscleRole.STRETCHED) }
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)) {
        Text(e.name[lang], style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            (listOf(stringResource(CatalogLabels.category(e.category)), stringResource(CatalogLabels.equipment(e.equipment))) +
                prime.map { muscleName(it.muscle) }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
