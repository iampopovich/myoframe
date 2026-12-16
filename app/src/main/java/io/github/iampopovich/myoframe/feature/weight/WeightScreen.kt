package io.github.iampopovich.myoframe.feature.weight

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.feature.wellbeing.BackHeader
import io.github.iampopovich.myoframe.tracker.data.BodyWeightEntity
import io.github.iampopovich.myoframe.ui.components.SectionHeader
import io.github.iampopovich.myoframe.ui.components.appLocale
import io.github.iampopovich.myoframe.ui.components.formatDate
import io.github.iampopovich.myoframe.ui.components.formatKg
import io.github.iampopovich.myoframe.wellbeing.AnalysisPeriod
import java.time.LocalDate

/**
 * Body weight (opened from the Today weight card): the raw entries of a period as a chart by date and
 * as a list, newest first. Values exactly as entered, in the stored unit (kg); no averages, trend lines
 * or conclusions (collected data is only collected and shown).
 */
@Composable
fun WeightRoute(onBack: () -> Unit, viewModel: WeightViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.today_body_weight), onBack)
        val s = state ?: return@Column
        WeightScreen(s, onSelect = viewModel::select)
    }
}

@Composable
fun WeightScreen(state: WeightUiState, onSelect: (WeightPeriod) -> Unit, modifier: Modifier = Modifier) {
    val locale = appLocale()
    LazyColumn(modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WeightPeriod.entries.forEach { p ->
                    FilterChip(selected = p == state.period, onClick = { onSelect(p) }, label = { Text(periodLabel(p), maxLines = 1) })
                }
            }
        }
        val entries = state.view.entries
        when {
            !state.hasAny -> item { ListItem(headlineContent = { Text(stringResource(R.string.weight_empty)) }) }
            entries.isEmpty() -> item { ListItem(headlineContent = { Text(stringResource(R.string.weight_empty_period)) }) }
            else -> {
                item {
                    Card(Modifier.fillMaxWidth().padding(16.dp)) {
                        WeightChart(state.view, Modifier.fillMaxWidth().padding(12.dp))
                    }
                }
                item { SectionHeader(stringResource(R.string.weight_entries)) }
                items(entries, key = { it.epochDay }) { e ->
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.diary_weight, formatKg(e.kg, locale))) },
                        supportingContent = { Text(formatDate(LocalDate.ofEpochDay(e.epochDay), locale)) },
                        leadingContent = { Icon(Icons.Outlined.MonitorWeight, contentDescription = null) },
                    )
                }
            }
        }
    }
}

@Composable
private fun periodLabel(p: WeightPeriod): String = when (val period = p.period) {
    is AnalysisPeriod.Days -> pluralStringResource(R.plurals.as_days, period.days, period.days)
    is AnalysisPeriod.Months -> if (period.months == 12) stringResource(R.string.weight_period_year)
        else pluralStringResource(R.plurals.as_months, period.months, period.months)
    null -> stringResource(R.string.weight_period_all)
}

/**
 * Entries as points by date joined by a line, drawn on a Canvas like the angle chart (no chart library).
 * X = the period's dates (first..last date under the chart), Y = whole kg around the values (labels left).
 */
@Composable
private fun WeightChart(view: WeightView, modifier: Modifier = Modifier) {
    val locale = appLocale()
    val points = view.entries.sortedBy { it.epochDay }
    val (lo, hi) = weightAxis(points.map(BodyWeightEntity::kg))
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val description = stringResource(R.string.weight_chart_desc)
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(180.dp).semantics { contentDescription = description }) {
            val labels = listOf(hi, (lo + hi) / 2, lo).map { measurer.measure(formatKg(it, locale), labelStyle) }
            val left = labels.maxOf { it.size.width } + 8.dp.toPx()
            val pad = 6.dp.toPx()
            val w = size.width - left - pad
            val h = size.height - 2 * pad
            val span = (view.toDay - view.fromDay).coerceAtLeast(0)
            fun x(day: Long) = if (span == 0L) left + w / 2 else left + pad + (day - view.fromDay).toFloat() / span * (w - pad)
            fun y(kg: Double) = pad + (h * (1 - (kg - lo) / (hi - lo))).toFloat()
            listOf(hi, (lo + hi) / 2, lo).forEachIndexed { i, v ->
                drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), strokeWidth = 1.dp.toPx())
                val t = labels[i]
                drawText(t, topLeft = Offset(0f, (y(v) - t.size.height / 2).coerceIn(0f, size.height - t.size.height)))
            }
            if (points.size > 1) {
                val path = Path()
                points.forEachIndexed { i, e -> if (i == 0) path.moveTo(x(e.epochDay), y(e.kg)) else path.lineTo(x(e.epochDay), y(e.kg)) }
                drawPath(path, line, style = Stroke(width = 2.dp.toPx()))
            }
            points.forEach { e -> drawCircle(line, radius = 4.dp.toPx(), center = Offset(x(e.epochDay), y(e.kg))) }
        }
        Row(Modifier.fillMaxWidth()) {
            Text(formatDate(LocalDate.ofEpochDay(view.fromDay), locale), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
            if (view.toDay != view.fromDay) Text(formatDate(LocalDate.ofEpochDay(view.toDay), locale), style = MaterialTheme.typography.labelSmall)
        }
    }
}
