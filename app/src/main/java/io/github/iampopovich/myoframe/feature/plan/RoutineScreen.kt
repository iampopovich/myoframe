package io.github.iampopovich.myoframe.feature.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.catalog.ui.catalogLanguage
import io.github.iampopovich.myoframe.tracker.data.RoutineSlotEntity
import io.github.iampopovich.myoframe.ui.components.Stepper
import io.github.iampopovich.myoframe.ui.components.TextInputDialog

@Composable
fun RoutineRoute(
    routineId: Long,
    onPickExercise: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RoutineViewModel = hiltViewModel<RoutineViewModel, RoutineViewModel.Factory>(
        key = "routine$routineId",
        creationCallback = { it.create(routineId) },
    ),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    RoutineScreen(
        state = state,
        onAddExercise = { viewModel.requestExercise(); onPickExercise() },
        onRename = viewModel::rename,
        onUpdate = viewModel::update,
        onRemove = viewModel::remove,
        onDelete = { viewModel.delete(onBack) },
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
fun RoutineScreen(
    state: RoutineUiState,
    onAddExercise: () -> Unit,
    onRename: (String) -> Unit,
    onUpdate: (RoutineSlotEntity) -> Unit,
    onRemove: (RoutineSlotEntity) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lang = catalogLanguage()
    var renaming by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) }
            Text(state.routine?.name.orEmpty(), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = { renaming = true }) { Icon(Icons.Outlined.Edit, stringResource(R.string.rename)) }
            IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(state.slots, key = { it.first.id }) { (slot, ex) ->
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(ex?.name?.get(lang) ?: slot.exerciseId, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onRemove(slot) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
                    }
                    val unit = if (ex?.hold == true) stringResource(R.string.unit_seconds) else stringResource(R.string.unit_reps)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stepper(stringResource(R.string.routine_sets), slot.sets, { onUpdate(slot.copy(sets = it)) }, min = 1, max = 20)
                        Stepper("$unit ${stringResource(R.string.from)}", slot.repsMin, { onUpdate(slot.copy(repsMin = it, repsMax = maxOf(it, slot.repsMax))) }, min = 1)
                        Stepper(stringResource(R.string.to), slot.repsMax, { onUpdate(slot.copy(repsMax = it, repsMin = minOf(it, slot.repsMin))) }, min = 1)
                    }
                }
                HorizontalDivider()
            }
        }
        Button(onClick = onAddExercise, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Icon(Icons.Outlined.Add, null)
            Text(stringResource(R.string.routine_add_exercise), Modifier.padding(start = 8.dp))
        }
    }
    if (renaming) {
        TextInputDialog(stringResource(R.string.rename), state.routine?.name.orEmpty(), onDismiss = { renaming = false }) {
            renaming = false; onRename(it)
        }
    }
}
