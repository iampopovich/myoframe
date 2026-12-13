package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.myoframe.wellbeing.TestPrompts.data
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.en
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.names
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.ru
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.zone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The one-tap analysis and chat requests: built internally in the app language, answer language first. */
class AssistantPromptsTest {
    private fun request(texts: PromptTexts) = AssistantPrompts.analysis(
        texts, AnalysisPeriod.Days(30), DayRange(LocalDate.of(2026, 11, 14), LocalDate.of(2026, 12, 13)), data, names, zone,
    )

    @Test
    fun `english analysis request`() {
        val r = request(en)
        assertEquals("Always answer in English, regardless of the language of the question or the data.", r.system.lines().first())
        assertTrue(r.system.contains("You are a careful sports scientist and psychologist."))
        assertTrue(r.user, r.user.startsWith("=== DATA: last 30 days: 2026-11-14 .. 2026-12-13"))
        assertTrue(r.user, r.user.contains("  Barbell Squat: 40x10 W, 80x8 RIR 2"))
        assertTrue(r.fullText.contains("=== DATA") && r.fullText.startsWith("Always answer in English"))
    }

    @Test
    fun `russian analysis request is russian throughout`() {
        val r = request(ru)
        assertEquals("Всегда отвечай на русском языке, на каком бы языке ни были вопрос и данные.", r.system.lines().first())
        assertTrue(r.system.contains("Ты — внимательный спортивный физиолог и психолог."))
        assertTrue(r.user, r.user.startsWith("=== ДАННЫЕ: последних дней: 30 (2026-11-14 .. 2026-12-13)"))
        assertTrue(r.user, r.user.contains("утро | настроение -2"))
        listOf("Always answer", "You are", "=== DATA", "## Workouts").forEach { assertFalse(it, r.fullText.contains(it)) }
    }

    @Test
    fun `chat system prompt carries the data block only when the toggle is on`() {
        listOf(en to "=== DATA", ru to "=== ДАННЫЕ").forEach { (texts, header) ->
            val block = PromptBuilder.dataBlock(texts, LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13), data, exerciseName = names, zone = zone)
            val with = AssistantPrompts.chatSystem(texts, block)
            val without = AssistantPrompts.chatSystem(texts, null)
            assertTrue(with.startsWith(texts[PromptKey.ANSWER_LANGUAGE]) && with.contains(header) && with.contains(texts[PromptKey.CHAT_DATA_INTRO]))
            assertTrue(without.startsWith(texts[PromptKey.ANSWER_LANGUAGE]) && !without.contains(header))
        }
    }

    @Test
    fun `every prompt key exists in both languages and templates keep their placeholders`() {
        PromptKey.entries.forEach { key ->
            assertEquals(key.name, placeholders(en[key]), placeholders(ru[key]))
        }
    }

    private fun placeholders(s: String) = Regex("%\\d+\\$[sd]").findAll(s).map { it.value }.sorted().toList()
}
