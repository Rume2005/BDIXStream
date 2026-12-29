package com.bdixstream.app.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/**
 * Launches an external Android video player (VLC, MX Player, Nova Video Player, etc.)
 * as an optional companion to the built-in Media3 ExoPlayer.
 */
object ExternalPlayerLauncher {

    fun openExternal(
        context: Context,
        streamUrl: String,
        title: String,
        subtitleUrl: String? = null
    ) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(streamUrl), "video/*")
                putExtra("title", title)
                putExtra(Intent.EXTRA_TITLE, title)
                if (!subtitleUrl.isNullOrBlank()) {
                    putExtra("subs", arrayOf(Uri.parse(subtitleUrl)))
                    putExtra("subtitles_location", subtitleUrl)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "Play \"$title\" with...")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        }.onFailure {
            Toast.makeText(
                context,
                "No external video player found (install VLC or MX Player)",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}
