package io.github.iampopovich.myoframe.feature.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
    modifier: Modifier = Modifier,
    viewModel: TodayViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    TodayScreen(
        state = state,
        onStart = { id -> viewModel.start(id, onOpenWorkout) },
        onContinue = onOpenWorkout,
        onCheckIn = onCheckIn,
        modifier = modifier,
    )
}

@Composable
fun TodayScreen(
    state: TodayUiState,
    onStart: (Long?) -> Unit,
    onContinue: () -> Unit,
    onCheckIn: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val lang = catalogLanguage()
    val locale = appLocale()
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("${weekdayName(state.weekday, full = true, locale = locale)}, ${formatDate(LocalDate.now(), locale)}", style = MaterialTheme.typography.titleMedium)
        when {
            state.active != null -> TodayCard(Icons.Outlined.FitnessCenter, stringResource(R.string.today_running), null) {
                Button(onClick = onContinue) { Text(stringResource(R.string.today_continue)) }
            }
            state.routine != null -> TodayCard(
                Icons.Outlined.FitnessCenter,
                state.routine.name,
                state.exercises.joinToString("\n") { "• ${it.name[lang]}" }.ifBlank { null },
            ) {
                Button(onClick = { onStart(state.routine.id) }) { Text(stringResource(R.string.today_start)) }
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
        )
        // Room for the "+" button over the last card.
        Spacer(Modifier.height(72.dp))
    }
}

/** An M3 card: a list item (icon, title, supporting text) and optional actions at the bottom end. */
@Composable
private fun TodayCard(icon: ImageVector, title: String, supporting: String?, actions: (@Composable () -> Unit)? = null) {
    Card(Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
            supportingContent = supporting?.let { { Text(it) } },
            leadingContent = { Icon(icon, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        if (actions != null) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.End) { actions() }
        }
    }
}
