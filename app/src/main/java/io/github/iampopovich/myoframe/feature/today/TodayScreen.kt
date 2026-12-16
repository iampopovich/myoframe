package io.github.iampopovich.myoframe.feature.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Hotel
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.iampopovich.myoframe.feature.workout.ForgottenWorkoutDialog
import io.github.iampopovich.myoframe.feature.workout.isForgotten
import io.github.iampopovich.myoframe.feature.workout.rememberNow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.catalog.ui.catalogLanguage
import io.github.iampopovich.myoframe.feature.wellbeing.formatAt
import io.github.iampopovich.myoframe.feature.wellbeing.kindTitle
import io.github.iampopovich.myoframe.ui.components.appLocale
import io.github.iampopovich.myoframe.ui.components.formatDate
import io.github.iampopovich.myoframe.ui.components.formatKg
import io.github.iampopovich.myoframe.ui.components.weekdayName
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import java.time.LocalDate

/**
 * Today = what I do now: today's planned workout (or rest by the plan), a check-in entry point
 * and the latest body weight. New records start from the shared "+" of the shell.
 */
@Composable
fun TodayRoute(
    onOpenWorkout: () -> Unit,
    onCheckIn: (String) -> Unit,
    onOpenPlan: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenWeight: () -> Unit = {},
    viewModel: TodayViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var askForgotten by remember { mutableStateOf(false) }
    TodayScreen(
        state = state,
        onStart = { id -> viewModel.start(id, onOpenWorkout) },
        onContinue = onOpenWorkout,
        onCheckIn = onCheckIn,
        onOpenPlan = onOpenPlan,
        onForgotten = { askForgotten = true },
        onOpenWeight = onOpenWeight,
        modifier = modifier,
    )
    val running = state.running
    if (askForgotten && running != null) {
        ForgottenWorkoutDialog(
            running,
            onFinish = { askForgotten = false; viewModel.finishForgotten(running.session.id) },
            onDiscard = { askForgotten = false; viewModel.discard(running.session.id) },
            onContinue = { askForgotten = false; onOpenWorkout() },
            onDismiss = { askForgotten = false },
        )
    }
}

@Composable
fun TodayScreen(
    state: TodayUiState,
    onStart: (Long?) -> Unit,
    onContinue: () -> Unit,
    onCheckIn: (String) -> Unit = {},
    onOpenPlan: () -> Unit = {},
    onForgotten: () -> Unit = {},
    onOpenWeight: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val lang = catalogLanguage()
    val locale = appLocale()
    val now = rememberNow()
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("${weekdayName(state.weekday, full = true, locale = locale)}, ${formatDate(LocalDate.now(), locale)}", style = MaterialTheme.typography.titleMedium)
        val running = state.running
        when {
            !state.loaded -> Unit
            running != null && running.isForgotten(now) -> TodayCard(
                Icons.Outlined.FitnessCenter,
                stringResource(R.string.forgotten_title),
                stringResource(R.string.forgotten_since, formatAt(running.lastActivity, locale)),
            ) {
                Button(onClick = onForgotten) { Text(stringResource(R.string.forgotten_answer)) }
            }
            running != null -> TodayCard(Icons.Outlined.FitnessCenter, stringResource(R.string.today_running), null) {
                Button(onClick = onContinue) { Text(stringResource(R.string.today_continue)) }
            }
            state.routine != null -> TodayCard(
                Icons.Outlined.FitnessCenter,
                state.routine.name,
                state.exercises.joinToString("\n") { "• ${it.name[lang]}" }.ifBlank { null },
            ) {
                Button(onClick = { onStart(state.routine.id) }) { Text(stringResource(R.string.today_start)) }
            }
            !state.hasPlan -> TodayCard(Icons.Outlined.CalendarMonth, stringResource(R.string.today_no_plan), stringResource(R.string.today_no_plan_hint)) {
                // Wraps onto a second line when both labels do not fit (long in some languages).
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(onClick = { onStart(null) }) { Text(stringResource(R.string.workout_start_empty)) }
                    Button(onClick = onOpenPlan) { Text(stringResource(R.string.today_create_plan)) }
                }
            }
            else -> TodayCard(Icons.Outlined.Hotel, stringResource(R.string.today_rest_day), null) {
                FilledTonalButton(onClick = { onStart(null) }) { Text(stringResource(R.string.workout_start_empty)) }
            }
        }
        TodayCard(
            Icons.Outlined.Mood,
            stringResource(R.string.wb_today_title),
            state.lastEntry?.let { e -> stringResource(R.string.wb_today_last, formatAt(e.at, locale), kindTitle(e.kind)) },
        ) {
            FilledTonalButton(onClick = { onCheckIn(MoodEntryEntity.KIND_MORNING) }) { Text(stringResource(R.string.add_checkin)) }
        }
        val latest = state.latestWeight
        TodayCard(
            Icons.Outlined.MonitorWeight,
            stringResource(R.string.today_body_weight),
            latest?.let { stringResource(R.string.today_weight_latest, formatKg(it.kg, locale), formatDate(LocalDate.ofEpochDay(it.epochDay), locale)) }
                ?: stringResource(R.string.today_weight_none),
            onClick = onOpenWeight,
        )
        // Room for the "+" button over the last card.
        Spacer(Modifier.height(72.dp))
    }
}

/**
 * An M3 card: a list item (icon, title, supporting text) and optional actions at the bottom end.
 * With [onClick] the whole card opens a screen (chevron at the end).
 */
@Composable
private fun TodayCard(
    icon: ImageVector,
    title: String,
    supporting: String?,
    onClick: (() -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
) {
    val content: @Composable ColumnScope.() -> Unit = {
        ListItem(
            headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
            supportingContent = supporting?.let { { Text(it) } },
            leadingContent = { Icon(icon, contentDescription = null) },
            trailingContent = onClick?.let { { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) } },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        if (actions != null) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.End) { actions() }
        }
    }
    if (onClick != null) Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), content = content)
    else Card(Modifier.fillMaxWidth(), content = content)
}
