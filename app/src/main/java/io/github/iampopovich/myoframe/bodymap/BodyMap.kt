package io.github.iampopovich.myoframe.bodymap

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import io.github.iampopovich.myoframe.catalog.model.BodyView
import io.github.iampopovich.myoframe.catalog.model.Muscle

/** Regions drawn only when highlighted: they lie on top of a bigger region of the base artwork. */
private val OVERLAY = setOf(
    "upperChest", "lowerChest", "innerQuad", "outerQuad", "hipFlexors", "upperAbs", "lowerAbs",
    "frontDeltoid", "rearDeltoid", "upperTrapezius", "lowerTrapezius", "serratus", "rhomboids",
)
private val NOT_MUSCLE = setOf("head", "hair", "hands", "feet", "knees", "ankles")

/** Front and back views side by side. [colors] gives the fill of each highlighted muscle. */
@Composable
fun BodyMapPair(
    repository: BodyMapRepository,
    colors: Map<Muscle, Color>,
    modifier: Modifier = Modifier,
    onMuscleTap: ((Muscle) -> Unit)? = null,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        BodyMapView(repository, BodyView.FRONT, colors, Modifier.weight(1f), onMuscleTap)
        BodyMapView(repository, BodyView.BACK, colors, Modifier.weight(1f), onMuscleTap)
    }
}

@Composable
fun BodyMapView(
    repository: BodyMapRepository,
    view: BodyView,
    colors: Map<Muscle, Color>,
    modifier: Modifier = Modifier,
    onMuscleTap: ((Muscle) -> Unit)? = null,
) {
    val data by produceState<BodyMapData?>(null, view) { value = repository.load(view) }
    val idle = MaterialTheme.colorScheme.surfaceVariant
    val neutral = MaterialTheme.colorScheme.outlineVariant
    val outline = MaterialTheme.colorScheme.outline
    val d = data
    val aspect = d?.let { it.width / it.height } ?: (727f / 1280f)
    val tap = if (d != null && onMuscleTap != null) {
        Modifier.pointerInput(d, view) {
            detectTapGestures { pos ->
                val k = minOf(size.width / d.width, size.height / d.height)
                val x = (pos.x - (size.width - d.width * k) / 2) / k
                val y = (pos.y - (size.height - d.height * k) / 2) / k
                // Overlay regions first: they sit on top of their host region. Some overlays (upper/lower
                // chest, inner/outer quad...) are not muscles of their own: fall through to the host.
                d.parts.sortedBy { it.slug !in OVERLAY }
                    .filter { it.contains(x, y) }
                    .firstNotNullOfOrNull { Muscle.atRegion(view, it.slug) }
                    ?.let(onMuscleTap)
            }
        }
    } else Modifier
    // Height first: in a bounded box (landscape) the figure fits the height, otherwise the width.
    Canvas(modifier.aspectRatio(aspect, matchHeightConstraintsFirst = true).then(tap)) {
        d ?: return@Canvas
        val k = minOf(size.width / d.width, size.height / d.height)
        translate((size.width - d.width * k) / 2, (size.height - d.height * k) / 2) {
            scale(k, k, pivot = Offset.Zero) {
                val stroke = Stroke(width = 1.5f / k)
                for (part in d.parts) {
                    if (part.slug in OVERLAY) continue
                    val muscle = Muscle.atRegion(view, part.slug)
                    val fill = when {
                        part.slug in NOT_MUSCLE -> neutral
                        muscle != null -> colors[muscle] ?: idle
                        else -> idle
                    }
                    drawPath(part.path, fill)
                    drawPath(part.path, outline.copy(alpha = 0.35f), style = stroke)
                }
                for (part in d.parts) {
                    if (part.slug !in OVERLAY) continue
                    val fill = Muscle.atRegion(view, part.slug)?.let { colors[it] } ?: continue
                    drawPath(part.path, fill)
                    drawPath(part.path, outline.copy(alpha = 0.35f), style = stroke)
                }
            }
        }
    }
}
