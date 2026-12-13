package io.github.iampopovich.myoframe.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.iampopovich.aikit.core.AiKit
import io.github.iampopovich.aikit.core.AiKitConfig
import io.github.iampopovich.aikit.core.AiStorage
import io.github.iampopovich.aikit.core.LlmGateway
import io.github.iampopovich.aikit.core.TurnPlan
import io.github.iampopovich.aikit.core.TurnPlanner
import io.github.iampopovich.aikit.ui.AiChatController
import io.github.iampopovich.myoframe.feature.assistant.AssistantData
import io.github.iampopovich.myoframe.wellbeing.AssistantPrompts
import kotlinx.coroutines.CoroutineScope
import java.util.Locale
import javax.inject.Singleton

/** :aikit wiring (android-ai-kit spec 6.2): the library has no DI of its own. */
@Module
@InstallIn(SingletonComponent::class)
object AiKitModule {
    @Provides
    @Singleton
    fun aiKit(@ApplicationContext context: Context): AiKit = AiKit.create(
        context,
        AiKitConfig(
            storage = AiStorage(
                settingsDataStore = "llm_settings",
                chatPrefsDataStore = "ai_chat",
                chatDirectory = "ai_chat",
                keystoreAlias = "myoframe_llm_keys",
            ),
            // The app language (per-app language on Android 13+ updates the default locale of the process).
            languageTag = { Locale.getDefault().toLanguageTag() },
        ),
    )

    /** Chat turns: with "use my data" on, the system prompt carries the records of the last 30 days. */
    @Provides
    @Singleton
    fun gateway(kit: AiKit, data: AssistantData): LlmGateway = kit.gateway(
        TurnPlanner { input ->
            val block = if (input.useContext) data.dataBlock(AssistantPrompts.CHAT_DATA_DAYS) else null
            TurnPlan.Direct(AssistantPrompts.chatSystem(input.languageTag, block))
        },
    )

    @Provides
    @Singleton
    fun chat(kit: AiKit, gateway: LlmGateway, @ApplicationScope scope: CoroutineScope): AiChatController =
        AiChatController(gateway, kit.chatPrefs, scope, contextAvailable = true, defaultUseContext = true)
}
