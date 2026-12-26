package io.github.iampopovich.myoframe.pose.analysis.spec

import io.github.iampopovich.myoframe.pose.analysis.Angle
import io.github.iampopovich.myoframe.pose.analysis.BlazePose
import io.github.iampopovich.myoframe.pose.analysis.FeatureFrame
import io.github.iampopovich.myoframe.pose.analysis.Features
import io.github.iampopovich.myoframe.pose.analysis.Hold
import io.github.iampopovich.myoframe.pose.analysis.Landmark
import io.github.iampopovich.myoframe.pose.analysis.OscillationCounter
import io.github.iampopovich.myoframe.pose.analysis.PoseAnalyzer
import io.github.iampopovich.myoframe.pose.analysis.PoseFrame
import io.github.iampopovich.myoframe.pose.analysis.SyntheticPose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** M5c: new features, bottom-start reps, jump rope cycles and calisthenics holds. */
class M5cTest {
    private val specs = TechniqueSpec.bundled().associateBy { it.exercise }

    // ------------------------------------------------------------------ features

    private fun lm(x: Float, y: Float) = Landmark(x / 1000f, y / 1000f, 0f, 0.99f)

    @Test
    fun `upside down body gives torso and legs near 180 and wrists below the shoulders`() {
        // Handstand seen from the side: hands on the floor (y=900), head down, feet up.
        val p = MutableList(BlazePose.COUNT) { lm(500f, 500f) }
        p[BlazePose.NOSE] = lm(500f, 760f)
        p[BlazePose.LEFT_WRIST] = lm(495f, 900f); p[BlazePose.RIGHT_WRIST] = lm(505f, 900f)
        p[BlazePose.LEFT_ELBOW] = lm(495f, 780f); p[BlazePose.RIGHT_ELBOW] = lm(505f, 780f)
        p[BlazePose.LEFT_SHOULDER] = lm(495f, 660f); p[BlazePose.RIGHT_SHOULDER] = lm(505f, 660f)
        p[BlazePose.LEFT_HIP] = lm(495f, 390f); p[BlazePose.RIGHT_HIP] = lm(505f, 390f)
        p[BlazePose.LEFT_KNEE] = lm(495f, 190f); p[BlazePose.RIGHT_KNEE] = lm(505f, 190f)
        p[BlazePose.LEFT_ANKLE] = lm(495f, 10f); p[BlazePose.RIGHT_ANKLE] = lm(505f, 10f)
        val f = Features.compute(SyntheticPose.track(listOf(PoseFrame(0, p))))[0]
        assertEquals(180f, f[Angle.TORSO_LEAN], 1f)
        assertEquals(180f, f[Angle.LEG_LEAN], 1f)
        assertEquals(-240f / 270f, f[Angle.LEFT_WRIST_RISE], 0.01f)
        assertTrue(f[Angle.NOSE_RISE] < 0)
    }

    @Test
    fun `standing person has legs at 0 and the nose above the shoulders`() {
        val f = Features.compute(SyntheticPose.track(listOf(PoseFrame(0, SyntheticPose.standing()))))[0]
        assertEquals(0f, f[Angle.TORSO_LEAN], 1f)
        assertEquals(0f, f[Angle.LEG_LEAN], 1f)
        assertTrue(f[Angle.NOSE_RISE] > 0.3f)
        // Arms hang: wrists 250 px below the shoulders, torso 270 px.
        assertEquals(-250f / 270f, f[Angle.LEFT_WRIST_RISE], 0.01f)
    }

    // ------------------------------------------------------------------ helpers

    private fun frames(seconds: Float, fps: Int = 30, values: (t: Float) -> Map<Angle, Float>): List<FeatureFrame> =
        (0 until (seconds * fps).toInt()).map { i ->
            val t = i.toFloat() / fps
            val a = FloatArray(Angle.entries.size) { Float.NaN }
            values(t).forEach { (k, v) -> a[k.ordinal] = v }
            FeatureFrame((t * 1000).toLong(), a)
        }

    /** 0 at rest, 1 at the turning point; [period] seconds per rep. */
    private fun phase(t: Float, period: Float = 2f) = (1 - cos(2 * PI * t / period)).toFloat() / 2

    private fun reps(id: String, f: List<FeatureFrame>) = SpecEngine.evaluate(specs.getValue(id), f, emptyList()).segments

    private fun both(m: MutableMap<Angle, Float>, left: Angle, right: Angle, v: Float) { m[left] = v; m[right] = v }

    // ------------------------------------------------------------------ reps

    private val press = frames(6f) { t ->
        val p = phase(t)
        mutableMapOf<Angle, Float>().apply {
            both(this, Angle.LEFT_ELBOW, Angle.RIGHT_ELBOW, 80f + 92f * p)
            both(this, Angle.LEFT_WRIST_RISE, Angle.RIGHT_WRIST_RISE, 0.1f + 0.95f * p)
            put(Angle.TORSO_LEAN, 5f)
        }
    }

    private val curl = frames(6f) { t ->
        val p = phase(t)
        mutableMapOf<Angle, Float>().apply {
            both(this, Angle.LEFT_ELBOW, Angle.RIGHT_ELBOW, 165f - 125f * p)
            both(this, Angle.LEFT_WRIST_RISE, Angle.RIGHT_WRIST_RISE, -0.95f + 0.8f * p)
            both(this, Angle.LEFT_SHOULDER, Angle.RIGHT_SHOULDER, 15f + 8f * p)
            put(Angle.TORSO_LEAN, 3f)
        }
    }

    @Test
    fun `overhead press starts at the bottom, every rep counts`() {
        val r = reps("standing_military_press", press)
        assertEquals(3, r.size)
        assertTrue(r.all { s -> s.metrics.first { it.id == "lockout" }.status == Status.GOOD })
        assertTrue("a press is not a curl", reps("barbell_curl", press).isEmpty())
    }

    @Test
    fun `curls are counted and are not presses`() {
        val r = reps("dumbbell_bicep_curl", curl)
        assertEquals(3, r.size)
        assertTrue(r.all { s -> s.metrics.first { it.id == "top" }.status == Status.GOOD })
        assertTrue(reps("standing_military_press", curl).isEmpty())
    }

    @Test
    fun `lateral raises to shoulder height`() {
        val f = frames(8f) { t ->
            val p = phase(t)
            mutableMapOf<Angle, Float>().apply {
                both(this, Angle.LEFT_SHOULDER, Angle.RIGHT_SHOULDER, 15f + 75f * p)
                both(this, Angle.LEFT_ELBOW, Angle.RIGHT_ELBOW, 165f)
                both(this, Angle.LEFT_WRIST_RISE, Angle.RIGHT_WRIST_RISE, -0.95f + 0.95f * p)
                put(Angle.TORSO_LEAN, 3f)
            }
        }
        val r = reps("side_lateral_raise", f)
        assertEquals(4, r.size)
        assertTrue(r.all { s -> s.metrics.first { it.id == "height" }.status == Status.GOOD })
    }

    @Test
    fun `crunches on the torso line`() {
        val f = frames(6f) { t ->
            mutableMapOf(Angle.TORSO_LEAN to 88f - 30f * phase(t)).apply {
                both(this, Angle.LEFT_KNEE, Angle.RIGHT_KNEE, 90f)
            }
        }
        assertEquals(3, reps("crunches", f).size)
    }

    // ------------------------------------------------------------------ jump rope

    /** 2.5 jumps/s, +-0.05 torso; [from]..[to] seconds of jumping, the rest standing. */
    private fun rope(fps: Int, vararg bouts: ClosedFloatingPointRange<Float>) = frames(24f, fps) { t ->
        val jumping = bouts.any { t in it }
        val hop = if (jumping) 0.05f * sin(2 * PI * 2.5 * t).toFloat() else 0f
        // Slow drift (the athlete moves towards the camera) must not count.
        mutableMapOf(Angle.HIP_LIFT to -1.9f + 0.02f * t + hop, Angle.TORSO_LEAN to 4f).apply {
            both(this, Angle.LEFT_KNEE, Angle.RIGHT_KNEE, if (jumping) 160f + 8f * sin(2 * PI * 2.5 * t).toFloat() else 175f)
        }
    }

    @Test
    fun `jump rope bouts and jump counts`() {
        val r = SpecEngine.evaluate(specs.getValue("rope_jumping"), rope(30, 1f..11f, 14f..22f), emptyList())
        assertEquals(2, r.segments.size)
        val jumps = r.segments.map { s -> s.metrics.first { it.id == "jumps" }.value }
        assertEquals(25f, jumps[0], 1f)
        assertEquals(20f, jumps[1], 1f)
        val cadence = r.segments[0].metrics.first { it.id == "cadence" }
        assertEquals(150f, cadence.value, 10f)
        assertEquals(Status.GOOD, cadence.status)
    }

    @Test
    fun `standing still is not jumping`() {
        val r = SpecEngine.evaluate(specs.getValue("rope_jumping"), rope(30), emptyList())
        assertTrue(r.segments.isEmpty())
    }

    /** Hops through the real pipeline: landmarks -> One Euro smoothing -> HIP_LIFT -> counter. */
    @Test
    fun `hops survive smoothing`() {
        for (fps in listOf(30f, 15f)) {
            val frames = SyntheticPose.frames(0, 10_000, fps) { ms ->
                val dy = 20f * sin(2 * PI * 2.5 * ms / 1000.0).toFloat() // 20 px of a 270 px torso
                SyntheticPose.standing(kneeLeft = 165f, kneeRight = 165f, jitter = 1.5f, seed = ms.toInt())
                    .map { it.copy(y = it.y - dy / SyntheticPose.SIZE) }
            }
            val a = PoseAnalyzer().analyze(SyntheticPose.track(frames, fps))
            val n = OscillationCounter().count(a.features, Angle.HIP_LIFT).size
            println("hops at $fps fps: $n of 25")
            if (fps == 30f) assertTrue("counted $n of 25", abs(n - 25) <= 1)
        }
    }

    private fun hopping(fps: Float, seconds: Int, heightPx: Float, shiftPx: (Long) -> Float = { 0f }) =
        SyntheticPose.frames(0, seconds * 1000L, fps) { ms ->
            val dy = heightPx * sin(2 * PI * 2.5 * ms / 1000.0).toFloat() + shiftPx(ms)
            SyntheticPose.standing(kneeLeft = 165f, kneeRight = 165f, jitter = 1.5f, seed = ms.toInt())
                .map { it.copy(y = it.y - dy / SyntheticPose.SIZE) }
        }

    private fun jumps(frames: List<PoseFrame>, fps: Float): List<Float> {
        val a = PoseAnalyzer().analyze(SyntheticPose.track(frames, fps))
        return SpecEngine.evaluate(specs.getValue("rope_jumping"), a.features, a.holds)
            .segments.map { s -> s.metrics.first { it.id == "jumps" }.value }
    }

    @Test
    fun `low hops are not smoothed away`() {
        val n = jumps(hopping(30f, 10, heightPx = 11f), 30f).sum()
        assertEquals(25f, n, 1f)
    }

    /** A video edited from two shots: the person is suddenly at another height of the frame. */
    @Test
    fun `a cut in the video splits the bout and keeps the jumps`() {
        val n = jumps(hopping(30f, 12, heightPx = 20f) { if (it < 6000) 0f else 300f }, 30f)
        assertEquals("$n", 2, n.size)
        assertEquals(30f, n.sum(), 2f)
    }

    @Test
    fun `landmark noise of a standing person is not jumping`() {
        assertEquals(emptyList<Float>(), jumps(hopping(30f, 20, heightPx = 0f), 30f))
    }

    // ------------------------------------------------------------------ holds

    private fun pose(values: Map<Angle, Float>): Pair<List<FeatureFrame>, Hold> {
        val f = frames(12f) { t -> values.mapValues { (_, v) -> v + 0.01f * sin(t * 7).toFloat() } }
        val means = FloatArray(Angle.entries.size) { i -> values[Angle.entries[i]] ?: Float.NaN }
        return f to Hold(f.first().timeMs, f.last().timeMs, means, null)
    }

    private fun matching(values: Map<Angle, Float>): List<String> {
        val (f, h) = pose(values)
        return specs.values.filter { it.kind == TechniqueSpec.Kind.hold && SpecEngine.matches(it, f, h) }.map { it.exercise }
    }

    private fun body(
        torso: Float, legs: Float, hip: Float, knee: Float, elbow: Float,
        wristL: Float, wristR: Float = wristL, nose: Float, shoulder: Float = 90f,
    ) = mapOf(
        Angle.TORSO_LEAN to torso, Angle.LEG_LEAN to legs,
        Angle.LEFT_HIP to hip, Angle.RIGHT_HIP to hip, Angle.LEFT_KNEE to knee, Angle.RIGHT_KNEE to knee,
        Angle.LEFT_ELBOW to elbow, Angle.RIGHT_ELBOW to elbow,
        Angle.LEFT_SHOULDER to shoulder, Angle.RIGHT_SHOULDER to shoulder,
        Angle.LEFT_WRIST_RISE to wristL, Angle.RIGHT_WRIST_RISE to wristR, Angle.NOSE_RISE to nose,
    )

    @Test
    fun `each calisthenics hold matches exactly its own spec`() {
        val cases = mapOf(
            "mf_handstand" to body(178f, 176f, 172f, 175f, 175f, -0.9f, nose = -0.3f, shoulder = 170f),
            "mf_front_lever" to body(92f, 90f, 175f, 175f, 170f, 0.9f, nose = 0.15f, shoulder = 60f),
            "mf_back_lever" to body(92f, 90f, 175f, 175f, 170f, 0.9f, nose = -0.15f, shoulder = 60f),
            "mf_human_flag" to body(90f, 92f, 172f, 175f, 170f, 0.8f, -0.5f, nose = 0f),
            "plank" to body(85f, 88f, 170f, 175f, 170f, -1.0f, nose = 0.1f),
            "mf_wall_sit" to body(5f, 42f, 92f, 90f, 170f, -1.2f, nose = 0.4f),
            "mf_l_sit" to body(15f, 85f, 95f, 172f, 172f, -0.9f, nose = 0.4f),
            "mf_bridge" to body(130f, 40f, 160f, 90f, 165f, -0.9f, nose = -0.3f, shoulder = 170f),
        )
        cases.forEach { (id, values) -> assertEquals(id, listOf(id), matching(values)) }
    }

    @Test
    fun `handstand metrics`() {
        val (f, h) = pose(body(178f, 176f, 172f, 175f, 175f, -0.9f, nose = -0.3f, shoulder = 170f))
        val seg = SpecEngine.evaluate(specs.getValue("mf_handstand"), f, listOf(h)).segments.single()
        assertEquals(Status.GOOD, seg.metrics.first { it.id == "body_line" }.status)
        assertEquals(Status.GOOD, seg.metrics.first { it.id == "sway" }.status)
        assertEquals(Status.WARN, seg.metrics.first { it.id == "hold_time" }.status) // 12 s of 30
    }
}
