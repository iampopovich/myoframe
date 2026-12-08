package io.github.iampopovich.myoframe.feature.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import io.github.iampopovich.myoframe.tracker.data.RoutineEntity
import io.github.iampopovich.myoframe.ui.components.TextInputDialog
import io.github.iampopovich.myoframe.ui.components.weekdayName

@Composable
fun PlanRoute(onOpenRoutine: (Long) -> Unit, modifier: Modifier = Modifier, viewModel: PlanViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    PlanScreen(
        state = state,
        onAssign = viewModel::assign,
        onCreate = { name -> viewModel.createRoutine(name, onOpenRoutine) },
        onOpenRoutine = onOpenRoutine,
        modifier = modifier,
    )
}

@Composable
fun PlanScreen(
    state: PlanUiState,
    onAssign: (Int, Long?) -> Unit,
    onCreate: (String) -> Unit,
    onOpenRoutine: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var creating by remember { mutableStateOf(false) }
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item { Text(stringResource(R.string.plan_week), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 12.dp)) }
        items((1..7).toList()) { day ->
            WeekdayRow(day, state.routines, state.week[day], onAssign = { onAssign(day, it) })
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.plan_routines), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { creating = true }) {
                    Icon(Icons.Outlined.Add, null)
                    Text(stringResource(R.string.plan_new_routine), Modifier.padding(start = 4.dp))
                }
            }
        }
        if (state.routines.isEmpty()) item { Text(stringResource(R.string.plan_no_routines), style = MaterialTheme.typography.bodyMedium) }
        items(state.routines, key = { it.id }) { r ->
            Text(r.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth().clickable { onOpenRoutine(r.id) }.padding(vertical = 14.dp))
            HorizontalDivider()
        }
    }
    if (creating) {
        TextInputDialog(stringResource(R.string.plan_new_routine), onDismiss = { creating = false }) { creating = false; onCreate(it) }
    }
}

@Composable
private fun WeekdayRow(day: Int, routines: List<RoutineEntity>, selected: Long?, onAssign: (Long?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(weekdayName(day), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(48.dp))
        Box {
            TextButton(onClick = { open = true }) {
                Text(routines.firstOrNull { it.id == selected }?.name ?: stringResource(R.string.plan_rest_day))
            }
            DropdownMenu(open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.plan_rest_day)) }, onClick = { onAssign(null); open = false })
                routines.forEach { r -> DropdownMenuItem(text = { Text(r.name) }, onClick = { onAssign(r.id); open = false }) }
            }
        }
    }
}
