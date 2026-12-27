package com.nuvio.tv.youtube

import com.nuvio.tv.mobile.mobileScrollX
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.nuvio.tv.livetv.multiview.MultiviewQueue
import com.nuvio.tv.livetv.multiview.NuTubePanes
import com.nuvio.tv.mobile.rememberMultiviewOffered
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.sites.KickChannels
import com.nuvio.tv.youtube.sites.SiteCardMenu
import com.nuvio.tv.youtube.twitch.TwitchCardMenu

/** What opens over the nuTube page: a card's menu, its download sheet, and the Shorts player. */
@Composable
internal fun YouTubePageOverlays(viewModel: YouTubeViewModel, onPlay: (YtItem) -> Unit) {
    val cardMenu by viewModel.menu.collectAsState()
    val context = LocalContext.current
    val multiviewOffered = rememberMultiviewOffered()
    var downloading by remember { mutableStateOf<YtDownloadTarget?>(null) }
    cardMenu?.takeIf { it.item.twitchId != null }?.let { open ->
        TwitchCardMenu(open.item, onOpen = { viewModel.openCard(open.item, emptyList(), onPlay) }, onClose = { viewModel.closeMenu() })
    }
    cardMenu?.item?.let { item ->
        item.site?.let { ref ->
            SiteCardMenu(
                item, ref, onOpen = { viewModel.openCard(item, emptyList(), onPlay) },
                onForget = { KickChannels.remove(context, ref.id); viewModel.refreshNow() }, onClose = { viewModel.closeMenu() }
            )
        }
    }
    cardMenu?.takeIf { it.item.twitchId == null && it.item.site == null }?.let { open ->
        YouTubeItemMenuDialog(
            menu = open,
            onClose = { viewModel.closeMenu() },
            onOpenChannel = {
                open.item.channelId?.let { id ->
                    viewModel.openChannel(id, open.item.author?.takeIf { it.isNotBlank() } ?: open.item.title)
                }
                viewModel.closeMenu()
            },
            onOpenItem = {
                viewModel.open(open.item)
                viewModel.closeMenu()
            },
            onToggleSubscribe = { viewModel.menuToggleSubscribe() },
            onTogglePlaylist = { viewModel.menuTogglePlaylist(it) },
            onNewPlaylist = { viewModel.menuCreatePlaylist(it) },
            onTogglePinned = { viewModel.menuTogglePinned() },
            onDeletePlaylist = { viewModel.menuDeletePlaylist() },
            onNotInterested = { viewModel.menuNotInterested() },
            onRemoveFromHistory = { viewModel.menuRemoveFromHistory() },
            onBlockChannel = { viewModel.menuBlockChannel() },
            onRemoveFromPlaylist = { viewModel.menuRemoveFromThisPlaylist() },
            onDownload = {
                viewModel.closeMenu()
                downloading = open.item.videoId?.let { id ->
                    YtDownloadTarget(id, open.item.title, open.item.author, open.item.channelId, open.item.thumbnail, (open.item.source.durationMs / 1000L).toInt())
                }
            },
            onAddToMultiview = if (!multiviewOffered || !NuTubePanes.canPlay(open.item)) null else {
                {
                    NuTubePanes.pick(YouTubeAccountScopes.activeProfile, open.item)?.let { MultiviewQueue.addAndAnnounce(context, it.key) }
                    viewModel.closeMenu()
                }
            },
            rowTitle = viewModel.menuRowTitle,
            onHideRow = { viewModel.menuHideRow() }
        )
    }
    downloading?.let { target -> NuTubeDownloadSheet(target, viewModel) { downloading = null } }

    NuTubeFeedComments(viewModel, onPlay)

    val short by viewModel.short.collectAsState()
    short?.let { playing ->
        val details: YouTubePlayerViewModel = hiltViewModel()
        // A Short has its own sound: music and a nuTube video carried on in the background stop for it.
        LaunchedEffect(Unit) {
            com.nuvio.tv.music.InAppMusic.pauseForVideo()
            NuTubeBackground.stop()
        }
        ShortsPlayer(
            video = playing,
            feed = viewModel,
            details = details,
            onPlay = { viewModel.switchShort(it) },
            onOpenVideo = { item, related ->
                if (!item.isShorts) viewModel.closeShorts()
                viewModel.openCard(item, related, onPlay)
            },
            onClose = { viewModel.closeShorts() }
        )
    }
}

/** A search's filter chips, as YouTube has them. */
@Composable
internal fun SearchFilterChips(
    picked: YtSearchFilter,
    pickedFocus: FocusRequester,
    upFocus: FocusRequester,
    downFocus: FocusRequester?,
    onPick: (YtSearchFilter) -> Unit
) = Row(
    Modifier.fillMaxWidth().focusGroup().mobileScrollX().padding(bottom = HEADER_GAP, start = CARD_EDGE, end = CARD_EDGE),
    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
) {
    YtSearchFilter.entries.forEach { filter ->
        TabChip(
            stringResource(filter.labelRes),
            selected = picked == filter,
            focusRequester = if (picked == filter) pickedFocus else null,
            upFocusRequester = upFocus,
            downFocusRequester = downFocus,
            second = true
        ) { onPick(filter) }
    }
}
