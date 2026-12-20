package com.hush.nib

// "Do it for me": Nib taps each step itself, as ALTER does for safe actions. Anything that spends, sends,
// deletes, installs, grants or signs out stays the person's own tap.

private val risky = Regex(
    "(?i)\\b(send|pay|payment|buy|purchase|order|checkout|check out|delete|remove|uninstall|install|erase|reset|format|" +
        "confirm|allow|accept|agree|grant|permit|transfer|submit|post|publish|sign ?(in|out)|log ?(in|out)|call|dial|donate|subscribe|" +
        "withdraw|recharge|password|pin|otp|factory|wipe|unlink|deactivate|block|report|share|clear|disable|turn off|stop|" +
        "ok|okay|yes|continue|proceed|apply|update|upgrade|download|upload|save|restart|reboot|shut ?down|power off|forget|disconnect)" +
        "(s|d|ed|ing)?\\b|भेज|हटा|मिटा|भुगतान|खरीद",
)
private val riskyApps = Regex("(?i)(permissioncontroller|packageinstaller|bank|upi|paisa|paytm|phonepe|wallet|\\.pay\\b)")

/** True when Nib must not tap this itself: the person taps it. When in doubt, theirs. */
fun needsTheirTap(label: String, detail: String, app: String, secretScreen: Boolean): Boolean =
    secretScreen || unreadable.containsMatchIn(label) || riskyApps.containsMatchIn(app) || risky.containsMatchIn(label) || risky.containsMatchIn(detail)

// The word list is English and a little Hindi. A button in any other script can't be judged, so it's theirs.
private val unreadable = Regex("[\\p{L}&&[^\\p{IsLatin}]]")

private val asksToDoIt = Regex("(?i)\\b(do it( for me)?|you do it|do this for me|for me|kar ?do|kar ?dijiye|aap karo|tum karo)\\b|कर दो|कर दीजिए|आप करो|तुम करो")

/** "Turn on wifi for me", "wifi on kar do", "do it". */
fun wantsNibToDoIt(text: String): Boolean = asksToDoIt.containsMatchIn(text)

/** The request without the "do it for me" part. Blank means they meant the thing Nib is already pointing at. */
fun withoutDoIt(text: String): String = text.replace(asksToDoIt, " ").replace(Regex("\\s+"), " ").trim()
    .replace(Regex("(?i)^(can|could|will|would)( you)?$|^(please|you)$"), "").trim()
