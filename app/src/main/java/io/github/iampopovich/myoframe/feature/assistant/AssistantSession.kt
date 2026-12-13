package io.github.iampopovich.myoframe.feature.assistant

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.aikit.core.AiKit
import io.github.iampopovich.aikit.core.ChatMessage
import io.github.iampopovich.aikit.core.LlmException
import io.github.iampopovich.aikit.core.LlmGateway
import io.github.iampopovich.aikit.core.LlmProblem
import io.github.iampopovich.aikit.core.LlmProviderKind
import io.github.iampopovich.aikit.core.ProviderInfo
import io.github.iampopovich.aikit.core.TokenEstimate
import io.github.iampopovich.aikit.memory.MemoryExchange
import io.github.iampopovich.aikit.memory.MemoryUpdater
import io.github.iampopovich.aikit.memory.PeriodSummarizer
import io.github.iampopovich.myoframe.wellbeing.AssistantContext
import io.github.iampopovich.myoframe.wellbeing.PromptKey
import io.github.iampopovich.myoframe.wellbeing.data.ProfileRepository
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.di.ApplicationScope
import io.github.iampopovich.myoframe.settings.AppLanguage
import io.github.iampopovich.myoframe.settings.promptTexts
import io.github.iampopovich.myoframe.wellbeing.AssistantPrompts
import io.github.iampopovich.myoframe.wellbeing.PromptBudget
import io.github.iampopovich.myoframe.wellbeing.PromptBuilder
import io.github.iampopovich.myoframe.wellbeing.PromptSections
import io.github.iampopovich.myoframe.wellbeing.PromptTexts
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Reads the raw records of the last N days and formats them for the LLM (nothing computed). */
@Singleton
class AssistantData @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repo: WellbeingRepository,
    private val profiles: ProfileRepository,
    private val kit: AiKit,
    private val index: LibraryIndex,
) {
    data class Period(val from: LocalDate, val to: LocalDate)

    /** The last [days] days up to and including today: later-dated records are not part of it. */
    fun period(days: Int, today: LocalDate = LocalDate.now()) = Period(today.minusDays(days.toLong() - 1), today)

    /** Prompt texts in the current app language (read on every request: the language may change). */
    fun texts(): PromptTexts = promptTexts(context)

    /** Exercise names in the prompt language when the catalog has them, else English. */
    suspend fun exerciseNames(): (String) -> String {
        val lang = Locale.forLanguageTag(AppLanguage.uiTag(context)).language
        val names = index.get().exercises.associate { it.id to (it.name[lang] ?: it.name["en"]) }
        return { id -> names[id] ?: id }
    }

    suspend fun records(period: Period, zone: ZoneId = ZoneId.systemDefault()) = repo.between(period.from, period.to, zone)

    suspend fun dataBlock(days: Int, texts: PromptTexts = texts()): String = withContext(Dispatchers.Default) {
        val p = period(days)
        PromptBuilder.dataBlock(texts, p.from, p.to, records(p), PromptSections(), exerciseNames())
    }

    /**
     * Profile + memory (+ the last analyses and the stored summaries of the months before the raw window for an
     * analysis). Read as stored; the summaries are only those already written ([ensureSummaries]).
     */
    suspend fun assistantContext(forAnalysis: Boolean): AssistantContext {
        val profile = profiles.get().takeUnless { it.isEmpty() }
        val memory = kit.memory.current()?.text
        if (!forAnalysis) return AssistantContext(profile, memory)
        val months = summaryMonths().map { monthKey(it.first) }.toSet()
        return AssistantContext(
            profile = profile,
            memory = memory,
            reports = repo.latestReports(AssistantPrompts.PREVIOUS_REPORTS),
            summaries = kit.summaries.list().filter { it.key in months },
        )
    }

    private suspend fun summaryMonths() = AssistantPrompts.summaryMonths(period(AssistantPrompts.RAW_WINDOW_DAYS).from, repo.earliestDay())

    /**
     * Writes the missing summaries of the months before the raw window (lazily, one LLM call per month; a stored
     * summary of an unchanged month is reused). Months without records get none.
     */
    suspend fun ensureSummaries(summarizer: PeriodSummarizer) {
        val texts = texts()
        val names = exerciseNames()
        for ((from, to) in summaryMonths()) {
            val records = records(Period(from, to))
            if (records.isEmpty()) continue
            val chunk = withContext(Dispatchers.Default) { PromptBuilder.dataBlock(texts, from, to, records, PromptSections(), names) }
            summarizer.summary(monthKey(from), from.toString(), to.toString(), chunk, AssistantPrompts.summaryInstruction(texts))
        }
    }

    private fun monthKey(d: LocalDate) = "%04d-%02d".format(Locale.ROOT, d.year, d.monthValue)

    /** The analysis request for the last [days] days; [Prepared.empty] = no record at all (nothing to send). */
    suspend fun analysis(days: Int): Prepared {
        val ctx = assistantContext(forAnalysis = true)
        val texts = texts()
        val names = exerciseNames()
        return withContext(Dispatchers.Default) {
            val p = period(days)
            val records = records(p)
            Prepared(AssistantPrompts.analysis(texts, p.from, p.to, records, names, ctx = ctx), records.isEmpty(), p)
        }
    }

    data class Prepared(val request: AssistantPrompts.Request, val empty: Boolean, val period: Period) {
        val tokens: Int get() = TokenEstimate.of(request.fullText)
    }
}

/** The request is larger than [PromptBudget.MAX_TOKENS]: send [fitDays] days instead, or cancel. */
data class TooLarge(val days: Int, val tokens: Int, val fitDays: Int?)

data class AnalysisState(
    val days: Int = 30,
    val running: Boolean = false,
    /** Answer so far (Markdown). */
    val text: String = "",
    val error: Throwable? = null,
    val stopped: Boolean = false,
    /** Id of the report the finished answer was saved as. */
    val savedId: Long? = null,
    /** Consent dialog to show before the data first goes to this provider. */
    val consent: ProviderInfo? = null,
    /** No records in the chosen period: nothing was sent. */
    val empty: Boolean = false,
    /** Size warning shown before a very large request is sent. */
    val tooLarge: TooLarge? = null,
)

/**
 * One-tap "Analysis from the assistant". Lives for the whole process, so a running analysis survives tab
 * switches. The request is built internally and never shown; the finished answer is saved as an LlmReport
 * together with the request. Stop cancels the call; a stopped analysis is not saved or restarted.
 * A period without records sends nothing; a request above [PromptBudget.MAX_TOKENS] asks first.
 */
@Singleton
class AssistantSession @Inject constructor(
    @ApplicationContext private val context: Context,
    private val kit: AiKit,
    private val gateway: LlmGateway,
    private val data: AssistantData,
    private val repo: WellbeingRepository,
    private val memory: MemoryUpdater,
    private val summarizer: PeriodSummarizer,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(AnalysisState())
    val state: StateFlow<AnalysisState> = _state.asStateFlow()
    private var job: Job? = null
    private var generation = 0

    fun setDays(days: Int) {
        if (!_state.value.running) _state.update { it.copy(days = days, empty = false) }
    }

    fun start() {
        if (_state.value.running) return
        scope.launch {
            val provider = gateway.provider()
            if (provider == null) {
                _state.update { it.copy(error = LlmException(LlmProblem.NotConfigured), text = "", stopped = false, savedId = null, empty = false) }
                return@launch
            }
            // Nothing recorded in the period: no request at all (and no consent question).
            if (data.analysis(_state.value.days).empty) {
                _state.update { it.copy(empty = true, error = null, text = "", stopped = false, savedId = null) }
                return@launch
            }
            if (!kit.chatPrefs.hasConsent(provider.key)) {
                _state.update { it.copy(consent = provider) }
                return@launch
            }
            checkSize(provider)
        }
    }

    fun acceptConsent() {
        val provider = _state.value.consent ?: return
        _state.update { it.copy(consent = null) }
        scope.launch {
            kit.chatPrefs.grantConsent(provider.key)
            checkSize(provider)
        }
    }

    fun cancelConsent() = _state.update { it.copy(consent = null) }

    /** Sends at once when the request fits the budget, else shows the size warning. */
    private suspend fun checkSize(provider: ProviderInfo) {
        val days = _state.value.days
        val prepared = data.analysis(days)
        if (prepared.tokens <= PromptBudget.MAX_TOKENS) {
            run(provider, days)
            return
        }
        val fit = PromptBudget.fitDays(days) { d -> data.analysis(d).tokens }
        _state.update { it.copy(tooLarge = TooLarge(days, prepared.tokens, fit), empty = false, error = null, text = "", savedId = null, stopped = false) }
    }

    /** "Send the last N days instead" of the size warning. */
    fun sendShorter() {
        val fit = _state.value.tooLarge?.fitDays ?: return
        _state.update { it.copy(tooLarge = null) }
        scope.launch { gateway.provider()?.let { run(it, fit) } }
    }

    fun cancelLarge() = _state.update { it.copy(tooLarge = null) }

    private fun run(provider: ProviderInfo, days: Int) {
        val gen = ++generation
        _state.update { it.copy(running = true, text = "", error = null, stopped = false, savedId = null, empty = false, tooLarge = null) }
        job = scope.launch {
            try {
                // Summaries of older months are written first (lazily, only the missing ones; Stop cancels them).
                data.ensureSummaries(summarizer)
                val prepared = data.analysis(days)
                val request = prepared.request
                val answer = StringBuilder()
                gateway.stream(request.system, listOf(ChatMessage(ChatMessage.Role.USER, request.user))).collect { delta ->
                    answer.append(delta)
                    if (gen == generation) _state.update { it.copy(text = answer.toString()) }
                }
                if (answer.isBlank()) throw LlmException(LlmProblem.Other("empty answer"))
                val id = repo.saveReport(providerLabel(provider), request.fullText, answer.toString())
                if (gen == generation) _state.update { it.copy(running = false, savedId = id) }
                // One memory update per analysis, in the background: its failure never touches the saved report.
                val texts = data.texts()
                val p = prepared.period
                memory.launch(
                    MemoryExchange(
                        request = texts.format(PromptKey.MEMORY_ANALYSIS_REQUEST, p.from, p.to),
                        answer = answer.toString(),
                        context = data.dataBlock(days, texts),
                    ),
                    AssistantPrompts.memoryTexts(texts),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == generation) _state.update { it.copy(running = false, error = e) }
            }
        }
    }

    /** Stop the request; the partial answer stays on screen, marked as stopped, and is not saved. */
    fun stop() {
        if (!_state.value.running) return
        generation++
        job?.cancel()
        _state.update { it.copy(running = false, stopped = true) }
    }

    /** Hide the last answer/error panel. */
    fun dismiss() {
        if (!_state.value.running) _state.update { AnalysisState(days = it.days) }
    }

    /** "OpenRouter · openai/gpt-4.1-mini": what the history shows for a report. */
    private fun providerLabel(p: ProviderInfo): String {
        val title = if (p.key == LlmProviderKind.OTHER.name) context.getString(io.github.iampopovich.aikit.R.string.aikit_provider_other) else p.title
        return "$title · ${p.model}"
    }
}
