package com.nuvio.tv.radio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicEmptyState
import com.nuvio.tv.music.MusicLoading
import com.nuvio.tv.music.MusicPill
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.music.MusicSectionHeader
import com.nuvio.tv.music.MusicShelfRow
import com.nuvio.tv.music.MusicTextField
import kotlinx.coroutines.launch
import java.util.Locale

/** One row of stations on the Radio tab. */
private data class RadioRow(val key: String, val title: String, val stations: List<RadioStation>)

/**
 * The Radio tab inside Music: search, genres, your favourites and recently played, and the most
 * played stations near you and worldwide. Picking a station plays it and the rest of its row
 * becomes the queue (Next and Previous change station).
 */
@Composable
internal fun RadioTab(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { RadioLibrary.init(context) }
    remember(context) { RadioLogos.init(context) }
    val logos by RadioLogos.found.collectAsState()
    val favorites by RadioLibrary.favorites.collectAsState()
    val recents by RadioLibrary.recents.collectAsState()
    val playback by MusicPlayer.state.collectAsState()
    val onAirNow by RadioSongLike.onAir.collectAsState()
    val likeBusy by RadioSongLike.busy.collectAsState()
    val countryCode by RadioLibrary.country.collectAsState()

    var query by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<RadioStation>?>(null) }
    var genres by remember { mutableStateOf<List<RadioCategory>>(emptyList()) }
    var genre by remember { mutableStateOf<RadioCategory?>(null) }
    var genreStations by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var countries by remember { mutableStateOf<List<RadioCategory>>(emptyList()) }
    var pickingCountry by remember { mutableStateOf(false) }
    var nearYou by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var allInCountry by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var worldwide by remember { mutableStateOf<List<RadioStation>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching {
            genres = RadioBrowserApi.topTags(limit = 60).filterNot { isPlaceTag(it.key) }.take(24)
            countries = RadioBrowserApi.topCountries(limit = 250)
            worldwide = RadioBrowserApi.popular()
        }.onFailure { failed = true }
        loading = false
    }
    LaunchedEffect(countryCode) {
        nearYou = if (countryCode.isBlank()) emptyList()
        else runCatching { RadioBrowserApi.popular(countryCode) }.getOrDefault(emptyList())
        allInCountry = if (countryCode.isBlank()) emptyList()
        else runCatching { RadioOrder.grouped(RadioBrowserApi.allInCountry(countryCode)) }.getOrDefault(emptyList())
    }
    LaunchedEffect(genre) {
        val picked = genre ?: return@LaunchedEffect
        genreStations = runCatching { RadioBrowserApi.byTag(picked.key) }.getOrDefault(emptyList())
    }

    fun runSearch() {
        val text = query.trim()
        if (text.isBlank()) {
            searchResults = null
            return
        }
        scope.launch { searchResults = runCatching { RadioBrowserApi.search(text) }.getOrDefault(emptyList()) }
    }

    val rows = buildList {
        searchResults?.let { add(RadioRow("search", context.getString(R.string.radio_row_results, query.trim()), it)) }
        add(RadioRow("favorites", context.getString(R.string.radio_row_favorites), favorites))
        add(RadioRow("recents", context.getString(R.string.radio_row_recent), recents))
        genre?.let { add(RadioRow("genre", it.name, genreStations)) }
        add(RadioRow("near", context.getString(R.string.radio_row_popular_in, RadioLibrary.countryName(countryCode)), nearYou))
        add(RadioRow("all", context.getString(R.string.radio_row_all_in, RadioLibrary.countryName(countryCode)), allInCountry))
        add(RadioRow("world", context.getString(R.string.radio_row_popular_worldwide), worldwide))
    }.filter { it.stations.isNotEmpty() }

    val playingStationId = playback.song?.takeIf { RadioStation.isRadio(it) }?.videoId?.removePrefix(RadioStation.ID_PREFIX)
    val playingStation = playingStationId?.let { id ->
        RadioLibrary.find(id) ?: rows.flatMap { it.stations }.firstOrNull { it.id == id }
    }

    if (pickingCountry) {
        RadioCountryPicker(
            countries = countries,
            current = countryCode,
            onPick = {
                RadioLibrary.setCountry(it)
                pickingCountry = false
            },
            onDismiss = { pickingCountry = false }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 22.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        item(key = "radio-search") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 26.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MusicTextField(
                    label = stringResource(R.string.radio_search_label),
                    value = query,
                    placeholder = stringResource(R.string.radio_search_placeholder),
                    onValueChange = { query = it },
                    onDone = { runSearch() },
                    modifier = Modifier.width(420.dp)
                )
                MusicPill(label = stringResource(R.string.radio_search_button), selected = false, onClick = { runSearch() })
                if (countryCode.isNotBlank() || countries.isNotEmpty()) {
                    MusicPill(
                        label = stringResource(R.string.radio_country_button, "${flag(countryCode)} ${RadioLibrary.countryName(countryCode)}".trim()),
                        selected = false,
                        onClick = { pickingCountry = true }
                    )
                }
                if (playingStation != null) {
                    val saved = favorites.any { it.id == playingStation.id }
                    MusicPill(
                        label = stringResource(
                            if (saved) R.string.radio_unfavorite_playing else R.string.radio_favorite_playing,
                            playingStation.name
                        ),
                        selected = saved,
                        onClick = { RadioLibrary.toggleFavorite(playingStation) }
                    )
                }
                val onAir = onAirNow?.takeIf { it.songId == playback.song?.videoId }?.text
                if (onAir != null) {
                    MusicPill(
                        label = stringResource(R.string.radio_like_song, onAir),
                        selected = likeBusy,
                        onClick = { RadioSongLike.likeOnAir(context, playback.song) }
                    )
                }
            }
        }
        if (genres.isNotEmpty()) {
            item(key = "radio-genres") {
                Column {
                    MusicSectionHeader(title = stringResource(R.string.radio_genres))
                    LazyRow(
                        contentPadding = PaddingValues(start = 26.dp, end = 26.dp, top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(genres, key = { it.key }) { tag ->
                            MusicPill(
                                label = tag.name,
                                selected = tag.key == genre?.key,
                                compact = true,
                                onClick = { genre = if (tag.key == genre?.key) null else tag }
                            )
                        }
                    }
                }
            }
        }
        items(rows, key = { it.key }) { row ->
            LaunchedEffect(row.stations) { RadioLogos.prefetch(row.stations) }
            MusicShelfRow(
                shelf = HomeShelf(title = row.title, items = row.stations.map { it.toShelfItem(RadioLogos.logoFor(it, logos)) }),
                onItemClick = { _, index -> RadioPlayback.play(context, row.stations, index) }
            )
        }
        if (rows.isEmpty()) {
            item(key = "radio-state") {
                when {
                    loading -> MusicLoading(Modifier.fillMaxWidth().padding(top = 60.dp))
                    else -> MusicEmptyState(
                        title = stringResource(if (failed) R.string.radio_offline_title else R.string.radio_empty_title),
                        message = stringResource(if (failed) R.string.radio_offline_message else R.string.radio_empty_message)
                    )
                }
            }
        }
    }
}

private fun RadioStation.toShelfItem(logo: String) = ShelfItem(
    title = name,
    subtitle = subtitle,
    thumbnailUrl = logo,
    videoId = RadioStation.ID_PREFIX + id,
    browseId = null
)

/** Radio Browser tags that name a country or region ("usa", "western-europe"), kept out of Genres. */
private val PLACE_WORDS: Set<String> by lazy {
    val names = Locale.getISOCountries().flatMap { code ->
        val place = Locale("", code)
        listOf(place.getDisplayCountry(Locale.ENGLISH), code)
    }
    (names + listOf(
        "usa", "us", "uk", "america", "europe", "asia", "africa", "oceania", "latin america", "latino",
        "north america", "south america", "central america", "western europe", "eastern europe",
        "northern europe", "southern europe", "middle east", "caribbean", "scandinavia", "england",
        "scotland", "wales", "deutschland", "espana", "españa", "italia", "nederland", "france", "brasil"
    )).map { it.lowercase() }.toSet()
}

private fun isPlaceTag(tag: String): Boolean = tag.lowercase().replace('-', ' ').replace('_', ' ').trim() in PLACE_WORDS
