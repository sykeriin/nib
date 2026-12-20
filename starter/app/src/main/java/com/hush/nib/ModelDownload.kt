package com.hush.nib

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import java.io.File

/**
 * Fetches the phone's model on first use with Android's own downloader, so it carries on with the app closed and
 * resumes after a dropped connection. It lands as a .part file and is renamed only once it is whole, so Nib never
 * loads half a model.
 */
object ModelDownload {
    // Pinned to one commit: "main" could change under us, and the size check would then throw the file away.
    private const val URL = "https://huggingface.co/ggml-org/SmolLM3-3B-GGUF/resolve/4965cb60b150737b68a0408c36aeefb65078f894/SmolLM3-Q4_K_M.gguf"
    const val SIZE = 1_915_305_312L

    sealed interface State
    data object Missing : State
    data object Installed : State
    data class Running(val percent: Int) : State
    data object Failed : State

    private fun model(c: Context) = File(c.getExternalFilesDir(null), LocalBrain.MODEL_FILE)
    private fun part(c: Context) = File(c.getExternalFilesDir(null), LocalBrain.MODEL_FILE + ".part")
    private fun dm(c: Context) = c.getSystemService(DownloadManager::class.java)

    /** True once the model is on the phone. Also finishes a download that completed while nobody was looking. */
    fun installed(c: Context): Boolean = state(c) == Installed

    fun state(c: Context): State {
        if (model(c).exists()) return Installed
        val s = Settings(c)
        val id = s.modelDownload.takeIf { it != 0L } ?: return Missing
        val (status, done, total) = dm(c).query(DownloadManager.Query().setFilterById(id))?.use {
            if (!it.moveToFirst()) null
            else Triple(it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)))
        } ?: return Failed // the download was cleared from Android's list
        return when (status) {
            DownloadManager.STATUS_SUCCESSFUL ->
                if (part(c).length() == SIZE && part(c).renameTo(model(c))) { s.modelDownload = 0; Installed }
                else { part(c).delete(); Failed }
            DownloadManager.STATUS_FAILED -> Failed
            else -> Running(percent(done, if (total > 0) total else SIZE))
        }
    }

    fun start(c: Context) {
        Settings(c).modelDownload.takeIf { it != 0L }?.let { dm(c).remove(it) }
        part(c).delete()
        Settings(c).modelDownload = dm(c).enqueue(DownloadManager.Request(Uri.parse(URL))
            .setTitle(c.getString(R.string.model_dl_title))
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(c, null, part(c).name)
            .setAllowedOverMetered(false)) // 1.9 GB on mobile data could cost an older person a lot: Wi-Fi only
    }
}

fun percent(done: Long, total: Long): Int = if (total <= 0) 0 else (done * 100 / total).toInt().coerceIn(0, 100)
