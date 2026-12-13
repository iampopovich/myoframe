package io.github.iampopovich.myoframe.feature.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.catalog.ui.catalogLanguage
import io.github.iampopovich.myoframe.tracker.WorkoutState
import io.github.iampopovich.myoframe.tracker.data.SetEntity
import io.github.iampopovich.myoframe.tracker.logic.Strength
import io.github.iampopovich.myoframe.ui.components.formatKg
import io.github.iampopovich.myoframe.feature.wellbeing.OptionalSlider
import io.github.iampopovich.myoframe.feature.wellbeing.BackHeader
import io.github.iampopovich.myoframe.ui.components.formatClock
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.foundation.clickable
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import kotlinx.coroutines.delay

/**
 * The running workout, a full-screen flow over the tabs (opened by Start/Continue, the mini-bar or
 * "+ -> Workout"). Without a running session it offers to start one. [onClose] collapses the flow;
 * the workout keeps running (mini-bar) until Finish or Discard.
 */
@Composable
fun WorkoutRoute(
    onPickExercise: () -> Unit,
    onRecord: (sessionId: Long, exerciseId: String) -> Unit,
    onCheckIn: (kind: String, sessionId: Long) -> Unit,
    onOpenVideo: () -> Unit,
    onClose: () -> Unit,
    onFinishedWithNote: (sessionId: Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WorkoutViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val hasPre by viewModel.hasPreEntry.collectAsStateWithLifecycle()
    when (val s = state) {
        WorkoutUiState.Loading -> Box(modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        is WorkoutUiState.Idle -> IdleWorkout(s, onStart = viewModel::start, onClose = onClose, modifier = modifier)
        is WorkoutUiState.Active -> ActiveWorkout(
            state = s,
            onLog = viewModel::logSet,
            onDeleteSet = viewModel::deleteSet,
            onAddExercise = { viewModel.requestExercise(); onPickExercise() },
            onAdjustRest = viewModel::adjustRest,
            onStopRest = viewModel::stopRest,
            onFinish = { rpe, note ->
                val id = s.session.id
                viewModel.finish(rpe)
                if (note) onFinishedWithNote(id) else onClose()
            },
            hasPre = hasPre,
            onPre = { onCheckIn(MoodEntryEntity.KIND_PRE, s.session.id) },
            onDiscard = { viewModel.discard(); onClose() },
            onRecord = { onRecord(s.session.id, it) },
            onOpenVideo = { viewModel.openVideo(it); onOpenVideo() },
            onCollapse = onClose,
            modifier = modifier,
        )
    }
}

@Composable
private fun IdleWorkout(state: WorkoutUiState.Idle, onStart: (Long?) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.workout_title), onClose)
        ListItem(headlineContent = { Text(stringResource(R.string.workout_idle)) })
        ListItem(
            headlineContent = { Text(stringResource(R.string.workout_start_empty)) },
            leadingContent = { Icon(Icons.Outlined.Add, contentDescription = null) },
            modifier = Modifier.clickable { onStart(null) },
        )
        state.routines.forEach { r ->
            ListItem(
                headlineContent = { Text(r.name) },
                leadingContent = { Icon(Icons.Outlined.PlayCircle, contentDescription = null) },
                modifier = Modifier.clickable { onStart(r.id) },
            )
        }
    }
}

@Composable
private fun ActiveWorkout(
    state: WorkoutUiState.Active,
    onLog: (ExerciseBlock, Double?, Int?, Int?, Boolean) -> Unit,
    onDeleteSet: (SetEntity) -> Unit,
    onAddExercise: () -> Unit,
    onAdjustRest: (Int) -> Unit,
    onStopRest: () -> Unit,
    onFinish: (rpe: Int?, note: Boolean) -> Unit,
    onDiscard: () -> Unit,
    onRecord: (String) -> Unit,
    onOpenVideo: (String) -> Unit,
    hasPre: Boolean = true,
    onPre: () -> Unit = {},
    onCollapse: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // The screen stays on during a workout (spec 4.3).
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }
    var confirmDiscard by remember { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize()) {
        // Back collapses to the tabs: the workout keeps running in the mini-bar.
        BackHeader(clock(now - state.session.startedAt), onCollapse) {
            IconButton(onClick = { confirmDiscard = true }) { Icon(Icons.Outlined.Close, stringResource(R.string.workout_discard)) }
            Button(onClick = { finishing = true }, modifier = Modifier.padding(end = 8.dp)) { Text(stringResource(R.string.workout_finish)) }
        }
        // Optional, one tap away; never blocks the workout.
        if (!hasPre) ListItem(
            headlineContent = { Text(stringResource(R.string.wb_pre_prompt)) },
            leadingContent = { Icon(Icons.Outlined.Mood, contentDescription = null) },
            modifier = Modifier.clickable(onClick = onPre),
        )
        state.rest?.let { RestBar(it, now, onAdjustRest, onStopRest) }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.blocks, key = { it.exerciseId }) { block ->
                ExerciseCard(block, state.records, state.videos, onLog, onDeleteSet, onRecord, onOpenVideo)
            }
            item {
                OutlinedButton(onClick = onAddExercise, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Icon(Icons.Outlined.Add, null)
                    Text(stringResource(R.string.routine_add_exercise), Modifier.padding(start = 8.dp))
                }
            }
        }
    }
    if (finishing) {
        var rpe by remember { mutableStateOf<Int?>(null) }
        val hasSets = state.blocks.any { it.sets.isNotEmpty() }
        AlertDialog(
            onDismissRequest = { finishing = false },
            title = { Text(stringResource(R.string.workout_finish)) },
            text = {
                Column {
                    Text(stringResource(R.string.wb_rpe_hint), style = MaterialTheme.typography.bodySmall)
                    OptionalSlider(stringResource(R.string.wb_rpe), rpe, 0..10, { rpe = it },
                        lowHint = stringResource(R.string.wb_rpe_low), highHint = stringResource(R.string.wb_rpe_high))
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (hasSets) TextButton(onClick = { finishing = false; onFinish(rpe, true) }) { Text(stringResource(R.string.wb_finish_and_note)) }
                    TextButton(onClick = { finishing = false; onFinish(rpe, false) }) { Text(stringResource(R.string.workout_finish)) }
                }
            },
            dismissButton = { TextButton(onClick = { finishing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.workout_discard_q)) },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onDiscard() }) { Text(stringResource(R.string.workout_discard)) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun RestBar(rest: WorkoutState.Rest, now: Long, onAdjust: (Int) -> Unit, onStop: () -> Unit) {
    val left = ((rest.endsAt - now) / 1000).coerceAtLeast(0)
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(left == 0L) { if (left == 0L) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); delay(1500); onStop() } }
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp)) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.workout_rest, clock(left * 1000)), style = MaterialTheme.typography.titleMedium) },
            leadingContent = { Icon(Icons.Outlined.Timer, contentDescription = null) },
            trailingContent = {
                Row {
                    TextButton(onClick = { onAdjust(-15) }) { Text("−15") }
                    TextButton(onClick = { onAdjust(15) }) { Text("+15") }
                    TextButton(onClick = onStop) { Text(stringResource(R.string.workout_skip)) }
                }
            },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        LinearProgressIndicator(progress = { left / rest.durationS.toFloat() }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp))
    }
}

@Composable
private fun ExerciseCard(
    block: ExerciseBlock,
    records: Set<Long>,
    videos: Map<Long, String>,
    onLog: (ExerciseBlock, Double?, Int?, Int?, Boolean) -> Unit,
    onDeleteSet: (SetEntity) -> Unit,
    onRecord: (String) -> Unit,
    onOpenVideo: (String) -> Unit,
) {
    val lang = catalogLanguage()
    val unit = stringResource(if (block.hold) R.string.unit_s_short else R.string.unit_reps_short)
    val sec = stringResource(R.string.unit_s_short)
    val itemColors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
    Card(Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = { Text(block.exercise?.name?.get(lang) ?: block.exerciseId, style = MaterialTheme.typography.titleMedium) },
            supportingContent = {
                Column {
                    block.target?.let { Text(stringResource(R.string.workout_target, it.sets, it.repsMin, it.repsMax, unit)) }
                    if (block.last.isNotEmpty()) Text(stringResource(R.string.workout_last, block.last.joinToString(", ") { setText(it, sec) }))
                    Text(suggestionText(block.suggestion, unit), color = MaterialTheme.colorScheme.primary)
                }
            },
            trailingContent = { IconButton(onClick = { onRecord(block.exerciseId) }) { Icon(Icons.Outlined.Videocam, stringResource(R.string.record_set)) } },
            colors = itemColors,
        )
        block.sets.forEachIndexed { i, s ->
            val warm = if (s.kind == SetEntity.KIND_WARMUP) " · ${stringResource(R.string.workout_warmup)}" else ""
            val rir = s.rir?.let { " · RIR $it" } ?: ""
            val pr = if (s.id in records) "  🏆 ${stringResource(R.string.workout_record)}" else ""
            ListItem(
                headlineContent = { Text("${i + 1}. ${setText(s, sec)}$rir$warm$pr") },
                trailingContent = {
                    Row {
                        videos[s.id]?.let { path ->
                            IconButton(onClick = { onOpenVideo(path) }) { Icon(Icons.Outlined.PlayCircle, stringResource(R.string.record_open)) }
                        }
                        IconButton(onClick = { onDeleteSet(s) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
                    }
                },
                colors = itemColors,
            )
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SetInput(block, unit, onLog)
        }
    }
}

@Composable
private fun SetInput(block: ExerciseBlock, unit: String, onLog: (ExerciseBlock, Double?, Int?, Int?, Boolean) -> Unit) {
    // Prefilled with the last logged set of this session, else with the suggestion.
    val lastHere = block.sets.lastOrNull()
    var weight by rememberSaveable(block.exerciseId, block.sets.size) {
        mutableStateOf(formatKg(lastHere?.weight ?: block.suggestion.weight).takeIf { it != "—" } ?: "")
    }
    var amount by rememberSaveable(block.exerciseId, block.sets.size) {
        mutableStateOf(((if (block.hold) lastHere?.durationS else lastHere?.reps) ?: block.suggestion.reps).toString())
    }
    var rir by rememberSaveable(block.exerciseId, block.sets.size) { mutableStateOf("") }
    var warmup by rememberSaveable(block.exerciseId) { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(weight, { weight = it }, Modifier.widthIn(max = 90.dp), label = { Text(stringResource(R.string.unit_kg)) },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        OutlinedTextField(amount, { amount = it }, Modifier.widthIn(max = 80.dp), label = { Text(unit) },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        OutlinedTextField(rir, { rir = it }, Modifier.widthIn(max = 70.dp), label = { Text("RIR") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(selected = warmup, onClick = { warmup = !warmup }, label = { Text(stringResource(R.string.workout_warmup)) })
        Button(
            onClick = { onLog(block, weight.replace(',', '.').toDoubleOrNull(), amount.toIntOrNull(), rir.toIntOrNull(), warmup) },
            enabled = amount.toIntOrNull() != null,
        ) { Text(stringResource(R.string.workout_log_set)) }
    }
}

private fun setText(s: SetEntity, secondsUnit: String): String {
    val amount = s.reps?.let { "$it" } ?: s.durationS?.let { "$it $secondsUnit" } ?: "—"
    return if (s.weight != null) "${formatKg(s.weight)} × $amount" else amount
}

@Composable
private fun suggestionText(s: Strength.Suggestion, unit: String): String = when (s.reason) {
    Strength.Reason.FIRST_TIME -> stringResource(R.string.suggest_first, s.reps, unit)
    Strength.Reason.ADD_WEIGHT -> stringResource(R.string.suggest_add_weight, formatKg(s.weight), s.reps, unit)
    Strength.Reason.ADD_REPS -> stringResource(R.string.suggest_add_reps, formatKg(s.weight), s.reps, unit)
    Strength.Reason.REPEAT -> stringResource(R.string.suggest_repeat, formatKg(s.weight), s.reps, unit)
}

private fun clock(ms: Long): String = formatClock(ms)