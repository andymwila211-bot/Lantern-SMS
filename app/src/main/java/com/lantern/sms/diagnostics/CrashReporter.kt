package com.lantern.sms.diagnostics

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.system.exitProcess

/**
 * Global uncaught exception handler and non-fatal startup warning recorder.
 * Never swallows errors silently: persists the full report to plain internal storage
 * and immediately launches the standalone `:crash` diagnostic activity.
 */
object CrashReporter {
    private const val TAG = "LanternCrash"
    private const val CRASH_FILE = "last_crash.txt"
    private const val WARNINGS_FILE = "startup_warnings.txt"

    @Volatile
    private var installed = false

    @Volatile
    private var appContext: Context? = null

    private val warnings = CopyOnWriteArrayList<String>()

    @Volatile
    var rustCoreStatus: String = "Pending"

    @Volatile
    var sqlCipherStatus: String = "Pending"

    @Volatile
    var keystoreStatus: String = "Pending"

    fun install(context: Context) {
        appContext = context.applicationContext
        if (installed) return
        installed = true

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            handleUncaught(thread, throwable, previousHandler)
        }
    }

    fun showFatalError(context: Context, throwable: Throwable) {
        appContext = context.applicationContext
        val report = formatCrashReport(Thread.currentThread(), throwable)
        Log.e(TAG, report)
        runCatching { File(context.filesDir, CRASH_FILE).writeText(report) }
        runCatching {
            val intent = Intent(context, CrashReportActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
                putExtra(CrashReportActivity.EXTRA_REPORT, report)
                putExtra(CrashReportActivity.EXTRA_SUMMARY, summarizeCause(throwable))
            }
            context.startActivity(intent)
        }
    }

    private fun handleUncaught(
        thread: Thread,
        throwable: Throwable,
        previousHandler: Thread.UncaughtExceptionHandler?
    ) {
        val ctx = appContext
        val report = formatCrashReport(thread, throwable)
        Log.e(TAG, report)

        if (ctx != null) {
            runCatching {
                File(ctx.filesDir, CRASH_FILE).writeText(report)
            }
            val launched = runCatching {
                val intent = Intent(ctx, CrashReportActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TASK or
                            Intent.FLAG_ACTIVITY_NO_ANIMATION
                    )
                    putExtra(CrashReportActivity.EXTRA_REPORT, report)
                    putExtra(CrashReportActivity.EXTRA_SUMMARY, summarizeCause(throwable))
                }
                ctx.startActivity(intent)
            }.isSuccess

            if (launched) {
                // Give Android a brief beat to dispatch the `:crash` activity intent before exiting.
                runCatching { Thread.sleep(250L) }
                android.os.Process.killProcess(android.os.Process.myPid())
                exitProcess(10)
            }
        }

        previousHandler?.uncaughtException(thread, throwable)
    }

    fun recordWarning(component: String, message: String, error: Throwable? = null) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val detail = if (error != null) " (${error::class.java.simpleName}: ${error.message ?: "no detail"})" else ""
        val line = "[$ts] $component: $message$detail"
        warnings.add(line)
        Log.w(TAG, line, error)
        appContext?.let { ctx ->
            runCatching {
                File(ctx.filesDir, WARNINGS_FILE).appendText(line + "\n")
            }
        }
    }

    fun clearWarnings(context: Context) {
        warnings.clear()
        runCatching { File(context.filesDir, WARNINGS_FILE).delete() }
    }

    fun getWarnings(context: Context): List<String> {
        if (warnings.isNotEmpty()) return warnings.toList()
        return runCatching {
            val f = File(context.filesDir, WARNINGS_FILE)
            if (f.exists()) f.readLines().filter { it.isNotBlank() }.takeLast(40) else emptyList()
        }.getOrDefault(emptyList())
    }

    fun readLastCrash(context: Context): String? {
        return runCatching {
            val f = File(context.filesDir, CRASH_FILE)
            if (f.exists()) f.readText().takeIf { it.isNotBlank() } else null
        }.getOrNull()
    }

    fun clearLastCrash(context: Context) {
        runCatching { File(context.filesDir, CRASH_FILE).delete() }
    }

    fun buildDiagnosticsText(context: Context): String {
        val sb = StringBuilder()
        sb.appendLine("=== Lantern SMS Diagnostics ===")
        sb.appendLine("Time: ${timestamp()}")
        sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
        sb.appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
        sb.appendLine("Rust core (liblantern_core.so): $rustCoreStatus")
        sb.appendLine("SQLCipher DB encryption: $sqlCipherStatus")
        sb.appendLine("Android Keystore prefs: $keystoreStatus")
        val warnList = getWarnings(context)
        sb.appendLine()
        sb.appendLine("--- Warnings (${warnList.size}) ---")
        if (warnList.isEmpty()) {
            sb.appendLine("None")
        } else {
            warnList.forEach { sb.appendLine(it) }
        }
        val lastCrash = readLastCrash(context)
        sb.appendLine()
        sb.appendLine("--- Last Crash ---")
        sb.appendLine(lastCrash ?: "None recorded")
        return sb.toString()
    }

    private fun summarizeCause(throwable: Throwable): String {
        val root = rootCause(throwable)
        val cls = root::class.java.simpleName
        val msg = root.message?.takeIf { it.isNotBlank() } ?: "No error message provided"
        val hint = when {
            cls.contains("UnsatisfiedLinkError") -> "A native library (.so) could not be loaded for this device ABI or page size."
            cls.contains("KeyStore") || cls.contains("GeneralSecurity") || cls.contains("AEADBadTag") ->
                "Android Keystore or encrypted preferences failed to initialize. Try 'Reset security cache & restart'."
            cls.contains("SQLite") || cls.contains("Database") ->
                "Local database failed to open or migrate."
            cls.contains("ActivityNotFound") ->
                "A required system screen (such as Default SMS role prompt) was not available."
            cls.contains("SecurityException") ->
                "A required Android permission was denied by the system."
            else -> "An unexpected error stopped the app."
        }
        return "$hint\n\nCause: $cls: $msg"
    }

    private fun formatCrashReport(thread: Thread, throwable: Throwable): String {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val warnSnapshot = if (warnings.isEmpty()) "None" else warnings.joinToString("\n")
        return buildString {
            appendLine("=== Lantern SMS Crash Report ===")
            appendLine("Time: ${timestamp()}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
            appendLine("Thread: ${thread.name}")
            appendLine("Rust core: $rustCoreStatus")
            appendLine("SQLCipher: $sqlCipherStatus")
            appendLine("Keystore: $keystoreStatus")
            appendLine()
            appendLine("Summary:")
            appendLine(summarizeCause(throwable))
            appendLine()
            appendLine("Startup warnings:")
            appendLine(warnSnapshot)
            appendLine()
            appendLine("Stack trace:")
            appendLine(sw.toString())
        }
    }

    private fun rootCause(t: Throwable): Throwable {
        var cur = t
        var depth = 0
        while (cur.cause != null && cur.cause !== cur && depth < 12) {
            cur = cur.cause!!
            depth++
        }
        return cur
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())
}
