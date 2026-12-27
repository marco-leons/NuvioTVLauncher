package com.nuvio.tv.podcast

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Public
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.MenuButton
import com.nuvio.tv.music.MusicButton
import com.nuvio.tv.music.MusicEmptyState
import com.nuvio.tv.music.MusicErrorState
import com.nuvio.tv.music.MusicLoading
import com.nuvio.tv.music.MusicShelfRow
import com.nuvio.tv.music.MusicSubTab
import com.nuvio.tv.radio.RadioCategory
import com.nuvio.tv.radio.RadioCountryPicker
import com.nuvio.tv.radio.RadioLibrary
import com.nuvio.tv.ui.components.listTopFade
import com.nuvio.tv.ui.components.rowEdgeFade
import kotlinx.coroutines.CancellationException

/** The countries most listened to in Apple's directory, for a country picker. */
internal val PODCAST_COUNTRIES = (
    "NL BE DE AT CH LU FR ES PT IT GB IE US CA AU NZ DK SE NO FI IS PL CZ SK HU RO BG GR HR SI RS EE LV LT UA TR IL " +
        "AE SA EG ZA NG KE MA IN PK ID MY SG TH VN PH JP KR TW HK BR MX AR CL CO PE"
    ).split(' ').map { RadioCategory(it, it, 0) }

/** The most played podcasts of a country: null while they are looked up. */
private class Chart(val shows: List<PodcastShow>?, val failed: Boolean = false)

/**
 * Music's Podcasts tab: what you were listening to, new episodes and the podcasts you follow, then the most played ones
 * of a country, all together or of one category. A podcast opens its page ([onOpen]); an episode plays at once.
 */
@Composable
internal fun PodcastTab(onOpen: (PodcastShow) -> Unit, onPlayed: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    remember(context) { PodcastLibrary.init(context) }
    val followed by PodcastLibrary.followed.collectAsState()
    val heard by PodcastLibrary.heard.collectAsState()
    val country by PodcastLibrary.country.collectAsState()
    var genre by rememberSaveable { mutableStateOf<PodcastGenre?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    var pickingCountry by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf<PodcastMenuTarget?>(null) }
    var newest by remember { mutableStateOf(emptyList<PodcastNewEpisode>()) }
    LaunchedEffect(followed) { newest = PodcastNewest.of(followed) }
    val chart by produceState(Chart(null), country, genre, tries) {
        value = Chart(null)
        value = try { Chart(PodcastApi.popular(country, genre)) } catch (e: CancellationException) { throw e } catch (e: Exception) { Chart(emptyList(), failed = true) }
    }
    val unfinished = remember(heard) { heard.filterNot { it.done }.take(20) }
    val done = remember(heard) { heard.filter { it.done }.mapTo(HashSet()) { it.episode.id } }
    val unheard = newest.filterNot { it.episode.id in done }
    val play = { show: PodcastShow, episode: PodcastEpisode ->
        PodcastPlayback.play(context, show, episode)
        onPlayed()
    }

    if (pickingCountry) RadioCountryPicker(PODCAST_COUNTRIES, country, onPick = PodcastLibrary::setCountry, onClose = { pickingCountry = false })
    menu?.let { PodcastMenu(it, onOpen = onOpen, onPlay = play, onClose = { menu = null }) }

    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().listTopFade(listState),
        contentPadding = PaddingValues(top = 22.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        if (unfinished.isNotEmpty()) item(key = "podcast-continue") {
            MusicShelfRow(
                HomeShelf(stringResource(R.string.podcast_continue), unfinished.map { ShelfItem(it.episode.title, episodeTime(it.durationMs, it), it.episode.artUrl ?: it.show.artUrl, null, null) }),
                onItemClick = { _, at -> play(unfinished[at].show, unfinished[at].episode) },
                onItemHold = { _, at -> menu = PodcastMenuTarget(unfinished[at].show, unfinished[at].episode) }
            )
        }
        if (unheard.isNotEmpty()) item(key = "podcast-new") {
            MusicShelfRow(
                HomeShelf(stringResource(R.string.podcast_new_episodes), unheard.map { ShelfItem(it.episode.title, it.show.title, it.episode.artUrl ?: it.show.artUrl, null, null) }),
                onItemClick = { _, at -> play(unheard[at].show, unheard[at].episode) },
                onItemHold = { _, at -> menu = PodcastMenuTarget(unheard[at].show, unheard[at].episode) }
            )
        }
        if (followed.isNotEmpty()) item(key = "podcast-following") {
            ShowRow(stringResource(R.string.podcast_following), followed, onOpen) { menu = PodcastMenuTarget(it) }
        }
        item(key = "podcast-country") {
            Box(Modifier.padding(horizontal = 26.dp)) {
                MenuButton({ pickingCountry = true }) { place, open ->
                    MusicButton(stringResource(R.string.radio_country_button, RadioLibrary.countryName(country)), open, place, icon = Icons.Default.Public)
                }
            }
        }
        item(key = "podcast-genres") {
            val row = rememberLazyListState()
            LazyRow(
                state = row,
                modifier = Modifier.rowEdgeFade(row, 26.dp),
                // Room at the ends and above for the highlighted one, which is drawn bigger.
                contentPadding = PaddingValues(horizontal = 26.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(PodcastGenre.entries) { one ->
                    MusicSubTab(stringResource(one.label), selected = one == genre, onClick = { genre = one.takeIf { it != genre } })
                }
            }
        }
        item(key = "podcast-popular") {
            val shows = chart.shows
            val room = Modifier.fillMaxWidth().height(240.dp)
            val place = RadioLibrary.countryName(country)
            when {
                shows == null -> MusicLoading(room)
                chart.failed -> MusicErrorState(stringResource(R.string.podcast_failed), onRetry = { tries++ }, modifier = room)
                shows.isEmpty() -> MusicEmptyState(stringResource(R.string.podcast_empty), stringResource(R.string.podcast_empty_sub), room)
                else -> ShowRow(
                    genre?.let { stringResource(R.string.podcast_popular_genre, stringResource(it.label), place) } ?: stringResource(R.string.radio_row_popular_in, place),
                    shows, onOpen
                ) { menu = PodcastMenuTarget(it) }
            }
        }
    }
}

@Composable
private fun ShowRow(title: String, shows: List<PodcastShow>, onOpen: (PodcastShow) -> Unit, onHold: (PodcastShow) -> Unit) = MusicShelfRow(
    HomeShelf(title, shows.map { ShelfItem(it.title, it.author, it.artUrl, null, null) }),
    onItemClick = { _, at -> onOpen(shows[at]) },
    onItemHold = { _, at -> onHold(shows[at]) }
)
