package com.hush.nib

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Plain sentences, newest first. Tap a line to edit or delete it. */
class MemoryActivity : Activity() {
    private lateinit var store: MemoryStore
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = MemoryStore(File(filesDir, "memory.json")) { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(24), dp(20), dp(32)) }
        setContentView(ScrollView(this).apply { addView(list); setBackgroundColor(Color.WHITE) })
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        list.removeAllViews()
        list.addView(titleText(getString(R.string.memory_title)))
        val lines = store.all()
        if (lines.isEmpty()) list.addView(bodyText(getString(R.string.memory_empty), grey = true))
        lines.forEach { line ->
            list.addView(card(bodyText(line.text, bold = true), bodyText(line.day, grey = true)).apply { setOnClickListener { edit(line) } })
        }
        if (lines.isNotEmpty()) list.addView(outlineButton(getString(R.string.memory_delete_all)) {
            AlertDialog.Builder(this).setMessage(R.string.memory_delete_all_ask)
                .setPositiveButton(R.string.memory_delete) { _, _ -> store.clear(); refresh() }
                .setNegativeButton(R.string.memory_cancel, null).show()
        })
    }

    private fun edit(line: MemoryLine) {
        val box = field("", line.text)
        AlertDialog.Builder(this).setView(box)
            .setPositiveButton(R.string.memory_save) { _, _ -> store.edit(line.id, box.text.toString().ifBlank { line.text }); refresh() }
            .setNeutralButton(R.string.memory_delete) { _, _ -> store.delete(line.id); refresh() }
            .setNegativeButton(R.string.memory_cancel, null).show()
    }
}
