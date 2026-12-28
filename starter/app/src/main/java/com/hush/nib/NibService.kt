package com.hush.nib

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.telephony.SmsManager
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class NibService : AccessibilityService() {
    private val debuggable by lazy { applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0 }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var ink: InkView
    private lateinit var local: LocalBrain
    private lateinit var cloud: CloudBrain
    private val basic = BasicBrain()
    /** The AI on a PC at home, if this debug build was made with one (nib.pcUrl in local.properties). */
    private val pc: Brain? = BuildConfig.PC_URL.takeIf(::isHomePc)?.let { PcBrain(it, BuildConfig.PC_KEY) }
    /** Cloud if switched on, else the phone model if it is installed, else Basic mode, which needs no model. */
    private val brain: Brain get() = when {
        pc != null -> pc
        settings.useCloud -> cloud
        modelInstalled() -> local
        else -> basic
    }
    /**
     * A few lines of help for the camera. [text] is what the camera read off the object: if it asks for a code
     * or PIN it stays on this phone, never the cloud. Returns "" when there is no model to ask (Basic mode).
     */
    suspend fun tell(prompt: String, text: String): String {
        val secret = mentionsSecret(text)
        val model: Brain = when {
            pc != null && !secret -> pc
            settings.useCloud && !secret -> cloud
            modelInstalled() -> local
            else -> return ""
        }
        return model.tell(prompt)
    }

    fun usingCloud() = settings.useCloud

    /** True when the camera may send the photo itself: switched on, and a cloud or laptop model is in use. */
    fun sendsPhotos() = settings.useCloud && settings.sendPhoto

    /**
     * The same help, from a model that can see the photo. Returns null when the photo must not or could not go:
     * not switched on, the page asks for a code or PIN, or the model can't take pictures.
     */
    suspend fun see(prompt: String, text: String, jpegBase64: String): String? =
        if (!sendsPhotos() || mentionsSecret(text)) null
        else runCatching { cloud.see(prompt, jpegBase64) }.getOrNull()?.takeIf { it.isNotBlank() }

    /**
     * In cloud mode the phone's model is loaded only when needed. It takes gigabytes: with less free than that and
     * some to spare, Android killed Nib mid-question on the S24 FE. Already loaded (phone-model mode) always fits.
     */
    private fun phoneModelFits(): Boolean {
        if (!settings.useCloud || local.isLoaded) return true
        val m = android.app.ActivityManager.MemoryInfo().also { getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(it) }
        return roomForPhoneModel(m.availMem, m.lowMemory, phoneModel(this))
            .also { if (debuggable && !it) Log.d(TAG, "Phone model skipped: ${m.availMem shr 20} MB free") }
    }

    private fun modelInstalled() = ModelDownload.installed(this)
    private lateinit var bubble: Bubble
    private lateinit var stop: StopPanel
    private lateinit var voice: Voice
    private lateinit var settings: Settings
    private lateinit var memory: MemoryStore
    private var prices = emptyList<SavedPrice>()
    private var floating: android.view.View? = null

    // ---- A guided run ----
    private var question: String? = null
    private var stepToken = 0 // a reply only counts for the step that asked for it
    private var skill = Skill.OTHER
    private var waitingFor: Target? = null
    private var inShade = false // the last look was the top panel (System UI): taps there are steps, not stray touches
    private var swipedFrom: Set<String>? = null // the home page Nib said "swipe up" on, this run
    private fun allAppsInView() = swipedFrom?.let { !samePage(it, lastLabels) } == true
    private var waitingForSwipe = false // told them to swipe on the home screen: look again once they have
    private var lastLabels: Set<String> = emptySet() // what the last look saw, to notice a new home page or the app list
    private var currentPlan: Plan? = null
    private var stepsLeft = 0
    private val tappedLabels = mutableListOf<String>()
    private var thinkingJob: Job? = null
    private var nudged = false
    private var runHasSecret = false // once a run has seen a code screen, it stays on the phone

    // ---- Where the person is, for the scam check ----
    private var currentKey = ""
    private var leftMessagingAt = 0L
    private var allowedKey: String? = null
    private var stopKey: String? = null
    private var lastGuardAt = 0L
    private var lastGuardHash = 0

    override fun onServiceConnected() {
        instance = this
        settings = Settings(this)
        memory = MemoryStore(File(filesDir, "memory.json")) { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
        prices = runCatching { parseSavedPrices(assets.open("prices.json").bufferedReader().readText()) }.getOrDefault(emptyList())
        local = LocalBrain(this)
        cloud = CloudBrain(settings)
        voice = Voice(this, { settings.voice }, { settings.voiceName }, { settings.hindi })
        bubble = Bubble(this, settings) { voice.hush() }
        stop = StopPanel(this)
        ink = InkView(this)
        getSystemService(WindowManager::class.java).addView(
            ink,
            WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ),
        )
        refreshFloating()
        // Load the model now, not at the first question.
        warmUp()
    }

    /** Load the phone model now, not at the first question. Not needed when the cloud model is on. */
    fun warmUp() {
        if (settings.useCloud || !modelInstalled() || Diagnostics.loadingMarker(this).exists()) return
        scope.launch { runCatching { local.warmUp() }.onFailure { Log.e(TAG, "Model didn't load", it) } }
    }

    // ---- Hold volume-down to ask. A short press still lowers the volume. ----
    private var held = false
    private var swallowUp = false
    private val onHold = Runnable { held = true; listen() }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (debuggable) Log.d(TAG, "Key ${event.keyCode} action=${event.action} repeat=${event.repeatCount}")
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP && ::stop.isInitialized && stop.isShowing) {
            leaveStop() // Back always works. Let the key through too.
            return false
        }
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                if (isBusy()) { // Volume-down stops everything and clears all ink.
                    stopAll(); swallowUp = true; return true
                }
                held = false
                handler.postDelayed(onHold, 400)
            }
            KeyEvent.ACTION_UP -> {
                handler.removeCallbacks(onHold)
                if (swallowUp) { swallowUp = false; return true }
                if (!held) getSystemService(AudioManager::class.java)
                    .adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            }
        }
        return true
    }

    private fun isBusy() = question != null || ink.isShowing || bubble.isShowing

    // ---- Asking ----
    fun listen() {
        hideTip()
        voice.hush() // Nib never talks over you
        bubble.show(text(R.string.say_listening), null, Mood.LISTENING, onClose = ::stopAll)
        // SINGLE_TOP: a hold while it's still open reaches it (onNewIntent) instead of only bringing it to the front.
        startActivity(Intent(this, ListenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }

    fun onVoiceLevel(rms: Float) { /* the drop already breathes while listening */ }

    /** Words appear as they are said, so you can see Nib heard you. */
    fun onPartialSpeech(text: String) = bubble.show(text, null, Mood.LISTENING, onClose = ::stopAll)

    fun onDidntHear(errorCode: Int = 0) {
        bubble.show(if (errorCode == 0) text(R.string.say_didnt_hear) else text(R.string.say_speech_error, errorCode), null, Mood.NOT_SURE, onClose = ::stopAll)
        handler.postDelayed({ if (question == null) bubble.hide() }, 4000)
    }

    fun onQuestion(text: String) {
        val wantsDoing = wantsNibToDoIt(text)
        val asked = plainEnglish(if (wantsDoing) withoutDoIt(text) else text)
        // "Shall I open the right page?" "Yes."
        if (question != null && offering && (saysYes(text) || (wantsDoing && asked.isBlank()))) return openPlace()
        // "Do it" while Nib is pointing at something: tap that.
        if (wantsDoing && asked.isBlank()) return doIt()
        when {
            smallTalk(asked) != null -> chat(smallTalk(asked)!!)
            isPriceQuestion(asked) -> checkPrice(asked)
            else -> { start(asked, if (wantsDoing) withoutDoIt(text) else text); doing = wantsDoing }
        }
    }

    // ---- "Do it for me": Nib taps each step, except anything that spends, sends, deletes or grants. ----
    private var doing = false
    private val tapGoal = Runnable { tapForThem() }

    fun doIt() {
        if (waitingFor == null) return say(text(R.string.say_nothing_to_do), null, Mood.NOT_SURE)
        doing = true
        handler.removeCallbacks(tapGoal); tapForThem()
    }

    private fun tapForThem() {
        val goal = waitingFor ?: return
        if (!doing || question == null) return
        // The screen may have changed since Nib circled it, so judge what is there now, not what was read earlier.
        val roots = screenRoots()
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        val live = readScreen(roots, nodes)
        // Same place, or the only thing of that name: a page can still be sliding into place when it is first read.
        var i = live.indexOfFirst { it.label == goal.label && it.left == goal.left && it.top == goal.top && it.right == goal.right && it.bottom == goal.bottom }
        if (i < 0) live.indices.filter { live[it].label == goal.label }.singleOrNull()?.let { i = it }
        if (i < 0) {
            if (debuggable) Log.d(TAG, "Couldn't tap: ${goal.label} is gone or there are several")
            doing = false
            return say(text(R.string.say_couldnt_tap), goal, Mood.WAITING)
        }
        // Only tap what clearly belongs to the request: past the goal, a model will happily keep picking things.
        if (place == null && !plausible(question.orEmpty(), live[i])) {
            doing = false
            return say(text(R.string.say_not_sure_tap), goal, Mood.WAITING)
        }
        // A dialog's buttons answer a question Nib hasn't judged, and a switch is only flipped if they named it.
        val dialogButton = nodes[i].viewIdResourceName?.startsWith("android:id/button") == true
        if (dialogButton || (live[i].toggle && !finishesTask(question.orEmpty(), live[i]))) {
            doing = false
            return say(text(R.string.say_your_tap), goal, Mood.WAITING)
        }
        val secret = runHasSecret || mentionsSecret(roots.flatMap { readText(it).map { t -> t.text } + hints(it) }.joinToString("\n"))
        if (needsTheirTap(live[i].label, live[i].detail, nodes[i].packageName?.toString().orEmpty(), secret)) {
            doing = false // the ink stays: it's their tap now
            return say(text(R.string.say_your_tap), goal, Mood.WAITING)
        }
        // A switch row can refuse the click while the switch inside it takes it.
        if (!nodes[i].performAction(AccessibilityNodeInfo.ACTION_CLICK) &&
            switchIn(nodes[i])?.performAction(AccessibilityNodeInfo.ACTION_CLICK) != true) {
            doing = false
            if (debuggable) Log.d(TAG, "Couldn't tap: ${goal.label} refused the click")
            say(text(R.string.say_couldnt_tap), goal, Mood.WAITING)
        } else if (debuggable) Log.d(TAG, "Tapped for them: ${goal.label}")
        // The tap comes back as a click or window event, which moves the run on as their own tap would.
    }

    /** A model saying "done" isn't proof: ask, and only a yes counts. */
    private fun askDone() {
        ink.clear(); waitingFor = null; doing = false
        if (debuggable) Log.d(TAG, "Asking if done")
        voice.say(text(R.string.say_did_that_work))
        bubble.show(text(R.string.say_did_that_work), null, Mood.WAITING, text(R.string.say_yes_done), { finishRun() }, ::stopAll)
        endIfIgnored()
    }

    /** Nib's own lines in Hindi when Hindi is switched on. */
    private fun text(id: Int, vararg args: Any): String {
        val from = if (!settings.hindi) this else createConfigurationContext(
            android.content.res.Configuration(resources.configuration).apply { setLocale(java.util.Locale("hi", "IN")) })
        return from.getString(id, *args)
    }

    private fun chat(kind: Chat) {
        stopAll()
        say(text(when (kind) { Chat.HELLO -> R.string.say_hi; Chat.THANKS -> R.string.say_thanks; Chat.ABOUT -> R.string.say_about }), null, Mood.DONE)
        handler.postDelayed({ if (question == null) bubble.hide() }, 6000)
    }

    // The thing may be off this screen: tell them to scroll or go back, then look again when they have.
    private var waitingMove = false
    private var moveHints = 0
    private val afterMove = Runnable { if (waitingMove && question != null) { waitingMove = false; nextStep() } }

    private fun hintMove(kind: String) {
        if (++moveHints > 3) { say(text(R.string.say_cant_see), null, Mood.NOT_SURE); return endRun() }
        waitingMove = true
        say(text(if (kind == "scroll") R.string.say_scroll_down else R.string.say_go_back), null, Mood.WAITING)
    }

    private fun homePackage(): String? = runCatching {
        packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }.getOrNull()

    private fun canScrollForward(node: AccessibilityNodeInfo): Boolean {
        if (node.isScrollable && node.actionList.any { it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD.id }) return true
        return (0 until node.childCount).any { i -> node.getChild(i)?.let(::canScrollForward) == true }
    }

    /** What to tell them when nothing on screen fits: "scroll" if the page goes on, "back" if this isn't the home screen, else "". */
    private fun whereElse(roots: List<AccessibilityNodeInfo>): String = when {
        roots.any(::canScrollForward) -> "scroll"
        roots.firstOrNull()?.packageName?.toString() != homePackage() -> "back"
        else -> ""
    }

    private fun movedWhileWaiting() { handler.removeCallbacks(afterMove); handler.postDelayed(afterMove, 900) }

    fun start(text: String, said: String = text) { begin(text, said); nextStep() }

    private fun begin(text: String, said: String = text) {
        stopAll()
        doing = false
        question = text
        asSaid = said; answering = null; place = null; placeAsked = false; offering = false; openedPage = null; openedFrom = null; saidRightPage = false; lastTapped = null
        skill = skillFor(text)
        stepsLeft = 6
        tappedLabels.clear()
        swipedFrom = null
        runHasSecret = false
        waitingMove = false; moveHints = 0
    }

    // ---- The phone's own settings: known places, so nobody is sent hunting through the apps. ----
    private var asSaid = ""
    private var place: Place? = null
    private var placeAsked = false
    private var offering = false // "Shall I open the right page?" is on screen
    private var openedPage: Page? = null
    private var pagesLeft: List<Page> = emptyList()
    private var openedFrom: String? = null // the app they are leaving (not Settings), until Nib has looked at what opens
    private var saidRightPage = false
    private var lastTapped: Target? = null

    private fun settingsPackage(): String? = runCatching {
        packageManager.resolveActivity(Intent(android.provider.Settings.ACTION_SETTINGS), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }.getOrNull()

    private var answering: Brain? = null // who answered last in this run

    /** The model Nib uses, then the online one if the home PC is out of reach, then the one on this phone. Later steps start with whoever answered: no waiting for a dead one twice. */
    private suspend fun askInTurn(first: Brain, prompt: (forCloud: Boolean) -> String): String? {
        val turns = listOfNotNull(first, cloud.takeIf { first === pc && settings.useCloud }, local.takeIf { first === pc || first === cloud })
        val reply = turns.drop(maxOf(0, turns.indexOf(answering))).firstNotNullOfOrNull { b ->
            if (b === local && b !== first && !(modelInstalled() && phoneModelFits())) null
            else runCatching { b.ask(prompt(b === cloud)) }
                // Only the kind of failure is logged: the message could hold the key or page text.
                .onFailure { Log.e(TAG, "Model failed: ${it.javaClass.simpleName}" + if (debuggable) " ${it.message} secret=$runHasSecret" else "") }.getOrNull()
                .also { if (debuggable && b === cloud && cloud.trail.isNotEmpty()) Log.d(TAG, "Cloud tries: ${cloud.trail}") }
                ?.also { answering = b }
        }
        // In cloud mode the phone's model is only a fallback: don't keep its 2 GB, or Android kills Nib for memory.
        // A big phone keeps it, ready for what Nib notices by itself.
        if (settings.useCloud && phoneModel(this) == PhoneModel.SMALL) local.unload()
        return reply
    }

    /** Which setting they mean, or null when it isn't about the phone's settings. */
    private suspend fun findPlace(ask: String, pkg: String?): Place? {
        if (doneInAnApp.containsMatchIn(ask)) return null
        val home = pkg == homePackage()
        val inSettings = pkg == settingsPackage()
        // Inside an app "change the wallpaper" may mean the chat's, so there the AI decides: it is told where they are.
        if (home || inSettings || alwaysThePhone.containsMatchIn(ask)) clearPlace(ask)?.let { return it }
        val prompt = placePrompt(asSaid, if (home) "the home screen" else if (inSettings) "the phone's Settings" else "the app " + appName(pkg.orEmpty()))
        val ai = if (runHasSecret) local.takeIf { modelInstalled() && phoneModelFits() } else brain.takeIf { it !== basic }
        val reply = ai?.let { askInTurn(it) { prompt } }
        return if (reply != null) parsePlace(reply, "$asSaid $ask") else PLACES.filter { it.saidClearly(ask) }.singleOrNull()
    }

    /** One tap opens the right page, instead of a search through the apps or the menus. */
    private fun offerToOpen(p: Place) {
        ink.clear()
        if (doing) return openPlace()
        offering = true
        if (debuggable) Log.d(TAG, "Offered to open: ${p.name}") // for tools/emu/settings.py
        voice.say(text(R.string.say_in_settings, p.short))
        bubble.show(text(R.string.say_in_settings, p.short), null, Mood.WAITING, text(R.string.say_open_it), ::openPlace, ::stopAll)
        endIfIgnored()
    }

    /** Opens the setting's page: the next one on its list, if the last one didn't work here. */
    private fun openPlace() {
        val p = place ?: return
        if (openedPage == null) pagesLeft = p.pages
        offering = false
        bubble.hide()
        openedFrom = when (val now = rootInActiveWindow?.packageName?.toString()) { settingsPackage() -> null; packageName -> homePackage(); else -> now }
        while (pagesLeft.isNotEmpty()) {
            val page = pagesLeft.first().also { openedPage = it }
            pagesLeft = pagesLeft.drop(1)
            if (runCatching { startActivity(Intent(page.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) break
        }
        if (debuggable) Log.d(TAG, "Opened: ${p.name} (${openedPage?.action})")
        lookAgainWhenItChanges()
        val asked = stepToken
        handler.postDelayed({ if (stepToken == asked && waitingForSwipe) afterSwipe.run() }, 2_500) // that page was already open
    }

    /** They are where they wanted to be. In a list (apps, notifications) they pick one first: Nib looks again for the button when it opens. */
    private fun rightPage(p: Place) {
        ink.clear()
        if (saidRightPage) return endRun() // they went on by themselves
        saidRightPage = true
        say(text(if (p.fix == "storage") R.string.tip_here_storage else R.string.say_right_page), null, Mood.DONE)
        if (p.hasControl) lookAgainWhenItChanges() else endRun()
    }

    /** They scroll the list and pick one (an app). Newer Settings opens it in the same window and reports no tap, so watch for the button itself. */
    private val pickedOne = Runnable {
        val ask = question ?: return@Runnable
        if (saidRightPage && waitingForSwipe && place?.next(readScreen(), tappedLabels, openedPage, wantsOn(ask), ask) != null) afterSwipe.run()
    }

    private fun lookAgainWhenItChanges() {
        waitingForSwipe = true
        handler.removeCallbacks(swipeTimeout); handler.postDelayed(swipeTimeout, 30_000)
    }

    /** Nib asked something and got no answer. */
    private fun endIfIgnored() {
        val asked = stepToken
        handler.postDelayed({ if (stepToken == asked && waitingFor == null && !waitingForSwipe && question != null) endRun() }, 30_000)
    }

    // ---- Look, draw, wait for the tap, look again. ----
    private fun nextStep(replan: Boolean = false) {
        val ask = question ?: return
        if (replan) stepsLeft++
        if (stepsLeft-- <= 0) {
            say(text(R.string.say_going_in_circles, settings.trustedLabel), null, Mood.NOT_SURE)
            return endRun()
        }
        nudged = false
        thinkingJob?.cancel()
        // The drop only shows "thinking" if it takes more than half a second.
        thinkingJob = scope.launch { kotlinx.coroutines.delay(500); bubble.show(text(R.string.say_thinking), null, Mood.THINKING, onClose = ::stopAll) }
        val step = ++stepToken
        scope.launch {
            // One look at the screen, used for both the list and the privacy check.
            val roots = screenRoots()
            val root = roots.firstOrNull()
            val all = readScreen(roots)
            lastLabels = all.map { it.label }.toSet()
            inShade = root?.packageName?.toString() == "com.android.systemui"
            val targets = rankTargets(all, ask)
            if (debuggable) Log.d(TAG, "Asked: \"$ask\" | ${all.size} buttons seen, offered ${targets.size}: ${targets.take(12).joinToString(" / ") { it.label }}")
            // A screen that mentions a code or PIN stays on the phone, even with the cloud model on.
            // A screen that can't be read counts as secret.
            runHasSecret = runHasSecret || root == null ||
                mentionsSecret((roots.flatMap { r -> readText(r).map { it.text } } + roots.flatMap { hints(it) } + all.map { it.label } + ask).joinToString("\n"))
            // After the secret check, so a later cloud step still knows this run saw one.
            val pkg = root?.packageName?.toString()
            // "Open the camera" with Camera on screen isn't about a setting: no need to ask.
            if (!placeAsked && !inShade && root != null && !(ask.startsWith("open ", true) && quickPick(ask, targets) != null)) {
                placeAsked = true
                val found = findPlace(ask, pkg)
                if (question == null || step != stepToken) return@launch // a newer question took over
                place = found
                if (found != null) stepsLeft += 6 // the way is known: long isn't lost
                if (debuggable) Log.d(TAG, "Setting: ${found?.name}")
            }
            val goal = place.takeIf { !inShade }
            if (goal != null) {
                thinkingJob?.cancel()
                val cameFrom = openedFrom; openedFrom = null
                // The page closed itself (Backup does, with no account): try the next one.
                if (cameFrom != null && pkg == cameFrom && pagesLeft.isNotEmpty()) return@launch openPlace()
                // They flipped the switch and are still looking at it: that was it.
                val last = lastTapped; lastTapped = null
                if (last != null && turnedOver(last.label, targets)) return@launch finishRun()
                if (last?.toggle == true) targets.firstOrNull { it.toggle && it.label == last.label }?.let { return@launch if (it.on != last.on) finishRun() else askDone() }
                val page = openedPage
                val next = if (page != null || pkg == settingsPackage() || tappedLabels.isNotEmpty()) goal.next(targets, tappedLabels, page, wantsOn(ask), ask) else null
                when {
                    next != null -> {
                        if (next.already != null) doing = false // tapping it would undo it
                        return@launch present(Plan(cleanSay("", next.target.label), listOf(Stroke(Ink.CIRCLE, next.target.id))), targets,
                            next.already?.let { text(if (it) R.string.say_already_on else R.string.say_already_off) })
                    }
                    goal.arrived(tappedLabels, page) -> return@launch rightPage(goal)
                    page == null -> return@launch offerToOpen(goal)
                    moveHints < 3 && roots.any(::canScrollForward) -> { ink.clear(); return@launch hintMove("scroll") }
                }
            }
            // One clear match on screen: circle it now, no model needed.
            // Not in the top panel: notification text ("Laptop display washed out") matched "dark mode" by accident.
            (if (inShade || goal != null) null else quickPick(ask, targets, tappedLabels))?.let { t ->
                thinkingJob?.cancel()
                if (debuggable) Log.d(TAG, "Quick pick: ${t.label}")
                return@launch present(Plan(cleanSay("", t.label), listOf(Stroke(Ink.CIRCLE, t.id))), targets)
            }
            if (choices0(targets, tappedLabels).isEmpty()) { // nothing to choose from: don't ask a model to invent something
                thinkingJob?.cancel(); ink.clear()
                return@launch cantSee(ask, root, basicModel = false)
            }
            val model = if (runHasSecret) (if (modelInstalled() && phoneModelFits()) local else basic) else brain
            val numberOnly = model !== basic // a number (or scroll / back / say ...) is more reliable than JSON from any model
            // Already tapped this run: not offered again (the prompt alone didn't stop the model going round in circles).
            // shortcut: a button that really must be tapped twice (a second "Next") is hidden too; allow repeats if a flow needs it.
            val self = getString(R.string.app_name).takeIf { !ask.contains(it, ignoreCase = true) } // opening Nib is never the way there
            val atHome = goal == null && pkg == homePackage()
            val choices = targets.filterNot { it.label in tappedLabels || it.label == self || (atHome && isSearchBar(it) && "search" !in wantedWords(ask)) }
            val wish = if (goal == null) ask else "$ask (the setting: ${goal.name})"
            val reply = askInTurn(model) { forCloud -> askPrompt(wish, choices, tappedLabels, forCloud, numberOnly) }
            if (question == null || step != stepToken) return@launch // a newer question or step took over
            thinkingJob?.cancel()
            if (reply == null) { say(text(if (model === cloud) R.string.say_cloud_failed else R.string.say_no_model), null, Mood.NOT_SURE); return@launch endRun() }
            // Debug builds only: the raw reply, to tell a bad reply from a real "can't see it".
            if (debuggable) Log.d(TAG, "Model reply: $reply" + if (answering === cloud) " (${cloud.lastModel})" else if (answering === pc) " (PC)" else "")
            var plan = if (numberOnly) parsePick(reply, choices) else parsePlan(reply, choices)
            // First step only: a pick that doesn't relate to the request at all counts as "nothing fits".
            val picked = plan?.strokes?.lastOrNull()?.let { s -> choices.firstOrNull { it.id == s.target } }
            // With every app in view a good model is right that "wake me up at 5" means Clock, though no word matches. On one page of them it may be guessing.
            val believed = atHome && allAppsInView() && !(answering === local && phoneModel(this@NibService) == PhoneModel.SMALL)
            if (tappedLabels.isEmpty() && picked != null && model !== basic && !believed && !plausible(wish, picked, onItsPage = goal != null)) {
                if (debuggable) Log.d(TAG, "Rejected an unrelated pick: ${picked.label}")
                plan = Plan("", emptyList())
            }
            when {
                plan != null && plan.kind == "chat" -> { say(plan.say, null, Mood.DONE); endRun() }
                plan != null && (plan.kind == "scroll" || plan.kind == "back") -> { ink.clear(); hintMove(plan.kind) }
                plan == null || (plan.strokes.isEmpty() && !plan.done) || (plan.done && tappedLabels.isEmpty()) -> { // "finished" before any tap is a wrong answer // S5: say so, draw nothing.
                    ink.clear()
                    // The setting isn't on its usual page here. Many are in the top panel too.
                    if (goal != null) return@launch if (wantsQuickPanel(ask)) { say(text(R.string.say_swipe_down), null, Mood.WAITING); lookAgainWhenItChanges() } else cantSee(ask, null, basicModel = false)
                    // Home screen: "swipe up" / "swipe down from the top right", then look again (cantSee).
                    // Elsewhere: if the page goes on, say scroll; if this is some other page, say go back.
                    val onHome = root?.packageName?.toString() == homePackage() || inShade
                    val move = if (model === basic || onHome) "" else whereElse(roots)
                    if (move.isNotEmpty()) return@launch hintMove(move)
                    cantSee(ask, root, basicModel = model === basic)
                }
                plan.done -> askDone()
                else -> present(plan, targets)
            }
        }
    }

    private fun choices0(targets: List<Target>, tapped: List<String>) = targets.filterNot { it.label in tapped }

    /** Draws now, or gives the hint first, depending on how much Nib has already taught this person. */
    private fun present(planned: Plan, targets: List<Target>, own: String? = null) {
        val goal = targets.first { it.id == planned.strokes.last().target }
        // Nib writes the words itself, so in Hindi they can simply be Hindi.
        val name = goal.label.take(40)
        val plan = planned.copy(say = own ?: if (goal.slider) text(R.string.say_slide, name) else if (settings.hindi) text(R.string.say_tap_this, name) else planned.say)
        if (goal.slider) doing = false // Nib can't know how far they want it
        if (debuggable) Log.d(TAG, "Target: ${(goal.left + goal.right) / 2},${(goal.top + goal.bottom) / 2}") // for tools/emu/follow.ps1
        if (debuggable) Log.d(TAG, "Circled: ${goal.label} | ${if (goal.slider) "slider" else if (goal.toggle) if (goal.on) "on" else "off" else ""} | ${plan.say}") // for tools/emu/settings.py
        waitingFor = goal
        currentPlan = plan
        // Fading help is for a task they've done before. "Other" lumps every new question together, so it always draws at once.
        val help = if (skill == Skill.OTHER) Help.DRAW else helpFor(memory.guidedGoes(skill.key))
        val theirs = doing || goal.slider || own != null // no "Do it for me" button
        val draw = {
            ink.show(plan, targets)
            voice.say(plan.say)
            bubble.show(plan.say, goal, Mood.WAITING, if (theirs) null else text(R.string.say_do_it), if (theirs) null else ::doIt, ::stopAll)
        }
        if (doing) { // show the circle for a moment, so they see what is about to be tapped
            draw()
            handler.removeCallbacks(tapGoal); handler.postDelayed(tapGoal, 1400)
            return
        }
        when (help) {
            Help.DRAW -> draw()
            Help.HINT_THEN_DRAW -> {
                // goal only places the bubble clear of it (a bubble at the bottom swallowed taps on low items).
                say(plan.say, goal, Mood.WAITING)
                handler.postDelayed({ if (waitingFor == goal && !ink.isShowing) draw() }, 1500) // 5 s felt like Nib was stuck
            }
            Help.WORDS_ONLY -> {
                voice.say(plan.say)
                bubble.show(plan.say, goal, Mood.WAITING, text(R.string.say_show_me), { draw() }, ::stopAll)
            }
        }
        handler.removeCallbacks(nudge)
        handler.postDelayed(nudge, 20_000)
    }

    private val nudge = Runnable {
        if (waitingFor != null && !nudged) { nudged = true; currentPlan?.let { voice.say(it.say) } }
    }

    /**
     * Nothing to point at. On the home screen what they want is usually on another page or in the top panel:
     * say how to get there and look again by itself once they swipe. Anywhere else: say so and stop.
     */
    private fun cantSee(ask: String, root: AccessibilityNodeInfo?, basicModel: Boolean) {
        thinkingJob?.cancel(); ink.clear()
        val home = homePackage()
        if (debuggable) Log.d(TAG, "Can't see: home=$home screen=${root?.packageName}") // for tools/emu scripts
        if (inShade && wantsQuickPanel(ask)) { // the notifications half: the Quick panel opens from the right
            say(text(R.string.say_swipe_down), null, Mood.WAITING)
            lookAgainWhenItChanges()
            return
        }
        if (home != null && root?.packageName?.toString() == home && allAppsInView()) {
            // Already sent to the app list and it isn't here: point at the list's search box. No search box means
            // they're inside a folder: say go back (the app list then shows its search box).
            val targets = rankTargets(readScreen(), ask)
            val search = targets.firstOrNull { "search" in it.label.lowercase() }
            if (search != null) return present(Plan("", listOf(Stroke(Ink.CIRCLE, search.id))), targets, text(R.string.say_search_apps))
            say(text(R.string.say_go_back), null, Mood.WAITING)
            lookAgainWhenItChanges()
            return
        }
        if (home != null && root?.packageName?.toString() == home) {
            val down = wantsQuickPanel(ask)
            if (!down) swipedFrom = lastLabels
            // "Swipe up" starts at the bottom, where the bubble would sit and swallow the swipe: put that one near the top.
            val dm = resources.displayMetrics
            val top = if (down) null else Target(-1, "", 0, 0, dm.widthPixels, dm.heightPixels / 10)
            say(text(if (down) R.string.say_swipe_down else R.string.say_swipe_up), top, Mood.WAITING)
            lookAgainWhenItChanges()
            return
        }
        say(text(if (basicModel) R.string.say_basic_cant else R.string.say_cant_see), null, Mood.NOT_SURE)
        endRun()
    }

    // Samsung's home screen opens the app list and turns pages without a new-window event (only "content changed"),
    // which left the circle on the old spot. If most of what's on screen changed, look again.
    // shortcut: home screen only; other apps that change in place without a window event still rely on taps and scrolls.
    private val homeChanged = Runnable {
        if (question == null || (waitingFor == null && !waitingForSwipe)) return@Runnable
        val roots = screenRoots()
        val now = roots.firstOrNull()?.packageName?.toString()
        val goal = waitingFor
        // Samsung's app search doesn't report the tap: leaving the home screen for an app means they opened the circled one.
        if (goal != null && now != null && now != homePackage() && now != packageName && now != "com.android.systemui") {
            tappedLabels += goal.label
            ink.clear(); waitingFor = null
            handler.postDelayed({ stepDone(goal) }, 700)
            return@Runnable
        }
        if (!pageChanged(lastLabels, readScreen(roots).map { it.label }.toSet())) return@Runnable
        if (debuggable) Log.d(TAG, "Home screen changed: looking again")
        if (waitingForSwipe) afterSwipe.run() else { ink.clear(); waitingFor = null; nextStep(replan = true) }
    }

    // Each look after a swipe uses one of the run's steps, so a person who keeps swiping without finding it still reaches the "going in circles" stop.
    private val afterSwipe = Runnable {
        if (!waitingForSwipe || question == null) return@Runnable
        if (place == null && openedFrom != null) {
            if (rootInActiveWindow?.packageName?.toString() == openedFrom) return@Runnable // still typing
            openedFrom = null
        }
        waitingForSwipe = false
        handler.removeCallbacks(swipeTimeout)
        if (debuggable) Log.d(TAG, "Swiped: looking again")
        nextStep()
    }
    private val swipeTimeout = Runnable { if (waitingForSwipe) { waitingForSwipe = false; endRun() } }

    private fun say(text: String, near: Target?, mood: Mood) {
        if (debuggable) Log.d(TAG, "Said: $text") // tools/emu/stress.ps1 tells a quiet run from one that answered
        voice.say(text)
        bubble.show(text, near, mood, onClose = ::stopAll)
    }

    private fun finishRun() {
        if (debuggable) Log.d(TAG, "Finished") // for tools/emu/follow.ps1
        ink.clear()
        waitingFor = null
        memory.add(skill.sentence(settings.trustedName.ifBlank { "someone" }), skill.key)
        say(text(R.string.say_done), null, Mood.DONE)
        endRun()
    }

    private fun endRun() {
        doing = false; handler.removeCallbacks(tapGoal)
        question = null
        waitingForSwipe = false
        waitingFor = null
        currentPlan = null
        handler.removeCallbacks(nudge)
        handler.postDelayed({ if (question == null && !stop.isShowing) bubble.hide() }, 4000)
    }

    /** Stop at any time. Clears all ink. */
    fun stopAll() {
        hideTip(); stopLooking()
        ListenActivity.open?.stop()
        waitingMove = false; handler.removeCallbacks(afterMove)
        doing = false; handler.removeCallbacks(tapGoal)
        thinkingJob?.cancel()
        handler.removeCallbacks(nudge)
        question = null
        waitingFor = null
        waitingForSwipe = false
        handler.removeCallbacks(afterSwipe); handler.removeCallbacks(swipeTimeout); handler.removeCallbacks(homeChanged)
        currentPlan = null
        voice.hush()
        ink.clear()
        bubble.hide()
    }

    // ---- Events ----
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        watch(event)
        // After "swipe up / swipe down": a new page, the app list or the top panel (System UI) opening. Wait for it to settle.
        // While a settings page opens, the app they are leaving doesn't count.
        if (waitingForSwipe && event.packageName != packageName && (openedFrom == null || event.packageName?.toString() != openedFrom) &&
            (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED && !saidRightPage))) {
            handler.removeCallbacks(afterSwipe)
            handler.postDelayed(afterSwipe, 900)
        }
        if (saidRightPage && waitingForSwipe && event.packageName != packageName) { handler.removeCallbacks(pickedOne); handler.postDelayed(pickedOne, 600) }
        if ((waitingFor != null || waitingForSwipe) && event.packageName != null && event.packageName != packageName &&
            (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED || event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) &&
            event.packageName.toString() == homePackage()) {
            handler.removeCallbacks(homeChanged)
            handler.postDelayed(homeChanged, 700)
        }
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                trackWindow(event)
                onScreenChanged(event)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                if (event.contentChangeTypes and AccessibilityEvent.CONTENT_CHANGE_TYPE_STATE_DESCRIPTION != 0) onSlide()
                watchPage()
            }
            AccessibilityEvent.TYPE_VIEW_SELECTED -> onSlide()
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (waitingMove) movedWhileWaiting() else if (waitingFor != null) {
                // Ink must never point at the wrong thing, so clear it and redraw when the scrolling stops.
                ink.clear()
                handler.removeCallbacks(redraw)
                handler.postDelayed(redraw, 500)
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> onTap(event)
        }
    }

    /** Dragging a slider is no tap: its new value (older sliders: "state", newer: "selected") is the sign that they did it. */
    private fun onSlide() {
        if (waitingFor?.slider != true) return
        handler.removeCallbacks(slid); handler.postDelayed(slid, 1_500)
    }
    private val slid = Runnable { if (waitingFor?.slider == true) finishRun() }

    private fun onTap(event: AccessibilityEvent) {
        val goal = waitingFor ?: return
        // Taps on Nib's own bubble ("Show me", the X) or the status bar are not a try at the step.
        if (event.packageName == packageName || (event.packageName == "com.android.systemui" && !inShade)) return
        val tapped = Rect().also { event.source?.getBoundsInScreen(it) ?: return }
        ink.clear()
        if (tapped.contains((goal.left + goal.right) / 2, (goal.top + goal.bottom) / 2)) {
            tappedLabels += goal.label
            waitingFor = null
            handler.removeCallbacks(nudge)
            handler.postDelayed({ stepDone(goal) }, 700) // let the next screen settle
        } else {
            // They tapped something else: clear the ink and look again at the new screen.
            waitingFor = null
            handler.postDelayed({ nextStep(replan = true) }, 700)
        }
    }

    /** Some apps don't report taps. A new window while we wait means the step happened. */
    private fun onScreenChanged(event: AccessibilityEvent) {
        if (waitingMove) {
            if (event.packageName != packageName && event.packageName != "com.android.systemui") movedWhileWaiting()
            return
        }
        val goal = waitingFor ?: return
        if (!ink.isShowing) return
        // Nib's own bubble and ink, and the status bar, opening is not the person moving on.
        if (debuggable) Log.d(TAG, "Window changed while waiting: ${event.packageName}/${event.className}")
        if (event.packageName == packageName || (event.packageName == "com.android.systemui" && !inShade)) return
        // A screen still settling from the last step sends this too. If the circled thing is still where it was, nobody tapped it.
        val step = stepToken
        handler.postDelayed({
            if (waitingFor !== goal || step != stepToken) return@postDelayed // the tap itself was reported, or a new step began
            val now = readScreen()
            if (flipped(goal, now) || now.any { it.label == goal.label }) return@postDelayed // a sliding page moves it, so only the name is compared
            tappedLabels += goal.label
            ink.clear(); waitingFor = null
            stepDone(goal)
        }, 700)
    }

    /** Dark mode redraws the whole page and swallows the tap: then the switch itself shows they did it. */
    private fun flipped(goal: Target, now: List<Target>): Boolean {
        if (!goal.toggle || now.none { it.toggle && it.label == goal.label && it.on != goal.on }) return false
        tappedLabels += goal.label
        ink.clear(); waitingFor = null
        stepDone(goal)
        return true
    }

    private fun stepDone(goal: Target) {
        lastTapped = goal
        val ask = question ?: return
        if (allAppsInView() && place == null && "search" in goal.label.lowercase()) { // they are typing the app's name now: go on once it opens
            openedFrom = rootInActiveWindow?.packageName?.toString()
            return lookAgainWhenItChanges()
        }
        if (!finishesTask(ask, goal, inShade)) return nextStep()
        if (!goal.toggle || inShade) return finishRun()
        // One UI's Wi-Fi row: the name opens its page, only the switch flips. Done only if the row is still here.
        val step = stepToken
        handler.postDelayed({
            if (question != ask || step != stepToken) return@postDelayed
            if (readScreen().any { it.label == goal.label && it.toggle }) finishRun() else nextStep()
        }, 600)
    }

    private val redraw = Runnable {
        val goal = waitingFor ?: return@Runnable
        val ask = question ?: return@Runnable
        val targets = rankTargets(readScreen(), ask)
        if (flipped(goal, targets)) return@Runnable
        // A row and the switch in it share a name: stay on the one that was circled.
        val same = targets.filter { it.label == goal.label }.let { all -> all.firstOrNull { it.right - it.left == goal.right - goal.left } ?: all.firstOrNull() }
        val plan = currentPlan
        if (same != null && plan != null) {
            waitingFor = same
            val moved = plan.copy(strokes = listOf(Stroke(if (plan.strokes.last().ink == Ink.ARROW) Ink.CIRCLE else plan.strokes.last().ink, same.id)))
            ink.show(moved, targets)
        } else { waitingFor = null; nextStep(replan = true) }
    }

    // ---- Reading the screen ----
    /** Everything tappable on screen, with a name. The model picks from this list and never guesses a position. */
    /**
     * The active window, plus other windows of the SAME app. Some tablets split one app in two (a menu on the
     * left, a page on the right) and only one half is "active". Other apps' windows (split screen) and Nib's own are left out.
     */
    private fun screenRoots(): List<AccessibilityNodeInfo> {
        val active = rootInActiveWindow ?: return emptyList()
        // Two-pane screens can be two apps (Settings' menu beside a stylus page). Only the same app, or the system Settings app when
        // the model runs on this phone or your own laptop, is read. With an internet cloud model, same app only.
        val sameAppOnly = settings.useCloud && !isLaptopUrl(settings.cloudUrl)
        val others = windows.orEmpty().filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { it.root }.filter { it.windowId != active.windowId && it.packageName != packageName && (it.packageName == active.packageName || (!sameAppOnly && it.packageName == "com.android.settings")) }
        return listOf(active) + others
    }

    private fun readScreen(roots: List<AccessibilityNodeInfo> = screenRoots(), nodes: MutableList<AccessibilityNodeInfo>? = null): List<Target> {
        val found = mutableListOf<Target>()
        // What someone has typed in a box is never read: a box is named by its hint.
        fun name(node: AccessibilityNodeInfo): String? {
            if (node.isPassword) return null
            if (node.isEditable) return node.hintText?.toString()?.takeIf { it.isNotBlank() } ?: "text box"
            return node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                ?: node.text?.toString()?.takeIf { it.isNotBlank() }
                ?: (0 until node.childCount).firstNotNullOfOrNull { i -> node.getChild(i)?.let(::name) }
        }
        // The rest of the text inside a button ("Mobile, Wi-Fi, hotspot"). Stays on the phone: only used to match.
        fun detail(node: AccessibilityNodeInfo, label: String): String {
            val parts = mutableListOf<String>()
            fun collect(n: AccessibilityNodeInfo) {
                if (n.isPassword || n.isEditable || parts.size >= 6) return
                listOfNotNull(n.text?.toString(), n.contentDescription?.toString())
                    .filter { it.isNotBlank() && it != label }.forEach { parts += it }
                for (i in 0 until n.childCount) n.getChild(i)?.let(::collect)
            }
            collect(node)
            return parts.joinToString(" ").take(200)
        }
        // A slider often has no name, or only its value ("Value, 1"): then it is called what its row says, not what the buttons in the row say.
        fun sliderName(slider: AccessibilityNodeInfo): String? {
            fun said(n: AccessibilityNodeInfo): String? =
                listOfNotNull(n.contentDescription, n.text).map { it.toString() }.firstOrNull { it.isNotBlank() && !justAValue.containsMatchIn(it) }
                    ?: (0 until n.childCount).firstNotNullOfOrNull { i -> n.getChild(i)?.takeIf { !it.isClickable && !it.isEditable }?.let(::said) }
            return generateSequence(slider) { it.parent }.take(5).firstNotNullOfOrNull(::said)
        }
        fun walk(node: AccessibilityNodeInfo) {
            val seen = node.isVisibleToUser
            if (!seen && node.className?.endsWith("SeekBar") != true) return // Android's newer sliders sit inside a part that calls itself hidden
            // Sliders (volume, brightness) are dragged, not clicked.
            val slider = seen && node.actionList.any { it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id }
            if (seen && (node.isClickable || slider) && !node.isPassword) (if (slider) sliderName(node) else name(node))?.let { label ->
                val r = Rect().also(node::getBoundsInScreen)
                val switch = switchIn(node)
                nodes?.add(node) // same order as the targets
                found += Target(found.size + 1, label.take(200), r.left, r.top, r.right, r.bottom, detail(node, label), switch != null, switch?.isChecked == true, slider)
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(::walk)
        }
        roots.forEach(::walk)
        return found
    }

    private val justAValue = Regex("(?i)^value\\b|^[\\d\\s.,%]+$")

    private fun switchIn(n: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        if (n.isCheckable) n else (0 until n.childCount).firstNotNullOfOrNull { i -> n.getChild(i)?.let(::switchIn) }

    /** Text and where it is. Password boxes are never read. Used for prices and the scam check. */
    private class Seen2(val text: String, val bounds: Rect)

    private fun readText(root: AccessibilityNodeInfo): List<Seen2> {
        val out = mutableListOf<Seen2>()
        fun walk(n: AccessibilityNodeInfo) {
            if (!n.isVisibleToUser) return
            if (!n.isPassword) {
                val t = listOfNotNull(n.text?.toString(), n.contentDescription?.toString()).firstOrNull { it.isNotBlank() }
                if (t != null && !n.isEditable) out += Seen2(t, Rect().also(n::getBoundsInScreen))
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let(::walk)
        }
        walk(root)
        return out
    }

    /** What boxes are called, including password boxes. Never what is typed in them. */
    private fun hints(root: AccessibilityNodeInfo): List<String> {
        val out = mutableListOf<String>()
        fun walk(n: AccessibilityNodeInfo) {
            n.hintText?.let { out += it.toString() }
            if (!n.isEditable && !n.isPassword) n.contentDescription?.let { out += it.toString() }
            for (i in 0 until n.childCount) n.getChild(i)?.let(::walk)
        }
        walk(root)
        return out
    }

    /** Code boxes on the page: bounds only. What is typed in them is never read. */
    private fun codeBoxes(root: AccessibilityNodeInfo): List<Target> {
        val out = mutableListOf<Target>()
        fun walk(n: AccessibilityNodeInfo) {
            if (!n.isVisibleToUser) return
            if (n.isEditable) { val r = Rect().also(n::getBoundsInScreen); out += Target(out.size + 1, "box", r.left, r.top, r.right, r.bottom) }
            for (i in 0 until n.childCount) n.getChild(i)?.let(::walk)
        }
        walk(root)
        return out
    }

    // ---- Deciding ----
    private fun checkPrice(text: String) {
        stopAll()
        val root = rootInActiveWindow
        val texts = root?.let(::readText).orEmpty()
        val seen = parseListing(texts.map { it.text }, prices)
        if (root == null || seen == null) {
            return say(getString(R.string.price_no_listing), null, Mood.NOT_SURE)
        }
        val digits = seen.price.toString()
        val priceNode = texts.firstOrNull { it.text.replace(",", "").contains(digits) }
        val target = priceNode?.let { Target(1, "price", it.bounds.left, it.bounds.top, it.bounds.right, it.bounds.bottom) }
        if (target != null) ink.show(Plan("", listOf(Stroke(Ink.CIRCLE, 1))), listOf(target))
        val v = compare(seen, prices, settings.cards)
        val mood = when (v.kind) {
            VerdictKind.NOT_SURE, VerdictKind.NO_PRICES -> Mood.NOT_SURE
            VerdictKind.FAIR -> Mood.DONE
            else -> Mood.WAITING
        }
        voice.say(v.title)
        val lines = buildList {
            if (v.sum.isNotBlank()) add(v.sum)
            if (v.seller.isNotBlank()) add(v.seller)
            if (v.reason.isNotBlank()) add(v.reason)
            if (v.savedOn.isNotBlank()) add(getString(R.string.price_saved_on, v.savedOn))
        }
        bubble.showSheet(v.title, lines, mood, getString(R.string.price_keep)) { stopAll() }
        if (v.kind == VerdictKind.SAME_CHEAPER || v.kind == VerdictKind.CHEAPER_WEAK_SELLER) {
            memory.add(Skill.CHECK_PRICE.sentence(""), Skill.CHECK_PRICE.key)
        }
    }

    // ---- Helping without being asked. Rules decide when to look; the AI on this phone or the home PC decides if it matters. Never the cloud. ----
    private val stuck by lazy { StuckWatch(resources.displayMetrics.heightPixels / 4) }
    private val notice by lazy { Notice(assets.open("notice.json").bufferedReader().use { it.readText() }) }
    private val manners by lazy { Manners(settings.datesOffered) }
    private val tip by lazy { Bubble(this) }
    private var tipShown: Tip? = null
    private var tipPage: Set<Int> = emptySet()
    private var later: Runnable? = null
    private var changedAt = 0L
    private var lookAgain = false
    private val lookCloserAgain: Runnable = Runnable { if (!handler.hasCallbacks(lookCloser)) lookCloser.run() }
    private var looking: Job? = null
    private var lookingAt = 0 // what the look in progress is about
    private var lookingLost = false // that look is about being lost, which goes on while they change pages
    private val looked = LinkedHashSet<Int>() // already asked about, so the same screen never costs a second question
    private val trail = ArrayDeque<String>() // names of the last few pages, in memory only

    private val lookIfStuck = Runnable {
        val root = rootInActiveWindow ?: return@Runnable
        if (!mayWatch(root.packageName)) return@Runnable
        val texts = readText(root).map { it.text }
        val marks = texts.map { it.hashCode() }.toSet()
        // They moved on. Someone who is lost keeps moving, so that offer only makes way for a code page.
        val left = if (tipShown?.kind == Moment.STUCK) mentionsSecret(texts.joinToString("\n")) else (marks intersect tipPage).size * 2 < tipPage.size
        if (tipShown != null && left) hideTip()
        val home = root.packageName.toString() == homePackage()
        val name = root.window?.title?.toString()?.takeIf { it.isNotBlank() } ?: texts.firstOrNull { it.length in 2..40 }.orEmpty()
        if (!home && name.isNotEmpty() && trail.lastOrNull() != name) { trail += name.take(40); if (trail.size > 8) trail.removeFirst() }
        if (stuck.sees(marks, SystemClock.elapsedRealtime(), home)) seemsStuck("hopping")
    }

    private fun mayWatch(pkg: CharSequence?) = settings.offerHelp && !isBusy() && !stop.isShowing &&
        pkg != null && pkg != packageName && pkg != "com.android.systemui"

    private fun watch(event: AccessibilityEvent) {
        if (!mayWatch(event.packageName)) return
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            // shortcut: old-style lists, and maybe Chrome, don't say how far they moved (-1) and are missed; compare fromIndex or scrollY if it matters.
            val dy = event.scrollDeltaY.takeIf { it != -1 } ?: 0
            if (stuck.scrolled(dy, SystemClock.elapsedRealtime())) seemsStuck("scrolling")
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) stuck.opened()
        if (!handler.hasCallbacks(lookIfStuck)) handler.postDelayed(lookIfStuck, 500) // at most twice a second
        // Look closer once the page has been still for a second. One that never settles (a video, a timer) is looked at after four.
        val now = SystemClock.elapsedRealtime()
        lookAgain = true
        if (changedAt == 0L) changedAt = now
        if (now - changedAt < 3_000 || !handler.hasCallbacks(lookCloser)) { handler.removeCallbacks(lookCloser); handler.postDelayed(lookCloser, 1_000) }
    }

    private val lookCloser: Runnable = Runnable {
        changedAt = 0
        // Now and then Android still hands over the page before, and a still page sends no more news. So look once more.
        if (lookAgain) { lookAgain = false; handler.postDelayed(lookCloserAgain, 1_500) }
        val root = rootInActiveWindow ?: return@Runnable
        val pkg = root.packageName?.toString() ?: return@Runnable
        if (!mayWatch(pkg) || isPrivateApp(pkg) || pkg == homePackage()) return@Runnable
        val app = appName(pkg)
        val texts = readText(root).map { it.text }
        val page = pageText(texts, app)
        val found = notice.possible(app, page).filterNot { it.key == Moment.ACCESS && cameWithPhone(askingApp(it.value)) }
        val about = found.hashCode()
        if (getSystemService(android.net.ConnectivityManager::class.java).activeNetwork == null && saysOffline(found[Moment.ERROR].orEmpty()))
            return@Runnable checkFix(Tip(Moment.ERROR, "wifi", "ERROR:wifi"))?.let { offer(it, page) } ?: Unit
        if (lookingLost) return@Runnable
        if (found.isEmpty() || about in looked) { if (about != lookingAt) stopLooking(); return@Runnable }
        look(found, about, root, app, page)
    }

    private fun cameWithPhone(name: String) = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .any { it.activityInfo.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0 && it.loadLabel(packageManager).toString().equals(name, ignoreCase = true) }

    private fun stopLooking() { looking?.cancel(); looking = null; lookingAt = 0; lookingLost = false }

    private fun appName(pkg: String): String = if (pkg.endsWith("permissioncontroller")) "Permission" else runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault("an app")

    /** A chat's news is at the bottom, any other page's at the top. */
    private fun pageText(texts: List<String>, app: String): String =
        texts.joinToString("\n") { it.replace(Regex("\\s+"), " ").take(400) }.let { if (notice.isChat(app)) it.takeLast(3000) else it.take(3000) }

    /** The AI that may see a screen nobody asked about: the home PC, or this phone's own. Null: neither is there, or the page has a box for a code. */
    private fun watcher(root: AccessibilityNodeInfo): Brain? = when {
        pc != null -> pc.takeIf { !mentionsSecret(hints(root).joinToString("\n")) }
        modelInstalled() && phoneModelFits() -> local
        else -> null
    }

    private fun look(found: Map<Moment, List<String>>, about: Int, root: AccessibilityNodeInfo, app: String, page: String, lost: String = "") {
        if (about == lookingAt) return
        stopLooking()
        val ai = watcher(root) ?: return if (lost.isEmpty()) Unit else offerToListen()
        lookingAt = about; lookingLost = lost.isNotEmpty()
        looking = scope.launch {
            for ((kind, lines) in found) {
                val start = SystemClock.elapsedRealtime()
                val now = java.time.LocalDateTime.now()
                val reply = runCatching { ai.decide(notice.prompt(kind, app, if (ai === pc) hideCodes(page) else page, lost, now) /* a code never leaves the phone, not even to the PC */, notice.schema(kind)) }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; Log.w(TAG, "Couldn't look closer: ${it.javaClass.simpleName}" + if (debuggable) " ${it.message}" else "") }.getOrNull()
                if (reply == null) { lookingAt = 0; lookingLost = false; if (lost.isNotEmpty()) offerToListen(); return@launch }
                val seen = notice.read(kind, reply, page, lines, now)?.let(::checkFix)
                // The reply quotes the screen, so it is only logged by debug builds.
                if (debuggable) Log.d(TAG, "Looked for $kind in $app, ${SystemClock.elapsedRealtime() - start} ms: ${seen?.what ?: "nothing"} | $reply")
                if (seen != null) { done(about); return@launch offer(seen, page.takeIf { lost.isEmpty() }) }
            }
            done(about)
            if (lost.isNotEmpty()) offerToListen()
        }
    }

    private fun done(about: Int) { lookingAt = 0; lookingLost = false; looked += about; if (looked.size > 200) looked.remove(looked.first()) }

    private fun checkFix(t: Tip): Tip? {
        if (t.kind != Moment.ERROR && t.kind != Moment.STUCK) return t
        fun on(name: String) = android.provider.Settings.Global.getInt(contentResolver, name, 0) != 0
        val real = realFix(t.what, airplane = on(android.provider.Settings.Global.AIRPLANE_MODE_ON), wifi = on(android.provider.Settings.Global.WIFI_ON),
            location = getSystemService(android.location.LocationManager::class.java).isLocationEnabled)
        return if (t.kind == Moment.STUCK) t else real?.let { t.copy(what = it, key = "${t.kind}:$it") }
    }

    private fun seemsStuck(why: String) {
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        val page = pageText(readText(root).map { it.text }, "")
        val secret = mentionsSecret(page + "\n" + hints(root).joinToString("\n"))
        if (debuggable) Log.d(TAG, "Seems stuck: $why" + if (secret) ", but this page asks for a code" else "")
        if (secret || isPrivateApp(pkg)) return
        val lost = trail.joinToString(" > ")
        // Only in Settings can the pages say what they are after. Anywhere else, just offer to listen.
        if (pkg == "com.android.settings" && trail.size > 2) look(mapOf(Moment.STUCK to listOf(lost)), "stuck $lost".hashCode(), root, appName(pkg), page, lost)
        else offerToListen()
    }

    private fun offerToListen() = offer(Tip(Moment.STUCK, "listen", "STUCK:listen"), null)

    /** One quiet line at the top. It goes by itself, and nothing happens unless they tap the button. */
    private fun offer(t: Tip, page: String?) {
        val now = SystemClock.elapsedRealtime()
        manners.forget(now)
        val root = rootInActiveWindow ?: return
        later?.let(handler::removeCallbacks); later = null
        if (!mayWatch(root.packageName)) return
        val wait = manners.wait(t, now) ?: return
        val texts = readText(root).map { it.text }
        // The AI took a moment: is this still the page it was about?
        if (page != null) { val then = page.lines().toSet(); if (texts.count { it.replace(Regex("\\s+"), " ").take(400) in then } * 2 < texts.size) return }
        // Another bubble was up a moment ago. If they are still on this page when it is this one's turn, it shows then.
        if (wait > 0) { later = Runnable { offer(t, page) }.also { handler.postDelayed(it, wait + 50) }; return }
        hideTip()
        manners.shown(t, now)
        if (t.day != null) settings.datesOffered += t.key
        tipShown = t; tipPage = texts.map { it.hashCode() }.toSet()
        val danger = t.kind == Moment.RISK || t.kind == Moment.ACCESS
        val line = tipLine(t)
        if (debuggable) Log.d(TAG, "Offered: $line")
        tip.show(line, null, if (danger) Mood.DANGER else Mood.WAITING, high = true, actionLabel = text(when {
            danger -> R.string.tip_what_now
            t.kind == Moment.NEXT -> if (t.alarm) R.string.tip_set_alarm else R.string.tip_add
            t.what == "listen" -> R.string.tip_tell
            else -> R.string.tip_show_me
        }), onAction = { hideTip(); manners.welcomed(t); accept(t, root.packageName?.toString().orEmpty()) }, onClose = { hideTip(); manners.wavedAway(t, SystemClock.elapsedRealtime()) })
        handler.postDelayed(tipTimeout, if (danger) 40_000 else 20_000)
    }

    private fun tipLine(t: Tip): String = when (t.kind) {
        Moment.ACCESS -> text(R.string.tip_access)
        Moment.RISK -> text(when (t.what) {
            "money" -> R.string.tip_risk_money; "code" -> R.string.tip_risk_code; "link" -> R.string.tip_risk_link; "call" -> R.string.tip_risk_call
            "app" -> R.string.tip_risk_app; "prize" -> R.string.tip_risk_prize; else -> R.string.tip_risk_virus
        })
        Moment.NEXT -> text(if (t.alarm) R.string.tip_alarm else R.string.tip_calendar, t.title.ifBlank { text(R.string.tip_reminder) }, whenText(t))
        Moment.ERROR -> text(R.string.tip_error, pageName(t.what))
        Moment.STUCK -> if (t.what == "listen") text(R.string.offer_help) else text(R.string.tip_stuck, pageName(t.what))
    }

    private fun pageName(page: String): String = resources.getStringArray(R.array.tip_pages)[FIXES.indexOf(page)].let { name ->
        if (settings.hindi) createConfigurationContext(android.content.res.Configuration(resources.configuration).apply { setLocale(Locale("hi", "IN")) }).resources.getStringArray(R.array.tip_pages)[FIXES.indexOf(page)] else name
    }

    private fun whenText(t: Tip): String {
        val lang = if (settings.hindi) Locale("hi", "IN") else Locale.ENGLISH
        val day = when (t.day) {
            java.time.LocalDate.now() -> text(R.string.tip_today)
            java.time.LocalDate.now().plusDays(1) -> text(R.string.tip_tomorrow)
            else -> t.day!!.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", lang))
        }
        return t.time?.let { day + ", " + it.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", lang)) } ?: day
    }

    private val tipTimeout = Runnable { hideTip() }

    private fun hideTip() {
        handler.removeCallbacks(tipTimeout)
        if (tipShown != null) tip.hide()
        tipShown = null; tipPage = emptySet()
    }

    /** They said yes. */
    private fun accept(t: Tip, pkg: String) {
        if (debuggable) Log.d(TAG, "Accepted: ${t.kind} ${t.what}")
        when (t.kind) {
            Moment.ACCESS -> say(text(R.string.tip_access_do), null, Mood.WAITING)
            Moment.RISK -> {
                val advice = text(when (t.what) { "link", "virus" -> R.string.tip_risk_do_link; "app" -> R.string.tip_risk_do_app; else -> R.string.tip_risk_do })
                voice.say(advice)
                if (settings.hasTrusted) bubble.show(advice, null, Mood.DANGER, text(R.string.tip_call, settings.trustedLabel), { stopAll(); callTrusted() }, onClose = ::stopAll)
                else bubble.show(advice, null, Mood.DANGER, onClose = ::stopAll)
            }
            Moment.NEXT -> if (t.alarm) setAlarm(t) else addToCalendar(t)
            else -> if (t.what == "listen") listen() else goAndFix(t.what, pkg)
        }
    }

    private fun setAlarm(t: Tip) {
        val ok = runCatching { startActivity(Intent(android.provider.AlarmClock.ACTION_SET_ALARM).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(android.provider.AlarmClock.EXTRA_HOUR, t.time!!.hour).putExtra(android.provider.AlarmClock.EXTRA_MINUTES, t.time.minute)
            .putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, t.title).putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)) }.isSuccess
        say(if (ok) text(R.string.tip_alarm_done, whenText(t)) else text(R.string.tip_no_app), null, if (ok) Mood.DONE else Mood.NOT_SURE)
        endRun()
    }

    /** Opens the calendar with everything filled in. They press Save, so nothing goes in unseen. */
    private fun addToCalendar(t: Tip) {
        val zone = java.time.ZoneId.systemDefault()
        // An all-day event is stored at midnight UTC, whatever the time zone.
        val start = (if (t.time != null) t.day!!.atTime(t.time).atZone(zone) else t.day!!.atStartOfDay(java.time.ZoneOffset.UTC)).toInstant().toEpochMilli()
        val ok = runCatching { startActivity(Intent(Intent.ACTION_INSERT, android.provider.CalendarContract.Events.CONTENT_URI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(android.provider.CalendarContract.Events.TITLE, t.title).putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, start + 3_600_000).putExtra(android.provider.CalendarContract.EXTRA_EVENT_ALL_DAY, t.time == null)) }.isSuccess
        say(text(if (ok) R.string.tip_calendar_done else R.string.tip_no_app), null, if (ok) Mood.WAITING else Mood.NOT_SURE)
        endRun()
    }

    /** Opens the settings page that fixes it, then circles the switch if there is one thing to press. */
    fun goAndFix(page: String, pkg: String) {
        PLACES.firstOrNull { it.fix == page }?.let { p ->
            begin(if (page == "airplane mode") "turn off $page" else page)
            place = p; placeAsked = true
            return openPlace()
        }
        val open = Intent(when (page) {
            "sound" -> "android.settings.SOUND_SETTINGS"
            "display" -> "android.settings.DISPLAY_SETTINGS"
            "app permissions" -> "android.settings.APPLICATION_DETAILS_SETTINGS"
            else -> "android.settings.SECURITY_SETTINGS"
        }).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (page == "app permissions") data = Uri.fromParts("package", pkg, null) }
        runCatching { startActivity(open) }.recoverCatching { startActivity(Intent(TOP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        if (page == "app permissions") handler.postDelayed({ if (question == null) { begin("permissions"); placeAsked = true; nextStep() } }, 1_500) // let the page open
        else { say(text(R.string.tip_here, pageName(page)), null, Mood.WAITING); endRun() }
    }

    // ---- In danger ----
    private fun trackWindow(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: ""
        if (pkg == "com.android.systemui") return
        val key = "$pkg|$cls"
        if (key == currentKey) return
        if (isMessaging(currentKey)) leftMessagingAt = System.currentTimeMillis()
        currentKey = key
        if (allowedKey != key) allowedKey = null // "continue" covers this visit only, not the next time
        // Leaving the page by Home, Back to another app, or a call closes the red panel.
        if (stop.isShowing && stopKey != null && !key.startsWith(stopKey!!.substringBefore('|'))) { stop.hide(); stopKey = null }
        lastGuardHash = 0
        // A still page may never send a "content changed": look once it has settled.
        handler.removeCallbacks(guardAgain); handler.postDelayed(guardAgain, 700)
    }

    private val guardAgain = Runnable { watchPage() }

    private fun isMessaging(key: String): Boolean {
        val pkg = key.substringBefore('|'); val cls = key.substringAfter('|')
        return pkg in MESSAGING || cls.endsWith("DemoMessagesActivity")
    }

    private fun watchPage() {
        val now = System.currentTimeMillis()
        if (now - lastGuardAt < 150 || stop.isShowing) return // at most every 150 ms
        lastGuardAt = now
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg in SKIP_GUARD) return
        if (allowedKey == currentKey) return // she chose to continue on this page
        // Box hints too: a code box often says "Enter OTP" only as its hint, which the page text doesn't include.
        val texts = (readText(root).map { it.text } + hints(root)).joinToString("\n")
        val hash = texts.hashCode()
        if (hash == lastGuardHash) return
        lastGuardHash = hash
        val cameFromMessage = !isMessaging(currentKey) && now - leftMessagingAt < 60_000
        val address = root.findAccessibilityNodeInfosByViewId("com.android.chrome:id/url_bar").firstOrNull()?.text?.toString()
        val known = isKnownSite(address, settings.savedSites)
        if (looksLikeScam(texts, cameFromMessage, known)) showStop(root, texts, cameFromMessage)
    }

    private fun showStop(root: AccessibilityNodeInfo, texts: String, cameFromMessage: Boolean) {
        stopAll()
        stopKey = currentKey
        val reason = when (scamReason(texts, cameFromMessage)) {
            ScamReason.RUSHING -> getString(R.string.stop_reason_rushing)
            ScamReason.FROM_MESSAGE -> getString(R.string.stop_reason_message)
        }
        buzz()
        val finger = BiometricActivity.available(this)
        stop.show(reason, settings.trustedLabel, settings.hasTrusted, finger, codeBoxes(root), StopPanel.Actions(
            onCall = ::callTrusted,
            onLeave = ::leaveStop,
            onContinue = {
                if (finger) startActivity(Intent(this, BiometricActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                else onFingerprint(true) // no fingerprint set up: the 5-second hold already happened
            },
            onRealBank = {
                // Saving a site needs the fingerprint too, so a scammer can't whitelist their own page.
                if (finger) { pendingSave = true; startActivity(Intent(this, BiometricActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                else android.widget.Toast.makeText(this, R.string.stop_need_finger, android.widget.Toast.LENGTH_LONG).show()
            },
        ))
        textTrusted(getString(R.string.text_leo_paused, owner()))
    }

    private var pendingSave = false

    fun onFingerprint(ok: Boolean) {
        if (!ok) { pendingSave = false; return }
        if (pendingSave) {
            pendingSave = false
            val root = rootInActiveWindow
            val address = root?.findAccessibilityNodeInfosByViewId("com.android.chrome:id/url_bar")?.firstOrNull()?.text?.toString()
            host(address)?.let { settings.savedSites = settings.savedSites + it }
        }
        allowedKey = stopKey ?: currentKey // don't ask again on this page
        stop.hide(); stopKey = null
    }

    private fun host(address: String?): String? = runCatching {
        val a = address?.trim().orEmpty()
        java.net.URI(if (a.contains("://")) a else "https://$a").host?.lowercase()
    }.getOrNull()

    private fun leaveStop() {
        if (!stop.isShowing) return
        stop.hide(); stopKey = null
        performGlobalAction(GLOBAL_ACTION_HOME)
        memory.add(Skill.LEFT_SCAM.sentence(""), Skill.LEFT_SCAM.key)
        textTrusted(getString(R.string.text_leo_left, owner()))
    }

    private fun owner() = settings.ownerName.ifBlank { getString(R.string.phone_word) }

    /** Opens the dialler with the number filled in. Needs no permission, and Nib never dials by itself. */
    private fun callTrusted() {
        val n = settings.trustedPhone
        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${if (n.isBlank()) "" else n}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Only if she switched it on. The text never holds page content, a code or a bank name. */
    private fun textTrusted(body: String) {
        if (!settings.textThem || !settings.hasTrusted) return
        if (checkSelfPermission(android.Manifest.permission.SEND_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        runCatching { (if (android.os.Build.VERSION.SDK_INT >= 31) getSystemService(SmsManager::class.java) else @Suppress("DEPRECATION") SmsManager.getDefault()).sendTextMessage(settings.trustedPhone, null, body, null, null) }
            .onFailure { Log.e(TAG, "Text failed", it) }
    }

    private fun buzz() {
        // One strong, long buzz. Danger only.
        val v = getSystemService(Vibrator::class.java)
        v?.vibrate(VibrationEffect.createOneShot(900, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    // ---- Floating ask button (for phones where the volume key doesn't reach Nib) ----
    fun refreshFloating() {
        val wm = getSystemService(WindowManager::class.java)
        floating?.let { runCatching { wm.removeView(it) } }; floating = null
        if (!settings.floatingButton) return
        val b = TextView(this).apply {
            text = "?"; style(26f, 800, Color.WHITE, head = true); gravity = Gravity.CENTER
            background = rounded(Palette.BLUE, 28); contentDescription = "Ask Nib"
            setOnClickListener { listen() }
        }
        val lp = overlayParams(dp(56), dp(56), touchable = true).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL; x = dp(8) }
        wm.addView(b, lp)
        floating = b
    }

    override fun onInterrupt() = stopAll()

    override fun onDestroy() {
        instance = null
        scope.cancel()
        hideTip()
        if (::ink.isInitialized) runCatching { getSystemService(WindowManager::class.java).removeView(ink) }
        floating?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        if (::bubble.isInitialized) bubble.hide()
        if (::stop.isInitialized) stop.hide()
        if (::voice.isInitialized) voice.close()
        if (::local.isInitialized) local.close()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "Nib"
        @Volatile var instance: NibService? = null
        private val MESSAGING = setOf(
            "com.whatsapp", "com.google.android.apps.messaging", "com.samsung.android.messaging",
            "org.telegram.messenger", "com.android.mms", "com.facebook.orca",
        )
        private val SKIP_GUARD = setOf("com.android.systemui", "com.android.settings")
    }
}
