package com.hush.nib

// "pin" alone also matches "Pin this post", so it only counts next to a word that makes it a secret.
private val asksForCode = Regex(
    "\\b(otp|one[- ]time (code|password)|verification code|\\d[- ]digit code|cvv|" +
        "(enter|your|share|confirm|atm|upi|card|secret|debit|new)\\s+pin)\\b",
    RegexOption.IGNORE_CASE,
)
private val rushes = Regex(
    "\\b(locked|suspended|blocked|within \\d+ (minutes|hours)|immediately|urgent(ly)?|lose access)\\b",
    RegexOption.IGNORE_CASE,
)

/** True when a page asks for a secret AND something else about it is wrong. One sign alone stays quiet. */
fun looksLikeScam(pageText: String, cameFromMessageLink: Boolean, knownSite: Boolean): Boolean =
    !knownSite && asksForCode.containsMatchIn(pageText) &&
        (cameFromMessageLink || rushes.containsMatchIn(pageText))

/** Plain-words reason shown on the red panel. Never a score. */
fun scamReason(pageText: String, cameFromMessageLink: Boolean): ScamReason =
    if (rushes.containsMatchIn(pageText)) ScamReason.RUSHING else if (cameFromMessageLink) ScamReason.FROM_MESSAGE else ScamReason.RUSHING

enum class ScamReason { RUSHING, FROM_MESSAGE }

/** A saved site matches if the address bar text contains it. An unreadable address is never "saved". */
fun isKnownSite(address: String?, saved: Set<String>): Boolean {
    val a = address?.trim()?.lowercase().orEmpty()
    if (a.isEmpty()) return false
    return saved.any { s -> s.isNotBlank() && (a == s.lowercase() || a.startsWith(s.lowercase() + "/") || a.contains("//" + s.lowercase())) }
}
