package com.nuvio.tv.radio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R

/**
 * Now Playing's panel for a radio station, in place of Lyrics, Up Next and Info: the station, what's on
 * air, its country, genres, stream quality and website. Laid out like Now Playing's own Info panel.
 */
@Composable
internal fun RadioNowPlayingInfo(song: Song?, modifier: Modifier = Modifier) {
    // Played stations are in Recently Played, so the station is always found there (read so it updates).
    val recents by RadioLibrary.recents.collectAsState()
    val onAir by RadioSongLike.onAir.collectAsState()
    val id = song?.videoId?.removePrefix(RadioStation.ID_PREFIX)
    val station = id?.let { recents.firstOrNull { s -> s.id == it } ?: RadioLibrary.find(it) }
    val dash = "\u2014"
    val quality = listOfNotNull(
        station?.codec?.takeIf { it.isNotBlank() },
        station?.bitrate?.takeIf { it > 0 }?.let { "$it kbps" }
    ).joinToString(" \u00b7 ")
    val fields = listOf(
        stringResource(R.string.radio_info_station) to (station?.name ?: song?.title ?: dash),
        stringResource(R.string.radio_info_on_air) to (onAir?.takeIf { it.songId == song?.videoId }?.text ?: dash),
        stringResource(R.string.radio_info_country) to (station?.let { s ->
            "${flag(s.countryCode)} ${s.country}".trim()
        }?.ifBlank { null } ?: dash),
        stringResource(R.string.radio_info_genres) to (station?.tags?.take(4)?.joinToString(", ")?.ifBlank { null } ?: dash),
        stringResource(R.string.radio_info_quality) to quality.ifBlank { dash },
        stringResource(R.string.radio_info_website) to (station?.homepage?.substringAfter("://")?.substringBefore('/')?.removePrefix("www.")
            ?.ifBlank { null } ?: dash)
    )
    Column(modifier.fillMaxSize().padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        fields.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                pair.forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = label.uppercase(),
                            color = Color.White.copy(alpha = 0.38f),
                            fontSize = 8.sp,
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = value,
                            color = Color.White.copy(alpha = 0.82f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
