package io.github.iampopovich.myoframe.feature.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.catalog.ui.catalogLanguage
import io.github.iampopovich.myoframe.ui.components.formatKg
import io.github.iampopovich.myoframe.ui.components.weekdayName
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun TodayRoute(onOpenWorkout: () -> Unit, modifier: Modifier = Modifier, viewModel: TodayViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    TodayScreen(
        state = state,
        onStart = { id -> viewModel.start(id, onOpenWorkout) },
        onContinue = onOpenWorkout,
        onSaveWeight = viewModel::saveWeight,
        modifier = modifier,
    )
}

@Composable
fun TodayScreen(
    state: TodayUiState,
    onStart: (Long?) -> Unit,
    onContinue: () -> Unit,
    onSaveWeight: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lang = catalogLanguage()
    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("${weekdayName(state.weekday, full = true)}, ${LocalDate.now().format(dateFormat)}", style = MaterialTheme.typography.headlineSmall)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    state.active != null -> {
                        Text(stringResource(R.string.today_running), style = MaterialTheme.typography.titleMedium)
                        Button(onClick = onContinue) { Text(stringResource(R.string.today_continue)) }
                    }
                    state.routine != null -> {
                        Text(state.routine.name, style = MaterialTheme.typography.titleMedium)
                        state.exercises.forEach { Text("• ${it.name[lang]}", style = MaterialTheme.typography.bodyMedium) }
                        Button(onClick = { onStart(state.routine.id) }) { Text(stringResource(R.string.today_start)) }
                    }
                    else -> {
                        Text(stringResource(R.string.today_rest_day), style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(onClick = { onStart(null) }) { Text(stringResource(R.string.workout_start_empty)) }
                    }
                }
            }
        }
        BodyWeightCard(state, onSaveWeight)
        if (state.recent.isNotEmpty()) {
            Text(stringResource(R.string.today_recent), style = MaterialTheme.typography.titleMedium)
            state.recent.forEach { s ->
                val day = Instant.ofEpochMilli(s.startedAt).atZone(ZoneId.systemDefault()).toLocalDate()
                val minutes = ((s.endedAt ?: s.startedAt) - s.startedAt) / 60_000
                Text(stringResource(R.string.today_session_line, day.format(dateFormat), minutes), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun BodyWeightCard(state: TodayUiState, onSave: (Double) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.today_body_weight), style = MaterialTheme.typography.titleMedium)
            val latest = state.weights.firstOrNull()
            Text(
                latest?.let { stringResource(R.string.today_weight_latest, formatKg(it.kg), LocalDate.ofEpochDay(it.epochDay).toString()) }
                    ?: stringResource(R.string.today_weight_none),
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    input, { input = it }, Modifier.widthIn(max = 140.dp), singleLine = true,
                    label = { Text(stringResource(R.string.unit_kg)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                val kg = input.replace(',', '.').toDoubleOrNull()
                Button(onClick = { kg?.let(onSave); input = "" }, enabled = kg != null && kg in 20.0..400.0) { Text(stringResource(R.string.save)) }
            }
        }
    }
}
