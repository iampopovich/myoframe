package io.github.iampopovich.myoframe.pose.analysis.spec

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Technique rules of one exercise as data (spec 4.5): new rules come as JSON, not code.
 *
 * Expressions: `agg(feature)` where agg is min, max, mean, range or std and feature is
 * knee, hip, ankle, elbow, shoulder, wrist_rise (on the segment's side), `<joint>_left`/`<joint>_right`,
 * `<joint>_other` (the side opposite to the segment's side), `torso` (lean from vertical, 180 =
 * upside down), `leg_lean` (legs from vertical down, 180 = legs up), `nose_rise` or `hip_lift`.
 * `*_rise` and `hip_lift` are in torso lengths, not degrees.
 * Also `duration()` in seconds, `asym(<joint>)` = |mean left - mean right|, `top(<joint>)` /
 * `bottom(<joint>)` = high/low value over both sides together, `cycles(<feature>)` =
 * number of fast oscillations and `cadence(<feature>)` = oscillations per minute.
 * Conditions: `<90`, `<=90`, `>160`, `>=160`, `40..80`.
 */
@Serializable
data class TechniqueSpec(
    /** Catalog exercise id. */
    val exercise: String,
    val kind: Kind,
    val view: List<String> = listOf("side"),
    /** Joint whose angle drives rep counting and side choice. */
    val primary: Primary,
    val rep: RepRule? = null,
    val hold: HoldRule? = null,
    val metrics: List<MetricSpec> = emptyList(),
    /** Cue per `metricId.warn` / `metricId.bad`, localized. */
    val cues: Map<String, Text> = emptyMap(),
) {
    @Serializable enum class Kind { reps, hold }

    @Serializable
    data class Primary(
        val joint: String,
        /** visible: side seen best; bent: side where the joint is more flexed; left/right. */
        val side: String = "visible",
    )

    /**
     * A rep counts only when every [require] condition holds over it (filters look-alike moves).
     * [start] = "top" (rest high: squat, curl) or "bottom" (rest low: overhead press, lateral raise).
     * [mode] = "threshold" (down/up hysteresis) or "cycle" (fast oscillation such as jump rope:
     * down/up are unused, segments are bouts of continuous cycles; see OscillationCounter).
     */
    @Serializable
    data class RepRule(
        val down: String = "",
        val up: String = "",
        val require: List<PoseCondition> = emptyList(),
        val start: String = "top",
        val mode: String = "threshold",
    )

    /** A hold is this exercise when every [pose] condition holds; [targetS] is the goal time. */
    @Serializable
    data class HoldRule(val pose: List<PoseCondition>, val targetS: Float = 20f)

    @Serializable
    data class PoseCondition(val expr: String, val cond: String)

    @Serializable
    data class MetricSpec(
        val id: String,
        val expr: String,
        val good: String? = null,
        val warn: String? = null,
        val unit: String = "°",
        val view: String? = null,
    )

    @Serializable
    data class Text(val en: String, val ru: String? = null) {
        fun get(lang: String): String = if (lang == "ru" && ru != null) ru else en
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): TechniqueSpec = json.decodeFromString(serializer(), text)

        /** Specs bundled as resources under /specs (listed in /specs/index.txt). */
        fun bundled(): List<TechniqueSpec> {
            val loader = TechniqueSpec::class.java
            val index = loader.getResourceAsStream("/specs/index.txt")?.bufferedReader()?.readLines().orEmpty()
            return index.map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { name ->
                parse(loader.getResourceAsStream("/specs/$name")!!.bufferedReader().readText())
            }
        }
    }
}
