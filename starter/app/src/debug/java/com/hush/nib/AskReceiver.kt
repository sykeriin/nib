package com.hush.nib

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Debug builds only: type a question instead of saying it, for emulators with no microphone.
 *   adb shell am broadcast -n com.hush.nib/.AskReceiver --es q "how do I send this photo"
 * It hands the words to Nib exactly where the speech screen would.
 * Or start listening exactly as holding volume-down does (adb can't send a real hold):
 *   adb shell am broadcast -n com.hush.nib/.AskReceiver --ez listen true
 */
class AskReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val q = intent.getStringExtra("q")?.trim().orEmpty()
        val nib = NibService.instance
        when {
            intent.getBooleanExtra("listen", false) && nib != null -> { Log.i("Nib", "AskReceiver: listening"); nib.listen() }
            q == "!stop" -> nib?.stopAll() // debug only: end any run in progress
            q.isEmpty() -> Log.w("Nib", "AskReceiver: no question (use --es q \"...\")")
            nib == null -> Log.w("Nib", "AskReceiver: Nib's accessibility service is off")
            else -> { Log.i("Nib", "AskReceiver: asking \"$q\""); nib.onQuestion(q) }
        }
    }
}
