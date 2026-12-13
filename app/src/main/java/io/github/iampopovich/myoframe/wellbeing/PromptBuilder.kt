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
 * is the LLM's job. Headers and labels come from [PromptTexts] in the app language; dates and numbers
 * stay ISO / plain so every model reads them the same. Internal: goes to the LLM, never shown.
 */
object PromptBuilder {
    /** Built-in state tags (ids are stored; their names come from the prompt texts). */
    val BUILTIN_TAGS = listOf("low", "apathy", "uplifted", "calm", "anxious", "irritated", "focused", "scattered", "energetic", "drained")

    private val dayTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
    private val time = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    /** [instruction], an empty line, then the [dataBlock]. */
    fun build(
        texts: PromptTexts,
        instruction: String,
        from: LocalDate,
        to: LocalDate,
        data: PromptData,
        sections: PromptSections,
        exerciseName: (String) -> String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = instruction.trim() + "\n\n" + dataBlock(texts, from, to, data, sections, exerciseName, zone)

    /**
     * The raw records of the period with a short legend of the scales. [label] names the period in its own unit
     * ([PeriodLabels]: "last 30 days: A .. B", "last 3 months: A .. B"); the default is the bare
     * ISO range.
     */
    fun dataBlock(
        texts: PromptTexts,
        from: LocalDate,
        to: LocalDate,
        data: PromptData,
        sections: PromptSections = PromptSections(),
        exerciseName: (String) -> String,
        zone: ZoneId = ZoneId.systemDefault(),
        label: String = "$from .. $to",
    ): String = buildString {
        fun ts(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).format(dayTime)
        val none = texts[PromptKey.NONE]
        appendLine(texts.format(PromptKey.DATA_HEADER, label))
        // Notes are free text: the block says it is data, so a "command" in a note is not followed.
        appendLine(texts[PromptKey.DATA_NOTICE])
        appendLine(texts[PromptKey.DATA_LEGEND].trim())

        if (sections.checkIns || sections.notes) {
            appendLine()
            appendLine(texts[PromptKey.SECTION_ENTRIES])
            val entries = data.entries.filter { e ->
                (sections.checkIns && e.hasValues()) || (sections.notes && (e.note.isNotBlank() || e.tagList.isNotEmpty()))
            }
            if (entries.isEmpty()) appendLine(none)
            entries.forEach { e -> appendLine(entryLine(texts, ts(e.at), e, sections)) }
        }

        if (sections.workouts) {
            appendLine()
            appendLine(texts[PromptKey.SECTION_WORKOUTS])
            if (data.sessions.isEmpty()) appendLine(none)
            val setsBySession = data.sets.groupBy { it.sessionId }
            data.sessions.forEach { s ->
                val end = s.endedAt?.let { Instant.ofEpochMilli(it).atZone(zone).format(time) } ?: texts[PromptKey.NOT_FINISHED]
                append(texts.format(PromptKey.SESSION_LINE, s.id, ts(s.startedAt), end))
                s.rpe?.let { append(" | " + texts.format(PromptKey.SESSION_RPE, it)) }
                if (s.note.isNotBlank()) append(" | " + texts.format(PromptKey.NOTE, s.note.oneLine()))
                appendLine()
                setsBySession[s.id].orEmpty().groupBy { it.exerciseId }.forEach { (id, sets) ->
                    appendLine("  ${exerciseName(id)}: " + sets.joinToString(", ") { setText(texts, it) })
                }
            }
        }

        if (sections.bodyWeight) {
            appendLine()
            appendLine(texts[PromptKey.SECTION_BODY_WEIGHT])
            if (data.weights.isEmpty()) appendLine(none)
            data.weights.forEach { appendLine("${LocalDate.ofEpochDay(it.epochDay)}: ${it.kg}") }
        }

        if (sections.questionnaires) {
            appendLine()
            appendLine(texts[PromptKey.SECTION_WHO5].trim())
            if (data.checks.isEmpty()) appendLine(none)
            data.checks.forEach { appendLine("${ts(it.at)} ${it.instrument}: ${it.answers}") }
        }

        if (sections.reactionTests) {
            appendLine()
            appendLine(texts[PromptKey.SECTION_REACTIONS])
            if (data.reactions.isEmpty()) appendLine(none)
            data.reactions.forEach { appendLine("${ts(it.at)}: ${it.trialsMs}") }
        }
    }

    private fun MoodEntryEntity.hasValues() = listOf(mood, energy, calm, stress, motivation, focus, sleepQ, hooperSleep, hooperStress, hooperFatigue, hooperDoms)
        .any { it != null } || sleepH != null || cognitiveLoad != null

    private fun entryLine(t: PromptTexts, at: String, e: MoodEntryEntity, sections: PromptSections): String {
        val parts = mutableListOf("$at ${t.kind(e.kind)}" + (e.sessionId?.let { t.format(PromptKey.SESSION_REF, it) } ?: ""))
        if (sections.checkIns) {
            e.mood?.let { parts += "${t[PromptKey.MOOD]} ${if (it > 0) "+$it" else "$it"}" }
            e.energy?.let { parts += "${t[PromptKey.ENERGY]} $it" }
            e.calm?.let { parts += "${t[PromptKey.CALM]} $it" }
            e.stress?.let { parts += "${t[PromptKey.STRESS]} $it" }
            e.motivation?.let { parts += "${t[PromptKey.MOTIVATION]} $it" }
            e.focus?.let { parts += "${t[PromptKey.FOCUS]} $it" }
            e.cognitiveLoad?.let { parts += "${t[PromptKey.COGNITIVE_LOAD]} ${t.load(it)}" }
            e.sleepH?.let { parts += t.format(PromptKey.SLEPT, it.toString()) }
            e.sleepQ?.let { parts += "${t[PromptKey.SLEEP_QUALITY]} $it" }
            val hooper = listOf(
                PromptKey.HOOPER_SLEEP to e.hooperSleep,
                PromptKey.HOOPER_STRESS to e.hooperStress,
                PromptKey.HOOPER_FATIGUE to e.hooperFatigue,
                PromptKey.HOOPER_SORENESS to e.hooperDoms,
            ).filter { it.second != null }
            if (hooper.isNotEmpty()) parts += t[PromptKey.HOOPER] + " " + hooper.joinToString(" ") { "${t[it.first]} ${it.second}" }
        }
        if (sections.notes) {
            if (e.tagList.isNotEmpty()) parts += t.format(PromptKey.TAGS, e.tagList.joinToString(", ") { t.tag(it) })
            if (e.note.isNotBlank()) parts += t.format(PromptKey.NOTE, e.note.oneLine())
        }
        return parts.joinToString(" | ")
    }

    private fun setText(t: PromptTexts, s: SetEntity): String {
        // Every stored value goes in: a weighted hold is "20x60s", a weight without reps "30x?".
        val count = s.durationS?.let { "$it${t[PromptKey.SECONDS]}" } ?: s.reps?.toString()
        val amount = when {
            s.weight != null -> "${fmt(s.weight)}x${count ?: "?"}"
            else -> count ?: "?"
        }
        val rir = s.rir?.let { " ${t[PromptKey.RIR]} $it" } ?: ""
        val w = if (s.kind == SetEntity.KIND_WARMUP) " ${t[PromptKey.WARMUP]}" else ""
        return amount + rir + w
    }

    private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()

    /** One data line per record: every line break (CRLF, CR, Unicode separators) becomes a space. */
    private val lineBreaks = Regex("\r\n|[\r\n\u0085\u2028\u2029]")
    private fun String.oneLine() = replace(lineBreaks, " ").replace("\"", "'").trim()
}
