package com.hush.nib

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONObject

/** The moments Nib steps in without being asked. Asked in this order: danger first. */
enum class Moment { ACCESS, RISK, ERROR, NEXT, STUCK }

/** One thing to offer. [what]: the kind of trick, or the settings page that helps. [key]: the same for the same thing. */
data class Tip(
    val kind: Moment, val what: String, val key: String,
    val title: String = "", val day: LocalDate? = null, val time: LocalTime? = null, val alarm: Boolean = false,
)

/**
 * Decides whether a screen holds such a moment, from the rules in assets/notice.json: a cheap word check on the phone,
 * then one narrow yes-or-no question for the AI. Deciding "whether" and "what to say" in one go made small models speak
 * up far too often, so the AI never writes the line: Nib does.
 */
class Notice(json: String) {
    private val rules = JSONObject(json)
    private fun lines(o: JSONObject, name: String) = o.getJSONArray(name).let { a -> (0 until a.length()).joinToString("\n") { a.getString(it) } }
    private fun rule(kind: Moment) = rules.getJSONObject(kind.name.lowercase())
    private val cues = Moment.entries.filter { it != Moment.STUCK }.associateWith { Regex(rule(it).getString("cue")) }
    private val chatApps = Regex(rule(Moment.NEXT).getString("apps"))
    private val frame = lines(rules, "frame")

    fun isChat(app: String) = chatApps.containsMatchIn(app)

    /** The lines that made Nib look, per kind. Empty for most screens, and then no AI runs at all. */
    fun possible(app: String, page: String): Map<Moment, List<String>> = cues
        .filterKeys { it != Moment.NEXT || isChat(app) }
        .mapValues { (kind, cue) ->
            val all = about(kind, page).lines()
            val hits = all.filter(cue::containsMatchIn)
            // Every stranger's chat has a "Block" button: add the messages, or the second scam would pass for the first.
            if (kind == Moment.RISK && hits.isNotEmpty() && hits.all { it.length < 15 }) hits + all.filter { it.length >= 15 } else hits
        }.filterValues { it.isNotEmpty() }

    private fun nextRule(name: String) = Regex(rule(Moment.NEXT).getString(name))
    private val lists = nextRule("lists"); private val olderDay = nextRule("olderDay"); private val today = nextRule("today"); private val fullDate = nextRule("fullDate")

    /**
     * The part of the page a question is about. "Tomorrow" in a message from last week is not tomorrow, and an inbox
     * mixes many days: small models get this wrong however it is explained, so it is cut out here.
     */
    fun about(kind: Moment, page: String): String {
        val lines = page.lines()
        // On a list of mails or chats a warning can't say which one it means. It comes when they open it.
        if ((kind == Moment.NEXT || kind == Moment.RISK) && lines.any(lists::matches)) return ""
        if (kind != Moment.NEXT) return page
        var old = false
        return lines.filter { if (olderDay.matches(it)) old = true else if (today.matches(it)) old = false; !old || (fullDate.containsMatchIn(it) && !olderDay.matches(it)) }.joinToString("\n")
    }

    fun schema(kind: Moment): String = rule(kind).getJSONObject("schema").toString()

    /** The same words as tools/pc/try_moments.py. */
    fun prompt(kind: Moment, app: String, page: String, lost: String, now: LocalDateTime): String {
        val day = DateTimeFormatter.ofPattern("EEEE dd-MM", Locale.ENGLISH)
        val words = mapOf(
            "today" to now.format(DateTimeFormatter.ofPattern("EEEE dd-MM-yyyy", Locale.ENGLISH)),
            "time" to now.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)),
            "days" to (1L..7L).joinToString(", ") { now.plusDays(it).format(day) + when (it) { 1L -> " (tomorrow)"; 2L -> " (day after tomorrow)"; else -> "" } },
            "app" to neutralise(app), "screen" to neutralise(about(kind, page)).replace("\"\"\"", "\""),
            "ask" to lines(rule(kind), "ask").replace("{lost}", neutralise(lost)),
        )
        return Regex("\\{(\\w+)\\}").replace(frame) { words.getValue(it.groupValues[1]) }
    }

    /** The AI's answer, checked by plain code. Null means stay quiet. [lines]: what made Nib look, so the same scam is known again. */
    fun read(kind: Moment, reply: String, page: String, lines: List<String>, now: LocalDateTime): Tip? {
        val a = runCatching { JSONObject(reply) }.getOrNull() ?: return null
        if (!a.optBoolean("yes")) return null
        return when (kind) {
            Moment.ACCESS -> Tip(kind, "access", "access:${lines.hashCode()}")
            Moment.RISK -> a.optString("trick").takeIf { it.isNotEmpty() && it != "none" && !(it == "money" && paidAtDoor(page)) && !(it == "code" && ownCode(page)) }?.let { Tip(kind, it, "risk:${lines.hashCode()}") }
            Moment.ERROR, Moment.STUCK -> a.optString("open").takeIf { it in FIXES }?.let { Tip(kind, it, "$kind:$it") }
            Moment.NEXT -> readNext(a, page, now)
        }
    }

    private fun risk(name: String, page: String) = Regex(rule(Moment.RISK).getString(name)).containsMatchIn(page)
    /** A parcel paid for when it comes, with no link to open or number to call. The AI kept taking the courier for a cheat. */
    private fun paidAtDoor(page: String) = risk("atDoor", page) && !risk("contact", page)
    /** Their own bank's or app's code: it says not to share it, and nobody on the page asks for it. */
    private fun ownCode(page: String) = risk("ownCode", page) && !risk("asksCode", page) && !risk("contact", page)

    private fun readNext(a: JSONObject, page: String, now: LocalDateTime): Tip? {
        // The AI often says yes to a plan that was turned down, though it knows it was.
        if (a.optString("stands") in setOf("refused", "cancelled", "past", "set")) return null
        val (d, m) = a.optString("date").split("-").mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 } ?: return null
        val said = try {
            LocalDate.of(now.year, m, d).let { if (it < now.toLocalDate()) it.plusYears(1) else it }
        } catch (e: DateTimeException) { return null }
        val time = runCatching { LocalTime.parse(a.optString("time")) }.getOrNull()
        // "8 baje" with no day named means the next time it is eight.
        val day = if (time != null && !namesADay.containsMatchIn(page) && now.toLocalDate().atTime(time).isAfter(now)) now.toLocalDate() else said
        if (time != null) {
            if (!day.atTime(time).isAfter(now)) return null
            // The hour must be on the screen, in either form: a made-up time is worse than no offer.
            val hour = Regex("(?<!\\d)0?(${time.hour}|${(time.hour + 11) % 12 + 1})(?!\\d)")
            if (!hour.containsMatchIn(page)) return null
        }
        // An alarm only rings within a day, so anything later goes in the calendar.
        val alarm = a.optString("how") == "alarm" && time != null && day.atTime(time).isBefore(now.plusDays(1))
        return Tip(Moment.NEXT, if (alarm) "alarm" else "calendar", "next:$day:${time ?: ""}", a.optString("title").replace(dayWords, "").trim(' ', ',', '-').take(40), day, time, alarm)
    }
}

private val namesADay = Regex("(?i)\\b(tomorrow|tmrw|kal|parso?n|next|(mon|tues?|wed(nes)?|thu(rs)?|fri|sat(ur)?|sun)(day)?|\\d{1,2}(st|nd|rd|th)?[ -](jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)\\w*|\\d{1,2}[-/]\\d{1,2})\\b|कल|परसों|वार")

// Nib says the day itself, so "Dentist tomorrow" becomes "Dentist".
private val dayWords = Regex("(?i)\\s*\\b(on |at |for )?(today|tonight|tomorrow|(mon|tues|wednes|thurs|fri|satur|sun)day|reminder|\\d{1,2}(:\\d\\d)? ?[ap]m)\\b")

/** The app a permission box is about: "Allow Super Torch to access..." is Super Torch. */
fun askingApp(lines: List<String>): String = lines.firstNotNullOfOrNull { Regex("(?i)^\\W*allow (.{2,60}?) to\\b").find(it)?.groupValues?.get(1) }.orEmpty()

/** The settings that fix things or that people hunt for, by the names the AI picks from. Same order as tip_pages in strings.xml. */
val FIXES = setOf("wifi", "mobile data", "airplane mode", "bluetooth", "location", "sound", "display", "text size", "battery", "storage",
    "apps", "app permissions", "notifications", "date and time", "language", "security", "hotspot",
    "brightness", "screen timeout", "dark mode", "wallpaper", "ringtone", "volume", "screen lock", "software update")

private val aboutInternet = Regex("(?i)\\b(internet|connect(ion|ed|ing)?|offline|network|signal|service)\\b")

/** True when the lines that made Nib look are about being offline. With no connection that needs no AI, and an AI on the PC couldn't be reached. */
fun saysOffline(lines: List<String>): Boolean = lines.any(aboutInternet::containsMatchIn)

/** What the phone itself knows beats what the AI guessed. Null: there is nothing to fix there. */
fun realFix(page: String, airplane: Boolean, wifi: Boolean, location: Boolean): String? = when {
    airplane && page in setOf("wifi", "mobile data") -> "airplane mode"
    page == "airplane mode" && !airplane -> if (wifi) "mobile data" else "wifi"
    page == "location" && location -> null
    else -> page
}

/** Bank, payment, identity, password and sign-in-code apps. Known by package name, so a new or oddly named one can be missed. Accessibility can read them, so Nib looks away by itself. */
private val privateApp = Regex("(?i)(bank|upi|paisa|pay|phonepe|wallet|\\.bhim|dreamplug|hdfc|icici|\\.sbi|kotak|axis|insur|ergo\\b|uidai|digilocker|securefolder|bitwarden|1password|lastpass|keepass|dashlane|authenticator|zerodha|groww)")
fun isPrivateApp(pkg: String): Boolean = privateApp.containsMatchIn(pkg)

/**
 * When Nib may speak up. The same thing is offered once. Being waved away makes it quieter about that kind of thing,
 * longer each time, except danger: a scam is always worth saying once.
 */
class Manners(done: Collection<String> = emptyList()) {
    private val offered = LinkedHashSet(done)
    private val strikes = mutableMapOf<Moment, Int>()
    private val quietUntil = mutableMapOf<Moment, Long>()
    private var lastAt = -HOUR

    private fun danger(kind: Moment) = kind == Moment.RISK || kind == Moment.ACCESS

    fun may(tip: Tip, now: Long): Boolean = wait(tip, now) == 0L

    /** How long to hold this back, so bubbles don't chase each other: 0 is now, null is not at all. */
    fun wait(tip: Tip, now: Long): Long? = if (tip.key in offered || now < (quietUntil[tip.kind] ?: 0L)) null else
        (lastAt + (if (danger(tip.kind) || tip.kind == Moment.ERROR) 5_000L else 45_000L) - now).coerceAtLeast(0)

    fun shown(tip: Tip, now: Long) {
        lastAt = now
        offered += tip.key
        if (offered.size > 200) offered.remove(offered.first())
        // The same settings page can go wrong again another time.
        if (tip.kind == Moment.ERROR || tip.kind == Moment.STUCK) again[tip.key] = now + 10 * 60_000L
    }

    private val again = mutableMapOf<String, Long>()
    /** Lets a problem that comes back later be offered again. */
    fun forget(now: Long) { again.filterValues { it <= now }.keys.forEach { again.remove(it); offered.remove(it) } }

    fun wavedAway(tip: Tip, now: Long) {
        if (danger(tip.kind)) return
        val n = (strikes[tip.kind] ?: 0) + 1
        strikes[tip.kind] = n
        quietUntil[tip.kind] = now + minOf(HOUR * 4, 5 * 60_000L shl minOf(n - 1, 6))
    }

    fun welcomed(tip: Tip) { strikes.remove(tip.kind); quietUntil.remove(tip.kind) }

    private companion object { const val HOUR = 3_600_000L }
}
