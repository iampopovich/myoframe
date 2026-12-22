package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.aikit.core.TokenEstimate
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
    fun `chat records are named as a day period`() {
        val block = AssistantPrompts.chatDataBlock(en, 7, today, data, names, zone)
        assertTrue(block.startsWith("=== DATA: last 7 days: 2026-12-07 .. 2026-12-13"))
    }

    @Test
    fun `chat records trimmed to fit - the text says how many days went`() = runBlocking {
        // Each day of records costs ~1000 tokens in this fake renderer.
        val block: suspend (Int) -> String = { d -> "=== DATA: last $d days ===\n" + "x".repeat(d * 4000) }
        val fits = AssistantPrompts.chatRecords(en, 40_000, block)
        assertEquals(30, fits.days)
        assertFalse(fits.trimmed || fits.text.contains("Only the records of the last"))
        listOf(en, ru).forEach { texts ->
            val cut = AssistantPrompts.chatRecords(texts, 20_000, block)
            assertTrue(cut.trimmed && cut.days in 1..19)
            assertTrue(cut.text.contains(texts.format(PromptKey.CHAT_DATA_TRIMMED, cut.days, 30)))
            assertTrue(cut.text.contains("=== DATA: last ${cut.days} days ==="))
            assertTrue(TokenEstimate.of(cut.text) <= 20_000)
        }
        val none = AssistantPrompts.chatRecords(en, 100, block)
        assertTrue(none.days == 0 && none.trimmed)
        assertFalse(none.text.contains("=== DATA"))
    }

    @Test
    fun `a model on the phone gets a smaller request, a cloud model the usual one`() {
        assertEquals(PromptBudget.MAX_TOKENS, PromptBudget.maxTokens(null))
        assertEquals(AssistantPrompts.CHAT_RECORDS_TOKENS, PromptBudget.recordTokens(null))
        assertEquals(3_072, PromptBudget.maxTokens(4_096))
        assertEquals(1_365, PromptBudget.recordTokens(4_096))
    }

    @Test
    fun `a small model loses the notes after the reports, never the profile and the records`() {
        val r = AssistantPrompts.analysis(en, months, months.range(today), data, names, zone, ctx = ctx, budgetTokens = 10, small = true)
        assertEquals(listOf("reports", "memory"), r.dropped)
    }
}
