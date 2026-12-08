package io.github.iampopovich.myoframe.pose.analysis

import kotlin.math.cos
import kotlin.math.sin

/**
 * Builds simple side-view skeletons from joint angles, for tests. Units are pixels of a
 * 1000x1000 frame; returned landmarks are normalized.
 */
object SyntheticPose {
    const val SIZE = 1000

    /**
     * Standing side-view figure. Knee angles: 180 = straight, the shin folds backwards.
     * Hip flex: 0 = thigh straight down, positive = thigh raised forward (hip angle = 180 - flex).
     */
    fun standing(
        kneeLeft: Float = 180f,
        kneeRight: Float = 180f,
        jitter: Float = 0f,
        seed: Int = 0,
        hipFlexLeft: Float = 0f,
        hipFlexRight: Float = 0f,
    ): List<Landmark> {
        val pts = Array(BlazePose.COUNT) { floatArrayOf(500f, 300f) }
        val rnd = java.util.Random(seed.toLong())
        fun set(i: Int, x: Float, y: Float) { pts[i] = floatArrayOf(x, y) }
        set(BlazePose.NOSE, 500f, 150f)
        set(BlazePose.LEFT_SHOULDER, 490f, 250f); set(BlazePose.RIGHT_SHOULDER, 510f, 250f)
        set(BlazePose.LEFT_ELBOW, 490f, 380f); set(BlazePose.RIGHT_ELBOW, 510f, 380f)
        set(BlazePose.LEFT_WRIST, 490f, 500f); set(BlazePose.RIGHT_WRIST, 510f, 500f)
        set(BlazePose.LEFT_HIP, 490f, 520f); set(BlazePose.RIGHT_HIP, 510f, 520f)
        fun leg(hip: Int, knee: Int, ankle: Int, heel: Int, toe: Int, flex: Float, kneeAngle: Float) {
            val h = pts[hip]
            // Direction angle measured from "straight down", positive = forward (towards -x).
            val thigh = Math.toRadians(flex.toDouble())
            val kx = h[0] - (200 * sin(thigh)).toFloat()
            val ky = h[1] + (200 * cos(thigh)).toFloat()
            set(knee, kx, ky)
            val shin = thigh - Math.toRadians((180f - kneeAngle).toDouble())
            val ax = kx - (200 * sin(shin)).toFloat()
            val ay = ky + (200 * cos(shin)).toFloat()
            set(ankle, ax, ay)
            set(heel, ax + 10, ay + 10)
            set(toe, ax - 40, ay + 10)
        }
        leg(BlazePose.LEFT_HIP, BlazePose.LEFT_KNEE, BlazePose.LEFT_ANKLE, BlazePose.LEFT_HEEL, BlazePose.LEFT_FOOT_INDEX, hipFlexLeft, kneeLeft)
        leg(BlazePose.RIGHT_HIP, BlazePose.RIGHT_KNEE, BlazePose.RIGHT_ANKLE, BlazePose.RIGHT_HEEL, BlazePose.RIGHT_FOOT_INDEX, hipFlexRight, kneeRight)
        return pts.map { p ->
            val jx = if (jitter > 0) (rnd.nextGaussian() * jitter).toFloat() else 0f
            val jy = if (jitter > 0) (rnd.nextGaussian() * jitter).toFloat() else 0f
            Landmark((p[0] + jx) / SIZE, (p[1] + jy) / SIZE, 0f, 0.99f)
        }
    }

    fun track(frames: List<PoseFrame>, fps: Float = 15f) = PoseTrack("synthetic", fps, SIZE, SIZE, frames)

    /** Frames at [fps] for [durationMs], landmarks from [pose] given the time in ms. */
    fun frames(fromMs: Long, durationMs: Long, fps: Float = 15f, pose: (Long) -> List<Landmark>?): List<PoseFrame> {
        val step = 1000f / fps
        val count = (durationMs / step).toInt()
        return List(count) { i ->
            val t = fromMs + (i * step).toLong()
            PoseFrame(t, pose(t))
        }
    }
}