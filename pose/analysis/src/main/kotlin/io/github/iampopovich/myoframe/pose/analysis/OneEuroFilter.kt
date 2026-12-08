package io.github.iampopovich.myoframe.pose.analysis

import kotlin.math.PI
import kotlin.math.abs

/**
 * One Euro filter (Casiez et al., 2012): strong smoothing when the signal is slow, little lag
 * when it moves fast. [minCutoff] (Hz) controls jitter at rest, [beta] controls lag on motion.
 */
class OneEuroFilter(
    private val minCutoff: Double = 1.0,
    private val beta: Double = 0.02,
    private val dCutoff: Double = 1.0,
) {
    private var prevX = Double.NaN
    private var prevDx = 0.0
    private var prevT = Double.NaN

    fun reset() {
        prevX = Double.NaN
        prevDx = 0.0
        prevT = Double.NaN
    }

    /** Filters [x] sampled at time [tSec] (seconds, strictly increasing). */
    fun filter(x: Double, tSec: Double): Double {
        if (prevX.isNaN()) {
            prevX = x
            prevT = tSec
            return x
        }
        val dt = (tSec - prevT).coerceAtLeast(1e-6)
        val dx = (x - prevX) / dt
        val edx = lerp(prevDx, dx, alpha(dCutoff, dt))
        val cutoff = minCutoff + beta * abs(edx)
        val result = lerp(prevX, x, alpha(cutoff, dt))
        prevX = result
        prevDx = edx
        prevT = tSec
        return result
    }

    private fun alpha(cutoff: Double, dt: Double): Double {
        val tau = 1.0 / (2 * PI * cutoff)
        return 1.0 / (1.0 + tau / dt)
    }

    private fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t
}
