package com.hush.nib

import org.json.JSONArray

data class Offer(val card: String, val off: Int)

data class SavedPrice(
    val seller: String, val brand: String, val model: String, val size: String,
    val price: Int, val delivery: Int, val offers: List<Offer>,
    val stars: Double, val returnDays: Int, val warrantyYears: Int, val savedOn: String,
)

/** What the screen shows. Empty strings mean "not found". */
data class Seen(val brand: String, val model: String, val size: String, val price: Int, val delivery: Int = 0)

enum class VerdictKind { SAME_CHEAPER, CHEAPER_WEAK_SELLER, FAIR, NOT_SURE, NO_PRICES }

data class Verdict(
    val kind: VerdictKind,
    val title: String,
    val sum: String = "",          // "10,900 + 100 delivery − 1,000 offer = 10,000"
    val seller: String = "",       // "Boltkart: 4.5 stars, 10 days to return, 1 year warranty"
    val savedOn: String = "",
    val reason: String = "",
)

fun total(p: SavedPrice, myCards: Set<String>): Int =
    p.price + p.delivery - p.offers.filter { o -> myCards.any { it.equals(o.card, true) } }.sumOf { it.off }

fun sellerLooksFine(p: SavedPrice) = p.stars >= 4.0 && p.returnDays >= 7 && p.warrantyYears >= 1

private fun norm(s: String) = s.lowercase().replace(Regex("[\\s-]+"), "")
private fun money(n: Int) = "%,d".format(n)
private fun kLabel(n: Int) = if (n % 1000 == 0) "${n / 1000}K" else "%.1fK".format(n / 1000.0)

/** Prices are compared only for the exact same product: brand + model + size all present and equal. */
fun compare(seen: Seen?, saved: List<SavedPrice>, myCards: Set<String>): Verdict {
    if (seen == null || seen.brand.isBlank() || saved.none { norm(it.brand) == norm(seen.brand) })
        return Verdict(VerdictKind.NO_PRICES, "I don't have prices for this")
    if (seen.model.isBlank() || seen.size.isBlank())
        return Verdict(VerdictKind.NOT_SURE, "Not sure it's the same one")
    val same = saved.filter { norm(it.brand) == norm(seen.brand) && norm(it.model) == norm(seen.model) && norm(it.size) == norm(seen.size) }
    if (same.isEmpty()) {
        val knownModel = saved.any { norm(it.brand) == norm(seen.brand) && norm(it.model) == norm(seen.model) }
        return if (knownModel) Verdict(VerdictKind.NOT_SURE, "Not sure it's the same one", reason = "Different size or version.")
        else Verdict(VerdictKind.NO_PRICES, "I don't have prices for this")
    }
    val mine = seen.price + seen.delivery
    val best = same.minBy { total(it, myCards) }
    val bestTotal = total(best, myCards)
    val sellerLine = "${best.seller}: ${best.stars} stars, ${best.returnDays} days to return, ${best.warrantyYears} year warranty"
    val sum = buildString {
        append(money(best.price))
        if (best.delivery != 0) append(" + ${money(best.delivery)} delivery")
        best.offers.filter { o -> myCards.any { it.equals(o.card, true) } }.forEach { append(" − ${money(it.off)} ${it.card} offer") }
        append(" = ${money(bestTotal)}")
    }
    return when {
        bestTotal >= mine -> Verdict(VerdictKind.FAIR, "This looks like a fair price", savedOn = best.savedOn,
            reason = "Best saved price: ${money(bestTotal)}.")
        sellerLooksFine(best) -> Verdict(VerdictKind.SAME_CHEAPER, "Same one, ${kLabel(bestTotal)} elsewhere", sum, sellerLine, best.savedOn)
        else -> Verdict(VerdictKind.CHEAPER_WEAK_SELLER, "Cheaper, but I'd be careful", sum, sellerLine, best.savedOn,
            reason = weakReason(best))
    }
}

private fun weakReason(p: SavedPrice): String = buildList {
    if (p.stars < 4.0) add("low rating")
    if (p.returnDays < 7) add("short returns")
    if (p.warrantyYears < 1) add("little warranty")
}.joinToString(", ").replaceFirstChar { it.uppercase() } + "."

fun parseSavedPrices(json: String): List<SavedPrice> {
    val a = JSONArray(json)
    return (0 until a.length()).map { i ->
        val o = a.getJSONObject(i)
        val offers = o.optJSONArray("offers")?.let { arr -> (0 until arr.length()).map { Offer(arr.getJSONObject(it).getString("card"), arr.getJSONObject(it).getInt("off")) } }.orEmpty()
        SavedPrice(o.getString("seller"), o.getString("brand"), o.getString("model"), o.getString("size"),
            o.getInt("price"), o.optInt("delivery", 0), offers, o.getDouble("stars"), o.getInt("returnDays"),
            o.getInt("warrantyYears"), o.getString("savedOn"))
    }
}

private val priceRx = Regex("(?:₹|rs\\.?|inr)\\s?([\\d,]{3,9})", RegexOption.IGNORE_CASE)
private val sizeRx = Regex("\\b(\\d+(?:\\.\\d+)?)\\s?(tb|gb)\\b", RegexOption.IGNORE_CASE)

/** Reads product, size and price out of the text on screen. Brands and models come from the saved list, so it never invents one. */
fun parseListing(texts: List<String>, saved: List<SavedPrice>): Seen? {
    val all = texts.joinToString("\n")
    val flat = all.lowercase()
    val price = priceRx.find(all)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull() ?: return null
    val brand = saved.map { it.brand }.distinct().firstOrNull { flat.contains(it.lowercase()) } ?: ""
    val model = saved.filter { it.brand.equals(brand, true) }.map { it.model }.distinct().firstOrNull { flat.contains(it.lowercase()) } ?: ""
    val size = sizeRx.find(all)?.let { it.groupValues[1] + it.groupValues[2].uppercase() } ?: ""
    return Seen(brand, model, size, price)
}

val priceWords = Regex("\\b(price|worth|cheaper|cheap|deal|expensive|costly|overpay)\\b", RegexOption.IGNORE_CASE)
fun isPriceQuestion(q: String) = priceWords.containsMatchIn(q)
