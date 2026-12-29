package com.nuvio.tv.radio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.music.bitchord.data.model.HomeShelf
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicShelfRow

/**
 * The Radio Stations row on Music's main page: your favourite stations, then the ones you played
 * lately. With neither yet, the most played stations in your country. Picking one plays it.
 */
@Composable
internal fun RadioMusicHomeRow(onPlayed: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { RadioLibrary.init(context) }
    remember(context) { RadioLogos.init(context) }
    val favorites by RadioLibrary.favorites.collectAsState()
    val recents by RadioLibrary.recents.collectAsState()
    val countryCode by RadioLibrary.homeCountry.collectAsState()
    val logos by RadioLogos.found.collectAsState()
    val yours = (favorites + recents).distinctBy { it.id }
    val popular by produceState(initialValue = emptyList<RadioStation>(), countryCode, yours.isEmpty()) {
        value = if (yours.isNotEmpty() || countryCode.isBlank()) emptyList()
        else runCatching { RadioBrowserApi.popular(countryCode) }.getOrDefault(emptyList())
    }
    val stations = yours.ifEmpty { popular }
    if (stations.isEmpty()) return
    LaunchedEffect(stations) { RadioLogos.prefetch(stations) }
    MusicShelfRow(
        shelf = HomeShelf(
            title = stringResource(R.string.radio_music_home_row),
            items = stations.map { it.toShelfItem(RadioLogos.logoFor(it, logos)) }
        ),
        onItemClick = { _, index ->
            RadioPlayback.play(context, stations, index)
            onPlayed()
        },
        onItemLongClick = { _, index -> stations.getOrNull(index)?.let(com.nuvio.tv.music.MusicItemMenu::openStation) }
    )
}
