package io.spyshield.app

import android.content.Context
import java.io.File

/**
 * Local-first crash reporting: a sanitized stack trace (no user data) is saved on-device and shown in
 * Help so the user may choose to share it. Remote reporting (Crashlytics/Sentry) is opt-in only and wired
 * in docs/DEPLOYMENT.md; it must honour AppSettings.analyticsAllowed.
 */
class CrashReporter(context: Context) {
    private val file = File(context.filesDir, "last_crash.txt")

    fun install() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { file.writeText(sanitize(e)) }
            prev?.uncaughtException(t, e)
        }
    }

    fun lastCrash(): String? = file.takeIf { it.exists() }?.readText()
    fun clear() { file.delete() }

    companion object {
        /** Keeps exception class and frames only; drops messages, which may contain user data. */
        fun sanitize(e: Throwable): String = buildString {
            var c: Throwable? = e
            while (c != null) {
                appendLine(c.javaClass.name)
                c.stackTrace.take(25).forEach { appendLine("  at $it") }
                c = c.cause
                if (c != null) appendLine("Caused by:")
            }
        }
    }
}
