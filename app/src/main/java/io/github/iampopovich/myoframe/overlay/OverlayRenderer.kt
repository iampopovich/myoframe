package io.github.iampopovich.myoframe.overlay

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import io.github.iampopovich.myoframe.catalog.model.Exercise
import io.github.iampopovich.myoframe.catalog.model.Joint
import io.github.iampopovich.myoframe.catalog.model.Muscle
import io.github.iampopovich.myoframe.catalog.model.MuscleRole
import io.github.iampopovich.myoframe.pose.analysis.BlazePose
import io.github.iampopovich.myoframe.pose.analysis.Landmark
import io.github.iampopovich.myoframe.pose.analysis.PoseFrame
import io.github.iampopovich.myoframe.pose.analysis.PoseTrack
import io.github.iampopovich.myoframe.pose.analysis.Side
import io.github.iampopovich.myoframe.pose.analysis.spec.SegmentResult
import io.github.iampopovich.myoframe.pose.analysis.spec.SpecResult
import io.github.iampopovich.myoframe.pose.analysis.spec.Status
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Everything an overlay needs, independent of Compose: the player and the exporter share it. */
class OverlayScene(
    val track: PoseTrack,
    val technique: List<SpecResult>,
    val exercises: Map<String, Exercise>,
    /** Display names, resolved once in the UI language. */
    val exerciseName: (Exercise) -> String,
    val muscleName: (Muscle) -> String,
    val behindLabel: String,
    val repLabel: String,
)

/**
 * Draws the pose overlay (spec 4.6) on an android.graphics.Canvas of any size: skeleton coloured
 * by the current segment's score, a glow band on the working/stretched muscles with stretch
 * arrows, an angle arc on the primary joint and an info card. Pure drawing, no allocation per
 * frame except text layout, so it runs for every exported frame.
 */
/** [solid]: no translucent card background (green-screen export: chroma key eats translucency). */
class OverlayRenderer(private val scene: OverlayScene, solid: Boolean = false) {
    private val bone = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
    private val blob = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; isFakeBoldText = true }
    private val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(if (solid) 255 else 150, 0, 0, 0) }
    private val rect = RectF()

    /**
     * [viewport]: the part of the frame that ends up visible (export with a virtual camera), in
     * frame pixels; the info card is pinned to its corner so the crop never cuts it off.
     */
    fun draw(canvas: Canvas, width: Int, height: Int, timeMs: Long, viewport: RectF? = null) {
        val frame = frameAt(scene.track, timeMs) ?: return
        val lms = frame.landmarks ?: return
        val unit = minOf(width, height) / 100f
        val active = activeSegment(timeMs)
        val exercise = active?.let { scene.exercises[it.first.spec.exercise] }
        val side = active?.second?.side ?: dominantSide(lms)
        fun p(i: Int) = floatArrayOf(lms[i].x * width, lms[i].y * height)

        // 1. Muscle glow under the skeleton.
        if (exercise != null) {
            val role = if (active.first.spec.kind.name == "hold") MuscleRole.STRETCHED else MuscleRole.PRIME
            val muscles = exercise.muscles.filter { it.role == role }.ifEmpty { exercise.muscles.filter { it.role == MuscleRole.PRIME } }
            val pulse = 0.55f + 0.45f * sin(timeMs / 1000f * 2 * PI.toFloat() / 2.5f)
            muscles.take(3).forEachIndexed { i, m -> drawMuscle(canvas, lms, width, height, unit, m.muscle, side, role == MuscleRole.STRETCHED, pulse, i) }
        }

        // 2. Skeleton coloured by the segment score.
        bone.color = statusColor(active?.second)
        bone.strokeWidth = unit * 0.9f
        for ((a, b) in BlazePose.BONES) {
            if (lms[a].visibility < MIN_VIS || lms[b].visibility < MIN_VIS) continue
            val pa = p(a); val pb = p(b)
            canvas.drawLine(pa[0], pa[1], pb[0], pb[1], bone)
        }
        for (i in BlazePose.JOINTS) {
            if (lms[i].visibility < MIN_VIS) continue
            val pi = p(i)
            canvas.drawCircle(pi[0], pi[1], unit * 0.8f, dot)
        }

        // 3. Angle arc on the primary joint.
        if (active != null) {
            val joint = jointOf(active.first.spec.primary.joint)
            if (joint != null) drawAngle(canvas, lms, width, height, unit, joint, side)
        }

        // 4. Info card.
        if (active != null && exercise != null) {
            val vp = viewport ?: RectF(0f, 0f, width.toFloat(), height.toFloat())
            drawCard(canvas, minOf(vp.width(), vp.height()) / 100f, vp.left, vp.top, active, exercise, timeMs)
        }
    }

    private fun drawMuscle(canvas: Canvas, lms: List<Landmark>, w: Int, h: Int, unit: Float, m: Muscle, side: Side, stretched: Boolean, pulse: Float, index: Int) {
        // Labels of several muscles on one limb would overlap: stack them.
        val dy = index * unit * 4.4f
        val near = endpoints(lms, w, h, m, side)
        val far = endpoints(lms, w, h, m, if (side == Side.LEFT) Side.RIGHT else Side.LEFT)
        val color = if (stretched) STRETCH else WORK
        if (near != null) {
            val (a, b) = near
            glow.color = color
            glow.alpha = (110 * pulse).toInt() + 60
            glow.strokeWidth = unit * 5.5f
            glow.maskFilter = BlurMaskFilter(unit * 2f, BlurMaskFilter.Blur.NORMAL)
            canvas.drawLine(a[0], a[1], b[0], b[1], glow)
            glow.maskFilter = null
            // Fibres: thin lines along the band that "breathe" with the pulse.
            glow.alpha = 200
            glow.strokeWidth = unit * 0.35f
            val nx = -(b[1] - a[1]); val ny = b[0] - a[0]
            val len = hypot(nx, ny).coerceAtLeast(1f)
            for (k in -1..1) {
                val off = k * unit * 1.4f * (0.8f + 0.2f * pulse)
                val ox = nx / len * off; val oy = ny / len * off
                canvas.drawLine(a[0] + ox, a[1] + oy, b[0] + ox, b[1] + oy, glow)
            }
            if (stretched) drawStretchArrows(canvas, a, b, unit, pulse)
            label(canvas, scene.muscleName(m), (a[0] + b[0]) / 2 + unit * 3, (a[1] + b[1]) / 2 + dy, unit)
        } else if (far != null) {
            // The muscle is on the hidden side: a soft blob and "(behind)" instead of a fake limb.
            val (a, b) = far
            blob.color = color
            blob.alpha = (90 * pulse).toInt() + 40
            blob.maskFilter = BlurMaskFilter(unit * 4f, BlurMaskFilter.Blur.NORMAL)
            canvas.drawCircle((a[0] + b[0]) / 2, (a[1] + b[1]) / 2, unit * 5f, blob)
            blob.maskFilter = null
            label(canvas, "${scene.muscleName(m)} ${scene.behindLabel}", (a[0] + b[0]) / 2 + unit * 4, (a[1] + b[1]) / 2 + dy, unit)
        }
    }

    /** Double arrows from the middle of the muscle towards both attachments (stretch vectors). */
    private fun drawStretchArrows(canvas: Canvas, a: FloatArray, b: FloatArray, unit: Float, pulse: Float) {
        val mx = (a[0] + b[0]) / 2; val my = (a[1] + b[1]) / 2
        arrow.strokeWidth = unit * 0.5f
        arrow.alpha = 230
        for (end in listOf(a, b)) {
            val dx = end[0] - mx; val dy = end[1] - my
            val reach = 0.55f + 0.15f * pulse
            val tx = mx + dx * reach; val ty = my + dy * reach
            val sx = mx + dx * 0.12f; val sy = my + dy * 0.12f
            canvas.drawLine(sx, sy, tx, ty, arrow)
            val ang = atan2(dy, dx)
            val head = unit * 1.6f
            for (s in listOf(-1, 1)) {
                val ha = ang + PI.toFloat() + s * 0.5f
                canvas.drawLine(tx, ty, tx + head * cos(ha), ty + head * sin(ha), arrow)
            }
        }
    }

    private fun drawAngle(canvas: Canvas, lms: List<Landmark>, w: Int, h: Int, unit: Float, joint: Joint, side: Side) {
        val (ia, ib, ic) = triple(joint, side) ?: return
        if (listOf(ia, ib, ic).any { lms[it].visibility < MIN_VIS }) return
        val ax = lms[ia].x * w; val ay = lms[ia].y * h
        val bx = lms[ib].x * w; val by = lms[ib].y * h
        val cx = lms[ic].x * w; val cy = lms[ic].y * h
        val a1 = atan2(ay - by, ax - bx); val a2 = atan2(cy - by, cx - bx)
        var sweep = Math.toDegrees((a2 - a1).toDouble()).toFloat()
        if (sweep > 180) sweep -= 360
        if (sweep < -180) sweep += 360
        val r = unit * 6f
        rect.set(bx - r, by - r, bx + r, by + r)
        arc.strokeWidth = unit * 0.6f
        canvas.drawArc(rect, Math.toDegrees(a1.toDouble()).toFloat(), sweep, false, arc)
        val v1x = ax - bx; val v1y = ay - by; val v2x = cx - bx; val v2y = cy - by
        val cos = ((v1x * v2x + v1y * v2y) / (hypot(v1x, v1y) * hypot(v2x, v2y)).coerceAtLeast(1e-3f)).coerceIn(-1f, 1f)
        val deg = Math.toDegrees(acos(cos).toDouble()).toInt()
        val mid = a1 + Math.toRadians(sweep / 2.0).toFloat()
        text.textSize = unit * 4f
        val tx = bx + cos(mid) * r * 1.9f - unit * 3
        val ty = by + sin(mid) * r * 1.9f + unit * 1.5f
        text.setShadowLayer(unit * 0.6f, 0f, 0f, Color.BLACK)
        canvas.drawText("$deg°", tx, ty, text)
    }

    private fun drawCard(canvas: Canvas, unit: Float, ox: Float, oy: Float, active: Pair<SpecResult, SegmentResult>, exercise: Exercise, timeMs: Long) {
        val (result, seg) = active
        val name = scene.exerciseName(exercise)
        val detail = if (result.spec.kind.name == "hold") {
            val target = result.spec.hold?.targetS ?: 0f
            "%.0f / %.0f s".format((timeMs - seg.startMs) / 1000f, target)
        } else {
            "${scene.repLabel} ${result.segments.indexOf(seg) + 1}"
        }
        val score = seg.score?.let { " · ${(it * 100).toInt()} %" } ?: ""
        text.clearShadowLayer()
        text.textSize = unit * 4.2f
        val line1W = text.measureText(name)
        text.textSize = unit * 3.4f
        val line2 = detail + score
        val wCard = maxOf(line1W, text.measureText(line2)) + unit * 4
        rect.set(ox + unit * 2, oy + unit * 2, ox + unit * 2 + wCard, oy + unit * 15)
        canvas.drawRoundRect(rect, unit * 2, unit * 2, card)
        text.textSize = unit * 4.2f
        canvas.drawText(name, ox + unit * 4, oy + unit * 7.5f, text)
        text.textSize = unit * 3.4f
        text.color = statusColor(seg)
        canvas.drawText(line2, ox + unit * 4, oy + unit * 12.5f, text)
        text.color = Color.WHITE
    }

    private fun label(canvas: Canvas, s: String, x: Float, y: Float, unit: Float) {
        text.textSize = unit * 3f
        text.setShadowLayer(unit * 0.6f, 0f, 0f, Color.BLACK)
        canvas.drawText(s, x, y, text)
    }

    /** The technique segment (rep or hold) under the playhead, if any. */
    private fun activeSegment(timeMs: Long): Pair<SpecResult, SegmentResult>? {
        for (r in scene.technique) for (s in r.segments) if (timeMs in s.startMs..s.endMs) return r to s
        return null
    }

    private fun statusColor(seg: SegmentResult?): Int {
        val score = seg?.score ?: return NEUTRAL
        return when {
            score >= 0.8f -> GOOD
            score >= 0.5f -> WARN
            else -> BAD
        }
    }

    private fun endpoints(lms: List<Landmark>, w: Int, h: Int, m: Muscle, side: Side): Pair<FloatArray, FloatArray>? {
        val a = point(lms, w, h, m.stretchFrom, side) ?: return null
        val b = point(lms, w, h, m.stretchTo, side) ?: return null
        return a to b
    }

    private fun point(lms: List<Landmark>, w: Int, h: Int, j: Joint, side: Side): FloatArray? {
        val l = side == Side.LEFT
        fun at(i: Int) = if (lms[i].visibility < MIN_VIS) null else floatArrayOf(lms[i].x * w, lms[i].y * h)
        return when (j) {
            Joint.NECK -> at(if (l) 7 else 8) // BlazePose ears
            Joint.SHOULDER -> at(if (l) BlazePose.LEFT_SHOULDER else BlazePose.RIGHT_SHOULDER)
            Joint.ELBOW -> at(if (l) BlazePose.LEFT_ELBOW else BlazePose.RIGHT_ELBOW)
            Joint.WRIST -> at(if (l) BlazePose.LEFT_WRIST else BlazePose.RIGHT_WRIST)
            Joint.HIP -> at(if (l) BlazePose.LEFT_HIP else BlazePose.RIGHT_HIP)
            Joint.KNEE -> at(if (l) BlazePose.LEFT_KNEE else BlazePose.RIGHT_KNEE)
            Joint.ANKLE -> at(if (l) BlazePose.LEFT_ANKLE else BlazePose.RIGHT_ANKLE)
            Joint.SPINE -> {
                val s = at(if (l) BlazePose.LEFT_SHOULDER else BlazePose.RIGHT_SHOULDER) ?: return null
                val hp = at(if (l) BlazePose.LEFT_HIP else BlazePose.RIGHT_HIP) ?: return null
                floatArrayOf(s[0] * 0.4f + hp[0] * 0.6f, s[1] * 0.4f + hp[1] * 0.6f)
            }
        }
    }

    private fun triple(j: Joint, side: Side): Triple<Int, Int, Int>? {
        val l = side == Side.LEFT
        return when (j) {
            Joint.KNEE -> if (l) Triple(BlazePose.LEFT_HIP, BlazePose.LEFT_KNEE, BlazePose.LEFT_ANKLE) else Triple(BlazePose.RIGHT_HIP, BlazePose.RIGHT_KNEE, BlazePose.RIGHT_ANKLE)
            Joint.HIP -> if (l) Triple(BlazePose.LEFT_SHOULDER, BlazePose.LEFT_HIP, BlazePose.LEFT_KNEE) else Triple(BlazePose.RIGHT_SHOULDER, BlazePose.RIGHT_HIP, BlazePose.RIGHT_KNEE)
            Joint.ELBOW -> if (l) Triple(BlazePose.LEFT_SHOULDER, BlazePose.LEFT_ELBOW, BlazePose.LEFT_WRIST) else Triple(BlazePose.RIGHT_SHOULDER, BlazePose.RIGHT_ELBOW, BlazePose.RIGHT_WRIST)
            Joint.SHOULDER -> if (l) Triple(BlazePose.LEFT_HIP, BlazePose.LEFT_SHOULDER, BlazePose.LEFT_ELBOW) else Triple(BlazePose.RIGHT_HIP, BlazePose.RIGHT_SHOULDER, BlazePose.RIGHT_ELBOW)
            Joint.ANKLE -> if (l) Triple(BlazePose.LEFT_KNEE, BlazePose.LEFT_ANKLE, BlazePose.LEFT_FOOT_INDEX) else Triple(BlazePose.RIGHT_KNEE, BlazePose.RIGHT_ANKLE, BlazePose.RIGHT_FOOT_INDEX)
            else -> null
        }
    }

    private fun jointOf(name: String): Joint? = when (name) {
        "knee" -> Joint.KNEE
        "hip" -> Joint.HIP
        "elbow" -> Joint.ELBOW
        "shoulder" -> Joint.SHOULDER
        "ankle" -> Joint.ANKLE
        else -> null
    }

    private fun dominantSide(lms: List<Landmark>): Side {
        val l = listOf(BlazePose.LEFT_HIP, BlazePose.LEFT_KNEE, BlazePose.LEFT_SHOULDER).sumOf { lms[it].visibility.toDouble() }
        val r = listOf(BlazePose.RIGHT_HIP, BlazePose.RIGHT_KNEE, BlazePose.RIGHT_SHOULDER).sumOf { lms[it].visibility.toDouble() }
        return if (l >= r) Side.LEFT else Side.RIGHT
    }

    companion object {
        const val MIN_VIS = 0.5f
        val NEUTRAL = Color.rgb(0x4F, 0xC3, 0xF7)
        val GOOD = Color.rgb(0x66, 0xBB, 0x6A)
        val WARN = Color.rgb(0xFF, 0xB3, 0x00)
        val BAD = Color.rgb(0xE5, 0x39, 0x35)
        val STRETCH = Color.rgb(0xFF, 0x70, 0x43)
        val WORK = Color.rgb(0xFF, 0x52, 0x52)

        /** Nearest analysed frame not later than [timeMs] (frames are sorted by time). */
        fun frameAt(track: PoseTrack, timeMs: Long): PoseFrame? {
            val frames = track.frames
            if (frames.isEmpty()) return null
            var lo = 0
            var hi = frames.lastIndex
            while (lo < hi) {
                val mid = (lo + hi + 1) / 2
                if (frames[mid].timeMs <= timeMs) lo = mid else hi = mid - 1
            }
            return frames[lo]
        }
    }
}

