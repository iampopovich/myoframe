package io.github.iampopovich.myoframe.feature.review

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.pose.analysis.Angle
import io.github.iampopovich.myoframe.pose.analysis.FeatureFrame
import io.github.iampopovich.myoframe.pose.analysis.Hold

/** Joint pairs the chart can show; left solid colour, right lighter. */
private enum class ChartJoint(val left: Angle, val right: Angle, val label: Int) {
    KNEE(Angle.LEFT_KNEE, Angle.RIGHT_KNEE, R.string.chart_knees),
    HIP(Angle.LEFT_HIP, Angle.RIGHT_HIP, R.string.chart_hips),
    ELBOW(Angle.LEFT_ELBOW, Angle.RIGHT_ELBOW, R.string.chart_elbows),
    SHOULDER(Angle.LEFT_SHOULDER, Angle.RIGHT_SHOULDER, R.string.chart_shoulders),
}

private val LeftColor = Color(0xFFFF6B57)
private val RightColor = Color(0xFF4FC3F7)

/**
 * Joint angles over time (spec 5, Review: angle charts). 0..180 deg vertically, holds shaded,
 * a cursor at the playback position; tapping seeks there. Gaps where the joint is not visible.
 */
@Composable
fun AngleChart(
    features: List<FeatureFrame>,
    holds: List<Hold>,
    position: () -> Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var joint by rememberSaveable { mutableStateOf(ChartJoint.KNEE) }
    val durationMs = features.lastOrNull()?.timeMs?.coerceAtLeast(1) ?: 1
    val paths = remember(features, joint) { listOf(joint.left, joint.right).map { a -> features.map { it.timeMs to it[a] } } }
    val holdColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val cursor = MaterialTheme.colorScheme.onSurface
    Column(modifier) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ChartJoint.entries.forEach { j ->
                FilterChip(selected = j == joint, onClick = { joint = j }, label = { Text(stringResource(j.label), maxLines = 1) })
            }
        }
        Text(stringResource(R.string.chart_legend), style = MaterialTheme.typography.labelSmall)
        Canvas(
            Modifier.fillMaxWidth().height(90.dp).pointerInput(durationMs) {
                detectTapGestures { onSeek((it.x / size.width * durationMs).toLong()) }
            },
        ) {
            fun x(t: Long) = t.toFloat() / durationMs * size.width
            fun y(deg: Float) = size.height * (1 - deg / 180f)
            holds.forEach { h -> drawRect(holdColor, Offset(x(h.startMs), 0f), Size(x(h.endMs) - x(h.startMs), size.height)) }
            listOf(45f, 90f, 135f).forEach { d -> drawLine(grid, Offset(0f, y(d)), Offset(size.width, y(d)), strokeWidth = 1f) }
            paths.forEachIndexed { i, series ->
                val path = Path()
                var pen = false
                series.forEach { (t, v) ->
                    if (v.isNaN()) { pen = false; return@forEach }
                    if (pen) path.lineTo(x(t), y(v)) else path.moveTo(x(t), y(v))
                    pen = true
                }
                drawPath(path, if (i == 0) LeftColor else RightColor, style = Stroke(width = 3f))
            }
            // Read while drawing: the cursor moves every frame without recomposing the chart.
            val cx = x(position().coerceIn(0, durationMs))
            drawLine(cursor, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 2f)
        }
    }
}
