package io.github.iampopovich.myoframe.pose.analysis

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

enum class Side { LEFT, RIGHT }

/**
 * Per-frame features. Joint angles are the inner angle at the middle point (180 = straight).
 * TORSO_LEAN is the hip-midpoint -> shoulder-midpoint line measured from "up" (0 upright,
 * 90 horizontal, 180 upside down). LEG_LEAN is the hip-midpoint -> ankle-midpoint line measured
 * from "down" (0 standing, 90 horizontal, 180 legs up).
 *
 * [degrees] = false marks positions in torso lengths instead of angles (M5c):
 * WRIST_RISE = how far the wrist is above the same-side shoulder, NOSE_RISE = nose above the
 * shoulder midpoint, HIP_LIFT = hip midpoint height in the frame in median torso lengths of the
 * whole video (only its changes mean anything).
 * The torso length is the unit, so the numbers do not depend on the distance to the camera.
 */
enum class Angle(val side: Side?, val a: Int, val b: Int, val c: Int, val degrees: Boolean = true) {
    LEFT_KNEE(Side.LEFT, BlazePose.LEFT_HIP, BlazePose.LEFT_KNEE, BlazePose.LEFT_ANKLE),
    RIGHT_KNEE(Side.RIGHT, BlazePose.RIGHT_HIP, BlazePose.RIGHT_KNEE, BlazePose.RIGHT_ANKLE),
    LEFT_HIP(Side.LEFT, BlazePose.LEFT_SHOULDER, BlazePose.LEFT_HIP, BlazePose.LEFT_KNEE),
    RIGHT_HIP(Side.RIGHT, BlazePose.RIGHT_SHOULDER, BlazePose.RIGHT_HIP, BlazePose.RIGHT_KNEE),
    LEFT_ANKLE(Side.LEFT, BlazePose.LEFT_KNEE, BlazePose.LEFT_ANKLE, BlazePose.LEFT_FOOT_INDEX),
    RIGHT_ANKLE(Side.RIGHT, BlazePose.RIGHT_KNEE, BlazePose.RIGHT_ANKLE, BlazePose.RIGHT_FOOT_INDEX),
    LEFT_ELBOW(Side.LEFT, BlazePose.LEFT_SHOULDER, BlazePose.LEFT_ELBOW, BlazePose.LEFT_WRIST),
    RIGHT_ELBOW(Side.RIGHT, BlazePose.RIGHT_SHOULDER, BlazePose.RIGHT_ELBOW, BlazePose.RIGHT_WRIST),
    LEFT_SHOULDER(Side.LEFT, BlazePose.LEFT_HIP, BlazePose.LEFT_SHOULDER, BlazePose.LEFT_ELBOW),
    RIGHT_SHOULDER(Side.RIGHT, BlazePose.RIGHT_HIP, BlazePose.RIGHT_SHOULDER, BlazePose.RIGHT_ELBOW),
    TORSO_LEAN(null, -1, -1, -1),
    LEG_LEAN(null, -1, -1, -1),
    LEFT_WRIST_RISE(Side.LEFT, BlazePose.LEFT_HIP, BlazePose.LEFT_SHOULDER, BlazePose.LEFT_WRIST, degrees = false),
    RIGHT_WRIST_RISE(Side.RIGHT, BlazePose.RIGHT_HIP, BlazePose.RIGHT_SHOULDER, BlazePose.RIGHT_WRIST, degrees = false),
    NOSE_RISE(null, -1, -1, -1, degrees = false),
    HIP_LIFT(null, -1, -1, -1, degrees = false),
    ;

    companion object {
        /**
         * Features the hold segmenter compares poses on. Fixed to the original set: new features
         * must not shift hold boundaries tuned on the fixtures.
         */
        val SEGMENTATION: List<Angle> = listOf(
            LEFT_KNEE, RIGHT_KNEE, LEFT_HIP, RIGHT_HIP, LEFT_ANKLE, RIGHT_ANKLE,
            LEFT_ELBOW, RIGHT_ELBOW, LEFT_SHOULDER, RIGHT_SHOULDER, TORSO_LEAN,
        )
    }
}

/** Features of one frame; NaN where the needed points are not visible. */
class FeatureFrame(val timeMs: Long, val angles: FloatArray) {
    operator fun get(angle: Angle): Float = angles[angle.ordinal]
}

object Features {
    /**
     * Computes all [Angle]s per frame in pixel space (normalized coordinates scaled by the frame
     * size), so a 90 degree knee on screen is 90 degrees here regardless of the aspect ratio.
     */
    fun compute(track: PoseTrack, minVisibility: Float = 0.5f): List<FeatureFrame> {
        val sx = track.width.toFloat()
        val sy = track.height.toFloat()
        // HIP_LIFT divides an absolute position by the torso length: a per-frame length would turn
        // 1 % of landmark noise into 0.1 torso of fake movement. Use the median over the video.
        val torsoScale = track.frames.mapNotNull { f -> f.landmarks?.let { Geometry(it, sx, sy, minVisibility).torsoLength() } }
            .filter { !it.isNaN() }.sorted().let { if (it.isEmpty()) Float.NaN else it[it.size / 2] }
        return track.frames.map { frame ->
            val lms = frame.landmarks
            val values = FloatArray(Angle.entries.size) { Float.NaN }
            if (lms != null) {
                val g = Geometry(lms, sx, sy, minVisibility)
                for (angle in Angle.entries) {
                    values[angle.ordinal] = when (angle) {
                        Angle.TORSO_LEAN -> g.torsoLean()
                        Angle.LEG_LEAN -> g.legLean()
                        Angle.LEFT_WRIST_RISE, Angle.RIGHT_WRIST_RISE -> g.rise(angle.a, angle.b, angle.c)
                        Angle.NOSE_RISE -> g.noseRise()
                        Angle.HIP_LIFT -> g.hipLift(torsoScale)
                        else -> jointAngle(lms[angle.a], lms[angle.b], lms[angle.c], sx, sy, minVisibility)
                    }
                }
            }
            FeatureFrame(frame.timeMs, values)
        }
    }

    fun jointAngle(a: Landmark, b: Landmark, c: Landmark, sx: Float, sy: Float, minVisibility: Float = 0.5f): Float {
        if (a.visibility < minVisibility || b.visibility < minVisibility || c.visibility < minVisibility) {
            return Float.NaN
        }
        val v1x = (a.x - b.x) * sx
        val v1y = (a.y - b.y) * sy
        val v2x = (c.x - b.x) * sx
        val v2y = (c.y - b.y) * sy
        val n1 = sqrt(v1x * v1x + v1y * v1y)
        val n2 = sqrt(v2x * v2x + v2y * v2y)
        if (n1 < 1e-3f || n2 < 1e-3f) return Float.NaN
        val cos = ((v1x * v2x + v1y * v2y) / (n1 * n2)).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cos).toDouble()).toFloat()
    }

    /** Pixel-space geometry of one frame. Image y grows downwards. */
    private class Geometry(val lms: List<Landmark>, val sx: Float, val sy: Float, val minVis: Float) {
        fun ok(vararg i: Int) = i.all { lms[it].visibility >= minVis }
        fun x(i: Int) = lms[i].x * sx
        fun y(i: Int) = lms[i].y * sy

        private val torsoOk = ok(BlazePose.LEFT_SHOULDER, BlazePose.RIGHT_SHOULDER, BlazePose.LEFT_HIP, BlazePose.RIGHT_HIP)
        private val shX = (x(BlazePose.LEFT_SHOULDER) + x(BlazePose.RIGHT_SHOULDER)) / 2
        private val shY = (y(BlazePose.LEFT_SHOULDER) + y(BlazePose.RIGHT_SHOULDER)) / 2
        private val hipX = (x(BlazePose.LEFT_HIP) + x(BlazePose.RIGHT_HIP)) / 2
        private val hipY = (y(BlazePose.LEFT_HIP) + y(BlazePose.RIGHT_HIP)) / 2
        private val torsoLen = hypot(shX - hipX, shY - hipY)

        fun torsoLean(): Float {
            if (!torsoOk) return Float.NaN
            return abs(Math.toDegrees(atan2((shX - hipX).toDouble(), (hipY - shY).toDouble()))).toFloat()
        }

        fun legLean(): Float {
            if (!torsoOk || !ok(BlazePose.LEFT_ANKLE, BlazePose.RIGHT_ANKLE)) return Float.NaN
            val ax = (x(BlazePose.LEFT_ANKLE) + x(BlazePose.RIGHT_ANKLE)) / 2
            val ay = (y(BlazePose.LEFT_ANKLE) + y(BlazePose.RIGHT_ANKLE)) / 2
            return abs(Math.toDegrees(atan2((ax - hipX).toDouble(), (ay - hipY).toDouble()))).toFloat()
        }

        /** [point] above [shoulder], in lengths of the same-side [hip]-[shoulder] segment. */
        fun rise(hip: Int, shoulder: Int, point: Int): Float {
            if (!ok(hip, shoulder, point)) return Float.NaN
            val len = hypot(x(shoulder) - x(hip), y(shoulder) - y(hip))
            if (len < 1e-3f) return Float.NaN
            return (y(shoulder) - y(point)) / len
        }

        fun noseRise(): Float {
            if (!torsoOk || !ok(BlazePose.NOSE) || torsoLen < 1e-3f) return Float.NaN
            return (shY - y(BlazePose.NOSE)) / torsoLen
        }

        fun torsoLength(): Float = if (torsoOk) torsoLen else Float.NaN

        fun hipLift(scale: Float): Float {
            if (!torsoOk || scale.isNaN() || scale < 1e-3f) return Float.NaN
            return -hipY / scale
        }
    }
}
