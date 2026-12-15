package com.hush.nib

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MathCheckTest {
    @Test fun findsTheSlip() = assertEquals(1, firstSlip(listOf("3(x − 2) = 12", "3x − 2 = 12")))
    @Test fun correctPageHasNoSlip() = assertNull(firstSlip(listOf("3(x - 2) = 12", "3x - 6 = 12", "3x = 18", "x = 6")))
    @Test fun findsALaterSlip() = assertEquals(2, firstSlip(listOf("3(x - 2) = 12", "3x - 6 = 12", "3x = 6", "x = 2")))
    @Test fun division() = assertEquals(6.0, solve("x/2 + 1 = 4"), 1e-9)
    @Test fun minusBeforeBracket() = assertEquals(-1.0, solve("-(x-1)=2"), 1e-9)
    @Test fun xOnBothSides() = assertEquals(-4.0, solve("2x+3 = x-1"), 1e-9)
    @Test fun refusesXSquared() { assertThrows(IllegalArgumentException::class.java) { solve("x*x=4") } }
    @Test fun refusesAMissingBracket() { assertThrows(IllegalArgumentException::class.java) { solve("3(x-2 = 12") } }
}

class GuardTest {
    @Test fun stopsTheDemoPage() = assertTrue(looksLikeScam("Your account is locked. Enter the 6-digit code we sent", true, false))
    @Test fun oneSignStaysQuiet() = assertFalse(looksLikeScam("Enter the 6-digit code we sent", false, false))
    @Test fun savedSiteStaysQuiet() = assertFalse(looksLikeScam("Your account is locked. Enter the 6-digit code", true, true))
    @Test fun noCodeStaysQuiet() = assertFalse(looksLikeScam("Spin the wheel to win", true, false))
}

class PlanTest {
    private val targets = listOf(Target(1, "Back", 0, 0, 9, 9), Target(3, "Share", 0, 0, 9, 9))

    @Test fun readsAPlanWithChatterAroundIt() = assertEquals(
        Plan("Tap this", listOf(Stroke(Ink.CIRCLE, 3))),
        parsePlan("""Sure! {"say":"Tap this","strokes":[{"ink":"circle","target":3}]}""", targets),
    )
    @Test fun rejectsAMadeUpButton() = assertNull(parsePlan("""{"say":"x","strokes":[{"ink":"circle","target":7}]}""", targets))
    @Test fun rejectsUnknownInk() = assertNull(parsePlan("""{"say":"x","strokes":[{"ink":"blob","target":3}]}""", targets))
    @Test fun rejectsPlainText() = assertNull(parsePlan("no json", targets))
    @Test fun rejectsAnArrowFromNowhere() = assertNull(parsePlan("""{"say":"x","strokes":[{"ink":"arrow","target":3}]}""", targets))
}
