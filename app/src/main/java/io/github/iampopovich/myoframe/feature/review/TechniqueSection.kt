package io.github.iampopovich.myoframe.feature.review

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.catalog.ui.catalogLanguage
import io.github.iampopovich.myoframe.pose.analysis.Side
import io.github.iampopovich.myoframe.pose.analysis.spec.MetricResult
import io.github.iampopovich.myoframe.pose.analysis.spec.SpecResult
import io.github.iampopovich.myoframe.pose.analysis.spec.Status
import io.github.iampopovich.myoframe.ui.components.appLocale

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
            Text(
                stringResource(R.string.technique_exercise, name(state.repSpec) ?: stringResource(R.string.technique_auto)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.technique_auto)) }, onClick = { onSelect(null); open = false })
            state.repOptions.forEach { id -> DropdownMenuItem(text = { Text(name(id)!!) }, onClick = { onSelect(id); open = false }) }
        }
    }
}

/** The chosen exercise is too fast for the stored analysis (jump rope at 15 fps): offer a re-run. */
@Composable
fun FpsHint(state: ReviewUiState.Ready, onReanalyze: () -> Unit) {
    val fps = state.neededFps ?: return
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(
            stringResource(R.string.technique_needs_fps, state.analysis.raw.fps.toInt(), fps.toInt()),
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onClick = onReanalyze) { Text(stringResource(R.string.technique_reanalyze, fps.toInt())) }
    }
}

/**
 * One recognised exercise as an M3 Card of ListItems at their default sizes: title with the score,
 * findings (cue + time, tap = seek), then every rep/hold with its metrics one per line.
 */
@Composable
fun TechniqueCard(result: SpecResult, state: ReviewUiState.Ready, onSeek: (Long) -> Unit) {
    val lang = catalogLanguage()
    // Inside a Card the list items take the card's colour.
    val colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    Card(Modifier.fillMaxWidth()) {
        val title = state.exercises[result.spec.exercise]?.name?.get(lang) ?: result.spec.exercise
        ListItem(
            headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
            supportingContent = if (result.segments.isEmpty()) {
                { Text(stringResource(R.string.technique_no_reps)) }
            } else {
                null
            },
            trailingContent = result.score?.let { { Text(percent(it), style = MaterialTheme.typography.titleMedium) } },
            colors = colors,
        )
        result.findings.forEach { f ->
            ListItem(
                headlineContent = { Text(f.cue?.get(lang) ?: metricLabel(f.metricId)) },
                supportingContent = { Text(formatTime(f.timeMs)) },
                leadingContent = { Dot(f.status) },
                colors = colors,
                modifier = Modifier.clickable { onSeek(f.timeMs) },
            )
        }
        result.segments.forEachIndexed { i, seg ->
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            val side = when (seg.side) { Side.LEFT -> " · " + stringResource(R.string.side_left); Side.RIGHT -> " · " + stringResource(R.string.side_right); null -> "" }
            ListItem(
                headlineContent = { Text("${i + 1}. ${formatTime(seg.startMs)}$side") },
                supportingContent = if (seg.metrics.isEmpty()) {
                    null
                } else {
                    { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { seg.metrics.forEach { m -> MetricLine(m) } } }
                },
                trailingContent = seg.score?.let { { Text(percent(it), style = MaterialTheme.typography.labelLarge) } },
                colors = colors,
                modifier = Modifier.clickable { onSeek(seg.startMs) },
            )
        }
    }
}

private fun percent(score: Float) = "${(score * 100).toInt()} %"

@Composable
private fun MetricLine(m: MetricResult) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Dot(m.status)
        val locale = appLocale()
        val value = when {
            m.value.isNaN() -> stringResource(R.string.technique_not_rated)
            m.unit == "s" -> "%.0f %s".format(locale, m.value, stringResource(R.string.unit_s_short))
            // Positions in torso lengths (wrist above the shoulder): one decimal, signed.
            m.unit == "torso" -> "%+.1f %s".format(locale, m.value, stringResource(R.string.unit_torso))
            else -> "%.0f%s".format(locale, m.value, m.unit)
        }
        val low = if (m.lowCoverage && !m.value.isNaN()) " (${stringResource(R.string.technique_few_frames)})" else ""
        Text("${metricLabel(m.id)}: $value$low")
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
    "arm_balance", "balance" -> stringResource(R.string.metric_balance)
    "overhead" -> stringResource(R.string.metric_overhead)
    "back_lean" -> stringResource(R.string.metric_back_lean)
    "back" -> stringResource(R.string.metric_back)
    "extension" -> stringResource(R.string.metric_extension)
    "elbow_drift" -> stringResource(R.string.metric_elbow_drift)
    "height" -> stringResource(R.string.metric_height)
    "arms" -> stringResource(R.string.metric_arms)
    "range" -> stringResource(R.string.metric_range)
    "jumps" -> stringResource(R.string.metric_jumps)
    "cadence" -> stringResource(R.string.metric_cadence)
    "knee_bend" -> stringResource(R.string.metric_knee_bend)
    "bout_time" -> stringResource(R.string.metric_bout_time)
    "knee_angle" -> stringResource(R.string.metric_knee_angle)
    "legs_level", "level" -> stringResource(R.string.metric_level)
    "shoulders" -> stringResource(R.string.metric_shoulders)
    "sway" -> stringResource(R.string.metric_sway)
    else -> id
}
