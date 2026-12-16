package io.github.iampopovich.myoframe.feature.weight

import io.github.iampopovich.myoframe.tracker.data.BodyWeightEntity
import io.github.iampopovich.myoframe.wellbeing.AnalysisPeriod
import java.time.LocalDate

/**
 * Periods of the body-weight screen, same rule as the assistant periods (Alex, 13.12.2026): a day period
 * is exactly N days up to today, a month period runs from the same date N calendar months ago
 * (minusMonths; "1 year" = 12 months), [ALL] = every entry. Reuses [AnalysisPeriod] for the ranges.
 */
enum class WeightPeriod(val period: AnalysisPeriod?) {
    DAYS_30(AnalysisPeriod.Days(30)),
    MONTHS_3(AnalysisPeriod.Months(3)),
    YEAR(AnalysisPeriod.Months(12)),
    ALL(null),
}

/**
 * What the screen shows for a period: the raw entries (newest first, nothing averaged or derived) and the
 * date span of the chart's x axis. A fixed period spans its whole range even where nothing was entered;
 * [WeightPeriod.ALL] spans first..last entry.
 */
data class WeightView(val entries: List<BodyWeightEntity>, val fromDay: Long, val toDay: Long)

fun weightView(all: List<BodyWeightEntity>, period: WeightPeriod, today: LocalDate): WeightView {
    val range = period.period?.range(today)
    if (range == null) {
        val sorted = all.sortedByDescending { it.epochDay }
        return WeightView(sorted, sorted.lastOrNull()?.epochDay ?: today.toEpochDay(), sorted.firstOrNull()?.epochDay ?: today.toEpochDay())
    }
    val from = range.from.toEpochDay()
    val to = range.to.toEpochDay()
    return WeightView(all.filter { it.epochDay in from..to }.sortedByDescending { it.epochDay }, from, to)
}

/**
 * Y axis of the chart: whole kilograms around the shown entries with half a kilogram of room (72.4 only ->
 * 71..73). Only the drawing scale, nothing is derived from the values.
 */
fun weightAxis(kgs: List<Double>): Pair<Double, Double> {
    if (kgs.isEmpty()) return 0.0 to 1.0
    return kotlin.math.floor(kgs.min() - 0.5) to kotlin.math.ceil(kgs.max() + 0.5)
}
