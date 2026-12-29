package com.nuvio.tv.livetv.home

import android.content.Context
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.core.media.NowPlaying
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.radio.RadioBrowserApi
import com.nuvio.tv.radio.RadioCollections
import com.nuvio.tv.radio.RadioLibrary
import com.nuvio.tv.radio.RadioGlow
import com.nuvio.tv.radio.RadioLogos
import com.nuvio.tv.radio.RadioOnAirArt
import com.nuvio.tv.music.MusicNoteTile
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.radio.RadioPlayback
import com.nuvio.tv.radio.RadioStation
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Home's radio rows, added from Add a row: your favourite stations, one of your collections, the ones
 * played last, or the most played near you. They are drawn by Home as poster rows (like Downloaded and Recordings);
 * OK plays the station with the rest of the row as its queue, hold OK adds it to (or takes it off)
 * your favourites, and See all opens Music's Radio tab.
 */
internal object HomeRadioRows {
    const val ADDON = "nuvio-radio"
    const val SOURCE_FAVORITES = "favorites"
    const val SOURCE_RECENT = "recent"
    const val SOURCE_POPULAR = "popular"
    /** A row of one of your collections: "collection:<id>" (RadioCollections). */
    const val SOURCE_COLLECTION = "collection:"
    private const val CARD = "nuvioradio:"

    /** Each radio row's stations, by row id, as last shown. */
    @Volatile
    private var lists: Map<String, List<RadioStation>> = emptyMap()

    @Volatile
    private var appContext: Context? = null

    fun isCard(id: String): Boolean = id.startsWith(CARD)

    /** Row ids are letters and digits and station ids are UUIDs, so neither has a ':'. */
    private fun cardId(rowId: String, stationId: String) = "$CARD$rowId:$stationId"

    /** The row's stations and the card's place in them. */
    private fun find(id: String): Pair<List<RadioStation>, Int>? {
        if (!isCard(id)) return null
        val parts = id.removePrefix(CARD).split(':', limit = 2)
        if (parts.size != 2) return null
        val stations = lists[parts[0]] ?: return null
        val index = stations.indexOfFirst { it.id == parts[1] }
        return if (index < 0) null else stations to index
    }

    /** OK on a card: plays it. False for any other card. */
    fun open(id: String): Boolean {
        if (!isCard(id)) return false
        val (stations, index) = find(id) ?: return true
        appContext?.let { RadioPlayback.play(it, stations, index) }
        return true
    }

    /** Hold OK on a card: the station's menu (favourite, pin to Home, the song on air). */
    fun longPress(id: String): Boolean {
        if (!isCard(id)) return false
        val (stations, index) = find(id) ?: return true
        com.nuvio.tv.music.MusicItemMenu.openStation(stations[index], fromHome = true)
        return true
    }

    fun seeAll(addonId: String): Boolean {
        if (addonId != ADDON) return false
        NowPlaying.openRadio()
        return true
    }

    fun title(context: Context, source: String): String {
        if (source.startsWith(SOURCE_COLLECTION)) {
            RadioCollections.init(context)
            RadioCollections.find(source.removePrefix(SOURCE_COLLECTION))?.let { return it.name }
        }
        return context.getString(when (source) {
            SOURCE_RECENT -> R.string.home_rows_radio_recent_title
            SOURCE_POPULAR -> R.string.home_rows_radio_popular_title
            else -> R.string.home_rows_radio_favorites_title
        })
    }

    /** The cards of the radio rows in [rows] (by row id); a row with no stations is left out. */
    @Composable
    fun rememberRows(rows: List<HomeLiveRow>, names: Map<String, String>): Map<String, CatalogRow> {
        val context = LocalContext.current
        remember(context) {
            RadioLibrary.init(context)
            RadioLogos.init(context)
            RadioGlow.init(context)
            RadioCollections.init(context)
        }
        val logos by RadioLogos.found.collectAsStateWithLifecycle()
        val glows by RadioGlow.glows.collectAsStateWithLifecycle()
        val favorites by RadioLibrary.favorites.collectAsStateWithLifecycle()
        val recents by RadioLibrary.recents.collectAsStateWithLifecycle()
        val collections by RadioCollections.all.collectAsStateWithLifecycle()
        val country by RadioLibrary.homeCountry.collectAsStateWithLifecycle()
        val wantsPopular = rows.any { it.source == SOURCE_POPULAR }
        val popular by produceState(initialValue = emptyList<RadioStation>(), wantsPopular, country) {
            if (wantsPopular) value = runCatching { RadioBrowserApi.popular(country) }.getOrDefault(emptyList())
        }
        val stationsByRow = remember(rows, favorites, recents, popular, collections) {
            rows.associate { r ->
                r.id to when {
                    r.source == SOURCE_RECENT -> recents
                    r.source == SOURCE_POPULAR -> popular
                    r.source.startsWith(SOURCE_COLLECTION) ->
                        collections.firstOrNull { it.id == r.source.removePrefix(SOURCE_COLLECTION) }?.stations.orEmpty()
                    else -> favorites
                }
            }
        }
        SideEffect {
            lists = stationsByRow
            appContext = context.applicationContext
        }
        LaunchedEffect(stationsByRow) {
            val all = stationsByRow.values.flatten()
            RadioLogos.prefetch(all)
            RadioGlow.prefetch(all) { RadioLogos.logoFor(it) }
        }
        // The station playing and the song it says is on air: its card shows the song's cover,
        // and Home's hero the song, its artist and the artist's picture. The player shows the song on air as the radio song's artist line (the station's own
        // subtitle until the stream names one), so this reads the same text as the Now Playing pill.
        val playingNow by remember {
            MusicPlayer.state.map { st -> st.song?.takeIf { RadioStation.isRadio(it) }?.let { it.videoId to it.artist } }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = null)
        val playingId = playingNow?.first
        val onAirText = playingNow?.let { (id, line) ->
            val station = stationsByRow.values.flatten().firstOrNull { RadioStation.ID_PREFIX + it.id == id }
            line.trim().takeIf { it.isNotBlank() && it != station?.subtitle }
        }
        val art by produceState<Pair<String, RadioOnAirArt.Art?>?>(initialValue = null, onAirText) {
            value = onAirText?.let { it to RadioOnAirArt.lookup(it) }
        }
        return remember(rows, names, stationsByRow, playingId, onAirText, art, logos, glows) {
            rows.mapNotNull { r ->
                val stations = stationsByRow[r.id].orEmpty()
                if (stations.isEmpty()) return@mapNotNull null
                val wide = r.shape == HomeLiveRow.SHAPE_LANDSCAPE
                val name = names[r.id] ?: r.title
                r.id to CatalogRow(
                    addonId = ADDON,
                    addonName = name,
                    addonBaseUrl = ADDON,
                    catalogId = "radio:${r.id}",
                    catalogName = name,
                    type = ContentType.MOVIE,
                    items = stations.map { s ->
                        val isOnAir = onAirText != null && playingId == RadioStation.ID_PREFIX + s.id
                        // Pictures only once they're for this song; the text right away.
                        val live = art?.takeIf { isOnAir && it.first == onAirText }?.second
                        val nowPlaying = if (!isOnAir) null else context.getString(
                            R.string.radio_on_air,
                            live?.let { listOf(it.artist, it.title).filter(String::isNotBlank).joinToString(" \u2013 ") } ?: onAirText
                        )
                        MetaPreview(
                            id = cardId(r.id, s.id),
                            type = ContentType.MOVIE,
                            name = s.name,
                            // Always the station's logo; the song on air shows in the background instead.
                            poster = RadioLogos.logoFor(s, logos),
                            // Shown when that picture doesn't load.
                            rawPosterUrl = MusicNoteTile.uri(context, s.name),
                            posterShape = if (wide) PosterShape.LANDSCAPE else PosterShape.SQUARE,
                            // The artist's picture while its song plays, else a glow in the logo's colour.
                            background = live?.backdrop ?: glows[s.id],
                            logo = null,
                            // The country and genres are the line above; this line is for the song on air.
                            description = nowPlaying,
                            releaseInfo = s.place.ifBlank { null },
                            imdbRating = null,
                            genres = s.tags.take(3)
                        )
                    },
                    isLoading = false,
                    hasMore = false
                )
            }.toMap()
        }
    }
}

/** Add a row's Radio choices (Choice and Heading are the Add a row list's own). */
internal fun LazyListScope.radioChoices(
    firstPosition: Int,
    count: Int,
    onFocused: (Int, Int) -> Unit,
    onAdd: (HomeLiveRow) -> Unit
) {
    item(key = "h_radio") { Heading(stringResource(R.string.radio_nav_label)) }
    val choices = listOf(
        Triple(HomeRadioRows.SOURCE_FAVORITES, Icons.Default.Star, R.string.home_rows_pick_radio_favorites_hint),
        Triple(HomeRadioRows.SOURCE_RECENT, Icons.Default.History, R.string.home_rows_pick_radio_recent_hint),
        Triple(HomeRadioRows.SOURCE_POPULAR, Icons.Default.Radio, R.string.home_rows_pick_radio_popular_hint)
    ) + RadioCollections.all.value.map {
        Triple(HomeRadioRows.SOURCE_COLLECTION + it.id, Icons.Default.Radio, R.string.home_rows_pick_radio_collection_hint)
    }
    choices.forEachIndexed { i, (source, icon, hint) ->
        item(key = "radio_$source") {
            Choice(
                icon = icon,
                title = HomeRadioRows.title(LocalContext.current, source),
                subtitle = stringResource(hint),
                onFocused = { onFocused(firstPosition + i, count) },
                onClick = { onAdd(HomeLiveRow.radio(source)) }
            )
        }
    }
}
