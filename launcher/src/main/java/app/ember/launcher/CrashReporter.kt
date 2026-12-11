package app.ember.launcher

import android.app.Application
import android.content.Context
import android.os.Build
import app.ember.launcher.core.engine.LogRedactor
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last crash so the app can show it on the next start. Nothing is sent anywhere: the user decides whether to copy it.
 * Without this a crash is only visible to someone with a computer and `adb logcat`.
 */
object CrashReporter {
  private const val FILE = "last-crash.txt"

  fun install(app: Application) {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
      runCatching { File(app.filesDir, FILE).writeText(report(thread, error)) } // a failing report must never hide the crash itself
      previous?.uncaughtException(thread, error)
    }
  }

  /** The text of the last crash, or null when there was none (or it was dismissed). */
  fun pending(ctx: Context): String? = runCatching { File(ctx.filesDir, FILE).takeIf { it.isFile }?.readText() }.getOrNull()

  fun clear(ctx: Context) { runCatching { File(ctx.filesDir, FILE).delete() } }

  private fun report(thread: Thread, error: Throwable): String {
    val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
    return LogRedactor.redact(
      buildString {
        appendLine("Ember ${BuildConfig.VERSION_NAME} · ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        appendLine("${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Thread: ${thread.name}")
        appendLine()
        append(trace.take(6000))
      },
    )
  }
}
