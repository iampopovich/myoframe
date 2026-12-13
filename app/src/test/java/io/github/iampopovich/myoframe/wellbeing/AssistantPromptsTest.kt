package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.myoframe.tracker.data.SessionEntity
import io.github.iampopovich.myoframe.tracker.data.SetEntity
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import io.github.iampopovich.myoframe.wellbeing.data.PromptData
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** The one-tap analysis request: built internally, English, answer language first, data block included. */
class AssistantPromptsTest {
    private val zone = ZoneOffset.UTC
    private fun ms(h: Int) = LocalDate.of(2026, 12, 13).atTime(h, 0).toInstant(zone).toEpochMilli()

    private val data = PromptData(
        entries = listOf(MoodEntryEntity(id = 1, at = ms(7), kind = MoodEntryEntity.KIND_MORNING, mood = 1, note = "fine")),
        sessions = listOf(SessionEntity(id = 5, startedAt = ms(18), endedAt = ms(19), rpe = 6)),
        sets = listOf(SetEntity(sessionId = 5, exerciseId = "squat", position = 0, weight = 80.0, reps = 5, createdAt = 0)),
    )

    private fun request(lang: String) = AssistantPrompts.analysis(
        lang, LocalDate.of(2026, 11, 14), LocalDate.of(2026, 12, 13), data, { if (it == "squat") "Barbell Squat" else it }, zone,
    )

    @Test
    fun `analysis request starts with the answer language and carries the data block`() {
        val r = request("ru")
        assertTrue(r.system, r.system.lines().first().startsWith("Always answer in Russian (language tag: ru)"))
        assertTrue(r.system.contains(AssistantPrompts.ANALYSIS_INSTRUCTION))
        assertTrue(r.user, r.user.startsWith("=== DATA: 2026-11-14 .. 2026-12-13"))
        assertTrue(r.user, r.user.contains("2026-12-13 07:00 morning | mood +1 | note: \"fine\""))
        assertTrue(r.user, r.user.contains("  Barbell Squat: 80x5"))
        // Stored text = system + data; the instruction is never in the user's language.
        assertTrue(r.fullText.contains("=== DATA") && r.fullText.contains("Always answer in Russian"))
        assertFalse(r.fullText.contains("Ты "))
    }

    @Test
    fun `english locale asks for english`() {
        assertTrue(request("en-US").system.startsWith("Always answer in English (language tag: en-US)"))
    }

    @Test
    fun `chat system prompt carries the data block only when the toggle is on`() {
        val with = AssistantPrompts.chatSystem("ru", "=== DATA: x ===")
        val without = AssistantPrompts.chatSystem("ru", null)
        assertTrue(with.startsWith("Always answer in Russian") && with.contains("=== DATA: x ==="))
        assertTrue(without.startsWith("Always answer in Russian") && !without.contains("=== DATA"))
    }
}
