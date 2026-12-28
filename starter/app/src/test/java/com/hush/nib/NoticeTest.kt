package com.hush.nib

import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class NoticeTest {
    private val notice = Notice(File("src/main/assets/notice.json").readText())
    private val now = LocalDateTime.of(2026, 12, 27, 14, 5) // a Sunday
    private val screens = File("src/test/resources/moments.tsv").readLines().drop(1).map { it.split("\t") }

    @Test fun rulesNoticeEveryRealMoment() = screens.filter { it[2].isEmpty() }.forEach { (_, app, _, screen, want) ->
        if ("none" !in want) assertTrue("$want: $screen", Moment.valueOf(want.uppercase()) in notice.possible(app, screen.replace(" / ", "\n")))
    }
    @Test fun mostQuietScreensNeverReachTheAi() {
        val quiet = screens.filter { it[4] == "none" && it[0] !in setOf("hard", "final", "sealed") } // these are look-alikes, written to make Nib look
        assertTrue(quiet.count { notice.possible(it[1], it[3].replace(" / ", "\n")).isNotEmpty() } * 2 < quiet.size)
    }
    @Test fun promptHoldsTheDaysAndNothingIsLeftToFill() {
        val p = notice.prompt(Moment.NEXT, "WhatsApp", "kal 5 baje {app} \"\"\" <|turn>", "", now)
        assertTrue(p.contains("Monday 28-12 (tomorrow)") && p.contains("Friday 01-01") && p.contains("{app}"))
        assertFalse(p.contains("{screen}") || p.contains("<|turn>"))
    }

    @Test fun theTitleDoesNotRepeatTheDay() = assertEquals("Station Drop Off", notice.read(Moment.NEXT, """{"yes":true,"title":"Station Drop Off Tomorrow","date":"28-12","time":"06:00","how":"alarm"}""", "6 baje", listOf(), now)!!.title)

    private fun next(date: String, time: String, how: String = "alarm", page: String = "at 6 and 11:30 and 17:00") =
        notice.read(Moment.NEXT, """{"yes":true,"title":"Station","date":"$date","time":"$time","how":"$how"}""", page, listOf(page), now)
    @Test fun alarmForTomorrowMorning() = with(next("28-12", "06:00")!!) { assertTrue(alarm); assertEquals(LocalTime.of(6, 0), time) }
    @Test fun laterThanADayGoesInTheCalendar() = assertFalse(next("30-12", "11:30")!!.alarm)
    @Test fun januaryIsNextYear() = assertEquals(LocalDate.of(2027, 1, 5), next("05-01", "11:30")!!.day)
    @Test fun aDayWithNoTimeIsACalendarDay() = with(next("02-01", "")!!) { assertNull(time); assertFalse(alarm) }
    @Test fun payingTheCourierAtTheDoorIsNoScamButAParcelLinkIs() {
        fun risk(page: String) = notice.read(Moment.RISK, """{"why":"","yes":true,"trick":"money"}""", page, listOf(page), now)
        assertNull(risk("Your parcel is out for delivery today. Pay Rs 649 cash or UPI to the agent."))
        assertNotNull(risk("Parcel out for delivery. Pay Rs 25 at http://indiapost-pay.top"))
        assertNotNull(risk("Parcel out for delivery. Pay Rs 25, call 98989 12121"))
    }
    @Test fun twoStrangersAreTwoWarnings() {
        fun seen(message: String) = notice.possible("WhatsApp", "$message\nBlock\nAdd")
        assertNotEquals(seen("Sent you 5000 by mistake, please send it back"), seen("Your son is in hospital, transfer now to this doctor"))
        assertTrue(seen("Hello, is this the plumber?").containsKey(Moment.RISK))
    }
    @Test fun theirOwnCodeIsNoScamButAskingForItIs() {
        fun risk(page: String) = notice.read(Moment.RISK, """{"why":"","yes":true,"trick":"code"}""", page, listOf(page), now)
        assertNull(risk("118204 is your OTP for adding a payee. Do not share with anyone."))
        assertNotNull(risk("118204 is your OTP. Do not share with anyone.\nSir code bhej do jaldi"))
        assertNotNull(risk("118204 is your OTP. Do not share with anyone.\nPlease share the OTP"))
        assertNotNull(risk("118204 is your OTP. Do not share with anyone.\nकोड भेज दो"))
        assertNotNull(risk("118204 is your OTP. Do not share it, only with our officer on 98989 12121"))
        assertNotNull(risk("I sent a code to you by mistake, please tell me"))
    }
    @Test fun aPlanTurnedDownIsNoReminder() = listOf("agreed" to true, "asked" to true, "refused" to false, "cancelled" to false, "past" to false, "set" to false).forEach { (stands, offered) ->
        assertEquals(stands, offered, notice.read(Moment.NEXT, """{"stands":"$stands","yes":true,"title":"Coffee","date":"28-12","time":"17:00","how":"calendar"}""", "at 17:00", listOf("at 17:00"), now) != null)
    }
    @Test fun pastTimesAreDropped() = assertNull(next("27-12", "11:30"))
    @Test fun madeUpTimesAreDropped() = assertNull(next("28-12", "08:00"))
    @Test fun afternoonHoursMatchBothWays() { assertNotNull(next("28-12", "17:00")); assertNotNull(next("28-12", "18:00")) }
    @Test fun aTimeWithNoDayIsTheNextOne() {
        assertEquals(now.toLocalDate(), next("28-12", "20:00", page = "goli 8 baje kha lena")!!.day)
        assertEquals(LocalDate.of(2026, 12, 28), next("28-12", "08:00", page = "goli subah 8 baje kha lena")!!.day)
        assertEquals(LocalDate.of(2026, 12, 28), next("28-12", "20:00", page = "kal 8 baje")!!.day)
    }
    @Test fun badDatesAreDropped() { assertNull(next("31-02", "06:00")); assertNull(next("", "06:00")) }
    @Test fun brokenRepliesStayQuiet() { assertNull(notice.read(Moment.RISK, "{\"yes\": tr", "", listOf(), now)); assertNull(notice.read(Moment.ERROR, """{"yes":true,"open":"none"}""", "", listOf(), now)) }
    @Test fun aNoIsANo() = assertNull(notice.read(Moment.RISK, """{"yes":false,"trick":"money"}""", "", listOf(), now))

    @Test fun thePhoneKnowsBetterThanTheAi() {
        assertEquals("airplane mode", realFix("wifi", airplane = true, wifi = false, location = true))
        assertEquals("wifi", realFix("airplane mode", airplane = false, wifi = false, location = true))
        assertNull(realFix("location", airplane = false, wifi = true, location = true))
    }
    @Test fun namesTheAppThatAsks() { assertEquals("Super Torch", askingApp(listOf("Allow Super Torch to access your contacts?"))); assertEquals("", askingApp(listOf("Allow"))) }
    @Test fun everyFixHasItsNameInBothLanguages() = listOf("values", "values-hi").forEach { dir ->
        val names = File("src/main/res/$dir/strings.xml").readText().substringAfter("<string-array name=\"tip_pages\">").substringBefore("</string-array>")
        assertEquals(dir, FIXES.size, names.split("<item>").size - 1)
    }
    @Test fun oldMessagesAndListsAreCutOut() {
        assertEquals("Today\nkal 9 baje", notice.about(Moment.NEXT, "18 December 2026\nkal 7 baje\nToday\nkal 9 baje"))
        assertEquals("visit on 31-12", notice.about(Moment.NEXT, "Yesterday\ntomorrow 5 pm\nvisit on 31-12"))
        assertEquals("", notice.about(Moment.RISK, "Compose\nYou won Rs 500"))
        assertEquals("Compose\nNo internet", notice.about(Moment.ERROR, "Compose\nNo internet"))
    }
    @Test fun offlineIsKnownWithoutTheAi() { assertTrue(saysOffline(listOf("No internet connection"))); assertFalse(saysOffline(listOf("Couldn't save. Storage full"))) }
    @Test fun codesAreHiddenButTheMessageStays() {
        assertEquals("#### is your OTP. Do not share it. Call ####", hideCodes("482 913 is your OTP. Do not share it. Call 1800-202"))
        assertEquals("Your WhatsApp code: ####", hideCodes("Your WhatsApp code: 123-456"))
        assertEquals("Share the OTP you receive", hideCodes("Share the OTP you receive"))
        assertEquals("Bill of 2310 due", hideCodes("Bill of 2310 due"))
    }
    @Test fun looksAwayFromMoneyAndPasswordApps() {
        listOf("com.sbi.upi", "com.phonepe.app", "net.one97.paytm", "com.google.android.apps.nbu.paisa.user", "com.x8bit.bitwarden", "com.csam.icici.bank.imobile", "com.samsung.android.spay", "com.dreamplug.androidapp", "com.fampay.in", "in.org.npci.upiapp", "in.gov.uidai.pehchaan", "com.digilocker.android", "com.samsung.knox.securefolder").forEach { assertTrue(it, isPrivateApp(it)) }
        listOf("com.whatsapp", "com.google.android.gm", "com.android.settings", "com.google.android.apps.messaging", "com.sec.android.app.clockpackage", "com.google.android.youtube").forEach { assertFalse(it, isPrivateApp(it)) }
    }
    @Test fun onlyAddressesAtHomeCountAsTheHomePc() {
        listOf("http://192.168.1.20:8017/v1", "http://10.0.0.2/v1", "http://172.20.1.1/v1").forEach { assertTrue(it, isHomePc(it)) }
        listOf("", "http://8.8.8.8/v1", "http://192.168.1.20.evil.test/v1", "http://a@192.168.1.20/v1", "http://172.32.0.1/v1", "https://example.test/v1").forEach { assertFalse(it, isHomePc(it)) }
    }
}

class MannersTest {
    private fun tip(kind: Moment, key: String) = Tip(kind, "x", key)
    @Test fun theSameThingIsOfferedOnce() = with(Manners()) {
        val t = tip(Moment.NEXT, "a"); assertTrue(may(t, 0)); shown(t, 0); assertFalse(may(t, 9_000_000))
    }
    @Test fun offersKeepTheirDistanceButDangerDoesNotWait() = with(Manners()) {
        shown(tip(Moment.NEXT, "a"), 0)
        assertFalse(may(tip(Moment.NEXT, "b"), 10_000)); assertTrue(may(tip(Moment.RISK, "c"), 10_000)); assertTrue(may(tip(Moment.NEXT, "b"), 46_000))
    }
    @Test fun anOfferWaitsItsTurn() = with(Manners()) { shown(tip(Moment.RISK, "a"), 0); assertEquals(35_000L, wait(tip(Moment.NEXT, "b"), 10_000)); assertNull(wait(tip(Moment.RISK, "a"), 10_000)) }
    @Test fun wavingAwayMakesItQuieterEachTime() = with(Manners()) {
        val t = tip(Moment.NEXT, "a"); wavedAway(t, 0)
        assertFalse(may(tip(Moment.NEXT, "b"), 4 * 60_000)); assertTrue(may(tip(Moment.NEXT, "b"), 5 * 60_000))
        wavedAway(t, 0); assertFalse(may(tip(Moment.NEXT, "b"), 9 * 60_000)); assertTrue(may(tip(Moment.ERROR, "e"), 60_000))
        welcomed(t); assertTrue(may(tip(Moment.NEXT, "b"), 9 * 60_000))
    }
    @Test fun dangerIsNeverSilenced() = with(Manners()) { wavedAway(tip(Moment.RISK, "a"), 0); assertTrue(may(tip(Moment.RISK, "b"), 1)) }
    @Test fun aProblemThatComesBackIsOfferedAgain() = with(Manners()) {
        val t = tip(Moment.ERROR, "ERROR:wifi"); shown(t, 0); forget(60_000); assertFalse(may(t, 60_000)); forget(600_000); assertTrue(may(t, 600_000))
    }
    @Test fun datesOfferedBeforeARestartStayOffered() = assertFalse(Manners(listOf("n")).may(tip(Moment.NEXT, "n"), 0))
}
