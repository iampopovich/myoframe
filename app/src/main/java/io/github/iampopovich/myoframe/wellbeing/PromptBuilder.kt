package io.github.iampopovich.myoframe.wellbeing

import io.github.iampopovich.myoframe.tracker.data.SetEntity
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import io.github.iampopovich.myoframe.wellbeing.data.PromptData
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the user chose to put into the prompt. */
data class PromptSections(
    val checkIns: Boolean = true,
    val notes: Boolean = true,
    val workouts: Boolean = true,
    val bodyWeight: Boolean = true,
    val questionnaires: Boolean = true,
    val reactionTests: Boolean = true,
)

/**
 * Turns raw records into the text of an LLM request (spec 4.10). Formatting only: values are
 * printed exactly as stored, nothing is summed, averaged, scored or interpreted — all analysis
 * is the LLM's job. Everything here is English (every model reads it); the answer language is set
 * by the first line of the instruction. The text is internal: it goes to the LLM and is never shown.
 */
object PromptBuilder {
    /** Built-in state tags (ids are also their English names in the prompt). */
    val BUILTIN_TAGS = listOf("low", "apathy", "uplifted", "calm", "anxious", "irritated", "focused", "scattered", "energetic", "drained")

    private val dayTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
    private val time = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    /** [instruction], an empty line, then the [dataBlock]. */
    fun build(
        instruction: String,
        from: LocalDate,
        to: LocalDate,
        data: PromptData,
        sections: PromptSections,
        exerciseName: (String) -> String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = instruction.trim() + "\n\n" + dataBlock(from, to, data, sections, exerciseName, zone)

    /** The raw records of the period with a short legend of the scales. */
    fun dataBlock(
        from: LocalDate,
        to: LocalDate,
        data: PromptData,
        sections: PromptSections = PromptSections(),
        exerciseName: (String) -> String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = buildString {
        fun ts(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(dayTime)
        appendLine("=== DATA: $from .. $to (raw records from the Myoframe app, as entered by the user) ===")
        appendLine("Scales: mood -3..+3 (low..high); energy, calm (1 = anxious/tense, 5 = calm), stress, motivation, focus, sleep quality 1..5;")
        appendLine("Hooper items (sleep, stress, fatigue, muscle soreness) 1..7 (1 = very good, 7 = very bad); cognitive load of the day low/mid/high.")
        appendLine("Entry kinds: morning = morning check-in, pre/post = right before/after the workout with the given session id, adhoc = any time.")
        appendLine("Missing values were not entered (not zero).")

        if (sections.checkIns || sections.notes) {
            appendLine()
            appendLine("## Wellbeing entries")
            val entries = data.entries.filter { e ->
                (sections.checkIns && e.hasValues()) || (sections.notes && (e.note.isNotBlank() || e.tagList.isNotEmpty()))
            }
            if (entries.isEmpty()) appendLine("(none)")
            entries.forEach { e -> appendLine(entryLine(ts(e.at), e, sections)) }
        }

        if (sections.workouts) {
            appendLine()
            appendLine("## Workouts (weight kg x reps, or hold seconds; RIR = reps in reserve; W = warm-up set)")
            if (data.sessions.isEmpty()) appendLine("(none)")
            val setsBySession = data.sets.groupBy { it.sessionId }
            data.sessions.forEach { s ->
                val end = s.endedAt?.let { Instant.ofEpochMilli(it).atZone(zone).format(time) } ?: "not finished"
                append("session ${s.id}: ${ts(s.startedAt)} - $end")
                s.rpe?.let { append(" | session RPE $it/10") }
                if (s.note.isNotBlank()) append(" | note: \"${s.note.oneLine()}\"")
                appendLine()
                setsBySession[s.id].orEmpty().groupBy { it.exerciseId }.forEach { (id, sets) ->
                    appendLine("  ${exerciseName(id)}: " + sets.joinToString(", ") { setText(it) })
                }
            }
        }

        if (sections.bodyWeight) {
            appendLine()
            appendLine("## Body weight (kg)")
            if (data.weights.isEmpty()) appendLine("(none)")
            data.weights.forEach { appendLine("${LocalDate.ofEpochDay(it.epochDay)}: ${it.kg}") }
        }

        if (sections.questionnaires) {
            appendLine()
            appendLine("## WHO-5 questionnaire answers (items in order: cheerful and in good spirits; calm and relaxed;")
            appendLine("active and vigorous; woke up fresh and rested; daily life filled with interesting things.")
            appendLine("Each 0..5: 5 = all of the time, 0 = at no time; over the last two weeks)")
            if (data.checks.isEmpty()) appendLine("(none)")
            data.checks.forEach { appendLine("${ts(it.at)} ${it.instrument}: ${it.answers}") }
        }

        if (sections.reactionTests) {
            appendLine()
            appendLine("## Reaction tests (60 s, tap when the signal appears; reaction times in ms in order, F = false start)")
            if (data.reactions.isEmpty()) appendLine("(none)")
            data.reactions.forEach { appendLine("${ts(it.at)}: ${it.trialsMs}") }
        }
    }

    private fun MoodEntryEntity.hasValues() = listOf(mood, energy, calm, stress, motivation, focus, sleepQ, hooperSleep, hooperStress, hooperFatigue, hooperDoms)
        .any { it != null } || sleepH != null || cognitiveLoad != null

    private fun entryLine(at: String, e: MoodEntryEntity, sections: PromptSections): String {
        val parts = mutableListOf("$at ${e.kind}" + (e.sessionId?.let { " (session $it)" } ?: ""))
        if (sections.checkIns) {
            e.mood?.let { parts += "mood ${if (it > 0) "+$it" else "$it"}" }
            e.energy?.let { parts += "energy $it" }
            e.calm?.let { parts += "calm $it" }
            e.stress?.let { parts += "stress $it" }
            e.motivation?.let { parts += "motivation $it" }
            e.focus?.let { parts += "focus $it" }
            e.cognitiveLoad?.let { parts += "cognitive load $it" }
            e.sleepH?.let { parts += "slept ${it}h" }
            e.sleepQ?.let { parts += "sleep quality $it" }
            val hooper = listOf("sleep" to e.hooperSleep, "stress" to e.hooperStress, "fatigue" to e.hooperFatigue, "soreness" to e.hooperDoms)
                .filter { it.second != null }
            if (hooper.isNotEmpty()) parts += "Hooper " + hooper.joinToString(" ") { "${it.first} ${it.second}" }
        }
        if (sections.notes) {
            if (e.tagList.isNotEmpty()) parts += "tags: " + e.tagList.joinToString(", ")
            if (e.note.isNotBlank()) parts += "note: \"${e.note.oneLine()}\""
        }
        return parts.joinToString(" | ")
    }

    private fun setText(s: SetEntity): String {
        val amount = when {
            s.durationS != null -> "${s.durationS}s"
            s.weight != null && s.reps != null -> "${fmt(s.weight)}x${s.reps}"
            s.reps != null -> "${s.reps}"
            else -> "?"
        }
        val rir = s.rir?.let { " RIR $it" } ?: ""
        val w = if (s.kind == SetEntity.KIND_WARMUP) " W" else ""
        return amount + rir + w
    }

    private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()
    private fun String.oneLine() = replace('\n', ' ').replace("\"", "'").trim()
}
