package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.myoframe.wellbeing.data.PromptData
import java.time.LocalDate
import java.time.ZoneId

/**
 * LLM requests of the Assistant tab, built from [PromptTexts] in the app language (an RU user gets an
 * RU prompt and an RU answer). Internal only: the user never sees or edits a prompt (Alex, 13.12.2026).
 * The app computes nothing about the data; all analysis and advice come from the model.
 */
object AssistantPrompts {
    /** Period of records the chat gets with "use my data". */
    const val CHAT_DATA_DAYS = 30

    data class Request(val system: String, val user: String) {
        /** What is stored with the report (never shown in the UI). */
        val fullText: String get() = system + "\n\n" + user
    }

    fun analysis(
        texts: PromptTexts,
        from: LocalDate,
        to: LocalDate,
        data: PromptData,
        exerciseName: (String) -> String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Request = Request(
        system = texts[PromptKey.ANSWER_LANGUAGE] + "\n" + texts[PromptKey.ANALYSIS_INSTRUCTION],
        user = PromptBuilder.dataBlock(texts, from, to, data, PromptSections(), exerciseName, zone),
    )

    /** Chat system prompt; [dataBlock] = the user's records when "use my data" is on. */
    fun chatSystem(texts: PromptTexts, dataBlock: String?): String = buildString {
        appendLine(texts[PromptKey.ANSWER_LANGUAGE])
        append(texts[PromptKey.CHAT_ROLE])
        if (dataBlock != null) {
            appendLine()
            appendLine()
            appendLine(texts[PromptKey.CHAT_DATA_INTRO])
            append(dataBlock)
        }
    }
}
