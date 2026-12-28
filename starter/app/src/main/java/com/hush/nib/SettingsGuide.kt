package com.hush.nib

/** One of Android's own pages. [itself]: it is about just this one thing, so whoever is on it has arrived. */
class Page(val action: String, val itself: Boolean = false)

/** What comes next. [already]: the switch is on (true) or off (false) as they want it, so there is nothing to tap. */
class Next(val target: Target, val already: Boolean? = null)

/**
 * Something people change in the phone's own Settings. Without this, "make the text bigger" on the home screen
 * became a hunt through the apps: no button there says "text", so Nib said to swipe up and search.
 * [name]: how the AI knows it.
 * pages: Android's names for its page, best first; "!" marks a page about just this.
 * path: what it is called on the way, from the top of Settings down, on Samsung, plain Android and iQOO/vivo.
 * control: the switch, button or slider ("~") on its own page.
 * words: clear ways to ask for it, so a short request needs no AI.
 * [fix]: its name in FIXES, for what Nib offers by itself.
 */
class Place(val name: String, pages: String, path: String, control: String = "", words: String = "", val fix: String = "") {
    /** The top of Settings comes last, for a phone that has none of the others. */
    val pages = pages.split(" ").map { p -> p.removeSuffix("!").let { Page(if ('.' in it) it else "android.settings.$it", p.endsWith("!")) } } + Page(TOP)
    private val path = path.split(" > ").map(::Regex)
    private val control = control.ifEmpty { null }?.let { Regex(it.removePrefix("~")) }
    private val slides = control.startsWith("~")
    private val words = words.ifEmpty { null }?.let { Regex("\\b($it)\\b") }

    /** What Nib calls it when it asks to open the page. */
    val short get() = name.split(':', ',', '(')[0].trim()

    /** On a list page they pick one first (an app); the button itself comes after that. */
    val hasControl get() = control != null

    fun saidClearly(question: String) = words?.containsMatchIn(plain(question)) == true

    /** How many steps of the way are behind them: tapped, or skipped by opening a page for them. */
    private fun behind(done: List<String>, page: Page?) = maxOf(
        if (page == null || page.action == TOP) 0 else 1,
        done.maxOfOrNull { d -> path.indexOfLast { it.containsMatchIn(plain(d)) } + 1 } ?: 0)

    fun arrived(done: List<String>, page: Page?) = page?.itself == true || behind(done, page) >= path.size

    /** What to tap or slide on this page, or null when it shows nothing of the way there. [page]: the one Nib opened for them, if it did. */
    fun next(targets: List<Target>, done: List<String>, page: Page?, wantOn: Boolean?, question: String = ""): Next? {
        val arrived = arrived(done, page)
        val here = targets.map { t -> turnButton(t.label)?.let { t.copy(toggle = true, on = it == "off") } ?: t }
        val named = if (arrived) named(question, targets) else null
        for (step in listOfNotNull(control, onOff.takeIf { arrived }, named) + path.drop(behind(done, page)).asReversed()) {
            val found = here.filter { t ->
                t.label !in done && step.containsMatchIn(plain(t.label)) && (step !== onOff || t.toggle) && (step !== control || !slides || t.slider) &&
                    !(wantOn == false && adds.containsMatchIn(t.label)) // "take my old account off" isn't "Add account"
            }
            if (found.isEmpty()) continue
            // A row and the switch in it often share a name: the row opens a page, only the switch flips.
            val switch = found.filter { it.toggle }.minByOrNull { it.right - it.left }
            val last = step === control || step === onOff || step === named || step === path.last()
            return when {
                switch == null || !last -> Next(found.firstOrNull { it.slider } ?: found.first())
                wantOn != null -> Next(switch, wantOn.takeIf { it == switch.on })
                !switch.on -> Next(switch)
                arrived -> null // it's on, and they didn't ask to switch it: the page is what they came for
                else -> found.firstOrNull { it !== switch }?.let { Next(it) } ?: Next(switch, true)
            }
        }
        return null
    }
}

private fun plain(text: String) = text.lowercase().replace(Regex("[\\-\\u00ad\\u2010-\\u2015]"), "").trim()

/** On (true), off (false), or they only want to get to it (null). */
fun wantsOn(question: String): Boolean? = when {
    Regex("(?i)\\b(off|disable|stop|deactivate|delete|remove|disconnect|forget|(don'?t|do not) want)\\b").containsMatchIn(question) -> false
    Regex("(?i)\\b(turn|switch|put)(ed)?\\b.{0,25}\\bon\\b|\\bon$|\\b(enable|activate|start)\\b").containsMatchIn(question.trim()) -> true
    else -> null
}

const val TOP = "android.settings.SETTINGS"

/** On a list, the one they named: "WhatsApp" in "stop WhatsApp notifications". Every word of it, so "a game I do not play" isn't the Play Store. */
private fun named(question: String, targets: List<Target>): Regex? {
    val said = questionWords(question)
    val vague = setOf("phone", "app", "apps", "setting", "settings", "notification", "notifications", "screen", "google", "off", "more")
    return targets.map { plain(it.label) }.distinct().singleOrNull { label ->
        label.split(Regex("[^a-z]+")).filter { it.isNotEmpty() }.let { w -> w.any { it !in vague } && w.all { it in said } }
    }?.let { Regex("^${Regex.escape(it)}$") }
}

/** Do Not Disturb has a button for a switch, and it says what a tap would do: "Turn off" means it is on. */
private fun turnButton(label: String) = Regex("^turn (on|off)( now)?$").find(plain(label))?.groupValues?.get(1)

/** "Turn on now" now says "Turn off": they pressed it. */
fun turnedOver(pressed: String, now: List<Target>): Boolean =
    turnButton(pressed)?.let { was -> now.any { t -> turnButton(t.label).let { it != null && it != was } } } == true

private val adds = Regex("(?i)^(add|pair)\\b")
private val onOff = Regex("^(on|off)$") // Samsung's big switch at the top of a page

private const val NET = "^connections$|^network( (&|and) (internet|connections?))?$|^sim cards?( .*)?$|^mobile networks?$|^(other|more) (networks|connections)( .*)?$"
private const val BLUE = "^connections$|^connected devices$|^bluetooth( (&|and) .*)?$"
private const val DISPLAY = "^display( (&|and) (touch|brightness|eye .*)|, brightness .*)?$"
private const val SOUND = "^sounds?( (&|and) (vibrations?|haptics))?$|^ringtones? (&|and) vibrations?$"
private const val LOCK = "^security( (&|and) privacy)?$|^lock screen( (&|and) .*)?$|^fingerprint, face.*|^biometrics.*"
private const val POWER = "^battery( (&|and) .*)?$|^device care$"
private const val APPS = "^apps?( (&|and) .*| management)?$"
private const val SYSTEM = "^system( management)?$|^general management$|^additional settings$"
private const val EASY = "^accessibility$|^shortcuts (&|and) accessibility$"
private const val ABOUT = "^about (phone|tablet|device|emulated device)$"

// shortcut: most iQOO/vivo names here are unconfirmed (no such phone yet). Nib opens the page by its Android name, so they
// matter most for someone already walking through Settings: check them on the real phone.
val PLACES = listOf(
    Place("Wi-Fi: connect to it, or it says no internet", "WIFI_SETTINGS!", "$NET > ^(wifi|wlan|internet)$", "^use (wifi|wlan)$", "wifi|wi fi|wlan|no (internet|network)", "wifi"),
    Place("Mobile data (internet without Wi-Fi)", "DATA_USAGE_SETTINGS NETWORK_OPERATOR_SETTINGS WIRELESS_SETTINGS", "$NET > ^(internet|sims?|sim manager|data usage|mobile networks?)$ > ^mobile data$", "", "mobile data|cellular data", "mobile data"),
    Place("How much internet was used", "DATA_USAGE_SETTINGS! WIRELESS_SETTINGS", "$NET > ^(data usage|sims?)$", "", "data usage"),
    Place("Data saver: use less mobile data, the data pack finishes early", "DATA_USAGE_SETTINGS WIRELESS_SETTINGS", "$NET > ^data usage$ > ^data saver$", "^use data saver$", "data saver"),
    Place("Hotspot: share this phone's internet with a laptop or another phone", "TETHER_SETTINGS! WIRELESS_SETTINGS", "$NET > hotspot", "^(mobile|wifi|personal|portable)( wifi)? hotspot$|^use (wifi )?hotspot$", "hotspot", "hotspot"),
    Place("Airplane mode: for a flight", "AIRPLANE_MODE_SETTINGS WIRELESS_SETTINGS", "$NET > ^(airplane|aeroplane|flight) mode$", "", "(airplane|aeroplane|flight) mode", "airplane mode"),
    Place("SIM card, roaming, calls over Wi-Fi", "NETWORK_OPERATOR_SETTINGS! WIRELESS_SETTINGS", "$NET > ^(sims?|sim manager|mobile networks?)$", "", "roaming"),
    Place("VPN", "VPN_SETTINGS!", "$NET > ^more connection settings$ > ^vpn$", "", "vpn"),
    Place("Bluetooth on or off", "BLUETOOTH_SETTINGS!", "$BLUE > ^connection preferences$ > ^bluetooth$", "^use bluetooth$", "bluetooth", "bluetooth"),
    Place("Connect by Bluetooth: earphones, a speaker, a watch or a car", "BLUETOOTH_SETTINGS!", "$BLUE > ^bluetooth$", "^pair new device$", "pair|(ear|head)phones?|earbuds|smart ?watch"),
    Place("NFC, tap to pay", "NFC_SETTINGS!", "$BLUE > ^connection preferences$ > ^nfc.*", "^use nfc$", "nfc"),
    Place("Location (GPS) on or off", "LOCATION_SOURCE_SETTINGS!", "^location$", "^use location$", "turn (on|off) (my |the )?location|gps", "location"),
    Place("Dark mode", "DISPLAY_SETTINGS", "$DISPLAY > ^dark( mode| theme)?( settings)?$", "^use dark (theme|mode)$", "dark (mode|theme)", "dark mode"),
    Place("Screen brightness", "DISPLAY_SETTINGS", "$DISPLAY > ^(screen )?brightness( level)?$", "", "brightness", "brightness"),
    Place("Size of text, letters and icons: too small to read, bold text", "TEXT_READING_SETTINGS! DISPLAY_SETTINGS", "$DISPLAY > ^(font|text|display) size.*", "^(font|text) size$", "(font|text) size|(text|fonts?|letters) (bigger|larger|smaller)|(bigger|larger|smaller) (text|fonts?|letters)", "text size"),
    Place("How long the screen stays on, before it goes dark by itself", "DISPLAY_SETTINGS", "$DISPLAY > ^(screen timeout|auto ?lock.*|auto ?screen ?off|sleep)$", "", "screen time ?out|auto ?lock", "screen timeout"),
    Place("Night light: less blue light, softer in the dark", "NIGHT_DISPLAY_SETTINGS! DISPLAY_SETTINGS", "$DISPLAY > ^(night light|eye (comfort|protection).*)$", "^use night light$", "night light|eye (comfort|protection)|blue light"),
    Place("Screen turning sideways, when the phone is turned (auto-rotate)", "AUTO_ROTATE_SETTINGS! DISPLAY_SETTINGS", "$DISPLAY > ^autorotate( screen)?$", "^use autorotate$", "auto ?rotate|rotation"),
    Place("Buttons or swipes at the bottom of the screen (navigation)", "DISPLAY_SETTINGS", "$DISPLAY > ^(navigation (mode|bar)|system navigation)$", "", "navigation (bar|buttons|mode)|gesture navigation"),
    Place("Wallpaper", "SETTINGS", "^wallpapers?( (&|and) .*)?$|^home screen, lock screen.*", "", "wallpaper", "wallpaper"),
    Place("Lock screen look: a clock that always shows, what it shows", "LOCK_SCREEN_SETTINGS!", "^lock screen( (&|and) .*)?$", "", "always ?on display|aod"),
    Place("Ringtone, the tune when someone calls", "SOUND_SETTINGS", "$SOUND > ^(phone |call )?ringtones?$", "", "ring ?tone", "ringtone"),
    Place("Notification sound", "SOUND_SETTINGS", "$SOUND > ^(default )?notification( sounds?| ringtones?)?$", "", "notification sound"),
    Place("How loud the phone rings: too quiet, calls missed, or make it silent", "SOUND_SETTINGS", "$SOUND > ^volumes?$", "~^ring", "volume", "volume"),
    Place("How loud music and videos are, or they have no sound", "SOUND_SETTINGS", "$SOUND > ^volumes?$", "~^media", "(media|music|videos?) volume"),
    Place("How loud the alarm is: it was too quiet to wake me", "SOUND_SETTINGS", "$SOUND > ^volumes?$", "~^alarm", "alarm volume"),
    Place("How loud voices on a call are", "SOUND_SETTINGS", "$SOUND > ^volumes?$", "~^(in )?call", "call volume"),
    Place("Vibration, buzzing", "SOUND_SETTINGS", "$SOUND > ^(call )?vibrat.*|^haptics.*", "", "vibrat\\w*"),
    Place("Do not disturb: no calls or sounds at night or in a meeting", "ZEN_MODE_SETTINGS!", "^modes$ > ^do not disturb$", "^turn (on|off)( now)?$", "do not disturb|dnd"),
    Place("Notifications from apps: one keeps pinging, stop or allow them", "ALL_APPS_NOTIFICATION_SETTINGS! NOTIFICATION_SETTINGS", "^notifications?( (&|and) .*)?$ > ^(app notifications|app settings|manage notifications)$", "^all .* notifications$|^(allow|show) notifications$", "", "notifications"),
    Place("Battery saver: make the battery last longer, it finishes fast", "BATTERY_SAVER_SETTINGS! android.intent.action.POWER_USAGE_SUMMARY", "$POWER > ^battery$ > ^(battery saver|power saving.*|.*power saver.*)$", "^use battery saver$|^power saving( mode)?$", "battery saver|power sav(ing|er)", "battery"),
    Place("Which apps use up the battery", "android.intent.action.POWER_USAGE_SUMMARY", "$POWER > ^battery$ > ^(app )?(battery|power) (usage|consumption).*", "", "battery usage"),
    Place("Battery percentage at the top of the screen", "android.intent.action.POWER_USAGE_SUMMARY", "$POWER > ^battery$ > percentage", "", "battery percent(age)?"),
    Place("Storage: the phone is full, nothing more fits, free space", "INTERNAL_STORAGE_SETTINGS!", "^storage$|^(battery and )?device care$|^ram (&|and) storage.* > ^(storage|manage storage)$", "", "storage", "storage"),
    Place("Remove or stop installed apps, clear an app's cache", "MANAGE_APPLICATIONS_SETTINGS! APPLICATION_SETTINGS", "$APPS > ^(see all.*|app manager|app list)$", "^uninstall$", "uninstall|cache", "apps"),
    Place("Default apps: which browser, phone or messages app opens", "MANAGE_DEFAULT_APPS_SETTINGS!", "$APPS > default apps?", "", "default (app|apps|browser)"),
    Place("App permissions: which apps can use the camera, microphone, contacts or location", "PRIVACY_SETTINGS", "^security (&|and) privacy$|^privacy( protection)?$ > ^(privacy|privacy controls|more privacy settings)$ > ^permission manage(r|ment)$|^(app )?permissions?$", "", "app permissions?|permission manager"),
    Place("Screen lock: PIN, pattern or password", "SECURITY_SETTINGS", "$LOCK > ^device unlock$|^lock screen$|^screen lock (&|and) biometrics$ > ^(set )?(a )?screen lock( type)?$|^lock screen password$", "", "screen lock", "screen lock"),
    Place("Fingerprint or face unlock: a thumb, finger or face opens the phone", "SECURITY_SETTINGS", "$LOCK > ^device unlock$|^biometrics.*|^screen lock (&|and) biometrics$ > ^fingerprints?( .*)?$|^face( .*)?$", "", "fingerprint|face (unlock|recognition)"),
    Place("Find my phone if it is lost", "SECURITY_SETTINGS", "$LOCK > ^(device finders?|find my .*|lost device protection|find hub)$", "", "find my (phone|device|mobile)"),
    Place("Phone language", "LOCALE_SETTINGS!", "$SYSTEM > ^languages?( (&|and) (region|input))?$ > ^(system|phone) languages?$", "^add (a )?language$", "", "language"),
    Place("Keyboard", "INPUT_METHOD_SETTINGS!", "$SYSTEM > ^(on ?screen )?keyboard( list.*)?$|^languages? (&|and) input$|^input method$", "", "keyboard"),
    Place("Date and time: correct them on this phone, time zone", "DATE_SETTINGS!", "$SYSTEM > ^date (&|and) time$", "^automatic (date|time).*|^set (time )?automatically$", "date and time|time ?zone", "date and time"),
    Place("Phone update: get the latest version, security update", "SYSTEM_UPDATE_SETTINGS!", "$SYSTEM|^software update$|^system (update|upgrade)s?$ > ^(software|system) updates?$", "^check for updates?$|^download and install$", "(software|system|phone) updates?|update (my |the )?phone", "software update"),
    Place("Android version", "DEVICE_INFO_SETTINGS", "$ABOUT > ^software info(rmation)?$ > ^android version$", "", "android version"),
    Place("About the phone: model name, phone number, IMEI", "DEVICE_INFO_SETTINGS!", ABOUT, "", "imei|model (name|number)"),
    Place("Reset the phone: erase everything, wipe it clean to sell it or give it away", "SETTINGS", "$SYSTEM > ^reset( options)?$", "", "factory reset"),
    Place("Backup: keep photos and contacts safe, move to a new phone", "BACKUP_AND_RESET_SETTINGS!", "$SYSTEM|^accounts (&|and) backup$ > ^back ?up.*", "", "back ?up"),
    Place("Google and other accounts: add or remove one, saved passwords", "SYNC_SETTINGS!", "^passwords.*|^accounts?( (&|and) .*)?$|^users (&|and) accounts$ > ^manage accounts$", "^add account$", "add (an? |another |my )?(google |email )?account"),
    Place("Time spent on the phone, app time limits, limits for children", "SETTINGS", "^digital wellbeing.*|^parental controls$|^screen time$", "", "digital wellbeing"),
    Place("Emergency contacts, SOS, medical information such as blood group", "SETTINGS", "^safety( (&|and) emergency)?$|^emergency.*|^sos.*", "", "sos"),
    Place("Have what's on the screen read aloud", "ACCESSIBILITY_SETTINGS", "$EASY > ^vision.* > ^select to speak$", "", "select to speak"),
    Place("TalkBack, the voice for blind people, on or off", "ACCESSIBILITY_SETTINGS", "$EASY > ^vision.* > ^talkback$", "^use talkback$", "talk ?back"),
    Place("Magnifying glass for the screen, zoom in", "ACCESSIBILITY_SETTINGS", "$EASY > ^vision.* > ^magnif.*", "", "magnif\\w*"),
    Place("Captions: read what is said, for people who can't hear well", "ACCESSIBILITY_SETTINGS", "$EASY > ^hearing.* > ^live captions?$|^captions? preferences$|^subtitle settings.*", "", "captions?|subtitles?"),
    Place("Other help with seeing, hearing or touch: colours, hearing aids", "ACCESSIBILITY_SETTINGS!", EASY, "", "accessibility"),
)

private val everyday = Regex("(?i)\\b((how|want|need|like) to|(turn|switch)(ed)? on)\\b")
private val aboutSomething = Regex("(?i)\\b(in|on|for|of|to|from|using|with) (?!(my|the|this|your) phone\\b)\\w")

/** A short, clear request ("turn on wifi") needs no AI. One about an app or a person ("dark mode in WhatsApp") does. */
fun clearPlace(question: String): Place? =
    if (aboutSomething.containsMatchIn(question.replace(everyday, ""))) null else PLACES.filter { it.saidClearly(question) }.singleOrNull()

/** The phone's own business, even when they ask inside an app. */
val alwaysThePhone = Regex("(?i)\\b(no (internet|network)|cache|(text|fonts?|letters) (bigger|larger))\\b")

/** Never a page in Settings: done in an app ("send my location to Asha", "back up my chats"), or the torch in the top panel. */
val doneInAnApp = Regex("(?i)^(please )?(send|order|book|buy|reply)\\b|\\bchats?\\b|^(?!.*\\b(uninstall|remove|delete|app)\\b).*\\b(torch|flash ?light)\\b")

/** What else people ask for. Choices of their own, one idea a line, because a small model hardly ever answers "none". */
private val NOT_SETTINGS = listOf(
    "Call or video call someone",
    "Send or read a message or an email, tell someone something",
    "Save, find or block someone's number",
    "Photos, camera, videos, screenshots, recording",
    "Set, change or delete an alarm, wake me up, timer",
    "Reminder, calendar, notes, a list",
    "Play music, songs, prayers, films or games",
    "Search, a sum, the time somewhere else, train times, scores, weather, news",
    "Maps, shopping, food, cabs, payments, bills",
    "Something inside one app they name, such as WhatsApp or YouTube",
    "Open an app",
)

/** Asks the AI which setting they mean, as one number: small models answer this far better than "how do I get there". */
fun placePrompt(question: String, where: String): String = buildString {
    appendLine("Request: \"${neutralise(question)}\"")
    appendLine("They are looking at: ${neutralise(where)}.")
    appendLine()
    appendLine("What is the request about?")
    (NOT_SETTINGS + PLACES.map { "Phone settings: ${it.name}" }).forEachIndexed { i, p -> appendLine("${i + 1}. $p") }
    appendLine()
    appendLine("Pick the phone setting that would do what they ask or show what they want to know. If it is an everyday thing to do in an app, pick that instead.")
    append("Answer with only its number, or none.")
}

/** The one page that can cost them everything: an AI's guess isn't enough, their own words must say it. */
val wiping = Regex("(?i)\\b(reset|factory|erase|wipe|clean|wash|format|everything|(delete|remove|clear) all|like new|sell(ing)?|sold|giv(e|ing)|saaf|mita\\w*|bech\\w*)\\b|साफ|मिटा|बेच|रीसेट")

fun parsePlace(reply: String, question: String): Place? = Regex("\\d+").find(reply)?.value?.toIntOrNull()?.let { PLACES.getOrNull(it - 1 - NOT_SETTINGS.size) }
    ?.takeUnless { it.name.startsWith("Reset") && !wiping.containsMatchIn(question) }

private val yes = setOf("yes", "yeah", "yep", "ok", "okay", "sure", "please", "open", "it", "do", "haan", "han", "ha", "ji", "kholo", "khol", "theek", "thik", "hai",
    "हाँ", "हां", "जी", "ठीक", "है", "खोलो", "खोल", "दो")

/** "Yes", "ok open it", "haan kholo": the answer to Nib's own question. */
fun saysYes(text: String): Boolean = text.lowercase().split(Regex("[^\\p{L}\\p{M}]+")).filter { it.isNotEmpty() }.let { w -> w.isNotEmpty() && w.all { it in yes } }
