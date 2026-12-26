package com.nuvio.tv.livetv.home

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.livetv.model.ChannelGroup

/** The lists a row's content is picked from in one more step ([HomeRowPickDialog]). */
internal enum class HomeRowList { PLAYLIST_GROUP, MY_GROUP, SPORTS_ONE, VOD_GROUP, VOD_RECENT, MUSIC_PLAYLIST }

/** Add Row's pages with the app's own rows. */
internal enum class HomeRowSection { LIVE_SPORTS, ON_DEMAND, NUTUBE_MUSIC }

/**
 * What one of Add Row's own pages lists, each with its full name and a line saying what it is. [onAdd] gets a row that
 * is ready but for its card shape, [onOpen] a choice that needs one more pick.
 */
internal fun LazyListScope.homeRowChoices(section: HomeRowSection, favorites: Int, onAdd: (HomeLiveRow) -> Unit, onOpen: (HomeRowList) -> Unit) =
    when (section) {
        HomeRowSection.LIVE_SPORTS -> liveChoices(favorites, onAdd, onOpen)
        HomeRowSection.ON_DEMAND -> onDemandChoices(onAdd, onOpen)
        HomeRowSection.NUTUBE_MUSIC -> nuTubeAndMusicChoices(onAdd, onOpen)
    }

private fun LazyListScope.liveChoices(favorites: Int, onAdd: (HomeLiveRow) -> Unit, onOpen: (HomeRowList) -> Unit) {
    item(key = "h_live") { Heading(stringResource(R.string.home_rows_section_live)) }
    item(key = "fav") {
        Choice(
            icon = Icons.Default.Star,
            title = stringResource(R.string.home_rows_pick_favorites),
            subtitle = stringResource(R.string.home_rows_pick_favorites_hint),
            value = pluralStringResource(R.plurals.iptv_quick_channels_count, favorites, favorites),
            onClick = { onAdd(HomeLiveRow.channels(ChannelGroup.FAVORITES)) }
        )
    }
    item(key = "recent") {
        Choice(
            icon = Icons.Default.History,
            title = stringResource(R.string.home_rows_pick_recent),
            subtitle = stringResource(R.string.home_rows_pick_recent_hint),
            onClick = { onAdd(HomeLiveRow.channels(ChannelGroup.RECENT)) }
        )
    }
    item(key = "group") {
        Choice(
            icon = Icons.AutoMirrored.Filled.List,
            title = stringResource(R.string.home_rows_pick_playlist_group),
            subtitle = stringResource(R.string.home_rows_pick_playlist_group_hint),
            opensList = true,
            onClick = { onOpen(HomeRowList.PLAYLIST_GROUP) }
        )
    }
    item(key = "mine") {
        Choice(
            icon = Icons.Default.Folder,
            title = stringResource(R.string.home_rows_pick_my_group),
            subtitle = stringResource(R.string.home_rows_pick_my_group_hint),
            opensList = true,
            onClick = { onOpen(HomeRowList.MY_GROUP) }
        )
    }
    item(key = "h_sports") { Heading(stringResource(R.string.home_rows_section_sports)) }
    item(key = "sports_all") {
        Choice(
            icon = Icons.Default.LiveTv,
            title = stringResource(R.string.home_rows_pick_sports_all),
            subtitle = stringResource(R.string.home_rows_pick_sports_all_hint),
            onClick = { onAdd(HomeLiveRow.sports()) }
        )
    }
    item(key = "sports_one") {
        Choice(
            icon = Icons.Default.EmojiEvents,
            title = stringResource(R.string.home_rows_pick_sports_one),
            subtitle = stringResource(R.string.home_rows_pick_sports_one_hint),
            opensList = true,
            onClick = { onOpen(HomeRowList.SPORTS_ONE) }
        )
    }
}

private fun LazyListScope.onDemandChoices(onAdd: (HomeLiveRow) -> Unit, onOpen: (HomeRowList) -> Unit) {
    item(key = "h_vod") { Heading(stringResource(R.string.home_rows_section_vod)) }
    item(key = "vod_group") {
        Choice(
            icon = Icons.Default.Movie,
            title = stringResource(R.string.home_rows_pick_vod_group),
            subtitle = stringResource(R.string.home_rows_pick_vod_group_hint),
            opensList = true,
            onClick = { onOpen(HomeRowList.VOD_GROUP) }
        )
    }
    item(key = "vod_recent") {
        Choice(
            icon = Icons.Default.NewReleases,
            title = stringResource(R.string.home_rows_pick_vod_recent),
            subtitle = stringResource(R.string.home_rows_pick_vod_recent_hint),
            opensList = true,
            onClick = { onOpen(HomeRowList.VOD_RECENT) }
        )
    }
    item(key = "vod_continue") {
        Choice(
            icon = Icons.Default.PlayCircleOutline,
            title = stringResource(R.string.home_rows_vod_continue_title),
            subtitle = stringResource(R.string.home_rows_pick_vod_continue_hint),
            onClick = { onAdd(HomeLiveRow.vod(HomeLiveRow.VOD_CONTINUE)) }
        )
    }
    item(key = "h_saved") { Heading(stringResource(R.string.home_rows_section_saved)) }
    item(key = "downloads") {
        Choice(
            icon = Icons.Default.Download,
            title = stringResource(R.string.home_rows_downloads_title),
            subtitle = stringResource(R.string.home_rows_pick_downloads_hint),
            onClick = { onAdd(HomeLiveRow.downloads()) }
        )
    }
    item(key = "recordings") {
        Choice(
            icon = Icons.Default.RadioButtonChecked,
            title = stringResource(R.string.home_rows_recordings_title),
            subtitle = stringResource(R.string.home_rows_pick_recordings_hint),
            onClick = { onAdd(HomeLiveRow.recordings()) }
        )
    }
}

private fun LazyListScope.nuTubeAndMusicChoices(onAdd: (HomeLiveRow) -> Unit, onOpen: (HomeRowList) -> Unit) {
    item(key = "h_apps") { Heading(stringResource(R.string.home_rows_section_nutube_music)) }
    NuTubeHomeRows.ALL.forEachIndexed { i, feed ->
        item(key = "nutube_${feed.source}") {
            Choice(
                icon = feed.icon,
                title = stringResource(feed.title),
                subtitle = com.nuvio.tv.mobile.touchDescription(stringResource(feed.hint)),
                onClick = { onAdd(HomeLiveRow.nuTube(feed.source)) }
            )
        }
    }
    MusicHomeFeed.ALL.forEachIndexed { i, feed ->
        item(key = "music_${feed.source}") {
            Choice(
                icon = feed.icon,
                title = stringResource(feed.title),
                subtitle = com.nuvio.tv.mobile.touchDescription(stringResource(feed.hint)),
                onClick = { onAdd(HomeLiveRow.music(feed.source)) }
            )
        }
    }
    item(key = "music_playlist") {
        Choice(
            icon = Icons.Default.LibraryMusic,
            title = stringResource(R.string.home_rows_pick_music_playlist),
            subtitle = com.nuvio.tv.mobile.touchDescription(stringResource(R.string.home_rows_pick_music_playlist_hint)),
            opensList = true,
            onClick = { onOpen(HomeRowList.MUSIC_PLAYLIST) }
        )
    }
}
