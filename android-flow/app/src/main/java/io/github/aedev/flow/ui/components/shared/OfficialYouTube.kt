package io.github.aedev.flow.ui.components.shared

import android.app.UiModeManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.widget.Toast
import io.github.aedev.flow.R

internal fun openOfficialYouTube(context: Context) {
    val isTv = context.getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    val target = if (isTv) "com.google.android.youtube.tv" else "com.google.android.youtube"
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/"))
    for (packageName in listOf(target, null)) {
        try {
            context.startActivity(intent.setPackage(packageName))
            return
        } catch (_: ActivityNotFoundException) {
            // Some TVs have no official client or browser installed.
        }
    }
    Toast.makeText(context, R.string.yuns_youtube_unavailable, Toast.LENGTH_SHORT).show()
}
