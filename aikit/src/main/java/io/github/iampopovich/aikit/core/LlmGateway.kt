package io.github.iampopovich.aikit.core

import kotlinx.coroutines.flow.Flow

public data class ChatMessage(val role: Role, val text: String) {
    public enum class Role { USER, ASSISTANT }
}

/** A chat answer event: a chunk of text or a waiting status. The UI turns statuses into localized text. */
public sealed interface ChatEvent {
    public data class Text(val delta: String) : ChatEvent
    public data class Status(val key: ChatStatus) : ChatEvent

    /** A short host note about this answer (already in the app language), e.g. that the data were trimmed. */
    public data class Note(val text: String) : ChatEvent
}

public sealed interface ChatStatus {
    /** The host app is collecting its data for the model. */
    public data object CollectingData : ChatStatus
}

/**
 * Where data goes, for the consent dialog (never the key). [key] identifies the provider for consent,
 * [title] and [model] are shown to the user.
 */
public data class ProviderInfo(val key: String, val title: String, val model: String)

/** What the host app decides for one chat turn: the system prompt (first line = answer language). */
public fun interface TurnPlanner {
    public suspend fun plan(input: TurnInput): TurnPlan

    public companion object {
        /** One system prompt per language tag, without host data. */
        public fun plain(system: (languageTag: String) -> String): TurnPlanner =
            TurnPlanner { input -> TurnPlan.Direct(system(input.languageTag)) }
    }
}

public data class TurnInput(
    val userText: String,
    /** The user's "use my data" toggle. */
    val useContext: Boolean,
    /** BCP-47 tag of the app language at the moment of the question. */
    val languageTag: String,
)

public sealed interface TurnPlan {
    /**
     * One streamed answer with this system prompt and the saved dialog as history. [note] = a short text the
     * chat shows with this answer (host-localized), e.g. "Used the last 21 days of records"; null = none.
     */
    public data class Direct(val system: String, val note: String? = null) : TurnPlan
}

public interface LlmGateway {
    /** One-shot streamed completion without saved history. Errors are [LlmException] with a typed [LlmProblem]. */
    public fun stream(system: String, history: List<ChatMessage>): Flow<String>

    /**
     * Dialog turn: the saved history of [conversationId] goes along, the answer streams as [ChatEvent.Text],
     * the question and the answer are saved afterwards (a stopped answer is saved as far as it got).
     */
    public fun chat(conversationId: String, userText: String, useContext: Boolean): Flow<ChatEvent>

    /** Saved dialog; survives an app restart. */
    public suspend fun history(conversationId: String): List<ChatMessage>

    /** "New chat": the old dialog is deleted. */
    public suspend fun deleteConversation(conversationId: String)

    /** Current provider; null = AI is not configured. */
    public suspend fun provider(): ProviderInfo?
}

/** Why an AI request failed; the UI maps each case to a text in the app language. */
public sealed interface LlmProblem {
    public data object NotConfigured : LlmProblem
    public data object KeyMissing : LlmProblem
    public data object UrlMissing : LlmProblem
    public data class InvalidUrl(val problem: UrlProblem) : LlmProblem
    /** HTTP 401: wrong or revoked key. */
    public data object Unauthorized : LlmProblem
    /** HTTP 403: no rights for the key or the provider blocks this network/region. */
    public data object Forbidden : LlmProblem
    /** HTTP 402: no funds on the provider account. */
    public data object PaymentRequired : LlmProblem
    /** HTTP 404: model or address not found. */
    public data object NotFound : LlmProblem
    /** HTTP 429. */
    public data object RateLimited : LlmProblem
    /** HTTP 5xx. */
    public data class ServerDown(val status: Int) : LlmProblem
    /** Any other HTTP status. */
    public data class Rejected(val status: Int) : LlmProblem
    /** No connection to the AI server. */
    public data object Network : LlmProblem
    /** Anything else; [detail] is a technical message. */
    public data class Other(val detail: String) : LlmProblem
}

/**
 * AI error: a typed [problem] for the UI and [serverDetail], the provider's own reason (already stripped
 * of the key). The message is an English technical text for logs, never shown as is.
 */
public class LlmException(
    public val problem: LlmProblem,
    public val serverDetail: String? = null,
    cause: Throwable? = null,
) : Exception(technical(problem, serverDetail), cause) {
    private companion object {
        fun technical(problem: LlmProblem, detail: String?): String =
            "AI request failed: $problem" + (detail?.let { " (server: $it)" } ?: "")
    }
}
