package io.github.iampopovich.myoframe.pose.analysis.spec

import io.github.iampopovich.myoframe.pose.analysis.Angle
import io.github.iampopovich.myoframe.pose.analysis.FeatureFrame
import io.github.iampopovich.myoframe.pose.analysis.PoseAnalyzer
import io.github.iampopovich.myoframe.pose.analysis.PoseTrackJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.cos

class SpecEngineTest {
    private val specs = TechniqueSpec.bundled().associateBy { it.exercise }

    /** Side-view squats: knee and hip go from [top] down to [bottomKnee]/[bottomHip] and back, 2 s per rep. */
    private fun squats(reps: Int, bottomKnee: Float, bottomHip: Float, lean: Float, hideHip: Boolean = false, oneLeg: Boolean = false): List<FeatureFrame> {
        val fps = 30
        return (0 until reps * 2 * fps).map { i ->
            val phase = (1 - cos(2 * PI * i / (2 * fps))).toFloat() / 2 // 0 top .. 1 bottom
            val a = FloatArray(Angle.entries.size) { Float.NaN }
            a[Angle.LEFT_KNEE.ordinal] = 175 - (175 - bottomKnee) * phase
            a[Angle.RIGHT_KNEE.ordinal] = if (oneLeg) 175f else 175 - (175 - bottomKnee) * phase
            a[Angle.LEFT_HIP.ordinal] = if (hideHip) Float.NaN else 175 - (175 - bottomHip) * phase
            a[Angle.TORSO_LEAN.ordinal] = lean * phase
            FeatureFrame(i * 1000L / fps, a)
        }
    }

    @Test
    fun `all bundled specs parse and use known expressions`() {
        assertTrue(specs.size >= 8)
        val flat = squats(1, 90f, 90f, 10f)
        specs.values.forEach { s ->
            s.metrics.forEach { m -> SpecEngine.eval(m.expr, flat, null) }
            s.hold?.pose?.forEach { c -> SpecEngine.eval(c.expr, flat, null); Condition.parse(c.cond) }
        }
    }

    @Test
    fun `conditions`() {
        assertTrue(Condition.parse("<=90").test(90f))
        assertFalse(Condition.parse("<90").test(90f))
        assertTrue(Condition.parse("15..50").test(30f))
        assertFalse(Condition.parse(">1").test(Float.NaN))
    }

    @Test
    fun `deep squats are good, shallow ones get a cue`() {
        val spec = specs.getValue("bodyweight_squat")
        val deep = SpecEngine.evaluate(spec, squats(3, 70f, 75f, 35f), emptyList())
        assertEquals(3, deep.segments.size)
        assertTrue(deep.segments.all { s -> s.metrics.first { it.id == "depth" }.status == Status.GOOD })
        assertTrue(deep.findings.isEmpty())

        val shallow = SpecEngine.evaluate(spec, squats(3, 95f, 125f, 60f), emptyList())
        val ids = shallow.findings.associate { it.metricId to it.status }
        assertEquals(Status.BAD, ids["depth"])
        assertEquals(Status.BAD, ids["torso_lean"])
        assertTrue(shallow.findings.first { it.metricId == "depth" }.cue!!.get("ru").isNotBlank())
        assertTrue(shallow.score!! < deep.score!!)
    }

    @Test
    fun `one-leg knee bends are not squats`() {
        val r = SpecEngine.evaluate(specs.getValue("bodyweight_squat"), squats(3, 60f, 150f, 10f, oneLeg = true), emptyList())
        assertTrue(r.segments.isEmpty())
    }

    /** The stretch video has no reps at all: no rep spec may invent them. */
    @Test
    fun `no squats in the stretch fixture`() {
        val file = System.getProperty("myoframe.fixtures")?.let { File(it, "stretch_20261207.pose.json") }
        assumeTrue(file != null && file.exists())
        val a = PoseAnalyzer().analyze(PoseTrackJson.decode(file!!.readText()))
        val found = specs.values.filter { it.kind == TechniqueSpec.Kind.reps }.map { it.exercise }.mapNotNull { id ->
            val r = SpecEngine.evaluate(specs.getValue(id), a.features, a.holds)
            println("$id: ${r.segments.map { "%.1f".format(it.startMs / 1000f) }}")
            if (r.segments.isEmpty()) null else "$id x${r.segments.size}"
        }
        assertTrue("false reps: $found", found.isEmpty())
    }

    @Test
    fun `hidden joints are not rated`() {
        val r = SpecEngine.evaluate(specs.getValue("bodyweight_squat"), squats(2, 70f, 75f, 20f, hideHip = true), emptyList())
        assertTrue(r.segments.all { s -> s.metrics.first { it.id == "depth" }.status == Status.NOT_RATED })
    }

    /** Stretch video 07.12.2026 (private): each hold gets the right spec, none gets two. */
    @Test
    fun `stretch fixture holds are recognised`() {
        val dir = System.getProperty("myoframe.fixtures")?.let(::File)
        val file = dir?.let { File(it, "stretch_20261207.pose.json") }
        assumeTrue("no private fixture", file != null && file.exists())
        val a = PoseAnalyzer().analyze(PoseTrackJson.decode(file!!.readText()))
        val holdSpecs = specs.values.filter { it.kind == TechniqueSpec.Kind.hold }
        val labels = a.holds.map { h -> h to holdSpecs.filter { SpecEngine.matches(it, a.features, h) }.map { it.exercise } }
        labels.forEach { (h, l) -> println("hold %5.1f-%5.1f -> %s".format(h.startMs / 1000f, h.endMs / 1000f, l)) }
        labels.forEach { (_, l) -> assertTrue("hold matched twice: $l", l.size <= 1) }
        fun at(sec: Float) = labels.first { (h, _) -> sec * 1000 in h.startMs.toFloat()..h.endMs.toFloat() }.second
        assertEquals(listOf("mf_standing_quad_stretch"), at(2f))
        assertEquals(listOf("mf_standing_quad_stretch"), at(12.5f))
        assertEquals(listOf("mf_standing_forward_fold"), at(20f))
        assertEquals(listOf("mf_wall_calf_stretch"), at(35f))
        assertEquals(listOf("mf_standing_knee_to_chest"), at(52f))
        assertTrue(at(43f).isEmpty()) // chest stretch at the wall: no spec yet

        val fold = SpecEngine.evaluate(specs.getValue("mf_standing_forward_fold"), a.features, a.holds)
        assertEquals("split fold holds are merged", 1, fold.segments.size)
        assertTrue(fold.segments[0].endMs - fold.segments[0].startMs > 8000)

        SpecEngine.evaluate(specs.getValue("mf_standing_quad_stretch"), a.features, a.holds).segments.forEach { s ->
            println("quad %s %s".format(s.side, s.metrics.joinToString { "${it.id}=%.0f %s".format(it.value, it.status) }))
        }
    }
}