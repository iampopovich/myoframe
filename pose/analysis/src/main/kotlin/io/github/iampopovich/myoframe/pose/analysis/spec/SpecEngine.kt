package io.github.iampopovich.myoframe.pose.analysis.spec

import io.github.iampopovich.myoframe.pose.analysis.Angle
import io.github.iampopovich.myoframe.pose.analysis.FeatureFrame
import io.github.iampopovich.myoframe.pose.analysis.Hold
import io.github.iampopovich.myoframe.pose.analysis.OscillationCounter
import io.github.iampopovich.myoframe.pose.analysis.Rep
import io.github.iampopovich.myoframe.pose.analysis.RepCounter
import io.github.iampopovich.myoframe.pose.analysis.Side
import kotlin.math.abs
import kotlin.math.sqrt

enum class Status { GOOD, WARN, BAD, NOT_RATED, INFO }

/** [coverage]: share of the segment's frames where the joint was visible, 0..1. */
data class MetricResult(val id: String, val value: Float, val unit: String, val status: Status, val coverage: Float = 1f) {
    /** Few frames behind the number: show it, but say so. */
    val lowCoverage: Boolean get() = coverage < 1f / 3
}

/** One rep or one hold judged by a spec. */
data class SegmentResult(
    val startMs: Long,
    val endMs: Long,
    val side: Side?,
    val metrics: List<MetricResult>,
) {
    /** Share of rated metrics that are good, 0..1; null if nothing could be rated. */
    val score: Float? get() {
        val rated = metrics.filter { it.status == Status.GOOD || it.status == Status.WARN || it.status == Status.BAD }
        if (rated.isEmpty()) return null
        return rated.sumOf { (if (it.status == Status.GOOD) 1.0 else if (it.status == Status.WARN) 0.5 else 0.0) }.toFloat() / rated.size
    }
}

/** A cue at a moment of the video: the worst segment of a metric that is not good. */
data class Finding(val metricId: String, val status: Status, val timeMs: Long, val cue: TechniqueSpec.Text?)

data class SpecResult(val spec: TechniqueSpec, val segments: List<SegmentResult>, val findings: List<Finding>) {
    val score: Float? get() = segments.mapNotNull { it.score }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
}

/**
 * Applies [TechniqueSpec]s to analysed features (spec 7.3: SpecEngine -> Metrics + Findings).
 * Pure Kotlin. Angles are NaN where points are not visible, so such metrics end NOT_RATED
 * instead of producing a confident wrong number (spec 4.5, honest limits).
 */
object SpecEngine {

    fun evaluate(spec: TechniqueSpec, features: List<FeatureFrame>, holds: List<Hold>): SpecResult {
        val segments = when (spec.kind) {
            TechniqueSpec.Kind.reps -> repSegments(spec, features)
            TechniqueSpec.Kind.hold -> mergeHolds(features, holds.mapNotNull { h -> holdSegment(spec, features, h) })
        }
        val results = segments.map { (range, side) -> judge(spec, features.slice(range), side) }
        return SpecResult(spec, results, findings(spec, results))
    }

    /** Holds of the video that match the spec's target pose. */
    fun matches(spec: TechniqueSpec, features: List<FeatureFrame>, hold: Hold): Boolean =
        spec.kind == TechniqueSpec.Kind.hold && holdSegment(spec, features, hold) != null

    private fun repSegments(spec: TechniqueSpec, features: List<FeatureFrame>): List<Pair<IntRange, Side?>> {
        val rule = spec.rep ?: return emptyList()
        val side = chooseSide(spec.primary, features)
        val angle = angleOf(spec.primary.joint, side) ?: return emptyList()
        if (rule.mode == "cycle") return cycleBouts(features, angle, side).filter { (range, s) ->
            val slice = features.slice(range)
            rule.require.all { c -> Condition.parse(c.cond).test(eval(c.expr, slice, s)) }
        }
        val down = Condition.parse(rule.down).limit
        val up = Condition.parse(rule.up).limit
        val reps = RepCounter(down, up, fromTop = rule.start != "bottom").count(features, angle)
            .map { indexRange(features, it.startMs, it.endMs) }
        // A rep ends exactly at the "up" threshold; the top (lockout) lies between reps. Extend each
        // rep to the middle of the pause around it, at most [TOP_PAD_MS] past the first/last rep.
        val pad = features.indexOfFirst { it.timeMs >= features.first().timeMs + TOP_PAD_MS }.coerceAtLeast(1)
        return reps.mapIndexed { i, r ->
            val start = if (i == 0) (r.first - pad).coerceAtLeast(0) else (reps[i - 1].last + r.first) / 2
            val end = if (i == reps.lastIndex) (r.last + pad).coerceAtMost(features.lastIndex) else (r.last + reps[i + 1].first) / 2
            start..end to side
        }.filter { (range, s) ->
            val slice = features.slice(range)
            rule.require.all { c -> Condition.parse(c.cond).test(eval(c.expr, slice, s)) }
        }
    }

    private fun holdSegment(spec: TechniqueSpec, features: List<FeatureFrame>, hold: Hold): Pair<IntRange, Side?>? {
        val rule = spec.hold ?: return null
        val range = indexRange(features, hold.startMs, hold.endMs)
        val slice = features.slice(range)
        val side = chooseSide(spec.primary, slice)
        val ok = rule.pose.all { c -> Condition.parse(c.cond).test(eval(c.expr, slice, side)) }
        return if (ok) range to side else null
    }

    /**
     * The hold segmenter splits a long stretch on small adjustments (17.7-22.6 + 22.8-26.2 s in the
     * test video). Neighbouring holds of the same pose and side are one hold for time and cues.
     */
    private fun mergeHolds(features: List<FeatureFrame>, parts: List<Pair<IntRange, Side?>>): List<Pair<IntRange, Side?>> {
        val out = mutableListOf<Pair<IntRange, Side?>>()
        for (p in parts) {
            val last = out.lastOrNull()
            if (last != null && last.second == p.second &&
                features[p.first.first].timeMs - features[last.first.last].timeMs <= MERGE_GAP_MS
            ) {
                out[out.lastIndex] = (last.first.first..p.first.last) to p.second
            } else {
                out += p
            }
        }
        return out
    }

    private fun judge(spec: TechniqueSpec, slice: List<FeatureFrame>, side: Side?): SegmentResult {
        val metrics = spec.metrics.map { m ->
            val v = eval(m.expr, slice, side)
            val coverage = coverage(m.expr, slice, side)
            val status = when {
                v.isNaN() -> Status.NOT_RATED
                m.good == null -> Status.INFO
                Condition.parse(m.good).test(v) -> Status.GOOD
                m.warn != null && Condition.parse(m.warn).test(v) -> Status.WARN
                else -> Status.BAD
            }
            MetricResult(m.id, v, m.unit, status, coverage)
        }
        return SegmentResult(slice.firstOrNull()?.timeMs ?: 0, slice.lastOrNull()?.timeMs ?: 0, side, metrics)
    }

    private fun findings(spec: TechniqueSpec, segments: List<SegmentResult>): List<Finding> =
        spec.metrics.mapNotNull { m ->
            val worst = segments.mapNotNull { s -> s.metrics.firstOrNull { it.id == m.id }?.let { s to it } }
                .filter { it.second.status == Status.WARN || it.second.status == Status.BAD }
                .maxByOrNull { it.second.status.ordinal } ?: return@mapNotNull null
            val key = "${m.id}.${if (worst.second.status == Status.BAD) "bad" else "warn"}"
            val cue = spec.cues[key] ?: spec.cues["${m.id}.bad"] ?: spec.cues["${m.id}.warn"]
            Finding(m.id, worst.second.status, worst.first.startMs, cue)
        }

    // --- expressions ---

    private val CALL = Regex("""^(\w+)\((\w*)\)$""")

    internal fun eval(expr: String, slice: List<FeatureFrame>, side: Side?): Float {
        if (slice.isEmpty()) return Float.NaN
        val m = CALL.matchEntire(expr.trim()) ?: error("bad expression: $expr")
        val (fn, arg) = m.destructured
        if (fn == "duration") return (slice.last().timeMs - slice.first().timeMs) / 1000f
        if (fn == "asym") {
            val l = series(slice, angleOf(arg, Side.LEFT) ?: return Float.NaN)
            val r = series(slice, angleOf(arg, Side.RIGHT) ?: return Float.NaN)
            return abs(mean(l) - mean(r))
        }
        if (fn == "top" || fn == "bottom") {
            // Both sides together: "is any hand above the head" without knowing which side is seen.
            val both = series(slice, angleOf(arg, Side.LEFT) ?: return Float.NaN) +
                series(slice, angleOf(arg, Side.RIGHT) ?: return Float.NaN)
            if (both.size < maxOf(MIN_FRAMES, (slice.size * MIN_SHARE).toInt())) return Float.NaN
            return percentile(both, if (fn == "top") 0.95f else 0.05f)
        }
        val angle = resolve(arg, side) ?: return Float.NaN
        if (fn == "cycles" || fn == "cadence") {
            val cycles = OscillationCounter().count(slice, angle)
            if (fn == "cycles") return cycles.size.toFloat()
            if (cycles.size < 2) return Float.NaN
            return cycles.size * 60_000f / (cycles.last().endMs - cycles.first().startMs).coerceAtLeast(1)
        }
        val values = series(slice, angle)
        // Almost never visible: not rated rather than a guess (far leg seen from the side).
        if (values.size < maxOf(MIN_FRAMES, (slice.size * MIN_SHARE).toInt())) return Float.NaN
        return when (fn) {
            "min" -> percentile(values, 0.05f)
            "max" -> percentile(values, 0.95f)
            "mean" -> mean(values)
            "range" -> percentile(values, 0.95f) - percentile(values, 0.05f)
            "std" -> std(values)
            else -> error("unknown function $fn")
        }
    }

    private fun coverage(expr: String, slice: List<FeatureFrame>, side: Side?): Float {
        val arg = CALL.matchEntire(expr.trim())?.groupValues?.get(2) ?: return 1f
        if (arg.isEmpty() || slice.isEmpty()) return 1f
        val angle = resolve(arg, side) ?: return 0f
        return slice.count { !it[angle].isNaN() }.toFloat() / slice.size
    }

    private const val MIN_FRAMES = 3
    private const val TOP_PAD_MS = 1000L
    private const val MERGE_GAP_MS = 1500L
    private const val MIN_SHARE = 0.05f
    private const val BOUT_GAP_MS = 1500L
    private const val MIN_BOUT_CYCLES = 5
    /** Torso lengths a second; a hop peaks at about 3. */
    private const val MAX_BODY_SPEED = 5f
    private const val RHYTHM_TOLERANCE = 0.35f
    private const val RHYTHM_SHARE = 0.7f

    /** Jump rope and the like: one segment per bout of continuous cycles, not one per jump. */
    private fun cycleBouts(features: List<FeatureFrame>, angle: Angle, side: Side?): List<Pair<IntRange, Side?>> {
        val bouts = mutableListOf<MutableList<Rep>>()
        for (shot in shots(features, angle)) {
            var bout: MutableList<Rep>? = null
            for (c in OscillationCounter().count(shot, angle)) {
                if (bout != null && c.bottomMs - bout.last().bottomMs <= BOUT_GAP_MS) bout += c
                else bout = mutableListOf(c).also { bouts += it }
            }
        }
        return bouts.filter { it.size >= MIN_BOUT_CYCLES && regular(it) }
            .map { indexRange(features, it.first().startMs, it.last().endMs) to side }
    }

    /** An edited video is cut into shots where the body moves faster than a person can: the count starts anew there. */
    private fun shots(features: List<FeatureFrame>, angle: Angle): List<List<FeatureFrame>> {
        val out = mutableListOf(mutableListOf<FeatureFrame>())
        var last: FeatureFrame? = null
        for (f in features) {
            if (f[angle].isNaN()) continue
            val prev = last
            if (prev != null && abs(f[angle] - prev[angle]) * 1000 > MAX_BODY_SPEED * (f.timeMs - prev.timeMs)) out += mutableListOf<FeatureFrame>()
            out.last() += f
            last = f
        }
        return out
    }

    /**
     * Jumping is a steady rhythm: >= 60/min and most intervals close to the median one, so a missed jump or a short
     * stumble does not discard the bout. Landmark noise has no such rhythm.
     */
    private fun regular(bout: List<Rep>): Boolean {
        val gaps = bout.zipWithNext { a, b -> (b.bottomMs - a.bottomMs).toFloat() }
        if (gaps.isEmpty()) return false
        val median = gaps.sorted()[gaps.size / 2]
        return median <= 1000f && gaps.count { abs(it - median) <= RHYTHM_TOLERANCE * median } >= RHYTHM_SHARE * gaps.size
    }

    /** Features without a side: torso, leg_lean, nose_rise, hip_lift. */
    private fun unsided(name: String): Angle? =
        if (name == "torso") Angle.TORSO_LEAN else Angle.entries.firstOrNull { it.side == null && it.name == name.uppercase() }

    private fun resolve(arg: String, side: Side?): Angle? = when {
        unsided(arg) != null -> unsided(arg)
        arg.endsWith("_left") -> angleOf(arg.removeSuffix("_left"), Side.LEFT)
        arg.endsWith("_right") -> angleOf(arg.removeSuffix("_right"), Side.RIGHT)
        arg.endsWith("_other") -> angleOf(arg.removeSuffix("_other"), if (side == Side.LEFT) Side.RIGHT else Side.LEFT)
        else -> angleOf(arg, side ?: Side.LEFT)
    }

    private fun angleOf(joint: String, side: Side?): Angle? {
        unsided(joint)?.let { return it }
        val s = side ?: Side.LEFT
        return Angle.entries.firstOrNull { it.side == s && it.name.endsWith("_" + joint.uppercase()) }
    }

    private fun chooseSide(primary: TechniqueSpec.Primary, slice: List<FeatureFrame>): Side? {
        if (unsided(primary.joint) != null) return null
        return when (primary.side) {
            "left" -> Side.LEFT
            "right" -> Side.RIGHT
            "bent" -> {
                val l = series(slice, angleOf(primary.joint, Side.LEFT)!!)
                val r = series(slice, angleOf(primary.joint, Side.RIGHT)!!)
                when {
                    l.isEmpty() -> Side.RIGHT
                    r.isEmpty() -> Side.LEFT
                    else -> if (mean(l) <= mean(r)) Side.LEFT else Side.RIGHT
                }
            }
            else -> {
                val l = series(slice, angleOf(primary.joint, Side.LEFT)!!).size
                val r = series(slice, angleOf(primary.joint, Side.RIGHT)!!).size
                if (l >= r) Side.LEFT else Side.RIGHT
            }
        }
    }

    private fun indexRange(features: List<FeatureFrame>, startMs: Long, endMs: Long): IntRange {
        val s = features.indexOfFirst { it.timeMs >= startMs }.coerceAtLeast(0)
        val e = features.indexOfLast { it.timeMs <= endMs }.coerceAtLeast(s)
        return s..e
    }

    private fun series(slice: List<FeatureFrame>, a: Angle): FloatArray =
        slice.map { it[a] }.filter { !it.isNaN() }.toFloatArray()

    private fun mean(v: FloatArray): Float = if (v.isEmpty()) Float.NaN else v.average().toFloat()

    private fun std(v: FloatArray): Float {
        if (v.size < 2) return Float.NaN
        val m = mean(v)
        return sqrt(v.sumOf { ((it - m) * (it - m)).toDouble() } / v.size).toFloat()
    }

    /** Robust extremes: a single flickering landmark must not decide depth. */
    private fun percentile(v: FloatArray, p: Float): Float {
        val s = v.sorted()
        return s[((s.size - 1) * p).toInt().coerceIn(0, s.size - 1)]
    }
}

/** `<90`, `<=90`, `>160`, `>=160`, `40..80`. */
internal class Condition(private val op: String, val limit: Float, private val hi: Float = Float.NaN) {
    fun test(v: Float): Boolean = !v.isNaN() && when (op) {
        "<" -> v < limit
        "<=" -> v <= limit
        ">" -> v > limit
        ">=" -> v >= limit
        ".." -> v in limit..hi
        else -> false
    }

    companion object {
        fun parse(s: String): Condition {
            val t = s.trim()
            if (".." in t) { val (a, b) = t.split(".."); return Condition("..", a.toFloat(), b.toFloat()) }
            val op = listOf("<=", ">=", "<", ">").first { t.startsWith(it) }
            return Condition(op, t.removePrefix(op).trim().toFloat())
        }
    }
}
