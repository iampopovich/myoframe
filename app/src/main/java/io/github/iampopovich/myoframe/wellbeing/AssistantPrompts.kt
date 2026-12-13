package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.aikit.memory.ContextAssembler
import io.github.iampopovich.aikit.memory.ContextSection
import io.github.iampopovich.aikit.memory.MemoryUpdateTexts
import io.github.iampopovich.aikit.memory.PeriodSummary
import io.github.iampopovich.myoframe.wellbeing.data.AthleteProfileEntity
import io.github.iampopovich.myoframe.wellbeing.data.LlmReportEntity
import io.github.iampopovich.myoframe.wellbeing.data.PromptData
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * What goes with a request besides the raw records (v0.18): the profile the user typed, the assistant's
 * memory, its previous analyses and its summaries of older months. All texts go in exactly as stored.
 */
data class AssistantContext(
    val profile: AthleteProfileEntity? = null,
    val memory: String? = null,
    /** Newest first. */
    val reports: List<LlmReportEntity> = emptyList(),
    /** Oldest period first. */
    val summaries: List<PeriodSummary> = emptyList(),
)

/**
 * LLM requests of the Assistant tab, built from [PromptTexts] in the app language (an RU user gets an
 * RU prompt and an RU answer). Internal only: the user never sees or edits a prompt (Alex, 13.12.2026).
 * The app computes nothing about the data; all analysis and advice come from the model.
 *
 * Order of the context (analysis and chat): profile, memory, previous analyses, summaries of older months,
 * raw records. Over [PromptBudget.MAX_TOKENS] the summaries go first, then the previous analyses
 * ([ContextAssembler]); profile, memory and the records always stay (the size warning offers fewer days).
 */
object AssistantPrompts {
    /** Period of records the chat gets with "use my data". */
    const val CHAT_DATA_DAYS = 30

    /** Raw records of this many days go to the model; older months only as summaries. */
    const val RAW_WINDOW_DAYS = 90

    /** Previous analyses attached to a new one. */
    const val PREVIOUS_REPORTS = 3

    /** Months before the raw window that get a summary (the newest ones). */
    const val SUMMARY_MONTHS = 6

    data class Request(val system: String, val user: String, val dropped: List<String> = emptyList()) {
        /** What is stored with the report (never shown in the UI). */
        val fullText: String get() = system + "\n\n" + user
    }

    private val dayTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    /** The profile as typed, one labelled block per filled field; null when nothing is filled. */
    fun profileText(texts: PromptTexts, p: AthleteProfileEntity?): String? {
        if (p == null || p.isEmpty()) return null
        return listOf(
            PromptKey.PROFILE_GOALS to p.goals,
            PromptKey.PROFILE_INJURIES to p.injuries,
            PromptKey.PROFILE_PREFERENCES to p.preferences,
            PromptKey.PROFILE_EQUIPMENT to p.equipment,
            PromptKey.PROFILE_NOTES to p.notes,
        ).filter { it.second.isNotBlank() }.joinToString("\n") { (k, v) -> texts[k] + ": " + v.trim() }
    }

    /** Context sections in the fixed order (see the class comment); empty parts are left out. */
    fun sections(texts: PromptTexts, ctx: AssistantContext, dataBlock: String?, zone: ZoneId = ZoneId.systemDefault()): List<ContextSection> = buildList {
        profileText(texts, ctx.profile)?.let { add(ContextSection("profile", texts[PromptKey.PROFILE_HEADER], it, droppable = false)) }
        ctx.memory?.takeIf { it.isNotBlank() }?.let { add(ContextSection("memory", texts[PromptKey.MEMORY_HEADER], it.trim(), droppable = false)) }
        if (ctx.reports.isNotEmpty()) {
            val body = ctx.reports.joinToString("\n\n") { r ->
                texts.format(PromptKey.REPORT_ITEM, Instant.ofEpochMilli(r.at).atZone(zone).format(dayTime)) + "\n" + r.response.trim()
            }
            add(ContextSection("reports", texts[PromptKey.REPORTS_HEADER], body, priority = 1))
        }
        if (ctx.summaries.isNotEmpty()) {
            val body = ctx.summaries.joinToString("\n\n") { s -> texts.format(PromptKey.SUMMARY_ITEM, s.from, s.to) + "\n" + s.text.trim() }
            add(ContextSection("summaries", texts[PromptKey.SUMMARIES_HEADER], body, priority = 0))
        }
        dataBlock?.let { add(ContextSection("data", "", it, droppable = false)) }
    }

    fun analysis(
        texts: PromptTexts,
        from: LocalDate,
        to: LocalDate,
        data: PromptData,
        exerciseName: (String) -> String,
        zone: ZoneId = ZoneId.systemDefault(),
        ctx: AssistantContext = AssistantContext(),
        budgetTokens: Int = PromptBudget.MAX_TOKENS,
    ): Request {
        val system = texts[PromptKey.ANSWER_LANGUAGE] + "\n" + texts[PromptKey.ANALYSIS_INSTRUCTION]
        val block = PromptBuilder.dataBlock(texts, from, to, data, PromptSections(), exerciseName, zone)
        val a = ContextAssembler(budgetTokens).assemble(system, sections(texts, ctx, block, zone))
        return Request(system, a.context, a.dropped)
    }

    /**
     * Chat system prompt; [dataBlock] = the user's records when "use my data" is on. Profile and memory go
     * only together with the data (the same consent).
     */
    fun chatSystem(
        texts: PromptTexts,
        dataBlock: String?,
        ctx: AssistantContext = AssistantContext(),
        zone: ZoneId = ZoneId.systemDefault(),
        budgetTokens: Int = PromptBudget.MAX_TOKENS,
    ): String = buildString {
        appendLine(texts[PromptKey.ANSWER_LANGUAGE])
        append(texts[PromptKey.CHAT_ROLE])
        if (dataBlock != null) {
            appendLine()
            appendLine()
            appendLine(texts[PromptKey.CHAT_DATA_INTRO])
            append(ContextAssembler(budgetTokens).assemble(toString(), sections(texts, ctx, dataBlock, zone)).context)
        }
    }

    /** Texts of the memory update call (aikit MemoryUpdater). */
    fun memoryTexts(texts: PromptTexts) = MemoryUpdateTexts(
        instruction = texts[PromptKey.ANSWER_LANGUAGE] + "\n" + texts[PromptKey.MEMORY_INSTRUCTION],
        currentHeader = texts[PromptKey.MEMORY_CURRENT],
        emptyMemory = texts[PromptKey.MEMORY_EMPTY],
        contextHeader = texts[PromptKey.MEMORY_CONTEXT],
        requestHeader = texts[PromptKey.MEMORY_REQUEST],
        answerHeader = texts[PromptKey.MEMORY_ANSWER],
    )

    fun summaryInstruction(texts: PromptTexts): String = texts[PromptKey.ANSWER_LANGUAGE] + "\n" + texts[PromptKey.SUMMARY_INSTRUCTION]

    /**
     * Whole calendar months before the raw window that get a summary: up to [SUMMARY_MONTHS] newest months
     * ending before [rawFrom] and not before the month of [earliest]. The partial month just before the
     * window is left out (its summary would change every day). Oldest first.
     */
    fun summaryMonths(rawFrom: LocalDate, earliest: LocalDate?): List<Pair<LocalDate, LocalDate>> {
        if (earliest == null) return emptyList()
        val first = earliest.withDayOfMonth(1)
        val months = mutableListOf<Pair<LocalDate, LocalDate>>()
        var m = rawFrom.withDayOfMonth(1).minusMonths(1)
        while (months.size < SUMMARY_MONTHS && !m.isBefore(first)) {
            months += m to m.plusMonths(1).minusDays(1)
            m = m.minusMonths(1)
        }
        return months.reversed()
    }
}
