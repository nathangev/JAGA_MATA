package com.jagamata.app

import android.content.Context
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Perekam crash proses (Java/Kotlin exception).
 *
 * HyperOS sering hanya menampilkan "JagaMata terus berhenti" tanpa stacktrace.
 * Handler ini menulis ke [fileName] di filesDir; MainActivity menampilkannya
 * pada start berikutnya (DEBUG) supaya developer bisa screenshot tanpa adb.
 */
object CrashLog {
    private const val TAG = "CrashLog"
    const val FILE_NAME = "last_crash.txt"

    @Volatile
    private var installed = false

    @Volatile
    private var appContext: Context? = null

    fun install(context: Context) {
        appContext = context.applicationContext
        if (installed) return
        installed = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                Log.e(TAG, "Uncaught on ${thread.name}", throwable)
                appContext?.let { write(it, throwable) }
            }
            // Handler lama tetap dipanggil supaya proses mati normal
            // (system tetap menampilkan dialog force-close).
            previous?.uncaughtException(thread, throwable)
        }
    }

    /** Tulis stacktrace ke file (timpa yang lama). */
    fun write(
        context: Context,
        throwable: Throwable,
    ) {
        runCatching {
            val text =
                buildString {
                    appendLine("time=${System.currentTimeMillis()}")
                    appendLine("device=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                    appendLine("sdk=${android.os.Build.VERSION.SDK_INT} release=${android.os.Build.VERSION.RELEASE}")
                    appendLine()
                    val sw = StringWriter()
                    throwable.printStackTrace(PrintWriter(sw))
                    append(sw.toString())
                }
            File(context.filesDir, FILE_NAME).writeText(text)
        }.onFailure { Log.e(TAG, "Tulis crash log gagal: ${it.message}") }
    }

    /** Bila ada crash sebelumnya, kembalikan isinya; hapus setelah dibaca. */
    fun readAndClear(context: Context): String? =
        runCatching {
            val f = File(context.filesDir, FILE_NAME)
            if (!f.exists()) return null
            val text = f.readText()
            f.delete()
            text
        }.getOrNull()
}
