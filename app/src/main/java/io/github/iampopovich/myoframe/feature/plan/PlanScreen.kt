package io.github.iampopovich.myoframe.feature.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material3.ListItem
import io.github.iampopovich.myoframe.ui.components.SectionHeader
import io.github.iampopovich.myoframe.ui.components.appLocale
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.bodymap.BodyMapPair
import io.github.iampopovich.myoframe.bodymap.RoleColors
import io.github.iampopovich.myoframe.catalog.model.Muscle
import io.github.iampopovich.myoframe.tracker.data.RoutineEntity
import io.github.iampopovich.myoframe.ui.components.TextInputDialog
import io.github.iampopovich.myoframe.ui.components.weekdayName

/** Plan = what next: the week, routines, the exercise library and the muscle map. */
@Composable
fun PlanRoute(
    onOpenRoutine: (Long) -> Unit,
    onOpenLibrary: (Muscle?) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlanViewModel = hiltViewModel(),
) {
    val loaded by viewModel.state.collectAsStateWithLifecycle()
    val state = loaded ?: PlanUiState()
    val weekly by viewModel.weeklySets.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val idle = MaterialTheme.colorScheme.surfaceVariant
    // 10+ sets a week is the usual hypertrophy target: full colour from there.
    val colors = weekly.mapValues { (_, sets) -> lerp(idle, RoleColors.Working, (0.25f + 0.75f * (sets / 10f)).coerceAtMost(1f)) }

    LazyColumn(modifier.fillMaxSize()) {
        item { SectionHeader(stringResource(R.string.plan_week)) }
        // Rows appear once the plan was read: before that every day would read "Rest".
        if (loaded != null) {
            items((1..7).toList()) { day ->
                WeekdayRow(day, state.routines, state.week[day], onAssign = { viewModel.assign(day, it) })
            }
        }
        item { HorizontalDivider() }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.plan_routines), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) },
                trailingContent = {
                    OutlinedButton(onClick = { creating = true }) {
                        Icon(Icons.Outlined.Add, null)
                        Text(stringResource(R.string.plan_new_routine), Modifier.padding(start = 4.dp))
                    }
                },
            )
        }
        if (loaded != null && state.routines.isEmpty()) item { ListItem(headlineContent = { Text(stringResource(R.string.plan_no_routines)) }) }
        items(state.routines, key = { it.id }) { r ->
            ListItem(
                headlineContent = { Text(r.name) },
                leadingContent = { Icon(Icons.AutoMirrored.Outlined.ListAlt, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                modifier = Modifier.clickable { onOpenRoutine(r.id) },
            )
        }
        item { HorizontalDivider() }
        item { SectionHeader(stringResource(R.string.plan_muscles)) }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.open_library)) },
                supportingContent = { Text(stringResource(if (weekly.isEmpty()) R.string.body_tap_hint else R.string.body_balance_hint)) },
                leadingContent = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                modifier = Modifier.clickable { onOpenLibrary(null) },
            )
        }
        item {
            BodyMapPair(viewModel.bodyMap, colors, Modifier.fillMaxWidth().height(380.dp).padding(16.dp), onMuscleTap = { onOpenLibrary(it) })
        }
    }
    if (creating) {
        TextInputDialog(stringResource(R.string.plan_new_routine), onDismiss = { creating = false }) { name ->
            creating = false
            viewModel.createRoutine(name, onOpenRoutine)
        }
    }
}

@Composable
private fun WeekdayRow(day: Int, routines: List<RoutineEntity>, selected: Long?, onAssign: (Long?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(weekdayName(day, full = true, locale = appLocale()), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = {
            // A long routine name must not squeeze the weekday: cap it at about half the row and ellipsize.
            Box(Modifier.widthIn(max = 200.dp)) {
                TextButton(onClick = { open = true }) {
                    Text(
                        routines.firstOrNull { it.id == selected }?.name ?: stringResource(R.string.plan_rest_day),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                DropdownMenu(open, onDismissRequest = { open = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.plan_rest_day)) }, onClick = { onAssign(null); open = false })
                    routines.forEach { r -> DropdownMenuItem(text = { Text(r.name) }, onClick = { onAssign(r.id); open = false }) }
                }
            }
        },
        modifier = Modifier.clickable { open = true },
    )
}
