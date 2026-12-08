package io.github.iampopovich.myoframe.crash

import android.content.Context
import android.os.Build
import io.github.iampopovich.myoframe.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local crash log: an uncaught exception is written to files/crashes/ before the process dies,
 * then the previous handler (system dialog, process kill) runs as usual. Nothing leaves the
 * device unless the user shares a log from Settings. Only technical data: app/OS version,
 * device model, thread and stack trace (no video names, no user data).
 */
object CrashLog {
    private const val DIR = "crashes"
    private const val KEEP = 20

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun dir(context: Context): File = File(context.filesDir, DIR)

    /** Newest first. */
    fun list(context: Context): List<File> =
        dir(context).listFiles { f -> f.name.endsWith(".txt") }.orEmpty().sortedByDescending { it.name }

    fun clear(context: Context) = list(context).forEach { it.delete() }

    internal fun format(thread: Thread, error: Throwable, at: Date): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        return buildString {
            appendLine("Myoframe ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.BUILD_TYPE}")
            appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(at)}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(trace)
        }
    }

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val now = Date()
        val dir = dir(context).apply { mkdirs() }
        val name = "crash_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(now) + ".txt"
        File(dir, name).writeText(format(thread, error, now))
        list(context).drop(KEEP).forEach { it.delete() }
    }
}
