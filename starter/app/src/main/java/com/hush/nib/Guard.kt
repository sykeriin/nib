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

/** A page with a code, PIN or CVV on it. Such a screen is never sent to the cloud. */
fun mentionsSecret(text: String): Boolean = asksForCode.containsMatchIn(text)

private val aboutCodes = Regex("(?i)\\b(code|passcode|password|pin|otp)\\b|कोड|ओटीपी|पिन|पासवर्ड")

/** On a page that talks about codes, hides every number that could be one, so "share the OTP" can be checked without the OTP leaving the phone. */
fun hideCodes(text: String): String = if (mentionsSecret(text) || aboutCodes.containsMatchIn(text)) text.replace(Regex("(?<!\\d)\\d(?:[ -]?\\d){3,7}(?!\\d)"), "####") else text

/** True when a page asks for a secret AND something else about it is wrong. One sign alone stays quiet. */
fun looksLikeScam(pageText: String, cameFromMessageLink: Boolean, knownSite: Boolean): Boolean =
    !knownSite && asksForCode.containsMatchIn(pageText) &&
        (cameFromMessageLink || rushes.containsMatchIn(pageText))

/** Plain-words reason shown on the red panel. Never a score. */
fun scamReason(pageText: String, cameFromMessageLink: Boolean): ScamReason =
    if (rushes.containsMatchIn(pageText)) ScamReason.RUSHING else if (cameFromMessageLink) ScamReason.FROM_MESSAGE else ScamReason.RUSHING

enum class ScamReason { RUSHING, FROM_MESSAGE }

/**
 * A saved site matches only when the address's real host is the saved name or a subdomain of it.
 * Userinfo ("bank.example@evil.test"), lookalike suffixes and query-string tricks never match.
 * An unreadable address is never "saved".
 */
fun isKnownSite(address: String?, saved: Set<String>): Boolean {
    val raw = address?.trim().orEmpty()
    if (raw.isEmpty() || raw.any { it.isWhitespace() }) return false
    val host = try {
        val uri = java.net.URI(if (raw.contains("://")) raw else "https://$raw")
        if (uri.rawUserInfo != null) return false
        uri.host?.lowercase()
    } catch (e: java.net.URISyntaxException) { null } ?: return false
    return saved.any { s ->
        val k = s.trim().lowercase().removePrefix("https://").removePrefix("http://").trimEnd('/')
        k.isNotEmpty() && !k.contains('/') && (host == k || host.endsWith(".$k"))
    }
}
