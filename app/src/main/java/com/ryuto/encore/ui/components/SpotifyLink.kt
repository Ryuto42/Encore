package com.ryuto.encore.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri

fun openInSpotify(context: Context, spotifyUri: String, webUrl: String) {
    val intent = Intent(Intent.ACTION_VIEW, spotifyUri.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, webUrl.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

fun openSpotifySearch(context: Context, query: String) = openInSpotify(
    context,
    spotifyUri = "spotify:search:${Uri.encode(query)}",
    webUrl = "https://open.spotify.com/search/${Uri.encode(query)}",
)
