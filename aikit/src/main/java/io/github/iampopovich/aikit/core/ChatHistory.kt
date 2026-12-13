package io.github.iampopovich.aikit.core

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** Saved chat dialogs: question and answer texts only. */
public interface ChatHistoryStore {
    public suspend fun transcript(conversationId: String): List<ChatMessage>
    public suspend fun delete(conversationId: String)

    /** Appends finished turns; only the gateway writes. */
    public suspend fun append(conversationId: String, messages: List<ChatMessage>)

    public companion object {
        /** How many recent messages go to the model as context (≈10 question-answer pairs). */
        public const val WINDOW: Int = 20
    }
}

@Serializable
private data class StoredMessage(val role: String, val text: String, val at: Long)

/**
 * One small JSON file per conversation in the app's private files dir. A chat has tens of messages, so a
 * database would be more machinery than data; the files go away with the dir.
 */
internal class FileChatHistory(private val dir: File, private val clock: () -> Long = System::currentTimeMillis) : ChatHistoryStore {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(StoredMessage.serializer())

    private fun file(id: String) = File(dir, id.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    private fun read(id: String): List<StoredMessage> =
        file(id).takeIf { it.exists() }?.let { f -> runCatching { json.decodeFromString(serializer, f.readText()) }.getOrNull() }.orEmpty()

    override suspend fun transcript(conversationId: String): List<ChatMessage> = withContext(Dispatchers.IO) {
        mutex.withLock { read(conversationId) }.mapNotNull { m ->
            runCatching { ChatMessage(ChatMessage.Role.valueOf(m.role), m.text) }.getOrNull()
        }
    }

    override suspend fun append(conversationId: String, messages: List<ChatMessage>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val now = clock()
            val all = read(conversationId) + messages.map { StoredMessage(it.role.name, it.text, now) }
            dir.mkdirs()
            val target = file(conversationId)
            val tmp = File(dir, target.name + ".tmp")
            tmp.writeText(json.encodeToString(serializer, all))
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    override suspend fun delete(conversationId: String) {
        withContext(Dispatchers.IO) { mutex.withLock { file(conversationId).delete() } }
    }
}

/**
 * Consent to send the host app's data (per provider: a new provider asks again), the "use my data" toggle
 * and the current conversation id.
 */
public interface ChatPrefs {
    /** Provider keys ([ProviderInfo.key]) the user allowed to receive the app's data. */
    public val consents: Flow<Set<String>>
    public suspend fun hasConsent(providerKey: String): Boolean
    public suspend fun grantConsent(providerKey: String)
    public suspend fun revokeConsent(providerKey: String)
    public suspend fun revokeConsents()
    /** null = the user has not chosen yet (the host decides the default). */
    public suspend fun useContext(): Boolean?
    public suspend fun setUseContext(enabled: Boolean)
    public suspend fun conversationId(): String?
    public suspend fun setConversationId(id: String)
}

internal class DataStoreChatPrefs(private val store: DataStore<Preferences>) : ChatPrefs {
    override val consents: Flow<Set<String>> = store.data.map { it[CONSENT].orEmpty() }

    override suspend fun hasConsent(providerKey: String) = consents.first().contains(providerKey)

    override suspend fun grantConsent(providerKey: String) {
        store.edit { it[CONSENT] = it[CONSENT].orEmpty() + providerKey }
    }

    override suspend fun revokeConsent(providerKey: String) {
        store.edit { it[CONSENT] = it[CONSENT].orEmpty() - providerKey }
    }

    override suspend fun revokeConsents() {
        store.edit { it.remove(CONSENT) }
    }

    override suspend fun useContext(): Boolean? = store.data.first()[USE_CONTEXT]

    override suspend fun setUseContext(enabled: Boolean) {
        store.edit { it[USE_CONTEXT] = enabled }
    }

    override suspend fun conversationId(): String? = store.data.first()[CONVERSATION]

    override suspend fun setConversationId(id: String) {
        store.edit { it[CONVERSATION] = id }
    }

    private companion object {
        val CONSENT = stringSetPreferencesKey("data_consent")
        val USE_CONTEXT = booleanPreferencesKey("use_context")
        val CONVERSATION = stringPreferencesKey("conversation_id")
    }
}
