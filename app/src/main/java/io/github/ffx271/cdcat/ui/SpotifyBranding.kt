package io.github.ffx271.cdcat.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.ffx271.cdcat.data.SpotifyCandidate

private const val SPOTIFY_PACKAGE = "com.spotify.music"

/**
 * Official Spotify logo, downloaded from Spotify's design guidelines at build time (see the CI workflow)
 * into res/drawable-nodpi as spotify_logo_black.png / spotify_logo_white.png. Returns 0 if absent.
 */
@SuppressLint("DiscouragedApi")
private fun logoRes(context: Context, dark: Boolean): Int {
    val name = if (dark) "spotify_logo_white" else "spotify_logo_black"
    return context.resources.getIdentifier(name, "drawable", context.packageName)
}

/**
 * Attribution required wherever Spotify artwork or metadata is shown: the full Spotify logo,
 * black on light backgrounds and white on dark, at least 70px wide, with clear space around it.
 */
@Composable
fun SpotifyAttribution(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val res = remember(dark) { logoRes(context, dark) }
    Row(modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("From ", style = MaterialTheme.typography.labelLarge)
        if (res != 0) {
            Image(
                painter = painterResource(res),
                contentDescription = "Spotify",
                contentScale = ContentScale.Fit,
                // Full logo at 24dp high is ~80dp wide: above the 70px minimum.
                modifier = Modifier.height(24.dp).padding(start = 4.dp),
            )
        } else {
            Text("Spotify", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

private fun spotifyInstalled(context: Context): Boolean = try {
    context.packageManager.getPackageInfo(SPOTIFY_PACKAGE, 0)
    true
} catch (e: PackageManager.NameNotFoundException) {
    false
}

/** Link back to Spotify, worded as the design guidelines require. */
@Composable
fun SpotifyLinkButton(album: SpotifyCandidate) {
    val context = LocalContext.current
    val installed = remember { spotifyInstalled(context) }
    TextButton(
        onClick = {
            if (installed) {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(album.webUrl)))
            } else {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SPOTIFY_PACKAGE")))
                } catch (e: ActivityNotFoundException) {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$SPOTIFY_PACKAGE")),
                    )
                }
            }
        },
    ) {
        Text(if (installed) "OPEN SPOTIFY" else "GET SPOTIFY FREE", fontWeight = FontWeight.Bold)
    }
}
