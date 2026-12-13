package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.aikit.memory.MemoryExchange
import io.github.iampopovich.aikit.memory.MemoryUpdater
import io.github.iampopovich.aikit.memory.PeriodSummary
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.data
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.en
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.names
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.ru
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.zone
import io.github.iampopovich.myoframe.wellbeing.data.AthleteProfileEntity
import io.github.iampopovich.myoframe.wellbeing.data.LlmReportEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** v0.18: profile, memory, previous analyses and summaries in the requests, in order, verbatim. */
class AssistantMemoryPromptsTest {
    private val profile = AthleteProfileEntity(goals = "first pull-up\nby June", injuries = "left knee (deep squat)", equipment = "bar, 2x20 kg")
    private val memory = "2026-11-02 knee pain after lunges\n2026-11-20 advised 2 rest days after legs: felt better"
    private val reports = listOf(
        LlmReportEntity(id = 9, at = TestPrompts.ms(9), provider = "p", prompt = "x", response = "## Newer\nsleep more"),
        LlmReportEntity(id = 8, at = TestPrompts.ms(8), provider = "p", prompt = "x", response = "## Older\ndeload"),
    )
    private val summaries = listOf(
        PeriodSummary("2026-07", "2026-07-01", "2026-07-31", "July: 12 workouts", 1, "f"),
        PeriodSummary("2026-08", "2026-08-01", "2026-08-31", "August: holiday", 1, "f"),
    )
    private val ctx = AssistantContext(profile, memory, reports, summaries)

    private fun request(texts: PromptTexts, c: AssistantContext = ctx, budget: Int = PromptBudget.MAX_TOKENS) = AssistantPrompts.analysis(
        texts, LocalDate.of(2026, 11, 14), LocalDate.of(2026, 12, 13), data, names, zone, ctx = c, budgetTokens = budget,
    )

    private fun String.at(s: String): Int = indexOf(s).also { assertTrue("missing: $s\n$this", it >= 0) }

    @Test
    fun `analysis request carries profile, memory, previous reports, summaries, data in that order - EN and RU`() {
        listOf(en, ru).forEach { texts ->
            val u = request(texts).user
            val order = listOf(
                u.at(texts[PromptKey.PROFILE_HEADER]),
                u.at(texts[PromptKey.MEMORY_HEADER]),
                u.at(texts[PromptKey.REPORTS_HEADER]),
                u.at(texts[PromptKey.SUMMARIES_HEADER]),
                u.at(texts.format(PromptKey.DATA_HEADER, "2026-11-14", "2026-12-13")),
            )
            assertEquals(order.sorted(), order)
            // Verbatim: multi-line values and model texts go in as stored.
            assertTrue(u.contains(texts[PromptKey.PROFILE_GOALS] + ": first pull-up\nby June"))
            assertTrue(u.contains(texts[PromptKey.PROFILE_INJURIES] + ": left knee (deep squat)"))
            assertFalse(u.contains(texts[PromptKey.PROFILE_PREFERENCES] + ":"))
            assertTrue(u.contains(memory))
            assertTrue(u.at("## Newer\nsleep more") < u.at("## Older\ndeload"))
            assertTrue(u.contains(texts.format(PromptKey.REPORT_ITEM, "2026-12-13 09:00")))
            assertTrue(u.contains(texts.format(PromptKey.SUMMARY_ITEM, "2026-07-01", "2026-07-31") + "\nJuly: 12 workouts"))
            assertTrue(u.at("July: 12 workouts") < u.at("August: holiday"))
        }
        // RU request has no English headers.
        val r = request(ru).fullText
        listOf("ATHLETE PROFILE", "ASSISTANT MEMORY", "PREVIOUS ANALYSES", "SUMMARIES", "Goals:").forEach { assertFalse(it, r.contains(it)) }
    }

    @Test
    fun `without profile, memory, reports or summaries the request is the plain data block`() {
        val u = request(en, AssistantContext()).user
        assertTrue(u.startsWith("=== DATA: 2026-11-14 .. 2026-12-13"))
        assertEquals(request(en, AssistantContext(profile = AthleteProfileEntity(goals = "  "))).user, u)
    }

    @Test
    fun `over budget the summaries go first, then the reports, while profile, memory and data stay`() {
        val full = request(en)
        assertTrue(full.dropped.isEmpty())
        val tokens = io.github.iampopovich.aikit.core.TokenEstimate.of(full.fullText)
        val tight = request(en, budget = tokens - 5)
        assertEquals(listOf("summaries"), tight.dropped)
        val tighter = request(en, budget = 10)
        assertEquals(listOf("summaries", "reports"), tighter.dropped)
        assertTrue(tighter.user.contains(memory) && tighter.user.contains("first pull-up") && tighter.user.contains("=== DATA"))
    }

    @Test
    fun `chat sends profile and memory only together with the data`() {
        val block = PromptBuilder.dataBlock(en, LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13), data, exerciseName = names, zone = zone)
        val with = AssistantPrompts.chatSystem(en, block, AssistantContext(profile, memory))
        assertTrue(with.at(en[PromptKey.PROFILE_HEADER]) < with.at(en[PromptKey.MEMORY_HEADER]))
        assertTrue(with.at(en[PromptKey.MEMORY_HEADER]) < with.at("=== DATA"))
        val without = AssistantPrompts.chatSystem(en, null, AssistantContext(profile, memory))
        assertFalse(without.contains("first pull-up") || without.contains(memory))
    }

    @Test
    fun `memory update texts are localized and the exchange goes in verbatim`() {
        listOf(en, ru).forEach { texts ->
            val t = AssistantPrompts.memoryTexts(texts)
            assertTrue(t.instruction.startsWith(texts[PromptKey.ANSWER_LANGUAGE]))
            assertTrue(t.instruction.contains(texts[PromptKey.MEMORY_INSTRUCTION]))
            val msg = MemoryUpdater.userMessage(null, MemoryExchange("q?", "a!"), t)
            assertEquals("${texts[PromptKey.MEMORY_CURRENT]}\n${texts[PromptKey.MEMORY_EMPTY]}\n\n${texts[PromptKey.MEMORY_REQUEST]}\nq?\n\n${texts[PromptKey.MEMORY_ANSWER]}\na!", msg)
        }
        assertFalse(AssistantPrompts.memoryTexts(ru).instruction.contains("You keep"))
    }

    @Test
    fun `summary months are whole months before the raw window, newest six, oldest first`() {
        val rawFrom = LocalDate.of(2026, 9, 15)
        assertEquals(emptyList<Any>(), AssistantPrompts.summaryMonths(rawFrom, null))
        assertEquals(emptyList<Any>(), AssistantPrompts.summaryMonths(rawFrom, LocalDate.of(2026, 9, 1)))
        assertEquals(
            listOf(LocalDate.of(2026, 7, 1) to LocalDate.of(2026, 7, 31), LocalDate.of(2026, 8, 1) to LocalDate.of(2026, 8, 31)),
            AssistantPrompts.summaryMonths(rawFrom, LocalDate.of(2026, 7, 20)),
        )
        val many = AssistantPrompts.summaryMonths(rawFrom, LocalDate.of(2024, 1, 1))
        assertEquals(AssistantPrompts.SUMMARY_MONTHS, many.size)
        assertEquals(LocalDate.of(2026, 3, 1), many.first().first)
        assertEquals(LocalDate.of(2026, 8, 31), many.last().second)
        // A window starting on the 1st: the month before it is whole.
        assertEquals(LocalDate.of(2026, 8, 1), AssistantPrompts.summaryMonths(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 8, 5)).single().first)
    }
}
