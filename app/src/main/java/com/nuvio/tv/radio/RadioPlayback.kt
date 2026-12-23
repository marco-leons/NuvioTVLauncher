package com.nuvio.tv.radio

import android.content.Context
import androidx.compose.material.icons.filled.Radio
import androidx.media3.common.Metadata
import androidx.media3.extractor.metadata.icy.IcyInfo
import com.nuvio.tv.music.MusicPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** The side menu's Radio entry. It isn't a page of its own: it opens Music on its Radio tab. */
const val RADIO_MENU_ROUTE = "radio_menu_entry"

/** The side menu's Radio icon. */
val RADIO_MENU_ICON: androidx.compose.ui.graphics.vector.ImageVector
    get() = androidx.compose.material.icons.Icons.Default.Radio

/**
 * Plays radio stations through Music's player, so the notification, the remote's media keys,
 * the Now Playing card and the Home pill all work for radio as they do for music.
 * The stations of the row or list a station was picked from become the queue: Next and Previous
 * move between them.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object RadioPlayback {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun play(context: Context, stations: List<RadioStation>, index: Int) {
        val station = stations.getOrNull(index) ?: return
        RadioLibrary.init(context)
        RadioLogos.init(context)
        MusicPlayer.init(context)
        MusicPlayer.playQueue(stations.map { it.copy(logoUrl = RadioLogos.logoFor(it)).toSong() }, index)
        RadioLibrary.recordPlayed(station)
        scope.launch { RadioBrowserApi.countClick(station.id) }
    }

    /** The song now on air, from the stream's ICY metadata ("Artist - Title"), or null. */
    fun liveTitle(metadata: Metadata): String? {
        for (i in 0 until metadata.length()) {
            val entry = metadata.get(i)
            if (entry is IcyInfo) return entry.title?.trim()?.takeIf { it.isNotBlank() && it != "-" }
        }
        return null
    }
}
