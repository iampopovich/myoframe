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
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.di.ApplicationScope
import io.github.iampopovich.myoframe.wellbeing.AssistantPrompts
import io.github.iampopovich.myoframe.wellbeing.PromptBuilder
import io.github.iampopovich.myoframe.wellbeing.PromptSections
import io.github.iampopovich.myoframe.wellbeing.PromptTexts
import io.github.iampopovich.myoframe.settings.AppLanguage
import io.github.iampopovich.myoframe.settings.promptTexts
import java.util.Locale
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
import javax.inject.Inject
import javax.inject.Singleton

/** Reads the raw records of the last N days and formats them for the LLM (nothing computed). */
@Singleton
class AssistantData @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val repo: WellbeingRepository,
    private val index: LibraryIndex,
) {
    data class Period(val from: LocalDate, val to: LocalDate)

    fun period(days: Int, today: LocalDate = LocalDate.now()) = Period(today.minusDays(days.toLong() - 1), today)

    /** Prompt texts in the current app language (read on every request: the language may change). */
    fun texts(): PromptTexts = promptTexts(context)

    /** Exercise names in the prompt language when the catalog has them, else English. */
    suspend fun exerciseNames(): (String) -> String {
        val lang = Locale.forLanguageTag(AppLanguage.uiTag(context)).language
        val names = index.get().exercises.associate { it.id to (it.name[lang] ?: it.name["en"]) }
        return { id -> names[id] ?: id }
    }

    suspend fun records(period: Period, zone: ZoneId = ZoneId.systemDefault()) =
        repo.since(period.from.atStartOfDay(zone).toInstant().toEpochMilli())

    suspend fun dataBlock(days: Int, texts: PromptTexts = texts()): String = withContext(Dispatchers.Default) {
        val p = period(days)
        PromptBuilder.dataBlock(texts, p.from, p.to, records(p), PromptSections(), exerciseNames())
    }

    suspend fun analysis(days: Int): AssistantPrompts.Request = withContext(Dispatchers.Default) {
        val p = period(days)
        AssistantPrompts.analysis(texts(), p.from, p.to, records(p), exerciseNames())
    }
}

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
)

/**
 * One-tap "Analysis from the assistant". Lives for the whole process, so a running analysis survives tab
 * switches. The request is built internally and never shown; the finished answer is saved as an LlmReport
 * together with the request. Stop cancels the call; a stopped analysis is not saved or restarted.
 */
@Singleton
class AssistantSession @Inject constructor(
    @ApplicationContext private val context: Context,
    private val kit: AiKit,
    private val gateway: LlmGateway,
    private val data: AssistantData,
    private val repo: WellbeingRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(AnalysisState())
    val state: StateFlow<AnalysisState> = _state.asStateFlow()
    private var job: Job? = null
    private var generation = 0

    fun setDays(days: Int) {
        if (!_state.value.running) _state.update { it.copy(days = days) }
    }

    fun start() {
        if (_state.value.running) return
        scope.launch {
            val provider = gateway.provider()
            if (provider == null) {
                _state.update { it.copy(error = LlmException(LlmProblem.NotConfigured), text = "", stopped = false, savedId = null) }
                return@launch
            }
            if (!kit.chatPrefs.hasConsent(provider.key)) {
                _state.update { it.copy(consent = provider) }
                return@launch
            }
            run(provider)
        }
    }

    fun acceptConsent() {
        val provider = _state.value.consent ?: return
        _state.update { it.copy(consent = null) }
        scope.launch {
            kit.chatPrefs.grantConsent(provider.key)
            run(provider)
        }
    }

    fun cancelConsent() = _state.update { it.copy(consent = null) }

    private fun run(provider: ProviderInfo) {
        val gen = ++generation
        val days = _state.value.days
        _state.update { it.copy(running = true, text = "", error = null, stopped = false, savedId = null) }
        job = scope.launch {
            try {
                val request = data.analysis(days)
                val answer = StringBuilder()
                gateway.stream(request.system, listOf(ChatMessage(ChatMessage.Role.USER, request.user))).collect { delta ->
                    answer.append(delta)
                    if (gen == generation) _state.update { it.copy(text = answer.toString()) }
                }
                if (answer.isBlank()) throw LlmException(LlmProblem.Other("empty answer"))
                val id = repo.saveReport(providerLabel(provider), request.fullText, answer.toString())
                if (gen == generation) _state.update { it.copy(running = false, savedId = id) }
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
