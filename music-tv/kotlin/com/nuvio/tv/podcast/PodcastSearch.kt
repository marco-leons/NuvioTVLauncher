package com.nuvio.tv.podcast

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.music.bitchord.data.model.BrowseType
import com.nuvio.tv.music.MusicBrowseRow
import kotlinx.coroutines.CancellationException

/** How many podcasts Search shows with everything, and with only podcasts. */
internal const val PODCAST_SEARCH_SHOWN = 5
internal const val PODCAST_SEARCH_SHOWN_ALL = 50

/** Whether Music has podcasts ([PODCASTS]). */
@Composable
internal fun rememberPodcastsOn(): Boolean {
    val context = LocalContext.current
    return remember(context) { PODCASTS.on(context) }.collectAsState().value
}

/** Up to [limit] podcasts for [query], looked up while [active]. */
@Composable
internal fun rememberPodcastSearch(query: String, active: Boolean, limit: Int): List<PodcastShow> {
    val found by produceState(emptyList<PodcastShow>(), query, active, limit) {
        value = if (!active || query.trim().length < 2) emptyList()
        else try { PodcastApi.search(query, limit) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
    }
    return found
}

/** One podcast in Search: OK opens its page, hold OK its menu. */
@Composable
internal fun PodcastRow(show: PodcastShow, onOpen: (PodcastShow) -> Unit) {
    val context = LocalContext.current
    remember(context) { PodcastLibrary.init(context) }
    var menu by remember { mutableStateOf(false) }
    MusicBrowseRow(show.title, show.author, show.artUrl, BrowseType.OTHER, onClick = { onOpen(show) }, onHold = { menu = true })
    if (menu) PodcastMenu(PodcastMenuTarget(show), onOpen = onOpen, onPlay = { _, _ -> }, onClose = { menu = false })
}
