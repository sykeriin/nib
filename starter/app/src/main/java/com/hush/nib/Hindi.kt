package com.hush.nib

// Hindi (Devanagari) and Hinglish requests, turned into the English words the screen matching and the
// model understand. A small word list, not a translator: unknown words (app names) pass through.

private val hindiWords = mapOf(
    // actions
    "kholo" to "open", "kholna" to "open", "khol" to "open", "खोलो" to "open", "खोलना" to "open", "खोल" to "open",
    "chalu" to "turn on", "chaalu" to "turn on", "chalao" to "open", "चालू" to "turn on", "ऑन" to "on", "चलाओ" to "open",
    "band" to "turn off", "bandh" to "turn off", "बंद" to "turn off", "ऑफ" to "off",
    "bhejo" to "send", "bhejna" to "send", "bhej" to "send", "भेजो" to "send", "भेजना" to "send", "भेज" to "send",
    "badlo" to "change", "badalna" to "change", "badal" to "change", "बदलो" to "change", "बदलना" to "change",
    "badhao" to "increase", "badhana" to "increase", "बढ़ाओ" to "increase", "kam" to "decrease", "कम" to "decrease",
    "dikhao" to "show", "दिखाओ" to "show", "dhundo" to "search", "dhoondo" to "search", "ढूंढो" to "search",
    "hatao" to "delete", "mitao" to "delete", "हटाओ" to "delete", "मिटाओ" to "delete",
    // things
    "awaaz" to "volume", "awaz" to "volume", "आवाज़" to "volume", "आवाज" to "volume",
    "roshni" to "brightness", "ujala" to "brightness", "रोशनी" to "brightness", "ब्राइटनेस" to "brightness",
    "photo" to "photo", "foto" to "photo", "tasveer" to "photo", "फोटो" to "photo", "तस्वीर" to "photo",
    "bada" to "bigger", "bade" to "bigger", "badi" to "bigger", "बड़ा" to "bigger", "बड़े" to "bigger",
    "akshar" to "text", "likhai" to "text", "अक्षर" to "text", "लिखाई" to "text",
    "sandesh" to "message", "संदेश" to "message", "मैसेज" to "message",
    "वाईफाई" to "wifi", "वाई" to "wi", "फाई" to "fi", "ब्लूटूथ" to "bluetooth", "सेटिंग" to "settings", "सेटिंग्स" to "settings",
    "व्हाट्सएप" to "whatsapp", "व्हाट्सऐप" to "whatsapp", "यूट्यूब" to "youtube", "कैमरा" to "camera", "वॉलपेपर" to "wallpaper",
    "डार्क" to "dark", "मोड" to "mode", "हॉटस्पॉट" to "hotspot", "टॉर्च" to "torch", "अलार्म" to "alarm",
    "गैलरी" to "gallery", "घड़ी" to "clock", "कैलकुलेटर" to "calculator", "मौसम" to "weather", "नोट्स" to "notes",
    "फ़ोन" to "phone", "फोन" to "phone", "बैटरी" to "battery", "साउंड" to "sound", "स्क्रीन" to "screen",
    "namaste" to "namaste", "नमस्ते" to "hello", "धन्यवाद" to "thanks", "shukriya" to "thanks", "dhanyavad" to "thanks",
)

private val hindiFillers = setOf(
    "karo", "karna", "karu", "karoon", "karein", "kare", "kaise", "kese", "kya", "hai", "hain", "mera", "meri", "mere", "mujhe",
    "ko", "ka", "ki", "ke", "mein", "me", "se", "par", "pe", "yeh", "ye", "woh", "wo", "ek", "zara", "jara", "please", "plz", "kripya",
    "करो", "करना", "करूं", "करें", "करे", "कैसे", "क्या", "है", "हैं", "मेरा", "मेरी", "मेरे", "मुझे", "को", "का", "की", "के",
    "में", "से", "पर", "पे", "यह", "ये", "वह", "वो", "एक", "ज़रा", "जरा", "कृपया",
)

// Words that only Hindi or Hinglish uses, so plain English is left alone ("open the band app" stays as it is).
private val hindiSigns = Regex(
    "(?i)\\b(karo|karna|karu|kaise|kese|kholo|kholna|khol\\s+do|chalu|chaalu|chalao|bandh?\\s+kar|bhejo|bhejna|badlo|badhao|dikhao|dhundo|dhoondo|" +
        "hatao|awaa?z|roshni|tasveer|mujhe|mera|meri|namaste|shukriya|dhanyavad)\\b|[\\u0900-\\u097F]",
)

fun isHindi(text: String): Boolean = hindiSigns.containsMatchIn(text)

fun plainEnglish(text: String): String {
    if (!isHindi(text)) return text
    return text.split(Regex("[\\s,.?!।\"']+")).filter { it.isNotBlank() }
        .mapNotNull { w -> val k = w.lowercase(); hindiWords[k] ?: w.takeUnless { k in hindiFillers } }
        .joinToString(" ").ifBlank { text }
}
