package com.hush.nib

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.view.View
import android.widget.TextView

/**
 * Opens Android's accessibility list with Nib's row picked out. Android never lets an app
 * switch itself on, so this is the shortest way there: one tap on Nib, one on the switch.
 */
fun Activity.openNibSwitch() {
    val me = ComponentName(this, NibService::class.java).flattenToString()
    val args = Bundle().apply { putString(":settings:fragment_args_key", me) }
    startActivity(
        Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS)
            .putExtra(":settings:fragment_args_key", me)
            .putExtra(":settings:show_fragment_args", args)
    )
}

/** Where "Allow restricted settings" lives, for when the switch is grey. */
fun Context.openAppInfo() =
    startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

/** What happens on the phone once Nib is set up, in the order you meet it. */
class GuideActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Settings(this).guideSeen = true

        fun step(n: Int, title: Int, body: Int): View = card(
            TextView(this).apply { text = "$n. ${getString(title)}"; style(20f, 700, head = true) },
            bodyText(getString(body), grey = true),
        )
        fun moment(title: Int, body: Int): View = card(
            TextView(this).apply { text = getString(title); style(20f, 700, head = true) },
            bodyText(getString(body), grey = true),
        )

        setContentView(backScreen(column(
            titleText(getString(R.string.guide_title)),
            bodyText(getString(R.string.guide_intro)),
            step(1, R.string.guide_1_title, R.string.guide_1),
            step(2, R.string.guide_2_title, R.string.guide_2),
            step(3, R.string.guide_3_title, R.string.guide_3),
            step(4, R.string.guide_4_title, R.string.guide_4),
            headText(getString(R.string.guide_other)),
            moment(R.string.guide_price_title, R.string.guide_price),
            moment(R.string.guide_scam_title, R.string.guide_scam),
            moment(R.string.guide_paper_title, R.string.guide_paper),
            moment(R.string.guide_trouble_title, R.string.guide_trouble),
            bigButton(getString(R.string.guide_got_it)) { finish() },
        )))
    }
}
