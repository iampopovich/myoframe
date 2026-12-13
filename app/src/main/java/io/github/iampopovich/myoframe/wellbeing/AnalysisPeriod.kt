package io.github.iampopovich.myoframe.wellbeing

import java.time.LocalDate

/**
 * A period of records sent to the assistant, always in ONE unit (Alex, 13.12.2026): a day period is exactly
 * N days, a month period runs from the same date N calendar months ago to today; one is never converted into
 * the other. A period the user's records do not fully cover is "not enough data": nothing is sent.
 */
sealed interface AnalysisPeriod {
    /** The last [days] days up to and including today: exactly [today - days + 1, today]. */
    data class Days(val days: Int) : AnalysisPeriod

    /**
     * From the same date [months] calendar months ago to today, both included (2026-12-13 -> 2026-09-13 ..
     * 2026-12-13). [LocalDate.minusMonths] clamps a missing day to the month's end (05-31 -> 02-28/29).
     */
    data class Months(val months: Int) : AnalysisPeriod

    /** First and last day of the period (inclusive). */
    fun range(today: LocalDate): DayRange = when (this) {
        is Days -> DayRange(today.minusDays(days.toLong() - 1), today)
        is Months -> DayRange(today.minusMonths(months.toLong()), today)
    }

    /** Shorter periods of the same unit, longest first (empty = none): candidates when a request is too large. */
    fun shorter(): List<AnalysisPeriod> = when (this) {
        is Days -> (days - 1 downTo 1).map(::Days)
        is Months -> (months - 1 downTo 1).map(::Months)
    }

    companion object {
        /** The periods offered for an analysis. */
        val CHOICES: List<AnalysisPeriod> = listOf(Days(7), Days(30), Months(3))
    }
}

data class DayRange(val from: LocalDate, val to: LocalDate)

/** Why an analysis is not sent (checked before any request). */
sealed interface Coverage {
    data object Ok : Coverage

    /** No record at all in the period. */
    data object Empty : Coverage

    /** The user's earliest record of any kind ([earliest]) is after the first day of the period. */
    data class NotEnough(val earliest: LocalDate) : Coverage

    companion object {
        fun of(range: DayRange, earliest: LocalDate?, hasRecords: Boolean): Coverage = when {
            earliest == null || !hasRecords -> Empty
            earliest.isAfter(range.from) -> NotEnough(earliest)
            else -> Ok
        }
    }
}

/** How a period is named in the prompt, in its own unit (no day counts for months, no months for days). */
object PeriodLabels {
    /** "last 7 days: 2026-12-07 .. 2026-12-13" */
    fun days(texts: PromptTexts, days: Int, range: DayRange): String = texts.format(PromptKey.PERIOD_DAYS, days, range.from, range.to)

    /** "last 3 months: 2026-09-13 .. 2026-12-13" */
    fun months(texts: PromptTexts, months: Int, range: DayRange): String = texts.format(PromptKey.PERIOD_MONTHS, months, range.from, range.to)

    fun of(texts: PromptTexts, period: AnalysisPeriod, range: DayRange): String = when (period) {
        is AnalysisPeriod.Days -> days(texts, period.days, range)
        is AnalysisPeriod.Months -> months(texts, period.months, range)
    }
}
