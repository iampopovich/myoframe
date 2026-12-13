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
import io.github.iampopovich.aikit.core.TokenEstimate
import io.github.iampopovich.myoframe.wellbeing.PromptBudget
import io.github.iampopovich.aikit.core.TurnPlan
import io.github.iampopovich.aikit.core.TurnPlanner
import io.github.iampopovich.aikit.ui.AiChatController
import io.github.iampopovich.myoframe.feature.assistant.AssistantData
import io.github.iampopovich.myoframe.wellbeing.AssistantPrompts
import kotlinx.coroutines.CoroutineScope
import io.github.iampopovich.myoframe.settings.AppLanguage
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
            // The language the app UI is shown in (per-app language included); also the prompt language.
            languageTag = { AppLanguage.uiTag(context) },
        ),
    )

    /**
     * Chat turns: with "use my data" on, the system prompt carries the records of the last 30 days (fewer
     * when that would exceed the request budget).
     */
    @Provides
    @Singleton
    fun gateway(kit: AiKit, data: AssistantData): LlmGateway = kit.gateway(
        TurnPlanner { input ->
            val texts = data.texts()
            val block = if (input.useContext) {
                val full = data.dataBlock(AssistantPrompts.CHAT_DATA_DAYS, texts)
                if (TokenEstimate.of(full) <= PromptBudget.MAX_TOKENS) full
                else PromptBudget.fitDays(AssistantPrompts.CHAT_DATA_DAYS) { d -> TokenEstimate.of(data.dataBlock(d, texts)) }
                    ?.let { data.dataBlock(it, texts) }
            } else {
                null
            }
            TurnPlan.Direct(AssistantPrompts.chatSystem(texts, block))
        },
    )

    @Provides
    @Singleton
    fun chat(kit: AiKit, gateway: LlmGateway, @ApplicationScope scope: CoroutineScope): AiChatController =
        AiChatController(gateway, kit.chatPrefs, scope, contextAvailable = true, defaultUseContext = true)
}
