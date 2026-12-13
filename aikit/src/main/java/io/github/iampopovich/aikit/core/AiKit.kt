package io.github.iampopovich.aikit.core

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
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
    public val config: AiKitConfig,
    public val settings: LlmSettingsStore,
    public val checker: ConnectionChecker,
    public val chatPrefs: ChatPrefs,
    public val history: ChatHistoryStore,
) {
    /** Gateway for chat and one-shot requests; [planner] decides the system prompt of each chat turn. */
    public fun gateway(planner: TurnPlanner = TurnPlanner.plain()): LlmGateway =
        KoogLlmGateway(settings, history, planner, config.languageTag)

    /** Current language tag (for host-built prompts). */
    public fun languageTag(): String = config.languageTag()

    public companion object {
        public fun create(context: Context, config: AiKitConfig = AiKitConfig()): AiKit {
            val app = context.applicationContext
            KoogClients.timeouts = config.timeouts
            val s = config.storage
            return AiKit(
                config = config,
                settings = LlmSettingsStore(
                    PreferenceDataStoreFactory.create { app.preferencesDataStoreFile(s.settingsDataStore) },
                    KeystoreSecretCipher(s.keystoreAlias),
                ),
                checker = KoogConnectionChecker(),
                chatPrefs = DataStoreChatPrefs(PreferenceDataStoreFactory.create { app.preferencesDataStoreFile(s.chatPrefsDataStore) }),
                history = FileChatHistory(File(app.filesDir, s.chatDirectory)),
            )
        }
    }
}
