package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.aikit.core.TokenEstimate
import io.github.iampopovich.aikit.memory.ContextAssembler
import io.github.iampopovich.aikit.memory.ContextSection
import io.github.iampopovich.myoframe.wellbeing.data.AthleteProfileEntity
import io.github.iampopovich.myoframe.wellbeing.data.LlmReportEntity
import io.github.iampopovich.myoframe.wellbeing.data.PromptData
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * What goes with a request besides the raw records (v0.18): the profile the user typed, the assistant's
 * memory and its previous analyses. All texts go in exactly as stored.
 */
data class AssistantContext(
    val profile: AthleteProfileEntity? = null,
    val memory: String? = null,
    /** Newest first. */
    val reports: List<LlmReportEntity> = emptyList(),
)

/**
 * LLM requests of the Assistant tab, built from [PromptTexts] in the app language (an RU user gets an
 * RU prompt and an RU answer). Internal only: the user never sees or edits a prompt (Alex, 13.12.2026).
 * The app computes nothing about the data; all analysis and advice come from the model.
 *
 * Order of the context: profile, memory, previous analyses (analysis only), raw records of the period. Over
 * [PromptBudget.MAX_TOKENS] the previous analyses go first ([ContextAssembler]); profile, memory and the records
 * always stay (the size warning offers a shorter period of the same unit).
 *
 * Periods (Alex, 13.12.2026): a day period is exactly N days, a month period runs from the same date N calendar
 * months ago to today; never converted into each other ([AnalysisPeriod]). There are no summaries of older
 * records (v0.18.1): older knowledge comes only from the assistant memory and the last [PREVIOUS_REPORTS]
 * analyses. The chat is day-based (last [CHAT_DATA_DAYS] days).
 */
object AssistantPrompts {
    /** Period of records the chat gets with "use my data". */
    const val CHAT_DATA_DAYS = 30

    /** The rest of [PromptBudget.MAX_TOKENS] is for instructions, profile, notes and the dialog. */
    const val CHAT_RECORDS_TOKENS = 38_000

    /** Previous analyses attached to a new one. */
    const val PREVIOUS_REPORTS = 3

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

    /** Context sections in the fixed order (see the class comment); empty parts are left out. [small] = the model has little room, so the notes may be dropped after the reports. */
    fun sections(texts: PromptTexts, ctx: AssistantContext, dataBlock: String?, zone: ZoneId = ZoneId.systemDefault(), small: Boolean = false): List<ContextSection> = buildList {
        profileText(texts, ctx.profile)?.let { add(ContextSection("profile", texts[PromptKey.PROFILE_HEADER], it, droppable = false)) }
        ctx.memory?.takeIf { it.isNotBlank() }?.let { add(ContextSection("memory", texts[PromptKey.MEMORY_HEADER], it.trim(), priority = 2, droppable = small)) }
        if (ctx.reports.isNotEmpty()) {
            val body = ctx.reports.joinToString("\n\n") { r ->
                texts.format(PromptKey.REPORT_ITEM, Instant.ofEpochMilli(r.at).atZone(zone).format(dayTime)) + "\n" + r.response.trim()
            }
            add(ContextSection("reports", texts[PromptKey.REPORTS_HEADER], body, priority = 1))
        }
        dataBlock?.let { add(ContextSection("data", "", it, droppable = false)) }
    }

    /**
     * The analysis request for [period] = [range] (see [AnalysisPeriod.range]); the data block names the period in
     * its own unit ([PeriodLabels]).
     */
    fun analysis(
        texts: PromptTexts,
        period: AnalysisPeriod,
        range: DayRange,
        data: PromptData,
        exerciseName: (String) -> String,
        zone: ZoneId = ZoneId.systemDefault(),
        ctx: AssistantContext = AssistantContext(),
        budgetTokens: Int = PromptBudget.MAX_TOKENS,
        /** A model on the phone: the notes may be dropped too. */
        small: Boolean = false,
    ): Request {
        val system = texts[PromptKey.ANSWER_LANGUAGE] + "\n" + texts[PromptKey.ANALYSIS_INSTRUCTION]
        val block = PromptBuilder.dataBlock(texts, range.from, range.to, data, PromptSections(), exerciseName, zone, PeriodLabels.of(texts, period, range))
        val a = ContextAssembler(budgetTokens).assemble(system, sections(texts, ctx, block, zone, small = small))
        return Request(system, a.context, a.dropped)
    }

    /**
     * Records for a chat question: the last [CHAT_DATA_DAYS] days when they fit [budgetTokens], else the longest
     * last-N-days period that fits (said in the text), else none. [block] renders the last N days.
     */
    suspend fun chatRecords(texts: PromptTexts, budgetTokens: Int = CHAT_RECORDS_TOKENS, block: suspend (days: Int) -> String): ChatRecords {
        suspend fun text(days: Int) = buildString {
            appendLine(texts[PromptKey.CHAT_DATA_INTRO])
            if (days < CHAT_DATA_DAYS) appendLine(texts.format(PromptKey.CHAT_DATA_TRIMMED, days, CHAT_DATA_DAYS))
            append(block(days))
        }
        val full = text(CHAT_DATA_DAYS)
        if (TokenEstimate.of(full) <= budgetTokens) return ChatRecords(full, CHAT_DATA_DAYS)
        val fit = PromptBudget.fitDays(CHAT_DATA_DAYS, budgetTokens) { TokenEstimate.of(text(it)) }
            ?: return ChatRecords(texts.format(PromptKey.CHAT_DATA_TRIMMED, 0, CHAT_DATA_DAYS), 0)
        return ChatRecords(text(fit), fit)
    }

    /** [days] = days of records sent; fewer than [CHAT_DATA_DAYS] = trimmed to fit (0 = none fit). */
    data class ChatRecords(val text: String, val days: Int) {
        val trimmed: Boolean get() = days < CHAT_DATA_DAYS
    }

    /** Data block of the chat: the last [days] days, named as a day period. */
    fun chatDataBlock(texts: PromptTexts, days: Int, today: LocalDate, data: PromptData, exerciseName: (String) -> String, zone: ZoneId = ZoneId.systemDefault()): String {
        val range = AnalysisPeriod.Days(days).range(today)
        return PromptBuilder.dataBlock(texts, range.from, range.to, data, PromptSections(), exerciseName, zone, PeriodLabels.days(texts, days, range))
    }
}
