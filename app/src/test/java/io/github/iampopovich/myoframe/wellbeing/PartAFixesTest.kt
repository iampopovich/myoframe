package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.aikit.core.TokenEstimate
import io.github.iampopovich.myoframe.tracker.data.BodyWeightEntity
import io.github.iampopovich.myoframe.tracker.logic.ForgottenWorkout
import io.github.iampopovich.myoframe.wellbeing.data.PromptData
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** v0.17.2: period bounds, empty period, request budget, forgotten workout, data notice. */
class PartAFixesTest {
    private val hour = 3_600_000L

    @Test
    fun `period ends with the end of today and excludes later records`() {
        val day = LocalDate.of(2026, 12, 13)
        val (from, until) = WellbeingRepository.bounds(day.minusDays(6), day, ZoneOffset.UTC)
        assertEquals(LocalDate.of(2026, 12, 7).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(), from)
        assertEquals(LocalDate.of(2026, 12, 14).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(), until)
        val lateToday = day.atTime(23, 59).toInstant(ZoneOffset.UTC).toEpochMilli()
        val tomorrow = day.plusDays(1).atTime(0, 1).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertTrue(lateToday in from until until)
        assertFalse(tomorrow in from until until)
    }

    @Test
    fun `period with no record is empty`() {
        assertTrue(PromptData().isEmpty())
        assertFalse(PromptData(weights = listOf(BodyWeightEntity(epochDay = 1, kg = 80.0))).isEmpty())
    }

    @Test
    fun `token estimate is characters over four rounded up`() {
        assertEquals(0, TokenEstimate.of(""))
        assertEquals(1, TokenEstimate.of("abc"))
        assertEquals(2, TokenEstimate.of("abcde"))
        assertEquals(3, TokenEstimate.of(listOf("abcd", "abcde")))
    }

    @Test
    fun `fitDays finds the longest shorter period within the budget`() = runBlocking {
        // 1000 tokens per day: a 48k budget fits 48 days of a 90-day request.
        assertEquals(48, PromptBudget.fitDays(90) { d -> d * 1000 })
        // Always shorter than asked, even when the full period would fit.
        assertEquals(9, PromptBudget.fitDays(10, budget = 100_000) { d -> d })
        assertNull(PromptBudget.fitDays(30, budget = 10) { d -> 100 + d })
        assertNull(PromptBudget.fitDays(1) { 0 })
    }

    @Test
    fun `forgotten workout uses the latest set else the start`() {
        val start = 1_000_000L
        assertEquals(start, ForgottenWorkout.lastActivity(start, null))
        assertEquals(start + hour, ForgottenWorkout.lastActivity(start, start + hour))
        assertEquals(start, ForgottenWorkout.lastActivity(start, start - 5))
        assertFalse(ForgottenWorkout.isForgotten(start, start + 4 * hour - 1))
        assertTrue(ForgottenWorkout.isForgotten(start, start + 4 * hour))
    }

    @Test
    fun `data block says it is user data, not instructions, in both languages`() {
        listOf(TestPrompts.en, TestPrompts.ru).forEach { texts ->
            val block = PromptBuilder.dataBlock(
                texts, LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13), TestPrompts.data, PromptSections(), TestPrompts.names, TestPrompts.zone,
            )
            val lines = block.lines()
            assertEquals(texts[PromptKey.DATA_NOTICE], lines[1])
        }
    }
}
