package io.github.iampopovich.aikit.core

import ai.koog.prompt.executor.clients.openai.OpenAIClientSettings
import ai.koog.prompt.executor.clients.openrouter.OpenRouterClientSettings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Ported from ECULense LlmSettingsStoreTest / ChatPrefsTest (without the legacy-format cases). */
class LlmSettingsStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @After fun tearDown() = scope.cancel()

    private val reversingCipher = object : SecretCipher {
        override fun encrypt(plain: String) = plain.reversed()
        override fun decrypt(encoded: String) = encoded.reversed()
    }

    private fun dataStore(name: String): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "$name.preferences_pb") }

    @Test
    fun `saves settings and stores the key encrypted`() = runBlocking {
        val ds = dataStore("a")
        val store = LlmSettingsStore(ds, reversingCipher)
        store.save(LlmProviderKind.OPENAI, model = "gpt-4.1-mini", baseUrl = null, apiKey = "sk-123")
        assertEquals(LlmSettings(LlmProviderKind.OPENAI, "gpt-4.1-mini", OpenAIClientSettings().baseUrl, hasKey = true), store.settings.first())
        assertEquals("sk-123", store.apiKey())
        assertEquals("321-ks", ds.data.first()[stringPreferencesKey("api_key")])
    }

    @Test
    fun `only Other stores an address, presets always use the Koog default`() = runBlocking {
        val ds = dataStore("b")
        val store = LlmSettingsStore(ds, reversingCipher)
        store.save(LlmProviderKind.OTHER, "qwen", "http://127.0.0.1:8089/v1/", null)
        assertEquals("http://127.0.0.1:8089/v1", store.settings.first()?.baseUrl)
        store.save(LlmProviderKind.OPENROUTER, "m", "https://proxy.example.com", "k")
        assertEquals(null, ds.data.first()[stringPreferencesKey("base_url")])
        assertEquals(OpenRouterClientSettings().baseUrl, store.settings.first()?.baseUrl)
    }

    @Test
    fun `switching provider without a new key drops the old key, clear forgets everything`() = runBlocking {
        val store = LlmSettingsStore(dataStore("c"), reversingCipher)
        store.save(LlmProviderKind.OPENROUTER, "m", null, "sk-or-1")
        store.save(LlmProviderKind.OTHER, "qwen", "http://127.0.0.1:8089/v1", "")
        assertEquals(null, store.apiKey())
        store.clear()
        assertEquals(null, store.settings.first())
    }

    @Test
    fun `empty key keeps the previous one, clearKey removes it`() = runBlocking {
        val store = LlmSettingsStore(dataStore("d"), reversingCipher)
        store.save(LlmProviderKind.ANTHROPIC, "claude-sonnet-4-5", null, "key-1")
        store.save(LlmProviderKind.ANTHROPIC, "claude-haiku-4-5", null, "")
        assertEquals("key-1", store.apiKey())
        store.clearKey()
        assertEquals(null, store.apiKey())
        assertEquals(false, store.settings.first()?.hasKey)
    }

    @Test
    fun `ollama never stores a key`() = runBlocking {
        val store = LlmSettingsStore(dataStore("e"), reversingCipher)
        store.save(LlmProviderKind.OLLAMA, "llama3.2", null, "stray")
        assertEquals(null, store.apiKey())
        assertEquals(false, store.settings.first()?.hasKey)
    }

    @Test
    fun `presets are the Koog starter providers plus Other, OpenRouter first and default`() {
        assertEquals(LlmProviderKind.OPENROUTER, LlmProviderKind.DEFAULT)
        assertEquals(
            listOf("OpenRouter", "OpenAI", "Anthropic", "Google Gemini", "DeepSeek", "Mistral", "Ollama", "Other (custom server)"),
            LlmProviderKind.entries.map { it.title },
        )
        assertEquals(listOf(LlmProviderKind.OLLAMA), LlmProviderKind.entries.filter { !it.usesKey })
        assertEquals(listOf(LlmProviderKind.OLLAMA, LlmProviderKind.OTHER), LlmProviderKind.entries.filter { !it.needsKey })
    }

    @Test
    fun `consent is per provider and can be revoked`() = runBlocking {
        val prefs = DataStoreChatPrefs(dataStore("f"))
        assertFalse(prefs.hasConsent("OPENROUTER"))
        prefs.grantConsent("OPENROUTER")
        prefs.grantConsent("OTHER")
        assertTrue(prefs.hasConsent("OPENROUTER"))
        assertFalse(prefs.hasConsent("OPENAI"))
        prefs.revokeConsent("OTHER")
        assertEquals(setOf("OPENROUTER"), prefs.consents.first())
        prefs.revokeConsents()
        assertEquals(emptySet<String>(), prefs.consents.first())
        assertEquals(null, prefs.useContext())
        prefs.setUseContext(false)
        assertEquals(false, prefs.useContext())
    }
}
