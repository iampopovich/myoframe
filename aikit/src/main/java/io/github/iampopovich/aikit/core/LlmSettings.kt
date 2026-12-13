package io.github.iampopovich.aikit.core

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Providers = exactly the koog-spring-boot-starter presets (anthropic, deepseek, google, mistral, ollama,
 * openai, openrouter) + [OTHER] for any OpenAI-compatible server. Order = order in the wizard, OpenRouter
 * first and default.
 *
 * Addresses and paths are not ours: presets take them from the Koog client defaults (`OpenAIClientSettings()`
 * etc.); the UI has no address field for them and nothing is stored. Only [OTHER] stores a user URL.
 * [recommended] = curated models shown first in the live catalog (if the server returns them).
 */
public enum class LlmProviderKind(
    public val title: String,
    private val key: Key,
    public val recommended: List<String>,
) {
    OPENROUTER(
        "OpenRouter", Key.REQUIRED,
        listOf("openai/gpt-4.1-mini", "google/gemini-2.5-flash", "anthropic/claude-sonnet-4.5", "deepseek/deepseek-chat-v3.1", "openai/gpt-4.1"),
    ),
    OPENAI("OpenAI", Key.REQUIRED, listOf("gpt-4.1-mini", "gpt-4.1", "gpt-4o-mini")),
    ANTHROPIC("Anthropic", Key.REQUIRED, listOf("claude-sonnet-4-5", "claude-haiku-4-5")),
    GOOGLE("Google Gemini", Key.REQUIRED, listOf("gemini-2.5-flash", "gemini-2.5-pro")),
    DEEPSEEK("DeepSeek", Key.REQUIRED, listOf("deepseek-chat", "deepseek-reasoner")),
    MISTRAL("Mistral", Key.REQUIRED, listOf("mistral-small-latest", "mistral-medium-latest", "mistral-large-latest")),

    /** Local Ollama at the Koog client's default address (localhost:11434). Ollama on another PC: [OTHER]. */
    OLLAMA("Ollama", Key.NONE, emptyList()),

    /** LM Studio, vLLM, llama.cpp server, proxies: full OpenAI-compatible address (…/v1); key if required. */
    OTHER("Other (custom server)", Key.OPTIONAL, emptyList()),
    ;

    private enum class Key { REQUIRED, OPTIONAL, NONE }

    /** The provider does not work without a key. */
    public val needsKey: Boolean get() = key == Key.REQUIRED

    /** Whether to show the key field at all (Ollama has none). */
    public val usesKey: Boolean get() = key != Key.NONE

    /** Default address from the Koog client settings (display only); [OTHER] has none. */
    public val defaultBaseUrl: String get() = KoogClients.defaultBaseUrl(this)

    public companion object {
        public val DEFAULT: LlmProviderKind = OPENROUTER
    }
}

/** [baseUrl] = effective address: the user's one for OTHER, else the Koog client default. */
public data class LlmSettings(
    val provider: LlmProviderKind,
    val model: String,
    val baseUrl: String,
    val hasKey: Boolean,
)

public class LlmSettingsStore internal constructor(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SecretCipher,
) {
    /** null = AI is not configured (or a provider that no longer exists is saved). */
    public val settings: Flow<LlmSettings?> = dataStore.data.map { p ->
        val name = p[PROVIDER] ?: return@map null
        val provider = LlmProviderKind.entries.firstOrNull { it.name == name } ?: return@map null
        val url = if (provider == LlmProviderKind.OTHER) p[BASE_URL].orEmpty() else provider.defaultBaseUrl
        LlmSettings(provider, p[MODEL].orEmpty(), url, hasKey = p[API_KEY] != null)
    }

    /**
     * Empty [apiKey] = keep the saved one (same provider only). [baseUrl] is stored only for
     * [LlmProviderKind.OTHER]; presets never store an address.
     */
    public suspend fun save(provider: LlmProviderKind, model: String, baseUrl: String?, apiKey: String?) {
        dataStore.edit { p ->
            val previous = p[PROVIDER]
            p[PROVIDER] = provider.name
            p[MODEL] = model.trim()
            val url = baseUrl?.trim()?.trimEnd('/')
            if (provider != LlmProviderKind.OTHER || url.isNullOrBlank()) p.remove(BASE_URL) else p[BASE_URL] = url
            when {
                !provider.usesKey -> p.remove(API_KEY)
                !apiKey.isNullOrBlank() -> p[API_KEY] = cipher.encrypt(apiKey.trim())
                // One provider's key is no good for another.
                previous != null && previous != provider.name -> p.remove(API_KEY)
            }
        }
    }

    /** Delete the saved key (provider and model remain). */
    public suspend fun clearKey() {
        dataStore.edit { it.remove(API_KEY) }
    }

    /** Forget everything: provider, address, model and key. */
    public suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    /** Plaintext key, for the gateway and the checker only: there is no public way to read it back. */
    internal suspend fun apiKey(): String? = dataStore.data.first()[API_KEY]?.let { runCatching { cipher.decrypt(it) }.getOrNull() }

    private companion object {
        val PROVIDER = stringPreferencesKey("provider")
        val MODEL = stringPreferencesKey("model")
        val BASE_URL = stringPreferencesKey("base_url")
        val API_KEY = stringPreferencesKey("api_key")
    }
}
