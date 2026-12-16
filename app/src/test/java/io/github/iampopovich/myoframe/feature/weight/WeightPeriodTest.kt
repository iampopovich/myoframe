package io.github.iampopovich.myoframe.feature.weight

import io.github.iampopovich.myoframe.tracker.data.BodyWeightEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * v0.19.0 body-weight screen: raw entries of a period, newest first. "30 days" = exactly 30 days up to today,
 * "3 months" / "1 year" = from the same date 3 / 12 calendar months ago (minusMonths), "All" = everything.
 */
class WeightPeriodTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun w(date: String, kg: Double) = BodyWeightEntity(d(date).toEpochDay(), kg)
    private val today = d("2026-12-16")

    @Test
    fun `30 days are exactly 30 days ending today`() {
        val all = listOf(w("2026-11-16", 70.0), w("2026-11-17", 71.0), w("2026-12-16", 72.0))
        val v = weightView(all, WeightPeriod.DAYS_30, today)
        assertEquals(listOf(72.0, 71.0), v.entries.map { it.kg })
        assertEquals(d("2026-11-17").toEpochDay(), v.fromDay)
        assertEquals(today.toEpochDay(), v.toDay)
        assertEquals(29L, v.toDay - v.fromDay)
    }

    @Test
    fun `month periods start on the same date by calendar`() {
        val all = listOf(w("2026-09-15", 1.0), w("2026-09-16", 2.0), w("2025-12-15", 3.0), w("2025-12-16", 4.0))
        assertEquals(listOf(2.0), weightView(all, WeightPeriod.MONTHS_3, today).entries.map { it.kg })
        assertEquals(d("2026-09-16").toEpochDay(), weightView(all, WeightPeriod.MONTHS_3, today).fromDay)
        assertEquals(listOf(2.0, 1.0, 4.0), weightView(all, WeightPeriod.YEAR, today).entries.map { it.kg })
        assertEquals(d("2025-12-16").toEpochDay(), weightView(all, WeightPeriod.YEAR, today).fromDay)
        // A missing day clamps to the month's end: 31 May -> 28 Feb.
        assertEquals(d("2027-02-28").toEpochDay(), weightView(emptyList(), WeightPeriod.MONTHS_3, d("2027-05-31")).fromDay)
    }

    @Test
    fun `all shows every entry newest first and spans first to last entry`() {
        val all = listOf(w("2024-01-01", 80.0), w("2026-12-01", 75.5), w("2025-06-01", 78.0))
        val v = weightView(all, WeightPeriod.ALL, today)
        assertEquals(listOf(75.5, 78.0, 80.0), v.entries.map { it.kg })
        assertEquals(d("2024-01-01").toEpochDay(), v.fromDay)
        assertEquals(d("2026-12-01").toEpochDay(), v.toDay)
    }

    @Test
    fun `empty and single entry`() {
        assertTrue(weightView(emptyList(), WeightPeriod.ALL, today).entries.isEmpty())
        assertTrue(weightView(listOf(w("2026-01-01", 70.0)), WeightPeriod.DAYS_30, today).entries.isEmpty())
        val one = weightView(listOf(w("2026-12-10", 70.0)), WeightPeriod.ALL, today)
        assertEquals(1, one.entries.size)
        assertEquals(one.fromDay, one.toDay)
    }

    @Test
    fun `values are shown as stored, nothing averaged`() {
        val all = listOf(w("2026-12-15", 72.35), w("2026-12-16", 72.4))
        assertEquals(listOf(72.4, 72.35), weightView(all, WeightPeriod.DAYS_30, today).entries.map { it.kg })
    }

    @Test
    fun `axis is whole kilograms around the values`() {
        assertEquals(71.0 to 73.0, weightAxis(listOf(72.4)))
        assertEquals(69.0 to 76.0, weightAxis(listOf(70.0, 72.0, 75.1)))
        assertEquals(-1.0 to 1.0, weightAxis(listOf(0.0)))
    }
}
