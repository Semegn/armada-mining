package com.armadamining.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

/** Opens a map or web link in the phone's map app or browser. Anything that isn't such a link does nothing. */
fun openLink(context: Context, link: String) {
    val uri = link.trim().toUri()
    if (uri.scheme?.lowercase() !in listOf("https", "http", "geo")) return
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
    }
}
