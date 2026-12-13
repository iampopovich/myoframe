package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.aikit.core.PromptLanguage
import io.github.iampopovich.myoframe.wellbeing.data.PromptData
import java.time.LocalDate
import java.time.ZoneId

/**
 * LLM-facing texts of the Assistant tab. All English; the first line names the answer language from the
 * app locale. Internal only: the user never sees or edits a prompt (Alex, 13.12.2026). The app computes
 * nothing about the data; all analysis and advice come from the model.
 */
object AssistantPrompts {
    /** Period of records the chat gets with "use my data". */
    const val CHAT_DATA_DAYS = 30

    const val ANALYSIS_INSTRUCTION =
        "You are a careful sports scientist and psychologist. Below are my raw records from a training app: wellbeing check-ins, " +
            "notes, workouts, body weight, questionnaires and reaction tests. Analyse how training affects my recovery, mood, stress, " +
            "sleep and ability to handle mental load (work, study). Look at the next day and two days after hard, light and rest days, " +
            "and at the change from before to after a workout. Describe patterns as observations with the numbers behind them, say how " +
            "confident you are, and do not diagnose. Suggest practical changes to training and recovery. If the records show persistent " +
            "low mood, hopelessness or thoughts of self-harm, say so gently and recommend talking to a doctor or psychologist, with how " +
            "to find a helpline. If there are too few records for a conclusion, say what to record. Use Markdown headings and lists."

    const val CHAT_ROLE =
        "You are the assistant in Myoframe, a workout and wellbeing journal app. The app itself draws no conclusions; you give the " +
            "analysis and advice. Answer briefly and to the point, the question that was asked. Do not diagnose; for persistent low " +
            "mood or thoughts of self-harm recommend a doctor, a psychologist or a helpline. Use Markdown when it helps."

    data class Request(val system: String, val user: String) {
        /** What is stored with the report (never shown in the UI). */
        val fullText: String get() = system + "\n\n" + user
    }

    fun analysis(
        languageTag: String,
        from: LocalDate,
        to: LocalDate,
        data: PromptData,
        exerciseName: (String) -> String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Request = Request(
        system = PromptLanguage.languageLine(languageTag) + "\n" + ANALYSIS_INSTRUCTION,
        user = PromptBuilder.dataBlock(from, to, data, PromptSections(), exerciseName, zone),
    )

    /** Chat system prompt; [dataBlock] = the user's records when "use my data" is on. */
    fun chatSystem(languageTag: String, dataBlock: String?): String = buildString {
        appendLine(PromptLanguage.languageLine(languageTag))
        append(CHAT_ROLE)
        if (dataBlock != null) {
            appendLine()
            appendLine()
            appendLine("The user's own records follow. Use them when the question is about the user; do not repeat them back.")
            append(dataBlock)
        }
    }
}
