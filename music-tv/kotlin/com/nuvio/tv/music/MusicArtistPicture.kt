package com.nuvio.tv.music

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.radio.RadioOnAirArt
import com.nuvio.tv.radio.RadioSongLike
import com.nuvio.tv.radio.RadioStation

/** What Now Playing's Artist Picture shows: [link] is the drawn picture, null while [searching] or when there is none. */
internal class ArtistPicture(val link: String?, val searching: Boolean)

/**
 * The picture Home shows behind [song]'s card ([MusicBackdrop]): its artist (for a station, the artist on air), or the
 * cover when the artist has none. Only looked up while [wanted]. The last one stays until the next is ready.
 */
@Composable
internal fun rememberArtistPicture(song: Song?, wanted: Boolean): State<ArtistPicture> {
    val context = LocalContext.current
    val onAir by RadioSongLike.onAir.collectAsState()
    val radio = RadioStation.isRadio(song)
    val heard = onAir?.takeIf { radio && it.songId == song?.videoId }?.text
    return produceState(ArtistPicture(null, searching = true), song?.videoId, heard, wanted) {
        if (!wanted || song == null) return@produceState
        value = ArtistPicture(value.link, searching = true)
        val link = if (radio) heard?.let { MusicBackdrop.of(context, RadioOnAirArt.lookup(it)?.backdrop) } else {
            val artist = song.knownArtistId ?: artistNames(song.artist).firstNotNullOfOrNull { YtMusicRepository.findArtistPageId(it).getOrNull() }
            MusicBackdrop.of(context, MusicBackdrop.artistPicture(context, artist)) ?: MusicBackdrop.of(context, song.thumbnailUrl)
        }
        value = ArtistPicture(link, searching = false)
    }
}

/** The picture itself, under the player's text: on the right, melting away into the plain dark page as on Home. */
@Composable
internal fun ArtistPictureBackdrop(picture: ArtistPicture) {
    Crossfade(picture.link, Modifier.fillMaxSize(), tween(600), label = "artistPicture") { link -> // theme-check: ok: an animation name, not shown
        if (link != null) AsyncImage(link, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().background(MusicPalette.background))
    }
}

/** Under the tabs: nothing over a picture, a line when there is none. */
@Composable
internal fun ArtistPicturePanel(picture: ArtistPicture) {
    if (picture.link == null && !picture.searching) {
        Text(stringResource(R.string.music_artist_picture_none), color = MusicPalette.textMuted, fontSize = MusicType.Body)
    }
}

private val otherArtists = Regex("""\s+(?:feat\.?|ft\.?|featuring|with|vs\.?|x|&|and)\s+|\s*[,;/]\s*|\s*[(\[]""", RegexOption.IGNORE_CASE)

/** Who to look up for a credit line: the whole of it ("Simon & Garfunkel"), then its first name ("Drake feat. Rihanna"). */
internal fun artistNames(credit: String): List<String> =
    listOf(credit.trim(), credit.split(otherArtists, limit = 2).first().trim()).filter { it.isNotBlank() }.distinct()
