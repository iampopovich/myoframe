package io.github.iampopovich.myoframe.catalog.search

import io.github.iampopovich.myoframe.catalog.model.Exercise
import kotlin.math.abs
import kotlin.math.min

/**
 * Forgiving exercise search (spec 4.1): gym abbreviations (db, rdl, ohp), prefixes ("присед"
 * finds "приседания"), and typos (one or two edits depending on word length). Every query word
 * must match something; results are ranked by match quality, then by shorter name.
 *
 * [terms] gives the searchable words of an exercise besides its names (equipment, localized
 * muscle names), so the caller decides what is searchable in the current language.
 */
class ExerciseSearch(
    exercises: List<Exercise>,
    private val language: String,
    terms: (Exercise) -> List<String> = { emptyList() },
) {
    private class Entry(val exercise: Exercise, val tokens: List<String>, val nameLength: Int)

    private val entries = exercises.map { e ->
        val names = e.name.values.values
        Entry(e, (names + terms(e)).flatMap(::tokenize).distinct(), e.name[language].length)
    }

    fun search(query: String): List<Exercise> {
        val words = tokenize(query)
        if (words.isEmpty()) return entries.sortedBy { it.exercise.name[language].lowercase() }.map { it.exercise }
        // Each query word is either itself or its alias phrase (all words of the phrase must match).
        val alternatives = words.map { w -> listOfNotNull(listOf(w), ALIASES[w]?.let(::tokenize)) }
        return entries.mapNotNull { entry ->
            var total = 0
            for (alts in alternatives) {
                val best = alts.maxOf { phrase -> phraseScore(phrase, entry.tokens) }
                if (best == 0) return@mapNotNull null
                total += best
            }
            entry to total
        }.sortedWith(compareByDescending<Pair<Entry, Int>> { it.second }.thenBy { it.first.nameLength })
            .map { it.first.exercise }
    }

    private fun phraseScore(phrase: List<String>, tokens: List<String>): Int {
        var sum = 0
        for (w in phrase) {
            val s = tokens.maxOfOrNull { wordScore(w, it) } ?: 0
            if (s == 0) return 0
            sum += s
        }
        return sum / phrase.size
    }

    companion object {
        /** Gym slang -> what it means. Keys are single normalized words. */
        val ALIASES = mapOf(
            "db" to "dumbbell", "bb" to "barbell", "kb" to "kettlebell", "ez" to "ez curl",
            "rdl" to "romanian deadlift", "sldl" to "stiff legged deadlift", "ohp" to "military press",
            "bp" to "bench press", "dl" to "deadlift", "bss" to "split squat",
            "гантели" to "dumbbell", "штанга" to "barbell", "гиря" to "kettlebell",
            "рдл" to "romanian deadlift", "становая" to "deadlift", "жим" to "press",
        )

        private val SEPARATORS = Regex("[^\\p{L}\\p{N}]+")

        fun tokenize(text: String): List<String> =
            text.lowercase().replace('ё', 'е').split(SEPARATORS).filter { it.isNotEmpty() }

        /** 3 exact, 2 prefix, 1 typo-tolerant match, 0 no match. */
        fun wordScore(query: String, token: String): Int = when {
            query == token -> 3
            query.length >= 2 && token.startsWith(query) -> 2
            query.length >= 4 && withinEdits(query, token.take(query.length + 1), if (query.length >= 7) 2 else 1) -> 1
            else -> 0
        }

        /** Optimal string alignment distance (adjacent swaps count as one edit) <= [max]. */
        fun withinEdits(a: String, b: String, max: Int): Boolean {
            if (abs(a.length - b.length) > max + 1) return false
            val d = Array(a.length + 1) { IntArray(b.length + 1) }
            for (i in 0..a.length) d[i][0] = i
            for (j in 0..b.length) d[0][j] = j
            for (i in 1..a.length) for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = min(min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = min(v, d[i - 2][j - 2] + 1)
                d[i][j] = v
            }
            // The token is cut to query length + 1, so also accept a match on its first a.length chars.
            return minOf(d[a.length][b.length], d[a.length][minOf(a.length, b.length)]) <= max
        }
    }
}
