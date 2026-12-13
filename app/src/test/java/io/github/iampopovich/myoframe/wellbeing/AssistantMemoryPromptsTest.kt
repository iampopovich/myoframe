package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.aikit.core.TokenEstimate
import io.github.iampopovich.aikit.memory.MemoryExchange
import io.github.iampopovich.aikit.memory.MemoryUpdater
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.data
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.en
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.names
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.ru
import io.github.iampopovich.myoframe.wellbeing.TestPrompts.zone
import io.github.iampopovich.myoframe.wellbeing.data.AthleteProfileEntity
import io.github.iampopovich.myoframe.wellbeing.data.LlmReportEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** v0.18: profile, memory and previous analyses in the requests, in order, verbatim; no summaries (v0.18.1). */
class AssistantMemoryPromptsTest {
    private val profile = AthleteProfileEntity(goals = "first pull-up\nby June", injuries = "left knee (deep squat)", equipment = "bar, 2x20 kg")
    private val memory = "2026-11-02 knee pain after lunges\n2026-11-20 advised 2 rest days after legs: felt better"
    private val reports = listOf(
        LlmReportEntity(id = 9, at = TestPrompts.ms(9), provider = "p", prompt = "x", response = "## Newer\nsleep more"),
        LlmReportEntity(id = 8, at = TestPrompts.ms(8), provider = "p", prompt = "x", response = "## Older\ndeload"),
    )
    private val ctx = AssistantContext(profile, memory, reports)
    private val today = LocalDate.of(2026, 12, 13)
    private val months = AnalysisPeriod.Months(3)

    private fun request(texts: PromptTexts, c: AssistantContext = ctx, budget: Int = PromptBudget.MAX_TOKENS, period: AnalysisPeriod = months) =
        AssistantPrompts.analysis(texts, period, period.range(today), data, names, zone, ctx = c, budgetTokens = budget)

    private fun String.at(s: String): Int = indexOf(s).also { assertTrue("missing: $s\n$this", it >= 0) }

    @Test
    fun `analysis request carries profile, memory, previous reports, data in that order - EN and RU`() {
        AnalysisPeriod.CHOICES.forEach { period ->
            listOf(en, ru).forEach { texts ->
                val u = request(texts, period = period).user
                val order = listOf(
                    u.at(texts[PromptKey.PROFILE_HEADER]),
                    u.at(texts[PromptKey.MEMORY_HEADER]),
                    u.at(texts[PromptKey.REPORTS_HEADER]),
                    u.at(texts.format(PromptKey.DATA_HEADER, PeriodLabels.of(texts, period, period.range(today)))),
                )
                assertEquals(order.sorted(), order)
                // Verbatim: multi-line values and model texts go in as stored.
                assertTrue(u.contains(texts[PromptKey.PROFILE_GOALS] + ": first pull-up\nby June"))
                assertTrue(u.contains(texts[PromptKey.PROFILE_INJURIES] + ": left knee (deep squat)"))
                assertFalse(u.contains(texts[PromptKey.PROFILE_PREFERENCES] + ":"))
                assertTrue(u.contains(memory))
                assertTrue(u.at("## Newer\nsleep more") < u.at("## Older\ndeload"))
                assertTrue(u.contains(texts.format(PromptKey.REPORT_ITEM, "2026-12-13 09:00")))
                // Exactly these four parts: no other "===" section (no summaries).
                assertEquals(4, u.lines().count { it.startsWith("===") })
            }
        }
        // RU request has no English headers.
        val r = request(ru).fullText
        listOf("ATHLETE PROFILE", "ASSISTANT MEMORY", "PREVIOUS ANALYSES", "Goals:").forEach { assertFalse(it, r.contains(it)) }
    }

    @Test
    fun `no summary texts remain in the prompt resources`() {
        listOf("values", "values-ru").forEach { folder ->
            val xml = File("src/main/res/$folder/llm_prompts.xml").readText()
            listOf("summar", "SUMMAR", "сводк", "СВОДК").forEach { assertFalse("$folder: $it", xml.contains(it)) }
        }
    }

    @Test
    fun `month period request is named in months, day period in days`() {
        val u = request(en, AssistantContext()).user
        assertTrue(u, u.startsWith("=== DATA: last 3 months: 2026-09-13 .. 2026-12-13 ("))
        assertFalse(u.lines().first().contains("day"))
        val r = request(ru, AssistantContext()).user
        assertTrue(r, r.startsWith("=== ДАННЫЕ: последних месяцев: 3 (2026-09-13 .. 2026-12-13) ("))
        val d = request(en, AssistantContext(), period = AnalysisPeriod.Days(30)).user
        assertTrue(d, d.startsWith("=== DATA: last 30 days: 2026-11-14 .. 2026-12-13 ("))
        assertFalse(d.lines().first().contains("month"))
    }

    @Test
    fun `without profile, memory or reports the request is the plain data block`() {
        val u = request(en, AssistantContext(), period = AnalysisPeriod.Days(30)).user
        assertTrue(u.startsWith("=== DATA: "))
        assertEquals(request(en, AssistantContext(profile = AthleteProfileEntity(goals = "  ")), period = AnalysisPeriod.Days(30)).user, u)
    }

    @Test
    fun `over budget the reports go first, while profile, memory and data stay`() {
        val full = request(en)
        assertTrue(full.dropped.isEmpty())
        val tight = request(en, budget = 10)
        assertEquals(listOf("reports"), tight.dropped)
        assertTrue(tight.user.contains(memory) && tight.user.contains("first pull-up") && tight.user.contains("=== DATA"))
    }

    @Test
    fun `chat sends profile and memory only together with the data, as a day period`() {
        val block = AssistantPrompts.chatDataBlock(en, 7, today, data, names, zone)
        assertTrue(block.startsWith("=== DATA: last 7 days: 2026-12-07 .. 2026-12-13"))
        val with = AssistantPrompts.chatSystem(en, block, AssistantContext(profile, memory))
        assertTrue(with.at(en[PromptKey.PROFILE_HEADER]) < with.at(en[PromptKey.MEMORY_HEADER]))
        assertTrue(with.at(en[PromptKey.MEMORY_HEADER]) < with.at("=== DATA"))
        val without = AssistantPrompts.chatSystem(en, null, AssistantContext(profile, memory))
        assertFalse(without.contains("first pull-up") || without.contains(memory))
    }

    @Test
    fun `chat data trimmed to fit - the prompt says how many days went`() = runBlocking {
        val c = AssistantContext(profile, memory)
        // Each day of records costs ~1000 tokens in this fake renderer.
        val block: suspend (Int) -> String = { d -> "=== DATA: last $d days ===\n" + "x".repeat(d * 4000) }
        val fits = AssistantPrompts.chatPlan(en, c, budgetTokens = 40_000, block = block)
        assertEquals(30, fits.days)
        assertFalse(fits.trimmed)
        assertFalse(fits.system.contains("Only the records of the last"))
        val cut = AssistantPrompts.chatPlan(en, c, budgetTokens = 20_000, block = block)
        assertTrue(cut.trimmed)
        assertTrue(cut.days in 1..19)
        assertTrue(cut.system.contains(en.format(PromptKey.CHAT_DATA_TRIMMED, cut.days, 30)))
        assertTrue(cut.system.contains("=== DATA: last ${cut.days} days ==="))
        assertTrue(TokenEstimate.of(cut.system) <= 20_000)
        val none = AssistantPrompts.chatPlan(en, c, budgetTokens = 100, block = block)
        assertEquals(0, none.days)
        assertTrue(none.trimmed)
        assertFalse(none.system.contains("=== DATA"))
        val ruCut = AssistantPrompts.chatPlan(ru, c, budgetTokens = 20_000, block = block)
        assertTrue(ruCut.system.contains(ru.format(PromptKey.CHAT_DATA_TRIMMED, ruCut.days, 30)))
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
}
