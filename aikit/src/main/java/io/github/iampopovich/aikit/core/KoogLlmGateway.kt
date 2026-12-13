package io.github.iampopovich.aikit.core

import ai.koog.http.client.KoogHttpClient
import ai.koog.http.client.KoogHttpClientException
import ai.koog.http.client.ktor.KtorKoogHttpClient
import ai.koog.prompt.dsl.prompt
import ai.koog.prompt.executor.clients.ConnectionTimeoutConfig
import ai.koog.prompt.executor.clients.LLMClient
import ai.koog.prompt.executor.clients.anthropic.AnthropicClientSettings
import ai.koog.prompt.executor.clients.anthropic.AnthropicLLMClient
import ai.koog.prompt.executor.clients.deepseek.DeepSeekClientSettings
import ai.koog.prompt.executor.clients.deepseek.DeepSeekLLMClient
import ai.koog.prompt.executor.clients.google.GoogleClientSettings
import ai.koog.prompt.executor.clients.google.GoogleLLMClient
import ai.koog.prompt.executor.clients.mistralai.MistralAIClientSettings
import ai.koog.prompt.executor.clients.mistralai.MistralAILLMClient
import ai.koog.prompt.executor.clients.openai.OpenAIClientSettings
import ai.koog.prompt.executor.clients.openai.OpenAILLMClient
import ai.koog.prompt.executor.clients.openrouter.OpenRouterClientSettings
import ai.koog.prompt.executor.clients.openrouter.OpenRouterLLMClient
import ai.koog.prompt.executor.llms.MultiLLMPromptExecutor
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.executor.ollama.client.OllamaClient
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.streaming.StreamFrame
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Koog clients per provider. Presets keep the Koog client defaults (base URL and paths); we only set
 * timeouts. [LlmProviderKind.OTHER] gets the user's full OpenAI-compatible URL (…/v1), paths relative to it.
 */
internal object KoogClients {
    /**
     * Koog 1.3.0: helpers like OpenAILLMClient(apiKey) look up the HTTP factory via ServiceLoader, but the
     * Android http-client-ktor artifact has no META-INF/services, so the factory is passed explicitly.
     */
    private val httpFactory: KoogHttpClient.Factory by lazy { KtorKoogHttpClient.Factory(HttpClient(OkHttp)) }

    @Volatile var timeouts: AiTimeouts = AiTimeouts()

    private fun timeoutConfig() = ConnectionTimeoutConfig(
        requestTimeoutMillis = timeouts.requestMillis,
        connectTimeoutMillis = timeouts.connectMillis,
        socketTimeoutMillis = timeouts.socketMillis,
    )

    private val defaults: Map<LlmProviderKind, String> by lazy {
        LlmProviderKind.entries.associateWith { kind ->
            when (kind) {
                LlmProviderKind.OPENROUTER -> OpenRouterClientSettings().baseUrl
                LlmProviderKind.OPENAI -> OpenAIClientSettings().baseUrl
                LlmProviderKind.ANTHROPIC -> AnthropicClientSettings().baseUrl
                LlmProviderKind.GOOGLE -> GoogleClientSettings().baseUrl
                LlmProviderKind.DEEPSEEK -> DeepSeekClientSettings().baseUrl
                LlmProviderKind.MISTRAL -> MistralAIClientSettings().baseUrl
                LlmProviderKind.OLLAMA -> OllamaClient.DEFAULT_BASE_URL
                LlmProviderKind.OTHER -> ""
            }
        }
    }

    fun defaultBaseUrl(kind: LlmProviderKind): String = defaults.getValue(kind)

    fun provider(kind: LlmProviderKind): LLMProvider = when (kind) {
        LlmProviderKind.OPENAI, LlmProviderKind.OTHER -> LLMProvider.OpenAI
        LlmProviderKind.ANTHROPIC -> LLMProvider.Anthropic
        LlmProviderKind.GOOGLE -> LLMProvider.Google
        LlmProviderKind.OPENROUTER -> LLMProvider.OpenRouter
        LlmProviderKind.DEEPSEEK -> LLMProvider.DeepSeek
        LlmProviderKind.MISTRAL -> LLMProvider.MistralAI
        LlmProviderKind.OLLAMA -> LLMProvider.Ollama
    }

    /** The model is a provider id string, so the LLModel is built here. */
    fun model(settings: LlmSettings): LLModel {
        val capabilities = buildList {
            add(LLMCapability.Completion)
            add(LLMCapability.Temperature)
            // OpenAILLMClient 1.3.0 picks the endpoint by capability; without it: "Cannot determine proper LLM params".
            if (provider(settings.provider) == LLMProvider.OpenAI) add(LLMCapability.OpenAIEndpoint.Completions)
        }
        return LLModel(provider = provider(settings.provider), id = settings.model, capabilities = capabilities, contextLength = 128_000)
    }

    /**
     * [otherBaseUrl] = the user's URL, only for OTHER. [model] is needed only for Anthropic (Koog sends
     * modelVersionsMap[model], not model.id). [presetBaseUrlForTests] only for JVM tests against a local server.
     */
    fun client(
        kind: LlmProviderKind,
        apiKey: String?,
        model: LLModel? = null,
        otherBaseUrl: String? = null,
        presetBaseUrlForTests: String? = null,
    ): LLMClient {
        fun key() = apiKey?.trim()?.takeIf { it.isNotEmpty() } ?: throw LlmException(LlmProblem.KeyMissing)
        val test = presetBaseUrlForTests
        val t = timeoutConfig()
        return when (kind) {
            LlmProviderKind.OPENROUTER -> OpenRouterLLMClient(
                apiKey = key(),
                settings = if (test == null) OpenRouterClientSettings(timeoutConfig = t) else OpenRouterClientSettings(baseUrl = test, timeoutConfig = t),
                httpClientFactory = httpFactory,
            )
            LlmProviderKind.OPENAI -> OpenAILLMClient(
                apiKey = key(),
                settings = if (test == null) OpenAIClientSettings(timeoutConfig = t) else OpenAIClientSettings(baseUrl = test, timeoutConfig = t),
                httpClientFactory = httpFactory,
            )
            LlmProviderKind.ANTHROPIC -> {
                val versions = model?.let { mapOf(it to it.id) }
                AnthropicLLMClient(
                    apiKey = key(),
                    settings = when {
                        test != null && versions != null -> AnthropicClientSettings(modelVersionsMap = versions, baseUrl = test, timeoutConfig = t)
                        test != null -> AnthropicClientSettings(baseUrl = test, timeoutConfig = t)
                        versions != null -> AnthropicClientSettings(modelVersionsMap = versions, timeoutConfig = t)
                        else -> AnthropicClientSettings(timeoutConfig = t)
                    },
                    httpClientFactory = httpFactory,
                )
            }
            LlmProviderKind.GOOGLE -> GoogleLLMClient(
                apiKey = key(),
                settings = if (test == null) GoogleClientSettings(timeoutConfig = t) else GoogleClientSettings(baseUrl = test, timeoutConfig = t),
                httpClientFactory = httpFactory,
            )
            LlmProviderKind.DEEPSEEK -> DeepSeekLLMClient(
                apiKey = key(),
                settings = if (test == null) DeepSeekClientSettings(timeoutConfig = t) else DeepSeekClientSettings(baseUrl = test, timeoutConfig = t),
                httpClientFactory = httpFactory,
            )
            LlmProviderKind.MISTRAL -> MistralAILLMClient(
                apiKey = key(),
                settings = if (test == null) MistralAIClientSettings(timeoutConfig = t) else MistralAIClientSettings(baseUrl = test, timeoutConfig = t),
                httpClientFactory = httpFactory,
            )
            LlmProviderKind.OLLAMA ->
                if (test == null) OllamaClient(httpClientFactory = httpFactory, timeoutConfig = t)
                else OllamaClient(httpClientFactory = httpFactory, baseUrl = test, timeoutConfig = t)
            LlmProviderKind.OTHER -> OpenAILLMClient(
                // Local servers usually need no key, but Koog requires a non-empty string.
                apiKey = apiKey?.trim()?.takeIf { it.isNotEmpty() } ?: "not-needed",
                // The user's URL already contains the API version (…/v1), so paths are relative to it.
                settings = OpenAIClientSettings(
                    baseUrl = otherBaseUrl?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
                        ?: throw LlmException(LlmProblem.UrlMissing),
                    timeoutConfig = t,
                    chatCompletionsPath = "chat/completions",
                    responsesAPIPath = "responses",
                    embeddingsPath = "embeddings",
                    moderationsPath = "moderations",
                    modelsPath = "models",
                ),
                httpClientFactory = httpFactory,
            )
        }
    }

    fun executor(settings: LlmSettings, apiKey: String?, presetBaseUrlForTests: String? = null): PromptExecutor {
        val other = if (settings.provider == LlmProviderKind.OTHER) {
            when (val v = EndpointUrl.validate(settings.baseUrl)) {
                is EndpointUrl.Result.Invalid -> throw LlmException(LlmProblem.InvalidUrl(v.problem))
                is EndpointUrl.Result.Valid -> v.url
            }
        } else {
            null
        }
        val key = apiKey.takeIf { settings.provider.usesKey }
        if (settings.provider.needsKey && key.isNullOrBlank()) throw LlmException(LlmProblem.KeyMissing)
        return MultiLLMPromptExecutor(client(settings.provider, key, model(settings), other, presetBaseUrlForTests))
    }
}

/** Translates Koog/network exceptions into a typed [LlmProblem]; the key is stripped from any server text. */
internal object LlmErrors {
    private val providerMessage = Regex("\"(?:message|error)\"\\s*:\\s*\"([^\"]{1,200})\"")

    fun describe(error: Throwable, apiKey: String?): LlmException {
        if (error is LlmException) return error
        val chain = generateSequence(error) { it.cause }.take(10).toList()
        chain.firstOrNull { it is LlmException }?.let { return it as LlmException }
        val http = chain.filterIsInstance<KoogHttpClientException>().firstOrNull { it.statusCode != null }
        val status = http?.statusCode
        fun redact(text: String) = apiKey?.takeIf { it.length >= 4 }?.let { text.replace(it, "***") } ?: text
        val problem = when {
            error is IllegalStateException && chain.none { it is KoogHttpClientException } ->
                LlmProblem.Other(redact(error.message ?: error::class.simpleName.orEmpty()))
            status == 401 -> LlmProblem.Unauthorized
            status == 403 -> LlmProblem.Forbidden
            status == 402 -> LlmProblem.PaymentRequired
            status == 404 -> LlmProblem.NotFound
            status == 429 -> LlmProblem.RateLimited
            status != null && status >= 500 -> LlmProblem.ServerDown(status)
            status != null -> LlmProblem.Rejected(status)
            chain.any { it is IOException } -> LlmProblem.Network
            else -> LlmProblem.Other(error::class.simpleName.orEmpty())
        }
        val detail = http?.errorBody?.let { providerMessage.find(it)?.groupValues?.get(1) }?.let(::redact)
        return LlmException(problem, detail, error)
    }
}

internal class KoogLlmGateway(
    private val store: LlmSettingsStore,
    private val historyStore: ChatHistoryStore,
    private val planner: TurnPlanner,
    /** App language; read on every request (the user may switch it between questions). */
    private val languageTag: () -> String,
    // Keep executorFactory last: tests pass it as a trailing lambda.
    private val executorFactory: (LlmSettings, String?) -> PromptExecutor = { s, key -> KoogClients.executor(s, key) },
) : LlmGateway {

    override suspend fun history(conversationId: String): List<ChatMessage> = historyStore.transcript(conversationId)

    override suspend fun deleteConversation(conversationId: String) = historyStore.delete(conversationId)

    override suspend fun provider(): ProviderInfo? =
        store.settings.first()?.takeIf { it.model.isNotBlank() }?.let { ProviderInfo(it.provider.name, it.provider.title, it.model) }

    override fun chat(conversationId: String, userText: String, useContext: Boolean): Flow<ChatEvent> = flow {
        if (useContext) emit(ChatEvent.Status(ChatStatus.CollectingData))
        val plan = planner.plan(TurnInput(userText, useContext, languageTag()))
        val system = when (plan) {
            is TurnPlan.Direct -> plan.system
        }
        (plan as? TurnPlan.Direct)?.note?.let { emit(ChatEvent.Note(it)) }
        val past = historyStore.transcript(conversationId).takeLast(ChatHistoryStore.WINDOW)
        val answer = StringBuilder()
        try {
            stream(system, past + ChatMessage(ChatMessage.Role.USER, userText)).collect { delta ->
                answer.append(delta)
                emit(ChatEvent.Text(delta))
            }
        } finally {
            // A stopped answer is kept as far as it got; a failed request without any text is not saved.
            if (answer.isNotBlank()) {
                withContext(NonCancellable) {
                    historyStore.append(
                        conversationId,
                        listOf(ChatMessage(ChatMessage.Role.USER, userText), ChatMessage(ChatMessage.Role.ASSISTANT, answer.toString())),
                    )
                }
            }
        }
    }

    override fun stream(system: String, history: List<ChatMessage>): Flow<String> = flow {
        val settings = store.settings.first()?.takeIf { it.model.isNotBlank() } ?: throw LlmException(LlmProblem.NotConfigured)
        val apiKey = store.apiKey()
        val chat = prompt("aikit") {
            system(system)
            history.forEach { message ->
                when (message.role) {
                    ChatMessage.Role.USER -> user(message.text)
                    ChatMessage.Role.ASSISTANT -> assistant(message.text)
                }
            }
        }
        val executor = try {
            executorFactory(settings, apiKey)
        } catch (e: Exception) {
            throw LlmErrors.describe(e, apiKey)
        }
        try {
            // catch{} only sees upstream (Koog/network) errors; collector exceptions pass through unchanged.
            emitAll(
                executor.executeStreaming(chat, KoogClients.model(settings))
                    .filterIsInstance<StreamFrame.TextDelta>()
                    .map { it.text }
                    .catch { e -> throw if (e is CancellationException) e else LlmErrors.describe(e, apiKey) },
            )
        } finally {
            runCatching { executor.close() }
        }
    }
}
