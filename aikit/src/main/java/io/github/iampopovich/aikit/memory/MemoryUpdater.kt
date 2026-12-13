package io.github.iampopovich.aikit.memory

import io.github.iampopovich.aikit.core.ChatMessage
import io.github.iampopovich.aikit.core.ChatPrefs
import io.github.iampopovich.aikit.core.LlmGateway
import io.github.iampopovich.aikit.core.ProviderInfo
import io.github.iampopovich.aikit.core.TokenEstimate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Memory and summaries go only to a provider the user allowed to receive the app's data (the same
 * per-provider consent as the chat and the host's requests). No provider = nothing is sent.
 */
public class MemoryConsentGate(private val prefs: ChatPrefs) {
    public suspend fun allows(provider: ProviderInfo?): Boolean = provider != null && prefs.hasConsent(provider.key)
}

/**
 * The texts of an update call, all supplied by the host in its language (the kit has no words about the
 * host's domain). The model gets [instruction] as the system prompt and one user message:
 *
 * ```
 * <currentHeader>
 * <current memory, or emptyMemory>
 *
 * <contextHeader>            (only when a context is given and fits)
 * <context>
 *
 * <requestHeader>
 * <request>
 *
 * <answerHeader>
 * <answer>
 * ```
 */
public data class MemoryUpdateTexts(
    val instruction: String,
    val currentHeader: String,
    val emptyMemory: String,
    val contextHeader: String,
    val requestHeader: String,
    val answerHeader: String,
)

/** One finished exchange to update the memory from. [context] = data the answer was based on (optional). */
public data class MemoryExchange(val request: String, val answer: String, val context: String? = null)

public sealed interface MemoryUpdateResult {
    public data class Updated(val version: MemoryVersion) : MemoryUpdateResult
    /** The model returned the memory unchanged. */
    public data object Unchanged : MemoryUpdateResult
    /** Not sent: no provider or no consent. */
    public data object Skipped : MemoryUpdateResult
    /** The call failed or returned nothing; the stored memory stays as it was. */
    public data class Failed(val error: Throwable) : MemoryUpdateResult
}

/**
 * After an answer, one internal call "update the memory given this exchange"; the reply is saved verbatim as
 * the new version. Runs in the host's [scope] apart from the answer: a failure or a cancel never touches the
 * answer, and the memory stays as it was. One update at a time; a new one cancels a running one.
 */
public class MemoryUpdater(
    private val gateway: LlmGateway,
    private val store: MemoryStore,
    private val gate: MemoryConsentGate,
    private val scope: CoroutineScope,
    /** A context larger than this (estimated tokens) is left out of the update call. */
    private val contextBudget: Int = DEFAULT_CONTEXT_BUDGET,
    private val document: String = MemoryStore.MAIN,
) {
    private val _running = MutableStateFlow(false)
    public val running: StateFlow<Boolean> = _running.asStateFlow()
    private val _last = MutableStateFlow<MemoryUpdateResult?>(null)
    /** Result of the last finished update (for a status line; never an error dialog). */
    public val last: StateFlow<MemoryUpdateResult?> = _last.asStateFlow()
    private var job: Job? = null

    /** Starts an update in the background and returns at once. */
    public fun launch(exchange: MemoryExchange, texts: MemoryUpdateTexts): Job {
        job?.cancel()
        return scope.launch {
            _running.value = true
            try {
                _last.value = update(exchange, texts)
            } finally {
                _running.value = false
            }
        }.also { job = it }
    }

    public fun cancel() {
        job?.cancel()
    }

    /** The update itself; never throws except on cancellation. */
    public suspend fun update(exchange: MemoryExchange, texts: MemoryUpdateTexts): MemoryUpdateResult {
        return try {
            if (!gate.allows(gateway.provider())) return MemoryUpdateResult.Skipped
            val current = store.current(document)?.text
            val user = userMessage(current, exchange, texts, contextBudget)
            val reply = StringBuilder()
            gateway.stream(texts.instruction, listOf(ChatMessage(ChatMessage.Role.USER, user))).collect { reply.append(it) }
            val text = reply.toString().trim()
            if (text.isEmpty()) return MemoryUpdateResult.Failed(IllegalStateException("empty memory reply"))
            store.save(text, MemoryVersion.Source.UPDATE, document)?.let { MemoryUpdateResult.Updated(it) } ?: MemoryUpdateResult.Unchanged
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            MemoryUpdateResult.Failed(e)
        }
    }

    public companion object {
        public const val DEFAULT_CONTEXT_BUDGET: Int = 16_000

        /** The user message of an update call (see [MemoryUpdateTexts]). */
        public fun userMessage(current: String?, exchange: MemoryExchange, texts: MemoryUpdateTexts, contextBudget: Int = DEFAULT_CONTEXT_BUDGET): String =
            buildString {
                appendLine(texts.currentHeader)
                appendLine(current?.takeIf { it.isNotBlank() } ?: texts.emptyMemory)
                val context = exchange.context?.takeIf { it.isNotBlank() && TokenEstimate.of(it) <= contextBudget }
                if (context != null) {
                    appendLine()
                    appendLine(texts.contextHeader)
                    appendLine(context.trimEnd())
                }
                appendLine()
                appendLine(texts.requestHeader)
                appendLine(exchange.request.trimEnd())
                appendLine()
                appendLine(texts.answerHeader)
                append(exchange.answer.trimEnd())
            }
    }
}
