package io.github.iampopovich.myoframe.feature.review

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.catalog.ui.catalogLanguage
import io.github.iampopovich.myoframe.pose.analysis.Side
import io.github.iampopovich.myoframe.pose.analysis.spec.MetricResult
import io.github.iampopovich.myoframe.pose.analysis.spec.SpecResult
import io.github.iampopovich.myoframe.pose.analysis.spec.Status
import java.util.Locale

private val Good = Color(0xFF4CAF50)
private val Warn = Color(0xFFFFB300)
private val Bad = Color(0xFFE53935)

/** Exercise chooser for reps; hold specs are recognised automatically. */
@Composable
fun RepSpecChooser(state: ReviewUiState.Ready, onSelect: (String?) -> Unit) {
    val lang = catalogLanguage()
    var open by remember { mutableStateOf(false) }
    fun name(id: String?) = id?.let { state.exercises[it]?.name?.get(lang) ?: it }
    Box {
        OutlinedButton(onClick = { open = true }) {
            Text(stringResource(R.string.technique_exercise, name(state.repSpec) ?: stringResource(R.string.technique_auto)), maxLines = 1)
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.technique_auto)) }, onClick = { onSelect(null); open = false })
            state.repOptions.forEach { id -> DropdownMenuItem(text = { Text(name(id)!!) }, onClick = { onSelect(id); open = false }) }
        }
    }
}

@Composable
fun TechniqueCard(result: SpecResult, state: ReviewUiState.Ready, onSeek: (Long) -> Unit) {
    val lang = if (Locale.getDefault().language == "ru") "ru" else "en"
    val catalogLang = catalogLanguage()
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val title = state.exercises[result.spec.exercise]?.name?.get(catalogLang) ?: result.spec.exercise
            val score = result.score?.let { " · ${(it * 100).toInt()} %" } ?: ""
            Text("$title$score", style = MaterialTheme.typography.titleMedium)
            if (result.segments.isEmpty()) Text(stringResource(R.string.technique_no_reps), style = MaterialTheme.typography.bodySmall)
            result.findings.forEach { f ->
                Row(Modifier.fillMaxWidth().clickable { onSeek(f.timeMs) }, verticalAlignment = Alignment.CenterVertically) {
                    Dot(f.status)
                    Text(
                        "${formatTime(f.timeMs)}  ${f.cue?.get(lang) ?: metricLabel(f.metricId)}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            result.segments.forEachIndexed { i, seg ->
                val side = when (seg.side) { Side.LEFT -> stringResource(R.string.side_left); Side.RIGHT -> stringResource(R.string.side_right); null -> "" }
                Text(
                    "${i + 1}. ${formatTime(seg.startMs)} $side" + (seg.score?.let { " · ${(it * 100).toInt()} %" } ?: ""),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clickable { onSeek(seg.startMs) },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    seg.metrics.forEach { m -> MetricChip(m) }
                }
            }
        }
    }
}

@Composable
private fun MetricChip(m: MetricResult) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dot(m.status)
        val value = if (m.value.isNaN()) stringResource(R.string.technique_not_rated) else "%.0f%s".format(m.value, if (m.unit == "s") " s" else m.unit)
        val low = if (m.lowCoverage && !m.value.isNaN()) " (${stringResource(R.string.technique_few_frames)})" else ""
        Text(" ${metricLabel(m.id)} $value$low", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Dot(status: Status) {
    val c = when (status) {
        Status.GOOD -> Good
        Status.WARN -> Warn
        Status.BAD -> Bad
        else -> MaterialTheme.colorScheme.outline
    }
    Box(Modifier.size(10.dp).background(c, CircleShape))
}

@Composable
private fun metricLabel(id: String): String = when (id) {
    "depth" -> stringResource(R.string.metric_depth)
    "torso_lean", "torso" -> stringResource(R.string.metric_torso)
    "lockout" -> stringResource(R.string.metric_lockout)
    "rep_time" -> stringResource(R.string.metric_rep_time)
    "body_line" -> stringResource(R.string.metric_body_line)
    "top" -> stringResource(R.string.metric_top)
    "dead_hang" -> stringResource(R.string.metric_dead_hang)
    "swing" -> stringResource(R.string.metric_swing)
    "hold_time" -> stringResource(R.string.metric_hold_time)
    "stability" -> stringResource(R.string.metric_stability)
    "hip_flexion" -> stringResource(R.string.metric_hip_flexion)
    "knees" -> stringResource(R.string.metric_knees)
    "knee_flexion" -> stringResource(R.string.metric_knee_flexion)
    "hip_extension" -> stringResource(R.string.metric_hip_extension)
    "back_knee" -> stringResource(R.string.metric_back_knee)
    "ankle" -> stringResource(R.string.metric_ankle)
    "standing_knee" -> stringResource(R.string.metric_standing_knee)
    else -> id
}
