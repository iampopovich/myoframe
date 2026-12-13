package io.github.iampopovich.myoframe.feature.wellbeing

import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import java.text.NumberFormat
import java.util.Locale

/** UI labels for [entrySummary] (string resources in the app, plain strings in tests). */
data class EntryLabels(
    val mood: String,
    val energy: String,
    val calm: String,
    val stress: String,
    val motivation: String,
    val focus: String,
    val load: String,
    val loadLow: String,
    val loadMid: String,
    val loadHigh: String,
    val sleepHours: String,
    val sleepQuality: String,
    val hooper: String,
    val hooperSleep: String,
    val hooperStress: String,
    val hooperFatigue: String,
    val hooperDoms: String,
)

/**
 * Every stored value of a wellbeing entry, labelled, in the order of the form; nothing computed.
 * Untouched fields (null) are left out. [tag] turns a stored tag id into its label.
 */
fun entrySummary(e: MoodEntryEntity, l: EntryLabels, locale: Locale, tag: (String) -> String): String {
    val hours = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }
    val hooper = listOfNotNull(
        e.hooperSleep?.let { "${l.hooperSleep} $it" },
        e.hooperStress?.let { "${l.hooperStress} $it" },
        e.hooperFatigue?.let { "${l.hooperFatigue} $it" },
        e.hooperDoms?.let { "${l.hooperDoms} $it" },
    )
    return listOfNotNull(
        e.mood?.let { l.mood + " " + (if (it > 0) "+$it" else "$it") },
        e.energy?.let { "${l.energy} $it" },
        e.calm?.let { "${l.calm} $it" },
        e.stress?.let { "${l.stress} $it" },
        e.motivation?.let { "${l.motivation} $it" },
        e.focus?.let { "${l.focus} $it" },
        e.cognitiveLoad?.let {
            l.load + " " + when (it) {
                "low" -> l.loadLow
                "mid" -> l.loadMid
                "high" -> l.loadHigh
                else -> it
            }
        },
        e.sleepH?.let { "${l.sleepHours} ${hours.format(it)}" },
        e.sleepQ?.let { "${l.sleepQuality} $it" },
        hooper.takeIf { it.isNotEmpty() }?.let { l.hooper + ": " + it.joinToString(", ") },
        e.tagList.takeIf { it.isNotEmpty() }?.joinToString(", ") { tag(it) },
        e.note.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
}
