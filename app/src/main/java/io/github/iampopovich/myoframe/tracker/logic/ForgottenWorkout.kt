package io.github.iampopovich.myoframe.tracker.logic

/**
 * A running workout nobody touched for a long time (the user forgot to finish it). The app only asks
 * "Finish or discard?"; it never finishes or deletes a workout by itself.
 */
object ForgottenWorkout {
    /** No set logged (or no start) for this long: ask. */
    const val AFTER_MS: Long = 4L * 60 * 60 * 1000

    /** Last activity of a session: its latest set, else its start (whichever is later). */
    fun lastActivity(startedAt: Long, lastSetAt: Long?): Long = maxOf(startedAt, lastSetAt ?: startedAt)

    fun isForgotten(lastActivity: Long, now: Long, after: Long = AFTER_MS): Boolean = now - lastActivity >= after
}
