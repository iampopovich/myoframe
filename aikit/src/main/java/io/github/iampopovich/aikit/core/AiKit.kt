package io.github.iampopovich.aikit.core

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import io.github.iampopovich.aikit.R
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import io.github.iampopovich.aikit.memory.FileMemoryStore
import io.github.iampopovich.aikit.memory.FilePeriodSummaryStore
import io.github.iampopovich.aikit.memory.MemoryConsentGate
import io.github.iampopovich.aikit.memory.MemoryStore
import io.github.iampopovich.aikit.memory.MemoryUpdater
import io.github.iampopovich.aikit.memory.PeriodSummarizer
import io.github.iampopovich.aikit.memory.PeriodSummaryStore
import kotlinx.coroutines.CoroutineScope
import java.io.File

/** Timeouts of every Koog client (Koog's own default is 900 s). */
public data class AiTimeouts(
    val connectMillis: Long = 15_000,
    val socketMillis: Long = 90_000,
    val requestMillis: Long = 180_000,
)

/** On-disk names, set by the host so two apps (or an old install) keep their own data. */
public data class AiStorage(
    val settingsDataStore: String = "llm_settings",
    val chatPrefsDataStore: String = "ai_chat",
    /** Directory under filesDir for chat dialogs. */
    val chatDirectory: String = "ai_chat",
    val keystoreAlias: String = "aikit_llm_keys",
    /** Directory under filesDir for the assistant memory and period summaries. */
    val memoryDirectory: String = "ai_memory",
)

public data class AiKitConfig(
    /** Providers shown in the wizard, in this order. */
    val providers: List<LlmProviderKind> = LlmProviderKind.entries,
    val storage: AiStorage = AiStorage(),
    /** BCP-47 tag of the current app language; read on every request. */
    val languageTag: () -> String = { "en" },
    val timeouts: AiTimeouts = AiTimeouts(),
)

/**
 * Entry point of the library: build it once (Application or DI singleton) and share it. No DI framework
 * inside; Koog types stay internal.
 */
public class AiKit private constructor(
    private val app: Context,
    public val config: AiKitConfig,
    public val settings: LlmSettingsStore,
    public val checker: ConnectionChecker,
    public val chatPrefs: ChatPrefs,
    public val history: ChatHistoryStore,
    /** Assistant memory: verbatim versioned documents on the device. */
    public val memory: MemoryStore,
    /** Period summaries written by the model, stored verbatim. */
    public val summaries: PeriodSummaryStore,
) {
    /** Memory and summaries go only to a provider with the user's data consent. */
    public val memoryGate: MemoryConsentGate = MemoryConsentGate(chatPrefs)

    /** Background memory update after each answer (one per host process, e.g. a DI singleton). */
    public fun memoryUpdater(gateway: LlmGateway, scope: CoroutineScope): MemoryUpdater = MemoryUpdater(gateway, memory, memoryGate, scope)

    public fun summarizer(gateway: LlmGateway): PeriodSummarizer = PeriodSummarizer(gateway, summaries, memoryGate)

    /** "Clear all" of the memory screen: every memory version and every period summary. */
    public suspend fun clearMemory() {
        memory.clearAll()
        summaries.clear()
    }

    /** Gateway for chat and one-shot requests; [planner] decides the system prompt of each chat turn. */
    public fun gateway(planner: TurnPlanner = TurnPlanner { TurnPlan.Direct(genericSystemPrompt(it.languageTag)) }): LlmGateway =
        KoogLlmGateway(settings, history, planner, config.languageTag)

    /**
     * The library's own generic system prompt (no host data) from aikit's string resources in the
     * language [tag]: answer-language line + a short role. Hosts with their own prompts pass a planner.
     */
    public fun genericSystemPrompt(tag: String = config.languageTag()): String {
        val conf = Configuration(app.resources.configuration).apply { setLocales(LocaleList.forLanguageTags(tag)) }
        val res = app.createConfigurationContext(conf).resources
        return res.getString(R.string.aikit_prompt_answer_language) + "\n" + res.getString(R.string.aikit_prompt_generic)
    }

    /** Current language tag (for host-built prompts). */
    public fun languageTag(): String = config.languageTag()

    public companion object {
        public fun create(context: Context, config: AiKitConfig = AiKitConfig()): AiKit {
            val app = context.applicationContext
            KoogClients.timeouts = config.timeouts
            val s = config.storage
            return AiKit(
                app = app,
                config = config,
                settings = LlmSettingsStore(
                    PreferenceDataStoreFactory.create { app.preferencesDataStoreFile(s.settingsDataStore) },
                    KeystoreSecretCipher(s.keystoreAlias),
                ),
                checker = KoogConnectionChecker(),
                chatPrefs = DataStoreChatPrefs(PreferenceDataStoreFactory.create { app.preferencesDataStoreFile(s.chatPrefsDataStore) }),
                history = FileChatHistory(File(app.filesDir, s.chatDirectory)),
                memory = FileMemoryStore(File(File(app.filesDir, s.memoryDirectory), "memory.json")),
                summaries = FilePeriodSummaryStore(File(File(app.filesDir, s.memoryDirectory), "summaries.json")),
            )
        }
    }
}
