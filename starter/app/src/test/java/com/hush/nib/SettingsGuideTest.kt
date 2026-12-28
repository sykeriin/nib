package com.hush.nib

import org.junit.Assert.*
import org.junit.Test

class SettingsGuideTest {
    private fun page(vararg names: String) = names.mapIndexed { i, n -> Target(i + 1, n, 0, 0, 1, 1) }
    private fun place(name: String) = PLACES.single { it.name.startsWith(name) }
    private fun Place.step(targets: List<Target>, vararg done: String, page: Page? = null, on: Boolean? = null) = next(targets, done.toList(), page, on)?.target?.label

    // The top of Settings, in each phone's own words.
    private val samsung = page("Search", "Connections", "Connected devices", "Galaxy AI", "Modes and Routines", "Sounds and vibration", "Notifications", "Display", "Battery", "Wallpaper and style",
        "Home screen", "Lock screen and AOD", "Security and privacy", "Location", "Safety and emergency", "Accounts and backup", "Google", "Advanced features", "Digital Wellbeing and parental controls",
        "Device care", "Apps", "General management", "Accessibility", "Software update", "Tips and user manual", "About phone")
    private val pixel = page("Search Settings", "Google", "Network & internet", "Connected devices", "Apps", "Notifications", "Sound & vibration", "Modes", "Display & touch", "Wallpaper & style", "Storage", "Battery", "System",
        "About phone", "Security & privacy", "Location", "Passwords, passkeys & accounts", "Digital Wellbeing", "Parental controls", "Safety & emergency", "Accessibility", "Tips & support")

    /** Where it has none, Nib opens the page itself. */
    @Test fun almostEverySettingHasAFirstStep() {
        assertEquals(listOf("Do not disturb"), PLACES.filter { it.step(samsung) == null }.map { it.short })
        assertEquals(listOf("Lock screen look"), PLACES.filter { it.step(pixel) == null }.map { it.short })
    }
    @Test fun theFirstStepIsTheRightOne() {
        listOf("Wi-Fi" to "Connections", "Bluetooth" to "Connections", "Dark mode" to "Display", "Size of text" to "Display", "Ringtone" to "Sounds and vibration", "Phone language" to "General management",
            "Screen lock" to "Lock screen and AOD", "Phone update" to "Software update", "Storage" to "Device care", "Backup" to "Accounts and backup", "Reset" to "General management").forEach { (name, want) -> assertEquals(name, want, place(name).step(samsung)) }
        listOf("Wi-Fi" to "Network & internet", "Bluetooth" to "Connected devices", "Dark mode" to "Display & touch", "Ringtone" to "Sound & vibration", "Phone language" to "System", "App permissions" to "Security & privacy",
            "Screen lock" to "Security & privacy", "Phone update" to "System", "Storage" to "Storage", "Backup" to "System").forEach { (name, want) -> assertEquals(name, want, place(name).step(pixel)) }
    }
    @Test fun theNextPageGoesDeeper() {
        val display = page("Navigate up", "Brightness level", "Lock screen", "Screen timeout", "Dark theme", "Display size & text")
        assertEquals("Dark theme", place("Dark mode").step(display, "Display & touch"))
        // "Display size & text" is not the way to dark mode, even when dark mode is further down.
        assertNull(place("Dark mode").step(page("Navigate up", "Display size & text"), "Display & touch"))
        assertNull(place("Night light").step(display, page = Page("android.settings.DISPLAY_SETTINGS")))
        assertEquals("Wi\u2011Fi", place("Wi-Fi").step(page("Bluetooth", "Wi\u2011Fi"), "Connections"))
    }
    @Test fun arrivedOnItsOwnPageOrAfterTheLastStep() {
        val storage = place("Storage")
        assertTrue(storage.arrived(emptyList(), storage.pages.first()))
        assertTrue(storage.arrived(listOf("Storage"), null))
        assertFalse(storage.arrived(listOf("Device care"), null))
        assertNull(storage.step(page("Free up space", "Apps", "Images"), page = storage.pages.first()))
        assertFalse(place("Dark mode").arrived(emptyList(), Page("android.settings.DISPLAY_SETTINGS")))
        // Fell back to the top of Settings: the whole way is still ahead.
        assertFalse(place("Backup").arrived(emptyList(), Page(TOP)))
        assertEquals("System", place("Backup").step(pixel, page = Page(TOP)))
    }

    private fun row(name: String, on: Boolean) = Target(1, name, 0, 0, 1000, 100, toggle = true, on = on)
    private fun switch(name: String, on: Boolean) = Target(2, name, 850, 0, 1000, 100, toggle = true, on = on)
    private val darkMode = place("Dark mode")
    private fun dark(on: Boolean, want: Boolean?) = darkMode.next(listOf(row("Dark theme", on), switch("Dark theme", on)), emptyList(), Page("android.settings.DISPLAY_SETTINGS"), want)!!
    @Test fun aSwitchThatIsRightAlreadyIsNotTapped() {
        assertEquals(2 to null, dark(on = false, want = true).let { it.target.id to it.already }) // the switch, not the row that opens a page
        assertEquals(2 to true, dark(on = true, want = true).let { it.target.id to it.already })
        assertEquals(2 to null, dark(on = true, want = false).let { it.target.id to it.already })
        assertEquals(2 to false, dark(on = false, want = false).let { it.target.id to it.already })
        assertEquals("on, and only asked where it is: open its page", 1 to null, dark(on = true, want = null).let { it.target.id to it.already })
    }
    @Test fun wifiThatIsOnIsLeftAloneOnItsPage() {
        val wifi = place("Wi-Fi"); val page = wifi.pages.first()
        assertNull("connect to wifi", wifi.next(listOf(row("Use Wi\u2011Fi", true)), emptyList(), page, null))
        assertEquals("Use Wi\u2011Fi", wifi.next(listOf(row("Use Wi\u2011Fi", false)), emptyList(), page, null)?.target?.label)
        // Samsung's switch at the top of the page is only called Off, and other pages have one too.
        assertEquals("Off", wifi.next(listOf(row("Off", false)), emptyList(), page, true)?.target?.label)
        assertNull(place("Bluetooth on").next(listOf(row("Off", false)), emptyList(), null, true))
    }
    @Test fun volumeIsTheSliderNotTheTune() {
        val loud = place("How loud the phone")
        val slider = Target(3, "Ringtone", 0, 0, 1, 1, slider = true)
        assertEquals("Volume", loud.step(page("Sound mode", "Ringtone", "Volume"), "Sounds and vibration"))
        assertEquals(3, loud.next(page("Navigate up", "Media") + slider, listOf("Sounds and vibration", "Volume"), null, null)?.target?.id)
        assertEquals("Ringtone", place("Ringtone").step(page("Sound mode", "Ringtone", "Volume"), "Sounds and vibration"))
    }
    @Test fun afterPickingAnAppTheButtonComes() {
        val remove = place("Remove")
        assertNull(remove.step(page("Chrome", "Clock", "More options"), page = remove.pages.first()))
        assertEquals("Uninstall", remove.step(page("Open", "Uninstall", "Force stop"), page = remove.pages.first()))
    }

    @Test fun onOffOrNeither() {
        listOf("turn on wifi", "switch dark mode on", "put my hotspot on", "wifi on", "enable bluetooth").forEach { assertEquals(it, true, wantsOn(it)) }
        listOf("turn off my location", "stop notifications from apps", "I don't want dark mode", "disable bluetooth").forEach { assertEquals(it, false, wantsOn(it)) }
        listOf("connect to wifi", "how much storage is on my phone", "my battery finishes too fast", "screen should turn sideways").forEach { assertNull(it, wantsOn(it)) }
    }
    @Test fun shortClearRequestsNeedNoAi() = mapOf("turn on wifi" to "Wi-Fi", "how to turn on dark mode" to "Dark mode", "make the text bigger" to "Size of text", "I want to change my ringtone" to "Ringtone", "turn on bluetooth" to "Bluetooth on", "update my phone" to "Phone update")
        .forEach { (q, want) -> assertTrue(q, clearPlace(q)?.name.orEmpty().startsWith(want)) }
    @Test fun anythingElseIsLeftToTheAi() = listOf("turn on dark mode in WhatsApp", "send a photo to Ravi", "open the camera", "increase the font size in Kindle", "share this over bluetooth to my laptop", "increase the volume of this song", "change the wallpaper of this chat")
        .forEach { assertNull(it, clearPlace(it)) }
    @Test fun theNumberMeansTheRightPlace() {
        val n = placePrompt("make text bigger", "the home screen").lines().single { it.endsWith(". Phone settings: Dark mode") }.substringBefore(".")
        assertEquals("Dark mode", parsePlace(n, "")?.name)
        listOf("1", "none", "999", "0").forEach { assertNull(it, parsePlace(it, "")) }
    }
    @Test fun aGuessAloneNeverLeadsToErasingThePhone() {
        val reset = Regex("(\\d+)\\. Phone settings: Reset").find(placePrompt("", ""))!!.groupValues[1]
        assertNull(parsePlace(reset, "take my old account off this phone"))
        val meant = java.io.File("../tools/pc/settings_questions.tsv").readLines().map { it.split("\t") }.filter { it.getOrNull(2)?.startsWith("Reset") == true }.map { it[1] }
        assertTrue(meant.size >= 4)
        (meant + "phone saaf karna hai" + "delete all my data").forEach { assertNotNull(it, parsePlace(reset, it)) }
    }
    @Test fun yesOpensThePage() {
        listOf("yes", "Yes please", "ok open it", "haan kholo", "हाँ", "हां जी").forEach { assertTrue(it, saysYes(it)) }
        listOf("", "no", "yes but which one", "open the camera", "नहीं").forEach { assertFalse(it, saysYes(it)) }
    }
    /** What Nib offers by itself opens through the same list. The other four are whole sections. */
    @Test fun takingAnAccountOffIsNotAddingOne() {
        val accounts = place("Google and other"); val page = listOf(Target(1, "Add account", 0, 0, 1, 1))
        assertEquals("Add account", accounts.next(page, emptyList(), accounts.pages.first(), wantsOn("add another google account"))?.target?.label)
        assertNull(accounts.next(page, emptyList(), accounts.pages.first(), wantsOn("take my old account off this phone")))
        assertNull(accounts.next(page, emptyList(), accounts.pages.first(), wantsOn("remove my old account")))
        val apps = place("Remove or stop") // a button that removes is still the one to press
        assertEquals("Uninstall", apps.next(listOf(Target(1, "Uninstall", 0, 0, 1, 1)), emptyList(), apps.pages.first(), wantsOn("delete this app"))?.target?.label)
    }
    @Test fun theAppTheyNamedIsFoundInTheList() {
        val alerts = place("Notifications from"); val apps = place("Remove or stop")
        fun pick(p: Place, question: String, vararg list: Target) = p.next(list.toList(), emptyList(), p.pages.first(), wantsOn(question), question)
        assertEquals("WhatsApp" to null, pick(alerts, "stop WhatsApp notifications", row("Play Store", true), row("WhatsApp", true))!!.let { it.target.label to it.already })
        assertEquals("WhatsApp" to false, pick(alerts, "stop WhatsApp notifications", row("WhatsApp", false))!!.let { it.target.label to it.already })
        assertEquals("Candy Crush", pick(apps, "uninstall candy crush", *page("Clock", "Candy Crush").toTypedArray())?.target?.label)
        assertNull(pick(apps, "remove a game I do not play", *page("Google Play Store", "Phone").toTypedArray()))
        assertNull(pick(apps, "delete an app from my phone", *page("Phone", "Google").toTypedArray()))
    }
    @Test fun theOfferNamesThePage() {
        assertEquals(listOf("Wi-Fi", "Storage", "Screen turning sideways", "Mobile data"), listOf("Wi-Fi", "Storage", "Screen turning", "Mobile data").map { place(it).short })
        PLACES.forEach { assertTrue(it.short, it.short.split(" ").size <= 10) }
    }
    @Test fun aTurnOffButtonMeansItIsOn() {
        val dnd = place("Do not disturb"); val own = dnd.pages.first(); val off = page("Turn on now", "People"); val on = page("Turn off", "People")
        assertEquals("Turn on now" to null, dnd.next(off, emptyList(), own, null)!!.let { it.target.label to it.already })
        assertEquals("Turn off" to true, dnd.next(on, emptyList(), own, true)!!.let { it.target.label to it.already })
        assertEquals("Turn off" to null, dnd.next(on, emptyList(), own, false)!!.let { it.target.label to it.already })
        assertTrue(turnedOver("Turn on now", on)); assertFalse(turnedOver("Turn on now", off)); assertFalse(turnedOver("People", on))
    }
    @Test fun theNotificationSoundIsNotTheNotificationsPage() {
        val sound = place("Notification sound"); val page = Page("android.settings.SOUND_SETTINGS")
        assertEquals("Notification", sound.step(page("Notification volume", "Ringtone", "Notification"), page = page)) // Android 16
        assertEquals("Notification sound", sound.step(page("Ringtone", "Notification sound"), page = page)) // Samsung
        assertNull(sound.step(page("Notifications", "Notification volume"), page = page))
    }
    @Test fun aSwipeThatDidNothingIsNoticed() {
        val home = setOf("Sun, 27 Dec", "Phone", "Messages", "Chrome", "Google search")
        assertTrue(samePage(home, home - "Sun, 27 Dec" + "Mon, 28 Dec"))
        assertFalse("few apps, all of them on the home page too", samePage(home, setOf("Search", "More options", "Phone", "Messages", "Chrome")))
    }
    @Test fun theSearchBarIsNotAnApp() {
        assertEquals(listOf("Google", "Google Lens", "Clock"), page("Search", "Google app", "Google", "Search web and more", "Voice search", "Google Lens", "Clock").filterNot(::isSearchBar).map { it.label })
        assertTrue(plausible("wake me up at 5 tomorrow", Target(1, "Clock", 0, 0, 1, 1)))
        assertFalse(plausible("wake me up at 5 tomorrow", Target(1, "Phone", 0, 0, 1, 1))) // a first page without Clock: look at the rest
    }
    /** What Nib decides by words alone, without the AI, must agree with every question written for tools/pc/try_settings.py. */
    @Test fun theWordsNeverContradictTheAnswers() {
        val rows = java.io.File("../tools/pc/settings_questions.tsv").readLines().drop(1).map { it.split("\t") }
        assertTrue(rows.size > 190)
        val wrong = rows.filterNot { (_, question, want, where) ->
            val right = want.split("|"); val thePhone = alwaysThePhone.containsMatchIn(question)
            if (doneInAnApp.containsMatchIn(question)) "none" in right
            else if (where.isNotEmpty() && !thePhone) true // the AI decides
            else clearPlace(question)?.let { p -> right.any { p.name.startsWith(it) } } ?: !thePhone
        }
        assertEquals(emptyList<String>(), wrong.map { it[1] })
    }
    @Test fun offersUseTheSameList() = assertEquals(setOf("sound", "display", "app permissions", "security"), FIXES.filter { f -> PLACES.count { it.fix == f } != 1 }.toSet())
    @Test fun onItsPageOnlyTheThingItselfWillDo() {
        assertTrue(plausible("make the light softer", Target(1, "More options", 0, 0, 1, 1)))
        assertFalse(plausible("make the light softer", Target(1, "More options", 0, 0, 1, 1), onItsPage = true))
        assertTrue(plausible("the light hurts my eyes", Target(1, "Reading light", 0, 0, 1, 1), onItsPage = true))
    }
}
