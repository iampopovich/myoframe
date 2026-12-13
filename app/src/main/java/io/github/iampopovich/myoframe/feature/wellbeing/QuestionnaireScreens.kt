package io.github.iampopovich.myoframe.feature.wellbeing

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.random.Random

@HiltViewModel
class QuestionnaireViewModel @Inject constructor(private val repo: WellbeingRepository) : ViewModel() {
    fun saveWho5(answers: List<Int>, then: () -> Unit) = viewModelScope.launch { repo.saveWho5(answers); then() }
    fun saveReaction(trials: List<Long?>, then: () -> Unit) = viewModelScope.launch { repo.saveReaction(trials); then() }
}

/** WHO-5: five items, each 0..5. Stored as raw answers; no score is computed (spec 4.10). */
@Composable
fun Who5Route(onDone: () -> Unit, modifier: Modifier = Modifier, viewModel: QuestionnaireViewModel = hiltViewModel()) {
    val items = stringArrayResource(R.array.who5_items)
    val options = stringArrayResource(R.array.who5_options) // index 0 = 5 points ... 5 = 0 points
    var answers by rememberSaveable { mutableStateOf(List<Int?>(items.size) { null }) }
    Column(modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.wb_who5_short), onDone)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text(stringResource(R.string.wb_who5_intro), style = MaterialTheme.typography.bodyMedium)
            items.forEachIndexed { i, q ->
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("${i + 1}. $q", style = MaterialTheme.typography.titleSmall)
                options.forEachIndexed { o, label ->
                    val points = options.size - 1 - o
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = answers[i] == points, onClick = { answers = answers.toMutableList().also { it[i] = points } })
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Text(stringResource(R.string.wb_who5_source), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            Button(
                onClick = { viewModel.saveWho5(answers.map { it!! }, onDone) },
                enabled = answers.all { it != null },
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
            ) { Text(stringResource(R.string.save)) }
        }
    }
}

private enum class Phase { Intro, Waiting, Signal, Done }

/**
 * 60-second reaction test (PVT-like): a circle appears after a random 2-10 s wait, the user taps
 * as fast as possible. Raw reaction times are stored; a tap before the signal is a false start.
 * The run can be stopped at any time and is then discarded.
 */
@Composable
fun ReactionRoute(onDone: () -> Unit, modifier: Modifier = Modifier, viewModel: QuestionnaireViewModel = hiltViewModel()) {
    var phase by remember { mutableStateOf(Phase.Intro) }
    val trials = remember { mutableStateListOf<Long?>() }
    var shownAt by remember { mutableLongStateOf(0L) }
    var endAt by remember { mutableLongStateOf(0L) }
    var last by remember { mutableStateOf<String?>(null) }
    var round by remember { mutableStateOf(0) }

    // The test ends at 60 s even when a signal is still waiting for a tap (it is not counted).
    LaunchedEffect(endAt) {
        if (endAt == 0L) return@LaunchedEffect
        delay((endAt - SystemClock.uptimeMillis()).coerceAtLeast(0))
        if (phase == Phase.Waiting || phase == Phase.Signal) phase = Phase.Done
    }

    // Keyed on the round only: the phase change to Signal must not cancel the effect before the
    // signal time is taken.
    LaunchedEffect(round) {
        if (phase == Phase.Waiting) {
            if (SystemClock.uptimeMillis() >= endAt) { phase = Phase.Done; return@LaunchedEffect }
            delay(Random.nextLong(2_000, 10_001))
            if (phase != Phase.Waiting) return@LaunchedEffect
            if (SystemClock.uptimeMillis() >= endAt) { phase = Phase.Done; return@LaunchedEffect }
            shownAt = SystemClock.uptimeMillis()
            phase = Phase.Signal
            // Refine to the frame that actually shows the signal.
            withFrameMillis { }
            shownAt = SystemClock.uptimeMillis()
        }
    }

    Column(modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.wb_reaction_short), onDone)
        when (phase) {
            Phase.Intro -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.wb_reaction_intro), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = {
                    trials.clear(); last = null
                    endAt = SystemClock.uptimeMillis() + 60_000
                    phase = Phase.Waiting
                    round++
                }) { Text(stringResource(R.string.wb_reaction_start)) }
            }
            Phase.Waiting, Phase.Signal -> Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        val now = SystemClock.uptimeMillis()
                        if (phase == Phase.Signal) {
                            val ms = now - shownAt
                            trials += ms
                            last = "$ms ms"
                        } else if (phase == Phase.Waiting) {
                            trials += null
                            last = null
                        }
                        phase = Phase.Waiting
                        round++
                    }
                },
                contentAlignment = Alignment.Center,
            ) {
                if (phase == Phase.Signal) {
                    Box(Modifier.size(160.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.wb_reaction_wait), style = MaterialTheme.typography.titleMedium)
                        last?.let { Text(it, style = MaterialTheme.typography.headlineMedium) }
                    }
                }
                OutlinedButton(onClick = { phase = Phase.Intro; trials.clear(); round++; endAt = 0L }, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp)) {
                    Text(stringResource(R.string.wb_reaction_stop))
                }
            }
            Phase.Done -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(pluralStringResource(R.plurals.wb_reaction_done, trials.size, trials.size), style = MaterialTheme.typography.titleMedium)
                Text(trials.joinToString(", ") { it?.toString() ?: "F" }, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { viewModel.saveReaction(trials.toList(), onDone) }, enabled = trials.isNotEmpty()) { Text(stringResource(R.string.save)) }
                    OutlinedButton(onClick = onDone) { Text(stringResource(R.string.wb_discard)) }
                }
            }
        }
    }
}
