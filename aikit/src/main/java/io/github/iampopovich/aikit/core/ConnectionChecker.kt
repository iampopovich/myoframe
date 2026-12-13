package io.github.iampopovich.aikit.core

import ai.koog.http.client.KoogHttpClientException
import ai.koog.prompt.dsl.prompt
import ai.koog.prompt.executor.clients.LLMClient
import ai.koog.prompt.executor.ollama.client.OllamaClient
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.params.LLMParams
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.UnknownServiceException
import javax.net.ssl.SSLException

/** A model from the provider catalog. Koog types do not leak out of the library. */
public data class ModelInfo(
    val id: String,
    val name: String = id,
    val contextLength: Long? = null,
    val isFree: Boolean? = null,
    val recommended: Boolean = false,
)

/** Result of "Check connection": whether the key is proven and what the server returned. */
public sealed interface ConnectionCheck {
    /** Key and URL confirmed. [listed] = false: a custom server returned no model list, the id is typed in. */
    public data class Ok(val models: List<ModelInfo>, val listed: Boolean = true) : ConnectionCheck
    public data object NoModels : ConnectionCheck
    public data object KeyMissing : ConnectionCheck
    public data class InvalidUrl(val problem: UrlProblem) : ConnectionCheck {
        val reason: String get() = problem.message
    }
    public data class Unauthorized(val detail: String?) : ConnectionCheck
    public data class Blocked(val detail: String?) : ConnectionCheck
    /** [problem] = what went wrong on the way; [detail] = raw technical text, only for [NetworkProblem.OTHER]. */
    public data class Unreachable(val problem: NetworkProblem, val detail: String? = null) : ConnectionCheck
    public data class Failed(val status: Int, val detail: String?) : ConnectionCheck
}

/** Why the server could not be reached or did not look like an API; the UI maps each value to a text. */
public enum class NetworkProblem { NO_API, NOT_API, DNS, CLEARTEXT, CONNECT, TIMEOUT, TLS, OTHER }

public fun interface ConnectionChecker {
    /** [baseUrl] only for [LlmProviderKind.OTHER]; presets use the Koog default (pass null). Proves the KEY. */
    public suspend fun check(provider: LlmProviderKind, baseUrl: String?, apiKey: String?): ConnectionCheck
}

/**
 * Key + URL check and model catalog through Koog clients only (no own paths): catalog = `LLMClient.models()`
 * (Ollama: `getModels()`). For everyone except OpenRouter the list needs the key, so it proves the key; the
 * OpenRouter catalog is public, so the key is proven with the cheapest Koog request (1-token execute).
 */
internal class KoogConnectionChecker(
    private val clientFactory: (LlmProviderKind, String?, String?) -> LLMClient = { kind, otherUrl, key ->
        KoogClients.client(kind, key, otherBaseUrl = otherUrl)
    },
) : ConnectionChecker {

    override suspend fun check(provider: LlmProviderKind, baseUrl: String?, apiKey: String?): ConnectionCheck {
        val otherUrl = if (provider == LlmProviderKind.OTHER) {
            when (val v = EndpointUrl.validate(baseUrl.orEmpty())) {
                is EndpointUrl.Result.Invalid -> return ConnectionCheck.InvalidUrl(v.problem)
                is EndpointUrl.Result.Valid -> v.url
            }
        } else {
            null
        }
        val key = apiKey?.trim()?.takeIf { it.isNotEmpty() && provider.usesKey }
        if (provider.needsKey && key == null) return ConnectionCheck.KeyMissing
        val client = try {
            clientFactory(provider, otherUrl, key)
        } catch (e: LlmException) {
            return if (e.problem == LlmProblem.UrlMissing) ConnectionCheck.InvalidUrl(UrlProblem.EMPTY) else ConnectionCheck.KeyMissing
        } catch (_: IllegalStateException) {
            return ConnectionCheck.KeyMissing
        }
        return try {
            val models = catalog(client, provider)
            if (models.isEmpty()) {
                return if (provider == LlmProviderKind.OTHER) ConnectionCheck.Ok(emptyList(), listed = false) else ConnectionCheck.NoModels
            }
            if (provider == LlmProviderKind.OPENROUTER) proveKey(client, provider, models, key)?.let { return it }
            ConnectionCheck.Ok(order(models, provider.recommended))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure(e, provider, key)
        } finally {
            runCatching { client.close() }
        }
    }

    private suspend fun catalog(client: LLMClient, provider: LlmProviderKind): List<ModelInfo> =
        if (client is OllamaClient) {
            client.getModels()
                .filter { it.capabilities.isEmpty() || LLMCapability.Completion in it.capabilities }
                .map { ModelInfo(it.name, contextLength = it.contextLength) }
        } else {
            client.models().map { model ->
                // Google returns resource names "models/…", Koog expects a bare id in requests.
                val id = if (provider == LlmProviderKind.GOOGLE) model.id.removePrefix("models/") else model.id
                ModelInfo(
                    id = id,
                    contextLength = model.contextLength,
                    isFree = if (provider == LlmProviderKind.OPENROUTER) id.endsWith(":free") else null,
                )
            }
        }

    /** null = key accepted. Anything but 401/403 means authorization passed (402 = valid key, no funds). */
    private suspend fun proveKey(client: LLMClient, provider: LlmProviderKind, models: List<ModelInfo>, key: String?): ConnectionCheck? {
        val probe = models.firstOrNull { it.isFree == true }?.id
            ?: provider.recommended.firstOrNull { r -> models.any { it.id == r } }
            ?: models.first().id
        return try {
            client.execute(
                prompt("key-check", params = LLMParams(maxTokens = 1)) { user("ping") },
                LLModel(LLMProvider.OpenRouter, probe, listOf(LLMCapability.Completion), 8_192),
                emptyList(),
            )
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val http = httpError(e)
            when {
                http?.statusCode == 401 || http?.statusCode == 403 -> failure(e, provider, key)
                http == null && isNetwork(e) -> failure(e, provider, key)
                else -> null
            }
        }
    }

    private fun failure(e: Throwable, provider: LlmProviderKind, key: String?): ConnectionCheck {
        val http = httpError(e)
        val status = http?.statusCode
        if (status != null) {
            val body = http.errorBody.orEmpty()
            val detail = redact(providerMessage.find(body)?.groupValues?.get(1), key)
            return when {
                status == 401 -> ConnectionCheck.Unauthorized(detail)
                // Google answers a bad key with 400 INVALID_ARGUMENT / API_KEY_INVALID.
                status == 400 && provider == LlmProviderKind.GOOGLE && ("API_KEY_INVALID" in body || "API key not valid" in body) ->
                    ConnectionCheck.Unauthorized(detail)
                status == 403 -> ConnectionCheck.Blocked(detail)
                // A custom server may not support /models: the model id is typed in.
                status == 404 && provider == LlmProviderKind.OTHER -> ConnectionCheck.Ok(emptyList(), listed = false)
                status == 404 -> ConnectionCheck.Unreachable(NetworkProblem.NO_API)
                else -> ConnectionCheck.Failed(status, detail)
            }
        }
        if (!isNetwork(e) && chain(e).any { it is SerializationException || it is IllegalArgumentException }) {
            // The server replied, but not in the Koog client's API format (HTML, non-standard list).
            return if (provider == LlmProviderKind.OTHER) {
                ConnectionCheck.Ok(emptyList(), listed = false)
            } else {
                ConnectionCheck.Unreachable(NetworkProblem.NOT_API)
            }
        }
        return networkReason(e).let { (problem, detail) -> ConnectionCheck.Unreachable(problem, redact(detail, key)) }
    }

    companion object {
        private val providerMessage = Regex("\"(?:message|error)\"\\s*:\\s*\"([^\"]{1,200})\"")

        private fun chain(e: Throwable) = generateSequence(e) { it.cause }.take(10).toList()

        private fun httpError(e: Throwable): KoogHttpClientException? =
            chain(e).filterIsInstance<KoogHttpClientException>().firstOrNull { it.statusCode != null }

        private fun isNetwork(e: Throwable) = chain(e).any {
            it is UnknownHostException || it is ConnectException || it is SocketTimeoutException || it is SSLException ||
                it is HttpRequestTimeoutException || it is ConnectTimeoutException || it is UnknownServiceException
        }

        /** Recommended first (in curated order), the rest alphabetically. */
        fun order(models: List<ModelInfo>, recommended: List<String>): List<ModelInfo> {
            fun rank(id: String) = recommended.indexOfFirst { id == it || id.startsWith("$it-") }
            val (top, rest) = models.distinctBy { it.id }.partition { rank(it.id) >= 0 }
            return top.sortedWith(compareBy({ rank(it.id) }, { it.id })).map { it.copy(recommended = true) } + rest.sortedBy { it.id.lowercase() }
        }

        private fun redact(text: String?, key: String?): String? =
            if (text != null && key != null && key.length >= 4) text.replace(key, "***") else text

        private fun networkReason(e: Throwable): Pair<NetworkProblem, String?> {
            val chain = chain(e)
            return when {
                chain.any { it is UnknownHostException } -> NetworkProblem.DNS to null
                chain.any { it is UnknownServiceException && it.message.orEmpty().contains("CLEARTEXT", true) } ->
                    NetworkProblem.CLEARTEXT to null
                chain.any { it is ConnectException } -> NetworkProblem.CONNECT to null
                chain.any { it is HttpRequestTimeoutException || it is ConnectTimeoutException || it is SocketTimeoutException } ->
                    NetworkProblem.TIMEOUT to null
                chain.any { it is SSLException } -> NetworkProblem.TLS to null
                else -> NetworkProblem.OTHER to (chain.last().message ?: e.message ?: e::class.simpleName.orEmpty())
            }
        }
    }
}
