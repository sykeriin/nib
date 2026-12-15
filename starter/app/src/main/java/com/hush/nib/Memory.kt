package com.hush.nib

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

data class MemoryLine(val id: String, val text: String, val day: String, val skill: String?, val guidedGoes: Int)

enum class Help { DRAW, HINT_THEN_DRAW, WORDS_ONLY }

/** How much Nib helps with something you've done before (design doc, Memory). */
fun helpFor(guidedGoes: Int): Help = when {
    guidedGoes >= 5 -> Help.WORDS_ONLY
    guidedGoes >= 2 -> Help.HINT_THEN_DRAW
    else -> Help.DRAW
}

/** Fixed sentences only. Page text, codes and passwords can never reach memory. */
enum class Skill(val key: String) {
    SEND_PHOTO("send_photo"), FIX_MATHS("fix_maths"), CHECK_PRICE("check_price"), LEFT_SCAM("left_scam"), OTHER("other");

    fun sentence(person: String): String = when (this) {
        SEND_PHOTO -> "You sent a photo to $person"
        FIX_MATHS -> "You fixed a maths slip yourself"
        CHECK_PRICE -> "You checked a price before paying"
        LEFT_SCAM -> "You left a page that asked for a code"
        OTHER -> "You got through a task with Nib's help"
    }
}

fun skillFor(question: String): Skill {
    val q = question.lowercase()
    return when {
        isPriceQuestion(q) -> Skill.CHECK_PRICE
        (q.contains("send") || q.contains("share")) && (q.contains("photo") || q.contains("picture") || q.contains("image")) -> Skill.SEND_PHOTO
        else -> Skill.OTHER
    }
}

/** A few dozen plain sentences in one JSON file in private storage. */
class MemoryStore(private val file: File, private val today: () -> String) {
    private var lines: MutableList<MemoryLine> = load()

    private fun load(): MutableList<MemoryLine> = try {
        if (!file.exists()) mutableListOf() else {
            val a = JSONArray(file.readText())
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                MemoryLine(o.getString("id"), o.getString("text"), o.getString("day"),
                    if (o.isNull("skill")) null else o.getString("skill"), o.getInt("guidedGoes"))
            }.toMutableList()
        }
    } catch (e: Exception) { mutableListOf() }

    private fun save() {
        val a = JSONArray()
        lines.forEach { a.put(JSONObject().put("id", it.id).put("text", it.text).put("day", it.day).put("skill", it.skill ?: JSONObject.NULL).put("guidedGoes", it.guidedGoes)) }
        file.parentFile?.mkdirs()
        file.writeText(a.toString())
    }

    /** Newest first. */
    fun all(): List<MemoryLine> = lines.reversed()

    /** A guided go for a skill: adds the sentence and counts one more go. */
    fun add(text: String, skill: String?): MemoryLine {
        val goes = (skill?.let { guidedGoes(it) } ?: 0) + 1
        val line = MemoryLine(java.util.UUID.randomUUID().toString(), text, today(), skill, goes)
        lines.add(line); save(); return line
    }

    fun edit(id: String, text: String) {
        lines = lines.map { if (it.id == id) it.copy(text = text) else it }.toMutableList(); save()
    }

    fun delete(id: String) { lines.removeAll { it.id == id }; save() }
    fun clear() { lines.clear(); save() }

    /** Deleted lines never count, so deleting resets how much Nib fades its help. */
    fun guidedGoes(skill: String): Int = lines.count { it.skill == skill }
}
