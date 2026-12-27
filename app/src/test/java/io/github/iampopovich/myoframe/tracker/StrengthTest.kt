package io.github.iampopovich.myoframe.tracker

import io.github.iampopovich.myoframe.tracker.logic.SetResult
import io.github.iampopovich.myoframe.tracker.logic.Strength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrengthTest {
    @Test
    fun `epley estimate and its limits`() {
        assertEquals(100.0, Strength.oneRepMax(100.0, 1)!!, 1e-9)
        assertEquals(80.0 * (1 + 10 / 30.0), Strength.oneRepMax(80.0, 10)!!, 1e-9)
        assertNull(Strength.oneRepMax(50.0, 15))
        assertNull(Strength.oneRepMax(null, 5))
    }

    @Test
    fun `record ignores warm-ups and needs a higher estimate`() {
        val history = listOf(SetResult(100.0, 5), SetResult(60.0, 10, warmup = true))
        assertTrue(Strength.isRecord(SetResult(100.0, 6), history))
        assertFalse(Strength.isRecord(SetResult(100.0, 5), history))
        assertFalse(Strength.isRecord(SetResult(140.0, 3, warmup = true), history))
        assertTrue(Strength.isRecord(SetResult(20.0, 8), emptyList()))
    }

    @Test
    fun `record workouts beat every earlier workout, the first one only sets the mark`() {
        fun set(session: Long, exercise: String, kg: Double?, reps: Int?, warmup: Boolean = false) = Strength.SessionSet(session, exercise, kg, reps, warmup)
        val sets = listOf(
            set(1, "bench", 60.0, 8), set(1, "bench", 62.5, 8), // first time: growth inside the workout is no record
            set(2, "bench", 62.5, 8), // equal
            set(3, "bench", 100.0, 5, warmup = true), set(3, "squat", 80.0, 5), // warm-up, new exercise
            set(4, "squat", 70.0, 5), set(4, "bench", 65.0, 8), // one exercise is enough
            set(5, "bench", 64.0, 8), // below the mark of 4
            set(6, "bench", 90.0, 20), set(6, "squat", null, 10), // no estimate
        )
        assertEquals(setOf(4L), Strength.recordSessions(sets))
        assertEquals(emptySet<Long>(), Strength.recordSessions(emptyList()))
    }

    @Test
    fun `double progression`() {
        val top = listOf(SetResult(60.0, 12), SetResult(60.0, 12), SetResult(40.0, 10, warmup = true))
        assertEquals(Strength.Suggestion(62.5, 8, Strength.Reason.ADD_WEIGHT), Strength.suggest(top, 8, 12))
        val mid = listOf(SetResult(60.0, 10), SetResult(60.0, 9))
        assertEquals(Strength.Suggestion(60.0, 10, Strength.Reason.ADD_REPS), Strength.suggest(mid, 8, 12))
        val low = listOf(SetResult(60.0, 6))
        assertEquals(Strength.Reason.REPEAT, Strength.suggest(low, 8, 12).reason)
        assertEquals(Strength.Reason.FIRST_TIME, Strength.suggest(emptyList(), 8, 12).reason)
    }
}
