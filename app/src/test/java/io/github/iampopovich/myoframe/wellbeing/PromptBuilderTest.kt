package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.myoframe.tracker.data.BodyWeightEntity
import io.github.iampopovich.myoframe.tracker.data.SessionEntity
import io.github.iampopovich.myoframe.tracker.data.SetEntity
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import io.github.iampopovich.myoframe.wellbeing.data.PromptData
import io.github.iampopovich.myoframe.wellbeing.data.ReactionTestEntity
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingCheckEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class PromptBuilderTest {
    private val zone = ZoneOffset.UTC
    private fun ms(h: Int, m: Int = 0) = LocalDate.of(2026, 12, 13).atTime(h, m).toInstant(zone).toEpochMilli()

    private val data = PromptData(
        entries = listOf(
            MoodEntryEntity(id = 1, at = ms(7), kind = MoodEntryEntity.KIND_MORNING, mood = -2, energy = 2, hooperFatigue = 6, sleepH = 5.5,
                tags = "low\nheavy head", note = "slept badly\nwork deadline"),
            MoodEntryEntity(id = 2, at = ms(18), kind = MoodEntryEntity.KIND_PRE, sessionId = 5, mood = 0),
            MoodEntryEntity(id = 3, at = ms(19, 10), kind = MoodEntryEntity.KIND_POST, sessionId = 5, mood = 2, energy = 4),
        ),
        sessions = listOf(SessionEntity(id = 5, startedAt = ms(18, 5), endedAt = ms(19, 5), rpe = 7)),
        sets = listOf(
            SetEntity(sessionId = 5, exerciseId = "squat", position = 0, kind = SetEntity.KIND_WARMUP, weight = 40.0, reps = 10, createdAt = 0),
            SetEntity(sessionId = 5, exerciseId = "squat", position = 1, weight = 80.0, reps = 8, rir = 2, createdAt = 0),
            SetEntity(sessionId = 5, exerciseId = "plank", position = 2, durationS = 60, createdAt = 0),
        ),
        weights = listOf(BodyWeightEntity(LocalDate.of(2026, 12, 13).toEpochDay(), 109.5)),
        checks = listOf(WellbeingCheckEntity(at = ms(20), instrument = "who5", answers = "1,2,1,0,2")),
        reactions = listOf(ReactionTestEntity(at = ms(21), trialsMs = "312,F,287")),
    )

    private fun build(sections: PromptSections = PromptSections()) = PromptBuilder.build(
        "INSTRUCTION", LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13), data, sections,
        { if (it == "squat") "Barbell Squat" else it }, zone,
    )

    @Test
    fun `raw values go in as entered`() {
        val t = build()
        println(t)
        assertTrue(t.startsWith("INSTRUCTION"))
        assertTrue(t.contains("2026-12-13 07:00 morning | mood -2 | energy 2 | slept 5.5h | Hooper fatigue 6 | tags: low, heavy head | note: \"slept badly work deadline\""))
        assertTrue(t.contains("2026-12-13 19:10 post (session 5) | mood +2 | energy 4"))
        assertTrue(t.contains("session 5: 2026-12-13 18:05 - 19:05 | session RPE 7/10"))
        assertTrue(t.contains("  Barbell Squat: 40x10 W, 80x8 RIR 2"))
        assertTrue(t.contains("  plank: 60s"))
        assertTrue(t.contains("2026-12-13: 109.5"))
        assertTrue(t.contains("who5: 1,2,1,0,2"))
        assertTrue(t.contains("2026-12-13 21:00: 312,F,287"))
    }

    @Test
    fun `nothing is computed`() {
        val t = build()
        // No WHO-5 sum (6 raw -> 24 %), no session duration, no reaction median, no load product.
        listOf("score", "average", "mean", "median", "60 min", "420", "total").forEach {
            assertFalse("found '$it'", t.contains(it, ignoreCase = true))
        }
    }

    @Test
    fun `sections can be left out`() {
        val t = build(PromptSections(checkIns = false, notes = true, workouts = false, bodyWeight = false, questionnaires = false, reactionTests = false))
        assertFalse(t.contains("mood -2"))
        assertTrue(t.contains("note: \"slept badly"))
        assertFalse(t.contains("## Workouts"))
        assertFalse(t.contains("109.5"))
        assertFalse(t.contains("312,F"))
        // An entry with only values and no note/tags is dropped when check-ins are excluded.
        assertFalse(t.contains("post (session 5)"))
    }
}
