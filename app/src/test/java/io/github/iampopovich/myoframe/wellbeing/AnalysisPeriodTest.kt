package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.myoframe.wellbeing.TestPrompts.en
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.ru
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * v0.18.1 (Alex, 13.12.2026): a day period is exactly N days, a month period runs from the same date N calendar
 * months ago (LocalDate.minusMonths) to today; never converted into each other. Records that do not cover the
 * period = not enough data, no request.
 */
class AnalysisPeriodTest {
    private fun d(s: String) = LocalDate.parse(s)
    private val today = d("2026-12-13")

    @Test
    fun `day periods are exactly N days ending today`() {
        listOf(7, 30).forEach { n ->
            val r = AnalysisPeriod.Days(n).range(today)
            assertEquals(today, r.to)
            assertEquals(n.toLong(), ChronoUnit.DAYS.between(r.from, r.to) + 1)
        }
        assertEquals(DayRange(d("2026-12-07"), today), AnalysisPeriod.Days(7).range(today))
        assertEquals(DayRange(d("2026-11-14"), today), AnalysisPeriod.Days(30).range(today))
        // Across a leap day: still exactly N days.
        assertEquals(DayRange(d("2028-02-03"), d("2028-03-03")), AnalysisPeriod.Days(30).range(d("2028-03-03")))
    }

    @Test
    fun `three months run from the same date three months ago to today`() {
        val m = AnalysisPeriod.Months(3)
        assertEquals(DayRange(d("2026-09-13"), today), m.range(today))
        // The current month is included; year boundary.
        assertEquals(DayRange(d("2026-10-05"), d("2027-01-05")), m.range(d("2027-01-05")))
        // A missing day clamps to the month's end.
        assertEquals(DayRange(d("2026-12-31"), d("2027-03-31")), m.range(d("2027-03-31")))
        assertEquals(DayRange(d("2027-02-28"), d("2027-05-31")), m.range(d("2027-05-31")))
        assertEquals(DayRange(d("2028-02-29"), d("2028-05-31")), m.range(d("2028-05-31")))
    }

    @Test
    fun `not enough data when the records start after the first day, for every period`() {
        AnalysisPeriod.CHOICES.forEach { p ->
            val r = p.range(today)
            assertEquals(p.toString(), Coverage.Ok, Coverage.of(r, r.from, hasRecords = true))
            assertEquals(p.toString(), Coverage.Ok, Coverage.of(r, r.from.minusDays(400), hasRecords = true))
            assertEquals(p.toString(), Coverage.NotEnough(r.from.plusDays(1)), Coverage.of(r, r.from.plusDays(1), hasRecords = true))
            assertEquals(p.toString(), Coverage.Empty, Coverage.of(r, null, hasRecords = false))
            assertEquals(p.toString(), Coverage.Empty, Coverage.of(r, r.from.minusDays(10), hasRecords = false))
        }
        // Records from 2026-09-15: 7 and 30 days are covered, 3 months (from 2026-09-13) are not.
        val since = d("2026-09-15")
        assertEquals(Coverage.Ok, Coverage.of(AnalysisPeriod.Days(7).range(today), since, true))
        assertEquals(Coverage.Ok, Coverage.of(AnalysisPeriod.Days(30).range(today), since, true))
        assertEquals(Coverage.NotEnough(since), Coverage.of(AnalysisPeriod.Months(3).range(today), since, true))
    }

    @Test
    fun `period labels use their own unit`() {
        assertEquals("last 7 days: 2026-12-07 .. 2026-12-13", PeriodLabels.of(en, AnalysisPeriod.Days(7), AnalysisPeriod.Days(7).range(today)))
        assertEquals("last 3 months: 2026-09-13 .. 2026-12-13", PeriodLabels.of(en, AnalysisPeriod.Months(3), AnalysisPeriod.Months(3).range(today)))
        assertEquals("последних дней: 30 (2026-11-14 .. 2026-12-13)", PeriodLabels.of(ru, AnalysisPeriod.Days(30), AnalysisPeriod.Days(30).range(today)))
        assertEquals("последних месяцев: 3 (2026-09-13 .. 2026-12-13)", PeriodLabels.of(ru, AnalysisPeriod.Months(3), AnalysisPeriod.Months(3).range(today)))
    }

    @Test
    fun `shorter periods keep the unit`() {
        assertEquals(listOf(AnalysisPeriod.Months(2), AnalysisPeriod.Months(1)), AnalysisPeriod.Months(3).shorter())
        assertEquals(AnalysisPeriod.Days(6), AnalysisPeriod.Days(7).shorter().first())
    }
}
