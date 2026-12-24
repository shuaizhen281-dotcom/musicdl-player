package com.soundtrack.music

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Records the most recent uncaught exception in app-private storage so a crash can be reported
 * from the phone itself (Settings → 诊断 → 上次崩溃日志), with no adb required.
 */
object CrashLogger {
    private const val FILE_NAME = "last_crash.txt"
    private const val MAX_CHARS = 8000
    private const val TAG = "SoundtrackCrash"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val sw = StringWriter()
        PrintWriter(sw).use { pw ->
            pw.println("time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            pw.println("device: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            pw.println("thread: ${thread.name}")
            pw.println("app: ${versionName(context)}")
            pw.println()
            error.printStackTrace(pw)
        }
        val text = sw.toString().take(MAX_CHARS)
        runCatching { File(context.filesDir, FILE_NAME).writeText(text, Charsets.UTF_8) }
        runCatching { Log.e(TAG, text) }
    }

    private fun versionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    }.getOrDefault("?")

    fun lastCrash(context: Context): String? = runCatching {
        File(context.filesDir, FILE_NAME).takeIf { it.exists() }?.readText(Charsets.UTF_8)?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
    }
}
