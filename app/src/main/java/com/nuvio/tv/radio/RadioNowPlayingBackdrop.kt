package com.nuvio.tv.radio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import com.music.bitchord.data.model.Song
import com.nuvio.tv.music.MusicPalette

/** Now Playing's background for the station [song]: the same glow and notes as on Home ([RadioGlow]), darker at the bottom. */
@Composable
internal fun RadioNowPlayingBackdrop(song: Song) {
    val context = LocalContext.current
    remember(context) { RadioGlow.init(context) }
    val glows by RadioGlow.glows.collectAsState()
    val id = song.videoId.removePrefix(RadioStation.ID_PREFIX)
    LaunchedEffect(id) {
        RadioGlow.glowOf(RadioStation(id, song.title, song.localUri.orEmpty(), song.thumbnailUrl), song.thumbnailUrl.orEmpty())
    }
    AsyncImage(model = glows[id], contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MusicPalette.background.copy(alpha = 0.05f),
                        MusicPalette.background.copy(alpha = 0.35f),
                        MusicPalette.background.copy(alpha = 0.9f)
                    )
                )
            )
    )
}
