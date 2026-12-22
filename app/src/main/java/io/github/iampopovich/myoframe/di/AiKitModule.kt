package io.github.iampopovich.myoframe.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.iampopovich.aikit.agent.Agent
import io.github.iampopovich.aikit.agent.LearningOptions
import io.github.iampopovich.aikit.context.contextSource
import io.github.iampopovich.aikit.core.AiKit
import io.github.iampopovich.aikit.core.AiKitConfig
import io.github.iampopovich.aikit.core.AiStorage
import io.github.iampopovich.aikit.core.LlmGateway
import io.github.iampopovich.aikit.ui.AiChatController
import io.github.iampopovich.myoframe.feature.assistant.AssistantData
import io.github.iampopovich.myoframe.feature.assistant.assistantPack
import io.github.iampopovich.myoframe.feature.assistant.findExercisesTool
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.wellbeing.PromptBudget
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.settings.AppLanguage
import javax.inject.Singleton

/** android-ai-kit wiring (android-ai-kit spec 6.2): the library has no DI of its own. */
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
     * The assistant: experts and catalog from [assistantPack], notes and skills it learns by itself. With "use my
     * data" on, a question goes with the athlete profile and the records of the last 30 days. When they do not fit,
     * they are cut to the longest last-N-days period that does; the prompt says so and the chat shows "Used the last
     * N days of records" with the answer.
     */
    @Provides
    @Singleton
    fun agent(@ApplicationContext context: Context, kit: AiKit, data: AssistantData, index: LibraryIndex, @ApplicationScope scope: CoroutineScope): Agent {
        val findExercises = findExercisesTool(index::get)
        // The same for the assistant and the experts of one question, so the last value is the right one.
        val trimNote = AtomicReference<String?>()
        return kit.agent(
            pack = { AppLanguage.localized(context).let { c -> assistantPack(data.texts(), { c.getString(it.title) }, findExercises) } },
            scope = scope,
            sources = listOf(
                contextSource("athlete_profile", "Athlete profile", droppable = false) { data.profileText() },
                contextSource("records", "Records", droppable = false) {
                    val records = data.chatRecords()
                    val res = AppLanguage.localized(context).resources
                    trimNote.set(
                        when {
                            !records.trimmed -> null
                            records.days == 0 -> res.getString(R.string.as_chat_trimmed_none)
                            else -> res.getQuantityString(R.plurals.as_chat_trimmed, records.days, records.days)
                        },
                    )
                    records.text
                },
            ),
            // The memory written before v0.20 had up to 40 lines: leave it room.
            learning = LearningOptions(memoryChars = 4_000),
            budgetTokens = PromptBudget.MAX_TOKENS,
            note = { sent -> trimNote.get()?.takeIf { sent.context.isNotEmpty() } },
        )
    }

    @Provides
    fun gateway(agent: Agent): LlmGateway = agent.gateway

    @Provides
    @Singleton
    fun chat(kit: AiKit, agent: Agent, @ApplicationScope scope: CoroutineScope): AiChatController =
        AiChatController(agent.gateway, kit.chatPrefs, scope, contextAvailable = true, defaultUseContext = true, onAnswer = agent::onAnswer)
}
