package com.hush.nib

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class NibService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var ink: InkView
    private lateinit var brain: Brain

    private var question: String? = null
    private var waitingFor: Target? = null
    private var stepsLeft = 0

    override fun onServiceConnected() {
        brain = Brain(this)
        ink = InkView(this)
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        getSystemService(WindowManager::class.java).addView(
            ink,
            WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags,
                PixelFormat.TRANSLUCENT,
            ),
        )
        scope.launch { runCatching { brain.warmUp() }.onFailure { Log.e(TAG, "Model didn't load", it) } }
    }

    // ---- Hold volume-down to ask. A short press still lowers the volume. ----
    private var held = false
    private val onHold = Runnable { held = true; listen() }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                held = false
                handler.postDelayed(onHold, 400)
            }
            KeyEvent.ACTION_UP -> {
                handler.removeCallbacks(onHold)
                if (!held) getSystemService(AudioManager::class.java)
                    .adjustVolume(AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            }
        }
        return true
    }

    private fun listen() {
        // A fixed question for now, so everything else can be tested. Swap in speech here.
        start("How do I send this photo to Leo?")
    }

    // ---- Look, draw, wait for the tap, look again. ----
    fun start(text: String) {
        question = text
        stepsLeft = 6
        nextStep()
    }

    private fun nextStep() {
        val ask = question ?: return
        if (stepsLeft-- <= 0) return stop()
        scope.launch {
            val targets = readScreen()
            val reply = runCatching { brain.ask(askPrompt(ask, targets)) }
                .onFailure { Log.e(TAG, "Model failed", it) }.getOrNull()
            val plan = reply?.let { parsePlan(it, targets) }
            if (plan == null || plan.strokes.isEmpty()) return@launch stop()
            ink.show(plan, targets)
            waitingFor = targets.first { it.id == plan.strokes.last().target }
        }
    }

    private fun stop() {
        question = null
        waitingFor = null
        ink.clear()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val goal = waitingFor ?: return
        if (event.eventType != AccessibilityEvent.TYPE_VIEW_CLICKED) return
        val tapped = Rect().also { event.source?.getBoundsInScreen(it) ?: return }
        if (!tapped.contains((goal.left + goal.right) / 2, (goal.top + goal.bottom) / 2)) return
        waitingFor = null
        ink.clear()
        handler.postDelayed(::nextStep, 700) // let the next screen settle
    }

    /** Everything tappable on screen, with a name. The model picks from this list and never guesses a position. */
    private fun readScreen(): List<Target> {
        val found = mutableListOf<Target>()
        fun name(node: AccessibilityNodeInfo): String? =
            node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                ?: node.text?.toString()?.takeIf { it.isNotBlank() }
                ?: (0 until node.childCount).firstNotNullOfOrNull { i -> node.getChild(i)?.let(::name) }
        fun walk(node: AccessibilityNodeInfo) {
            if (!node.isVisibleToUser) return
            if (node.isClickable && !node.isPassword) name(node)?.let { label ->
                val r = Rect().also(node::getBoundsInScreen)
                found += Target(found.size + 1, label.take(40), r.left, r.top, r.right, r.bottom)
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(::walk)
        }
        rootInActiveWindow?.let(::walk)
        return found.take(60)
    }

    override fun onInterrupt() = stop()

    override fun onDestroy() {
        scope.cancel()
        if (::ink.isInitialized) getSystemService(WindowManager::class.java).removeView(ink)
        if (::brain.isInitialized) brain.close()
        super.onDestroy()
    }

    private companion object { const val TAG = "Nib" }
}
