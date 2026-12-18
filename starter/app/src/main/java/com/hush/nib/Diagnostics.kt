package com.hush.nib

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Writes down why Nib stopped, so a phone that can't be plugged in can still tell us. */
class NibApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { Diagnostics.crashFile(this).writeText("${Diagnostics.time(System.currentTimeMillis())} on ${thread.name}\n${error.stackTraceToString().take(6000)}") }
            previous?.uncaughtException(thread, error)
        }
    }
}

object Diagnostics {
    fun crashFile(c: Context) = File(c.filesDir, "last-crash.txt")

    /** Present while the model is loading. Still there at the next start means loading killed Nib. */
    fun loadingMarker(c: Context) = File(c.filesDir, "model-loading")

    fun time(ms: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))

    private fun badExits(c: Context): List<ApplicationExitInfo> =
        if (Build.VERSION.SDK_INT < 30) emptyList() else c.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(c.packageName, 0, 10).filter {
            it.reason == ApplicationExitInfo.REASON_CRASH || it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                it.reason == ApplicationExitInfo.REASON_LOW_MEMORY || it.reason == ApplicationExitInfo.REASON_ANR ||
                it.reason == ApplicationExitInfo.REASON_SIGNALED
        }.filter { it.timestamp > Settings(c).crashSeenAt }

    private fun reasonName(r: Int) = when (r) {
        ApplicationExitInfo.REASON_CRASH -> "app crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash (likely the model library)"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "killed: phone ran low on memory"
        ApplicationExitInfo.REASON_ANR -> "not responding"
        ApplicationExitInfo.REASON_SIGNALED -> "killed by a signal"
        else -> "reason $r"
    }

    fun hasProblem(c: Context) = runCatching { crashFile(c).exists() || loadingMarker(c).exists() || badExits(c).isNotEmpty() }.getOrDefault(false)

    /** Phone and app facts plus the crash. Holds nothing from your screen, and you see it before it goes anywhere. */
    fun report(c: Context): String = buildString {
        val am = c.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        val model = File(c.getExternalFilesDir(null), LocalBrain.MODEL_FILE)
        appendLine("Nib ${c.packageManager.getPackageInfo(c.packageName, 0).versionName}")
        appendLine("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, ${Build.SUPPORTED_ABIS.firstOrNull()}")
        appendLine("Memory: ${mem.totalMem / 1_000_000} MB total, ${mem.availMem / 1_000_000} MB free")
        appendLine("Model file: ${if (model.exists()) "${model.length() / 1_000_000} MB" else "missing"}")
        appendLine("Model was loading when Nib last stopped: ${loadingMarker(c).exists()}")
        runCatching { badExits(c) }.getOrDefault(emptyList()).take(5).forEach {
            appendLine("${time(it.timestamp)} ${reasonName(it.reason)} status=${it.status} ${it.description.orEmpty()}")
        }
        if (crashFile(c).exists()) { appendLine(); append(crashFile(c).readText()) }
    }

    fun share(c: Context) = c.startActivity(
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report(c)), "Send crash report")
    )
}
