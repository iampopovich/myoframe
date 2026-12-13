package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.myoframe.wellbeing.TestPrompts.data
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.en
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.names
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.ru
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.zone
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PromptBuilderTest {
    private fun build(texts: PromptTexts = en, sections: PromptSections = PromptSections()) = PromptBuilder.build(
        texts, "INSTRUCTION", LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13), data, sections, names, zone,
    )

    @Test
    fun `raw values go in as entered - english`() {
        val t = build()
        println(t)
        assertTrue(t.startsWith("INSTRUCTION\n\n=== DATA: 2026-12-07 .. 2026-12-13"))
        assertTrue(t.contains("Missing values were not entered (not zero)."))
        assertTrue(t.contains("2026-12-13 07:00 morning | mood -2 | energy 2 | cognitive load high | slept 5.5h | Hooper fatigue 6 | tags: low, heavy head | note: \"slept badly work deadline\""))
        assertTrue(t.contains("2026-12-13 19:10 after workout (session 5) | mood +2 | energy 4"))
        assertTrue(t.contains("session 5: 2026-12-13 18:05 - 19:05 | session RPE 7/10"))
        assertTrue(t.contains("  Barbell Squat: 40x10 W, 80x8 RIR 2"))
        assertTrue(t.contains("  plank: 60s"))
        assertTrue(t.contains("2026-12-13: 109.5"))
        assertTrue(t.contains("who5: 1,2,1,0,2"))
        assertTrue(t.contains("2026-12-13 21:00: 312,F,287"))
    }

    @Test
    fun `raw values go in as entered - russian`() {
        val t = build(ru)
        println(t)
        assertTrue(t.startsWith("INSTRUCTION\n\n=== ДАННЫЕ: 2026-12-07 .. 2026-12-13"))
        assertTrue(t.contains("Пропущенные значения не вводились (это не ноль)."))
        assertTrue(t.contains("## Записи о самочувствии"))
        assertTrue(t.contains("2026-12-13 07:00 утро | настроение -2 | энергия 2 | умственная нагрузка высокая | сон 5.5 ч | Хупер усталость 6 | метки: подавленность, heavy head | заметка: «slept badly work deadline»"))
        assertTrue(t.contains("2026-12-13 19:10 после тренировки (тренировка 5) | настроение +2 | энергия 4"))
        assertTrue(t.contains("тренировка 5: 2026-12-13 18:05 - 19:05 | RPE тренировки 7/10"))
        // Numbers stay as entered (no decimal comma, no rounding).
        assertTrue(t.contains("  Barbell Squat: 40x10 Р, 80x8 RIR 2"))
        assertTrue(t.contains("  plank: 60с"))
        assertTrue(t.contains("2026-12-13: 109.5"))
        assertTrue(t.contains("who5: 1,2,1,0,2"))
        assertTrue(t.contains("2026-12-13 21:00: 312,F,287"))
        // No English section header leaks into the Russian prompt.
        listOf("## Workouts", "## Wellbeing", "(none)", "note:", "session RPE").forEach { assertFalse(it, t.contains(it)) }
    }

    @Test
    fun `nothing is computed`() {
        listOf(en, ru).forEach { texts ->
            val t = build(texts)
            // No WHO-5 sum (6 raw -> 24 %), no session duration, no reaction median, no load product.
            listOf("score", "average", "mean", "median", "60 min", "420", "total", "среднее", "сумма", "медиана", "24").forEach {
                assertFalse("found '$it'", t.contains(it, ignoreCase = true))
            }
        }
    }

    @Test
    fun `empty sections say none in the prompt language`() {
        val empty = io.github.iampopovich.myoframe.wellbeing.data.PromptData()
        val e = PromptBuilder.dataBlock(en, LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13), empty, exerciseName = names, zone = zone)
        val r = PromptBuilder.dataBlock(ru, LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13), empty, exerciseName = names, zone = zone)
        assertTrue(e.lines().count { it == "(none)" } == 5)
        assertTrue(r.lines().count { it == "(нет)" } == 5)
    }

    @Test
    fun `every stored set value goes in, line breaks never split a record`() {
        val d = io.github.iampopovich.myoframe.wellbeing.data.PromptData(
            entries = listOf(
                io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity(
                    id = 1, at = TestPrompts.ms(8), note = "line one\r\nline two\rthree\u2028four\nfive",
                ),
            ),
            sessions = listOf(io.github.iampopovich.myoframe.tracker.data.SessionEntity(id = 9, startedAt = TestPrompts.ms(10), endedAt = TestPrompts.ms(11), note = "a\r\nb")),
            sets = listOf(
                io.github.iampopovich.myoframe.tracker.data.SetEntity(sessionId = 9, exerciseId = "plank", position = 0, weight = 20.0, durationS = 60, createdAt = 0),
                io.github.iampopovich.myoframe.tracker.data.SetEntity(sessionId = 9, exerciseId = "curl", position = 1, weight = 30.0, createdAt = 0),
                io.github.iampopovich.myoframe.tracker.data.SetEntity(sessionId = 9, exerciseId = "crunch", position = 2, createdAt = 0),
                io.github.iampopovich.myoframe.tracker.data.SetEntity(sessionId = 9, exerciseId = "squat", position = 3, weight = 0.0, reps = 5, createdAt = 0),
            ),
        )
        val t = PromptBuilder.dataBlock(en, LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 13), d, exerciseName = names, zone = zone)
        assertTrue(t, t.contains("  plank: 20x60s"))
        assertTrue(t, t.contains("  curl: 30x?"))
        assertTrue(t, t.contains("  crunch: ?"))
        assertTrue(t, t.contains("  Barbell Squat: 0x5"))
        assertTrue(t, t.contains("note: \"line one line two three four five\""))
        assertTrue(t, t.contains("| note: \"a b\""))
        assertFalse(t.contains('\r'))
        assertFalse(t.contains('\u2028'))
    }

    @Test
    fun `sections can be left out`() {
        val t = build(sections = PromptSections(checkIns = false, notes = true, workouts = false, bodyWeight = false, questionnaires = false, reactionTests = false))
        assertFalse(t.contains("mood -2"))
        assertTrue(t.contains("note: \"slept badly"))
        assertFalse(t.contains("## Workouts"))
        assertFalse(t.contains("109.5"))
        assertFalse(t.contains("312,F"))
        // An entry with only values and no note/tags is dropped when check-ins are excluded.
        assertFalse(t.contains("after workout (session 5)"))
    }
}
