package com.hush.nib

private const val HOPS = 6
private const val HOP_MS = 6_000L
private const val LOADING_MS = 1_000L
private const val TURNS = 3
private const val TURNS_MS = 20_000L
private const val QUIET_MS = 60_000L

/**
 * Notices two signs that someone is stuck: hopping quickly between pages, and scrolling one page up and down.
 * The page rule is Bader and Pagano's (docs/PLAN.md); the scroll numbers are our own guess.
 * A page is known only by the hashes of the words on it, in memory. The words themselves are never kept.
 * [turnPx]: a change of scroll direction counts once they have gone this far, so small corrections don't.
 */
class StuckWatch(private val turnPx: Int) {
    private class Page(val seen: MutableSet<Int>)
    private class Visit(val page: Page, val from: Long, val home: Boolean)

    private val visits = ArrayDeque<Visit>()
    private val turns = ArrayDeque<Long>()
    private val offered = ArrayDeque<Page>()
    private var offeredAt = -QUIET_MS
    private var scrolledAt = -LOADING_MS
    private var run = 0 // how far they have gone since they last turned, + is down
    private var way = 0

    /** Most of the words now were on that page too, wherever it was scrolled to. */
    private fun Page.has(marks: Set<Int>) = marks.count { it in seen } * 2 >= marks.size

    /** A new window opened, so what comes next is a new page even straight after a scroll. */
    fun opened() { scrolledAt = -LOADING_MS }

    /** What is on screen now. [home]: it is the home screen, which everyone keeps passing through. True when it is time to offer help. */
    fun sees(marks: Set<Int>, now: Long, home: Boolean = false): Boolean {
        if (marks.isEmpty()) return false
        fun stay(p: Page): Boolean { if (p.seen.size < 2_000) p.seen += marks; return false }
        visits.lastOrNull()?.let { if (it.page.has(marks) || now - scrolledAt < LOADING_MS) return stay(it.page) }
        // Gone within a second: it was loading or sliding in, not a page they looked at.
        if (visits.isNotEmpty() && now - visits.last().from < LOADING_MS) {
            visits.removeLast()
            visits.lastOrNull()?.let { if (it.page.has(marks)) return stay(it.page) }
        }
        visits += Visit(visits.firstOrNull { it.page.has(marks) }?.page?.also(::stay) ?: Page(marks.toMutableSet()), now, home)
        if (visits.size > HOPS + 1) visits.removeFirst()
        turns.clear(); run = 0; way = 0
        val quick = visits.size == HOPS + 1 && visits.zipWithNext().all { (a, b) -> b.from - a.from < HOP_MS }
        val pages = visits.take(HOPS).filterNot { it.home }.map { it.page }
        return quick && pages.distinct().size < pages.size && mayOffer(now)
    }

    /** They scrolled by [dy], + is down. True when it is time to offer help. */
    fun scrolled(dy: Int, now: Long): Boolean {
        if (dy == 0) return false
        scrolledAt = now
        run = if (run != 0 && (run > 0) == (dy > 0)) run + dy else dy
        val going = if (run > 0) 1 else -1
        if (kotlin.math.abs(run) < turnPx || going == way) return false
        if (way != 0) turns += now
        way = going
        while (turns.isNotEmpty() && now - turns.first() > TURNS_MS) turns.removeFirst()
        return turns.size >= TURNS && mayOffer(now)
    }

    /** Once per page, and never twice within a minute: being told again annoyed people. */
    private fun mayOffer(now: Long): Boolean {
        val page = visits.lastOrNull()?.page ?: return false
        if (now - offeredAt < QUIET_MS || offered.any { it.has(page.seen) }) return false
        offeredAt = now
        offered += page
        if (offered.size > 20) offered.removeFirst()
        return true
    }
}
