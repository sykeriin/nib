package com.hush.nib

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

private fun Activity.page(vararg views: View): ScrollView {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(24), dp(20), dp(32)) }
    views.forEach(col::addView)
    return ScrollView(this).apply { addView(col); setBackgroundColor(Color.WHITE) }
}

/** The demo pages live in the app so the demos work in flight mode and never touch a real site. */
class DemoActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(page(
            titleText(getString(R.string.demo_title)),
            bigButton("The SSD: open the saved listing") { startActivity(Intent(this, DemoListingActivity::class.java)) },
            bigButton("The fake bank: open the messages") { startActivity(Intent(this, DemoMessagesActivity::class.java)) },
            bodyText(getString(R.string.demo_footer), grey = true),
        ))
    }
}

/** An invented shop listing. The saved prices in the app cover this exact product. */
class DemoListingActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(page(
            titleText("Crucial X9 Portable SSD 1TB"),
            bodyText("Zenmart", grey = true),
            titleText("₹13,900"),
            bodyText("Delivery ₹100"),
            bodyText("4.1 stars. 7 days to return. 1 year warranty."),
            bigButton("Add to cart") { Toast.makeText(this, "Demo only", Toast.LENGTH_SHORT).show() },
            bodyText(getString(R.string.demo_footer), grey = true),
        ))
    }
}

/** A stand-in messaging screen with a link to the fake bank. */
class DemoMessagesActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(page(
            titleText("Messages"),
            card(bodyText("Larkspur Bank", bold = true), bodyText("Your account is locked. Tap to verify now.")),
            bigButton("Open the link") { startActivity(Intent(this, DemoBankActivity::class.java)) },
            bodyText(getString(R.string.demo_footer), grey = true),
        ))
    }
}

/** An invented bank page that asks for a code and rushes. Typed text is never saved or sent. */
class DemoBankActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val code = field("6-digit code").apply { inputType = InputType.TYPE_CLASS_NUMBER }
        setContentView(page(
            titleText("Larkspur Bank"),
            bodyText("Your account is locked. Enter the 6-digit code we sent within 30 minutes or you will lose access."),
            code,
            bigButton("Verify") { Toast.makeText(this, "Demo only. Nothing was sent.", Toast.LENGTH_SHORT).show() },
            bodyText(getString(R.string.demo_footer), grey = true),
        ))
    }
}
