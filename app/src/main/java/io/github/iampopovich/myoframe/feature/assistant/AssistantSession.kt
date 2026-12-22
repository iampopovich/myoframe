package io.github.iampopovich.myoframe.feature.assistant

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.aikit.agent.Agent
import io.github.iampopovich.aikit.core.AiKit
import io.github.iampopovich.aikit.core.ChatMessage
import io.github.iampopovich.aikit.core.LlmException
import io.github.iampopovich.aikit.core.LlmGateway
import io.github.iampopovich.aikit.core.LlmProblem
import io.github.iampopovich.aikit.core.LlmProviderKind
import io.github.iampopovich.aikit.core.ProviderInfo
import io.github.iampopovich.aikit.core.TokenEstimate
import io.github.iampopovich.aikit.memory.MemoryStore
import io.github.iampopovich.myoframe.wellbeing.AssistantContext
import io.github.iampopovich.myoframe.wellbeing.PromptKey
import io.github.iampopovich.myoframe.wellbeing.data.ProfileRepository
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.di.ApplicationScope
import io.github.iampopovich.myoframe.settings.AppLanguage
import io.github.iampopovich.myoframe.settings.promptTexts
import io.github.iampopovich.myoframe.wellbeing.AnalysisPeriod
import io.github.iampopovich.myoframe.wellbeing.AssistantPrompts
import io.github.iampopovich.myoframe.wellbeing.Coverage
import io.github.iampopovich.myoframe.wellbeing.DayRange
import io.github.iampopovich.myoframe.wellbeing.PeriodLabels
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

/**
 * Reads the raw records of a period and formats them for the LLM (nothing computed). Periods are in one unit
 * each ([AnalysisPeriod]): a day period is exactly N days, a month period runs from the same date N months ago.
 */
@Singleton
class AssistantData @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repo: WellbeingRepository,
    private val profiles: ProfileRepository,
    private val kit: AiKit,
    private val index: LibraryIndex,
) {
    /** Prompt texts in the current app language (read on every request: the language may change). */
    fun texts(): PromptTexts = promptTexts(context)

    /** Exercise names in the prompt language when the catalog has them, else English. */
    suspend fun exerciseNames(): (String) -> String {
        val lang = Locale.forLanguageTag(AppLanguage.uiTag(context)).language
        val names = index.get().exercises.associate { it.id to (it.name[lang] ?: it.name["en"]) }
        return { id -> names[id] ?: id }
    }

    /** The whole context of the model in use when it is small, null = plenty. */
    private suspend fun contextTokens(): Int? = kit.engine.limits().contextTokens

    suspend fun records(range: DayRange, zone: ZoneId = ZoneId.systemDefault()) = repo.between(range.from, range.to, zone)

    /** Records for a chat question: the last 30 days, or fewer when they do not fit. */
    suspend fun chatRecords(): AssistantPrompts.ChatRecords {
        val texts = texts()
        val today = LocalDate.now()
        val names = exerciseNames()
        val contextTokens = contextTokens()
        return withContext(Dispatchers.Default) {
            AssistantPrompts.chatRecords(texts, PromptBudget.recordTokens(contextTokens)) { days ->
                AssistantPrompts.chatDataBlock(texts, days, today, records(AnalysisPeriod.Days(days).range(today)), names)
            }
        }
    }

    /** The athlete profile for a chat question; null when nothing is filled. */
    suspend fun profileText(): String? = AssistantPrompts.profileText(texts(), profiles.get())

    /** Profile and everything the assistant noted, for the analysis. */
    private suspend fun context(): AssistantContext {
        val notes = listOfNotNull(kit.memory.current(MemoryStore.USER)?.text, kit.memory.current()?.text)
        return AssistantContext(profiles.get().takeUnless { it.isEmpty() }, notes.joinToString("\n").ifBlank { null })
    }

    /**
     * The analysis request for [period]. [Prepared.coverage] tells whether it may be sent: no record in the
     * period, or the user's records start after its first day = "not enough data", nothing is sent.
     */
    suspend fun analysis(period: AnalysisPeriod): Prepared {
        val range = period.range(LocalDate.now())
        val earliest = repo.earliestDay()
        val ctx = context().copy(reports = repo.latestReports(AssistantPrompts.PREVIOUS_REPORTS))
        val texts = texts()
        val names = exerciseNames()
        val contextTokens = contextTokens()
        val budget = PromptBudget.maxTokens(contextTokens)
        return withContext(Dispatchers.Default) {
            val records = records(range)
            val coverage = Coverage.of(range, earliest, !records.isEmpty())
            Prepared(AssistantPrompts.analysis(texts, period, range, records, names, ctx = ctx, budgetTokens = budget, small = contextTokens != null), coverage, period, range, budget)
        }
    }

    data class Prepared(val request: AssistantPrompts.Request, val coverage: Coverage, val period: AnalysisPeriod, val range: DayRange, val maxTokens: Int) {
        val tokens: Int get() = TokenEstimate.of(request.fullText)
        val fits: Boolean get() = tokens <= maxTokens
    }
}

/** The request is larger than [max] ([PromptBudget.maxTokens]): send the shorter [fit] (same unit) instead, or cancel. */
data class TooLarge(val period: AnalysisPeriod, val tokens: Int, val max: Int, val fit: AnalysisPeriod?)

data class AnalysisState(
    val period: AnalysisPeriod = AnalysisPeriod.Days(30),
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
    /** The records start after the first day of the chosen period (this day): nothing was sent. */
    val notEnoughSince: LocalDate? = null,
    /** Size warning shown before a very large request is sent. */
    val tooLarge: TooLarge? = null,
)

/**
 * One-tap "Analysis from the assistant". Lives for the whole process, so a running analysis survives tab
 * switches. The request is built internally and never shown; the finished answer is saved as an LlmReport
 * together with the request. Stop cancels the call; a stopped analysis is not saved or restarted.
 * A period without records, or one the records do not fully cover (they start after its first day), sends
 * nothing ("not enough data"); a request above [PromptBudget.maxTokens] asks first.
 */
@Singleton
class AssistantSession @Inject constructor(
    @ApplicationContext private val context: Context,
    private val kit: AiKit,
    private val gateway: LlmGateway,
    private val data: AssistantData,
    private val repo: WellbeingRepository,
    private val agent: Agent,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(AnalysisState())
    val state: StateFlow<AnalysisState> = _state.asStateFlow()
    private var job: Job? = null
    private var generation = 0

    fun setPeriod(period: AnalysisPeriod) {
        if (!_state.value.running) _state.update { it.copy(period = period, empty = false, notEnoughSince = null) }
    }

    fun start() {
        if (_state.value.running) return
        scope.launch {
            val provider = gateway.provider()
            if (provider == null) {
                _state.update { it.copy(error = LlmException(LlmProblem.NotConfigured), text = "", stopped = false, savedId = null, empty = false, notEnoughSince = null) }
                return@launch
            }
            // Nothing recorded in the period, or the records start after its first day: no request at all (and
            // no consent question). The period is never stretched or shrunk to fit the data.
            when (val c = data.analysis(_state.value.period).coverage) {
                Coverage.Empty -> {
                    _state.update { it.copy(empty = true, notEnoughSince = null, error = null, text = "", stopped = false, savedId = null) }
                    return@launch
                }
                is Coverage.NotEnough -> {
                    _state.update { it.copy(notEnoughSince = c.earliest, empty = false, error = null, text = "", stopped = false, savedId = null) }
                    return@launch
                }
                Coverage.Ok -> Unit
            }
            if (!provider.onDevice && !kit.chatPrefs.hasConsent(provider.key)) {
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
    private suspend fun checkSize(provider: ProviderInfo, again: Boolean = false) {
        val period = _state.value.period
        val prepared = data.analysis(period)
        if (prepared.fits) {
            run(provider, period, again)
            return
        }
        // A shorter period of the SAME unit: fewer days for a day period, fewer months for a month period.
        val fit: AnalysisPeriod? = when (period) {
            is AnalysisPeriod.Days -> PromptBudget.fitDays(period.days, prepared.maxTokens) { d -> data.analysis(AnalysisPeriod.Days(d)).tokens }?.let { AnalysisPeriod.Days(it) }
            is AnalysisPeriod.Months -> period.shorter().firstOrNull { data.analysis(it).fits }
        }
        _state.update { it.copy(tooLarge = TooLarge(period, prepared.tokens, prepared.maxTokens, fit), empty = false, notEnoughSince = null, error = null, text = "", savedId = null, stopped = false) }
    }

    /** "Send the last N days / months instead" of the size warning. */
    fun sendShorter() {
        val fit = _state.value.tooLarge?.fit ?: return
        _state.update { it.copy(tooLarge = null) }
        scope.launch { gateway.provider()?.let { run(it, fit) } }
    }

    fun cancelLarge() = _state.update { it.copy(tooLarge = null) }

    /** [again] = the model has just refused the request as too long and now knows its real limit. */
    private fun run(provider: ProviderInfo, period: AnalysisPeriod, again: Boolean = false) {
        val gen = ++generation
        _state.update { it.copy(running = true, text = "", error = null, stopped = false, savedId = null, empty = false, notEnoughSince = null, tooLarge = null) }
        job = scope.launch {
            try {
                val prepared = data.analysis(period)
                val request = prepared.request
                val answer = StringBuilder()
                gateway.stream(request.system, listOf(ChatMessage(ChatMessage.Role.USER, request.user))).collect { delta ->
                    answer.append(delta)
                    if (gen == generation) _state.update { it.copy(text = answer.toString()) }
                }
                if (answer.isBlank()) throw LlmException(LlmProblem.Other("empty answer"))
                val id = repo.saveReport(providerLabel(provider), request.fullText, answer.toString())
                if (gen == generation) _state.update { it.copy(running = false, savedId = id) }
                // The assistant notes what it learned, in the background: its failure never touches the saved report.
                val asked = data.texts().let { it.format(PromptKey.MEMORY_ANALYSIS_REQUEST, PeriodLabels.of(it, prepared.period, prepared.range)) }
                agent.startReview(listOf(ChatMessage(ChatMessage.Role.USER, asked), ChatMessage(ChatMessage.Role.ASSISTANT, answer.toString())))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen != generation) return@launch
                _state.update { it.copy(running = false) }
                if (!again && (e as? LlmException)?.problem is LlmProblem.TooLong) checkSize(provider, again = true) else _state.update { it.copy(error = e) }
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
        if (!_state.value.running) _state.update { AnalysisState(period = it.period) }
    }

    /** "OpenRouter · openai/gpt-4.1-mini": what the history shows for a report. */
    private fun providerLabel(p: ProviderInfo): String {
        val title = when {
            p.onDevice -> context.getString(io.github.iampopovich.aikit.R.string.aikit_local_provider)
            p.key == LlmProviderKind.OTHER.name -> context.getString(io.github.iampopovich.aikit.R.string.aikit_provider_other)
            else -> p.title
        }
        return "$title · ${p.model}"
    }
}
