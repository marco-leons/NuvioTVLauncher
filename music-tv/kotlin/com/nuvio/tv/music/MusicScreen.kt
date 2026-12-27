/*
 * Nuvio One by zoga2o3-ops, samde and contributors. Original source and history
 * https://github.com/zoga2o3-ops/Nuvio-One/blob/54951ad0aca957299fea1d38f13b76e08097ff60/app/src/main/java/com/nuvio/tv/music/MusicScreen.kt
 * Adapted for Nuvio + IPTV on 2026-12-16. See MEDIA_CREDITS.md.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.nuvio.tv.music

import com.nuvio.tv.mobile.LocalStatusBarRoom
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import com.nuvio.tv.ui.components.menuReturn
import com.nuvio.tv.ui.components.LocalNuvioDensity
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.podcast.PodcastEpisode
import com.nuvio.tv.podcast.PodcastLibrary
import com.nuvio.tv.podcast.PodcastPage
import com.nuvio.tv.podcast.PodcastShow
import com.nuvio.tv.podcast.PodcastTab
import com.nuvio.tv.podcast.rememberPodcastsOn
import com.nuvio.tv.radio.RadioTab
import com.nuvio.tv.ui.util.tryRequestFocus
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import com.nuvio.tv.livetv.modern.ModernPrefs
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Pause
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nuvio.tv.ui.components.MenuBar
import com.nuvio.tv.core.util.knownText
import com.nuvio.tv.mobile.MobileTouchDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.LocalTextStyle
import androidx.tv.material3.Text
import com.music.bitchord.data.model.BrowseType
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.mobile.PhoneTvLink
import com.nuvio.tv.core.util.KnownText
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.theme.NuvioTheme
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.Song
import com.nuvio.tv.youtube.YouTubeAccountViewModel
import com.nuvio.tv.LocalOpenSidebar
import com.nuvio.tv.music.spotifyweb.SpotifyPlaylist
import com.nuvio.tv.LocalSidebarExpanded
import com.nuvio.tv.youtube.NuTubeSearchState
import kotlinx.coroutines.launch

/** One density scale for the whole Music section. */
private const val MUSIC_UI_SCALE = 0.88f

/**
 * The Music section: YouTube Music browsing, search and an audio-first player, in BitChord's
 * Apple-Music-inspired layout.
 *
 * Ported from BitChord (GPL-3.0); see the Credits section of the README.
 */
@Composable
fun MusicScreen(
    viewModel: MusicViewModel,
    accountViewModel: YouTubeAccountViewModel,
    /** Opens a song's music video in nuTube's player. */
    onOpenVideo: (Song) -> Unit
) {
    val state by viewModel.state.collectAsState()
    val playback by MusicPlayer.state.collectAsState()
    val liked by MusicLibrary.liked.collectAsState()
    val recents by MusicLibrary.recents.collectAsState()
    val playlists by MusicLibrary.playlists.collectAsState()
    val party by MusicPartyManager.state.collectAsState()
    val account by accountViewModel.state.collectAsState()
    val homeRows by MusicHomeRows.config.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showNowPlaying by remember { mutableStateOf(false) }
    /** Something was started: its player opens, unless a TV this phone is connected to plays it. */
    fun played() { if (!PhoneTvLink.state.value.connected) showNowPlaying = true }
    var showSettings by remember { mutableStateOf(false) }
    var showParty by remember { mutableStateOf(false) }
    var showWebDav by remember { mutableStateOf(false) }
    var showIntegrations by remember { mutableStateOf(MusicLaunch.takeIntegrations()) }
    var showSources by remember { mutableStateOf(false) }
    val gemini by MusicGemini.state.collectAsState()
    val geminiOn by MusicGeminiSettings.state.collectAsState()
    LaunchedEffect(Unit) { MusicGemini.init(context) }
    var showNavidrome by remember { mutableStateOf(false) }
    var showEmby by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var lastAccountKey by rememberSaveable { mutableStateOf<String?>(null) }
    var openPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var cardPage by rememberSaveable { mutableStateOf<MusicCardPage?>(null) }
    var podcast by remember { mutableStateOf<PodcastShow?>(null) }
    val pageCard = remember { FocusRequester() }
    val findSongs = remember { FocusRequester() }
    val hero = remember { MusicHeroState() }
    val pageArt = remember { MusicPageArt() }
    val topNavFocus = remember { FocusRequester() }
    // The box in the top bar is nuTube's own. Down from the top bar lands on the picked filter while results are showing.
    val search = remember { NuTubeSearchState() }
    val searchFilterFocus = remember { FocusRequester() }
    var searchFiltersShown by remember { mutableStateOf(false) }
    // The top bar's own buttons, and the one whose window is open: closing it goes back there, not to the tab.
    val barButtons = remember { MusicBarButtons() }
    var cameFrom by remember { mutableStateOf<FocusRequester?>(null) }
    val openNuvioSidebar = LocalOpenSidebar.current
    val sidebarExpanded = LocalSidebarExpanded.current
    val openPlaylist = playlists.firstOrNull { it.id == openPlaylistId }
    val view = LocalView.current

    // A TV treats a paused video surface as idle and starts its screensaver. Keep the window
    // awake while music is actually playing (or between tracks), while a party is waiting for
    // guests, and let it sleep again when playback stops or the Music section is left.
    val keepAwake = playback.isPlaying || playback.isBuffering || party.running
    DisposableEffect(keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }


    // Leaving Nuvio for the TV launcher (or another app) must not leave audio running.
    // Pause instead of stop so the queue and position survive for the next visit.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                MusicPlayer.persistNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        MusicPlayer.init(context)
        MusicLibrary.init(context)
        MusicDownloads.init(context)
        accountViewModel.refresh()
    }

    LaunchedEffect(account.checked, account.signedIn, account.accountName, account.accounts) {
        if (!account.checked) return@LaunchedEffect
        val key = buildString {
            append(account.signedIn)
            append(':')
            append(account.accountName)
            account.accounts.firstOrNull { it.selected }?.let {
                append(':')
                append(it.id)
            }
        }
        if (key != lastAccountKey) {
            lastAccountKey = key
            viewModel.reloadForAccount()
        }
    }

    // The first time, with nothing in Music yet: offer to connect an account.
    var showWelcome by remember { mutableStateOf(false) }
    LaunchedEffect(account.checked, account.signedIn) {
        if (!account.checked || MusicFirstRun.seen(context)) return@LaunchedEffect
        if (account.signedIn || recents.isNotEmpty() || playlists.isNotEmpty() || liked.isNotEmpty()) MusicFirstRun.markSeen(context)
        else showWelcome = true
    }
    val connectSpotify = rememberSpotifySignIn { showIntegrations = true }
    val spotify by MusicSpotify.state.collectAsState()
    LaunchedEffect(Unit) { MusicSpotify.refresh(context) }

    fun play(items: List<Song>, index: Int) {
        if (items.isEmpty()) return
        viewModel.play(items, index.coerceIn(0, items.lastIndex))
        played()
    }

    fun openShelfItem(shelf: HomeShelf, index: Int) {
        val item = shelf.items.getOrNull(index) ?: return
        // Playlist/mix cards can carry a preview track. Open the playlist itself rather than
        // playing that one preview and leaving the rest of the mix behind.
        val playlistId = item.browseId?.takeIf {
            it.startsWith("account:playlist:") ||
                it.startsWith("VL") || it.startsWith("PL") || it.startsWith("OLAK5uy_") ||
                it.startsWith("RD") || it.startsWith("MPRE")
        }
        if (playlistId != null) {
            val isAlbum = playlistId.startsWith("MPRE")
            val detailId = if (playlistId.startsWith("account:") ||
                playlistId.startsWith("VL") || isAlbum
            ) {
                playlistId
            } else {
                "VL$playlistId"
            }
            viewModel.openDetail(
                browseId = detailId,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
                type = if (isAlbum) BrowseType.ALBUM else BrowseType.PLAYLIST
            )
        } else if (item.videoId != null) {
            viewModel.playShelfItem(shelf, index)
            played()
        } else {
            item.browseId?.let { id ->
                viewModel.openDetail(
                    browseId = id,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = browseTypeOf(id)
                )
            }
        }
    }

    fun openSpotify(playlist: SpotifyPlaylist) = viewModel.openDetail(
        browseId = SPOTIFY_PAGE_PREFIX + playlist.id,
        title = playlist.name,
        subtitle = playlist.line,
        thumbnailUrl = playlist.imageUrl,
        type = BrowseType.PLAYLIST
    )

    fun selectTab(tab: MusicTab) {
        openPlaylistId = null
        podcast = null
        cardPage = null
        showIntegrations = false
        showWebDav = false
        showSources = false
        showNavidrome = false
        showEmby = false
        // Leave a mood/genre detail instead of keeping it as a hidden overlay that would
        // swallow the first Back press on the new tab.
        if (state.explore.selected != null) viewModel.closeMood()
        if (state.detail.open) viewModel.closeDetail()
        viewModel.selectTab(tab)
    }

    // Turned off in Experimental while its tab was open.
    val podcastsOn = rememberPodcastsOn()
    LaunchedEffect(podcastsOn) { if (!podcastsOn && state.tab == MusicTab.PODCASTS) selectTab(MusicTab.HOME) }

    fun searchFor(words: String) {
        if (words.isBlank()) return
        search.collapse()
        showNowPlaying = false
        selectTab(MusicTab.SEARCH)
        viewModel.submitSearch(words)
    }

    // Sent here from elsewhere: open on Local (Settings › Downloads › Google Drive), or play something and show Now playing (the Downloads page's Music tab).
    LaunchedEffect(Unit) {
        if (MusicLaunch.takeLocal()) selectTab(MusicTab.LOCAL)
        launch {
            MusicLaunch.radio.collect { asked ->
                if (!asked) return@collect
                MusicLaunch.radio.value = false
                showNowPlaying = false
                selectTab(MusicTab.RADIO)
            }
        }
        MusicLaunch.takePlay()?.let { (songs, index) ->
            MusicPlayer.init(context)
            play(songs, index)
        }
        launch {
            MusicLaunch.party.collect { asked ->
                if (!asked) return@collect
                MusicLaunch.party.value = false
                showNowPlaying = false
                showSettings = false
                showParty = true
            }
        }
        launch {
            MusicLaunch.nowPlaying.collect { asked ->
                if (asked && MusicPlayer.state.value.song != null) showNowPlaying = true
                MusicLaunch.nowPlaying.value = false
            }
        }
        launch {
            MusicLaunch.search.collect { words ->
                if (words == null) return@collect
                MusicLaunch.search.value = null
                searchFor(words)
            }
        }
        MusicLaunch.page.collect { item ->
            if (item == null) return@collect
            MusicLaunch.page.value = null
            showNowPlaying = false
            viewModel.openDetail(item.browseId, item.title, item.subtitle, item.thumbnailUrl, item.type)
        }
    }

    val musicOverlayOpen = showNowPlaying || state.detail.open || podcast != null ||
        state.explore.selected != null || openPlaylistId != null || cardPage != null ||
        showSettings || showParty || showWebDav ||
        showIntegrations || showSources || showNavidrome || showEmby || showAccount

    // Re-anchor focus to the selected top tab whenever the tab changes or an overlay closes.
    // Without this, tapping a tab (which does not move focus) or closing Integrations leaves
    // the remote with no focused control, and the next D-pad press lands somewhere random.
    // The Search page has no tab: its results start on the picked filter, its moods on the magnifier.
    LaunchedEffect(state.tab, musicOverlayOpen, state.search.query) {
        if (!musicOverlayOpen) {
            kotlinx.coroutines.delay(300)
            when {
                cameFrom != null -> cameFrom
                state.tab != MusicTab.SEARCH -> topNavFocus
                state.search.submitted -> searchFilterFocus
                else -> search.iconFocus
            }?.tryRequestFocus()
            cameFrom = null
        }
    }

    BackHandler(
        enabled = showNowPlaying || state.detail.open || podcast != null ||
            state.explore.selected != null || openPlaylistId != null || cardPage != null
    ) {
        when {
            showNowPlaying -> showNowPlaying = false
            state.detail.open -> viewModel.closeDetail()
            podcast != null -> podcast = null
            openPlaylistId != null -> openPlaylistId = null
            cardPage != null -> cardPage = null
            else -> viewModel.closeMood()
        }
    }

    // Music is a menu page like Live TV/Sports. At its root, Back opens Nuvio's side menu
    // instead of letting the navigation stack pop back to Home. Overlays and the open menu
    // keep their own Back handling.
    // Like Home: the first Back takes the highlight to the first card of its row, the next one opens the menu.
    val rowBack = com.nuvio.tv.livetv.mui.rememberMuiRowBack()
    BackHandler(enabled = !musicOverlayOpen && !sidebarExpanded) {
        if (rowBack()) return@BackHandler
        if (state.tab == MusicTab.SEARCH) viewModel.leaveSearch() else openNuvioSidebar()
    }

    val likedSongs = remember(liked) { liked.map { it.toSong() } }
    // Drawn by the page whose buttons it closes round: the top bar's, or Now Playing's.
    val quickSettings: @Composable (MenuBar) -> Unit = { bar ->
        MusicSettingsScreen(
            bar = bar,
            onClose = { showSettings = false },
            // Integrations (Last.fm, music sources, your own server) live in ⚙ now, not in the tab row.
            onOpenIntegrations = {
                showSettings = false
                showIntegrations = true
                showWebDav = false
                showNavidrome = false
                showEmby = false
            }
        )
    }

    MusicTextTheme {
      Box(Modifier.fillMaxSize().menuReturn().pageBackground(NuvioTheme.colors.Page)) {
        MusicHeroBackdrop(hero)
        MusicPageBackdrop(pageArt)
        Column(Modifier.fillMaxSize()) {
            // Upright, these pages have only their own name and Back at the top.
            val servicePage = showIntegrations || showSources || showWebDav || showNavidrome || showEmby
            if (!(servicePage && rememberIsMobileView())) MusicTopNavigation(
                selectedTab = state.tab,
                onTabSelected = ::selectTab,
                playback = playback,
                accountName = account.accountName,
                accountAvatar = account.accounts.firstOrNull { it.selected }?.avatar,
                partyRunning = party.running,
                onOpenNowPlaying = { showSettings = false; showNowPlaying = true },
                onStopAndClear = { MusicPlaybackService.stopAndClear(context) },
                onOpenAccount = { cameFrom = barButtons.account; showSettings = false; showAccount = true },
                onOpenSettings = { cameFrom = barButtons.settings; showSettings = !showSettings },
                onOpenParty = { cameFrom = barButtons.party; showSettings = false; showParty = true },
                settings = quickSettings.takeIf { showSettings && !showNowPlaying },
                onOpenNuvioMenu = { openNuvioSidebar() },
                barButtons = barButtons,
                initialFocus = topNavFocus,
                search = search,
                suggestions = state.search.suggestions,
                onSuggest = viewModel::suggestSearch,
                onSearch = ::searchFor,
                onClearSearches = viewModel::clearSearchHistory,
                onBack = pageArt.back,
                pageTitle = if (state.tab != MusicTab.SEARCH) null else state.search.query.ifEmpty { stringResource(R.string.music_home_find_mood) },
                downTarget = if (searchFiltersShown) searchFilterFocus else null
            )
            if (playback.error != null && playback.song == null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 26.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MusicPalette.error.copy(alpha = 0.2f))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = knownText(playback.error.orEmpty()),
                        color = MusicPalette.error,
                        fontSize = MusicType.Body
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    showWebDav -> MusicWebDavScreen(
                        onClose = {
                            showWebDav = false
                            showIntegrations = true
                        },
                        onPlay = { songs, index ->
                            showWebDav = false
                            showIntegrations = false
                            MusicPlayer.playQueue(songs, index)
                            played()
                        }
                    )
                    showNavidrome -> MusicNavidromeScreen(
                        onClose = {
                            showNavidrome = false
                            showIntegrations = true
                        },
                        onPlay = { songs, index ->
                            showNavidrome = false
                            showIntegrations = false
                            MusicPlayer.playQueue(songs, index)
                            played()
                        }
                    )
                    showEmby -> MusicEmbyScreen(
                        onClose = {
                            showEmby = false
                            showIntegrations = true
                        },
                        onPlay = { songs, index ->
                            showEmby = false
                            showIntegrations = false
                            MusicPlayer.playQueue(songs, index)
                            played()
                        }
                    )
                    showSources -> MusicSourcesScreen(
                        onClose = {
                            showSources = false
                            showIntegrations = true
                        }
                    )
                    showIntegrations -> MusicIntegrationsScreen(
                        onClose = { showIntegrations = false },
                        onOpenWebDav = {
                            showIntegrations = false
                            showWebDav = true
                        },
                        onOpenNavidrome = {
                            showIntegrations = false
                            showNavidrome = true
                        },
                        onOpenEmby = {
                            showIntegrations = false
                            showEmby = true
                        },
                        onOpenSources = {
                            showIntegrations = false
                            showSources = true
                        }
                    )
                    state.detail.open -> MusicDetailScreen(
                        state = state.detail,
                        onBack = viewModel::closeDetail,
                        onPlay = { index ->
                            viewModel.playDetail(index) { played() }
                        },
                        onShuffle = {
                            viewModel.shuffleDetail { played() }
                        },
                        pageArt = pageArt,
                        onRetry = {
                            val detail = state.detail
                            viewModel.openDetail(
                                browseId = detail.browseId,
                                title = detail.title,
                                subtitle = detail.subtitle,
                                thumbnailUrl = detail.thumbnailUrl,
                                type = detail.type
                            )
                        },
                        onShelfItemClick = ::openShelfItem,
                        onLoadMore = viewModel::loadMoreDetail
                    )
                    podcast != null -> podcast?.let { show -> PodcastPage(show, onBack = { podcast = null }, onPlayed = { played() }, pageArt = pageArt) }
                    // A mood opened from Home or the Search tab, over whichever it was.
                    state.explore.selected != null -> MusicMoodScreen(
                        state = state.explore,
                        onBack = viewModel::closeMood,
                        onRetry = { state.explore.selected?.let(viewModel::openMood) },
                        onShelfItemClick = ::openShelfItem
                    )
                    cardPage == MusicCardPage.LIKED -> MusicLikedSongsScreen(
                        liked = likedSongs,
                        accountLiked = state.accountLibrary.liked,
                        onBack = { cardPage = null },
                        onPlay = { songs, index -> play(songs, index) },
                        pageArt = pageArt
                    )
                    cardPage == MusicCardPage.NEW -> MusicNewScreen(
                        state = state.explore,
                        onBack = { cardPage = null },
                        onShelfItemClick = ::openShelfItem,
                        onRetry = viewModel::loadExplore
                    )
                    state.tab == MusicTab.HOME -> MusicHomeScreen(
                        state = state.home,
                        hero = hero,
                        moods = state.explore.sections.flatMap { it.items },
                        onMoodClick = viewModel::openMood,
                        onShowAllMoods = { selectTab(MusicTab.SEARCH) },
                        onShelfItemClick = ::openShelfItem,
                        onHeroDetails = { item ->
                            item.browseId?.let { id ->
                                viewModel.openDetail(
                                    browseId = id,
                                    title = item.title,
                                    subtitle = item.subtitle,
                                    thumbnailUrl = item.thumbnailUrl,
                                    type = browseTypeOf(id)
                                )
                            }
                        },
                        onLoadMore = viewModel::loadMoreHome,
                        onRetry = viewModel::loadHome,
                        recentSongs = recents.map { it.toSong() },
                        localPlaylists = playlists,
                        accountPlaylists = state.accountLibrary.playlists,
                        spotifyPlaylists = spotify.playlists,
                        onOpenSpotifyPlaylist = ::openSpotify,
                        likedCount = remember(likedSongs, state.accountLibrary.liked) { allLiked(likedSongs, state.accountLibrary.liked).size },
                        onOpenLiked = { cameFrom = pageCard; cardPage = MusicCardPage.LIKED },
                        likedFocus = pageCard,
                        onOpenPin = { pin ->
                            if (pin.kind == MusicHomePin.KIND_PLAYLIST) {
                                openPlaylistId = pin.id
                                viewModel.selectTab(MusicTab.LIBRARY)
                            } else viewModel.openDetail(
                                browseId = pin.id,
                                title = pin.title,
                                subtitle = pin.subtitle,
                                thumbnailUrl = pin.imageUrl,
                                type = browseTypeOf(pin.id).let { if (it == BrowseType.OTHER) BrowseType.PLAYLIST else it }
                            )
                        },
                        geminiPicks = if (geminiOn.enabled) gemini.picks else GeminiMusicPicks(),
                        geminiGenerating = gemini.generating,
                        homeRows = homeRows,
                        onPlayCurated = { songs, index -> play(songs, index) },
                        onOpenMix = { mix -> viewModel.openMix(mix, KnownText.of(context, mix.name)) },
                        onOpenLocalPlaylist = { playlist ->
                            openPlaylistId = playlist.id
                            viewModel.selectTab(MusicTab.LIBRARY)
                        },
                        onOpenAccountPlaylist = { playlist ->
                            viewModel.openDetail(
                                browseId = "account:playlist:${playlist.id}",
                                title = playlist.title,
                                subtitle = context.getString(R.string.music_screen_playlist),
                                thumbnailUrl = playlist.thumbnailUrl,
                                type = BrowseType.PLAYLIST
                            )
                        }
                    )
                    state.tab == MusicTab.DISCOVER -> MusicDiscoverScreen(
                        onOpenNew = { cameFrom = pageCard; cardPage = MusicCardPage.NEW },
                        onFindSongs = { filters, name ->
                            cameFrom = findSongs
                            viewModel.openDetail(filters.pageId(), name, "", null, BrowseType.PLAYLIST)
                        },
                        findFocus = findSongs,
                        newFocus = pageCard,
                        newCover = state.explore.releases.firstNotNullOfOrNull { it.items.firstOrNull()?.thumbnailUrl },
                        curation = state.home.curation,
                        loading = state.home.curationLoading,
                        onOpenMix = { mix -> viewModel.openMix(mix, KnownText.of(context, mix.name)) },
                        onOpenRelease = { release ->
                            viewModel.openDetail(
                                browseId = release.browseId,
                                title = release.title,
                                subtitle = release.artist,
                                thumbnailUrl = release.thumbnailUrl,
                                type = BrowseType.ALBUM
                            )
                        },
                        onOpenArtist = { artist ->
                            viewModel.openDetail(
                                browseId = artist.browseId,
                                title = artist.name,
                                subtitle = context.getString(R.string.music_p2_artist),
                                thumbnailUrl = artist.thumbnailUrl,
                                type = BrowseType.ARTIST
                            )
                        }
                    )
                    state.tab == MusicTab.LIBRARY && openPlaylist != null ->
                        MusicLocalPlaylistScreen(
                            playlist = openPlaylist,
                            onBack = { openPlaylistId = null },
                            onPlay = { index ->
                                play(openPlaylist.songs.map { it.toSong() }, index)
                            },
                            onShuffle = { play(openPlaylist.songs.map { it.toSong() }.shuffled(), 0) },
                            pageArt = pageArt,
                            onDelete = {
                                MusicLibrary.deletePlaylist(openPlaylist.id)
                                openPlaylistId = null
                            }
                        )
                    state.tab == MusicTab.LIBRARY -> MusicLibraryScreen(
                        liked = likedSongs,
                        recents = recents.map { it.toSong() },
                        playlists = playlists,
                        accountName = account.accountName,
                        accountLiked = state.accountLibrary.liked,
                        accountPlaylists = state.accountLibrary.playlists,
                        spotifyPlaylists = spotify.playlists,
                        onOpenSpotifyPlaylist = ::openSpotify,
                        accountLoading = state.accountLibrary.loading,
                        onRefreshAccount = { viewModel.loadAccountLibrary() },
                        onOpenAccountPlaylist = { playlist ->
                            viewModel.openDetail(
                                browseId = "account:playlist:${playlist.id}",
                                title = playlist.title,
                                subtitle = context.getString(R.string.music_screen_youtube_account),
                                thumbnailUrl = playlist.thumbnailUrl,
                                type = BrowseType.PLAYLIST
                            )
                        },
                        onCreatePlaylist = {
                            val created = MusicLibrary.createPlaylist()
                            openPlaylistId = created.id
                        },
                        onOpenPlaylist = { playlist -> openPlaylistId = playlist.id },
                        onOpenAlbum = { song -> viewModel.openAlbum(song) },
                        onOpenArtist = { song -> viewModel.openArtist(song) },
                        onOpenLocal = { selectTab(MusicTab.LOCAL) },
                        onPlay = { songs, index -> play(songs, index) },
                        onStationPlayed = { played() },
                        pageArt = pageArt,
                    )
                    state.tab == MusicTab.LOCAL -> MusicLocalScreen(
                        onPlay = { songs, index -> play(songs, index) }
                    )
                    state.tab == MusicTab.RADIO -> RadioTab(onPlayed = { played() })
                    state.tab == MusicTab.PODCASTS -> PodcastTab(onOpen = { podcast = it }, onPlayed = { played() })
                    !state.search.submitted -> MusicMoodBrowser(state.explore.sections, viewModel::openMood)
                    else -> MusicSearchScreen(
                        state = state.search,
                        onSubmit = { query ->
                            viewModel.submitSearch(query)
                        },
                        onFilterChange = viewModel::setSearchFilter,
                        onTrackClick = { song ->
                            val songs = state.search.songs
                            val index = songs.indexOfFirst { it.videoId == song.videoId }
                                .coerceAtLeast(0)
                            play(songs, index)
                        },
                        onBrowseClick = { item ->
                            viewModel.openDetail(
                                browseId = item.browseId,
                                title = item.title,
                                subtitle = item.subtitle,
                                thumbnailUrl = item.thumbnailUrl,
                                type = item.type
                            )
                        },
                        onLoadMore = viewModel::loadMoreSearch,
                        onStationPlayed = { played() },
                        onOpenPodcast = { podcast = it },
                        filterFocus = searchFilterFocus,
                        searchFocus = search.iconFocus,
                        onFiltersShown = { searchFiltersShown = it }
                    )
                }
            }
            if (playback.song != null && rememberIsMobileView()) MusicMiniPlayer(
                playback, onOpen = { showSettings = false; showNowPlaying = true }, onStopAndClear = { MusicPlaybackService.stopAndClear(context) }
            )
        }
      }
    }

    if (showWelcome) MusicTextTheme {
        val close = {
            showWelcome = false
            MusicFirstRun.markSeen(context)
        }
        MusicWelcome(
            onYouTube = {
                close()
                accountViewModel.startSignIn()
                showAccount = true
            },
            onSpotify = {
                close()
                connectSpotify()
            },
            onSkip = close
        )
    }

    if (showNowPlaying) {
        MusicNowPlayingDialog(onClose = { showNowPlaying = false }) { panels ->
            MusicNowPlayingScreen(
                panels = panels,
                onClose = { showNowPlaying = false },
                onOpenSettings = { showSettings = !showSettings },
                settings = quickSettings.takeIf { showSettings },
                onOpenMusicVideo = { video, startPositionMs ->
                    MusicVideoSession.begin(video, startPositionMs)
                    showNowPlaying = false
                    onOpenVideo(video)
                },
                onOpenArtist = { song ->
                    if (PodcastEpisode.isEpisode(song)) {
                        if (state.detail.open) viewModel.closeDetail()
                        podcast = PodcastLibrary.showOf(song)
                        showNowPlaying = false
                    } else viewModel.openArtist(song) { showNowPlaying = false }
                },
                onOpenAlbum = { song ->
                    viewModel.openAlbum(song) { showNowPlaying = false }
                }
            )
        }
    }

    // A song was picked to download before any download folder was chosen: ask where downloads go, then carry on.
    val songsWaiting by MusicDownloads.state.collectAsState()
    val folderProfile = com.nuvio.tv.livetv.ondemand.activeDownloadProfile()
    if (songsWaiting.needsFolder.isNotEmpty() && folderProfile != null) {
        com.nuvio.tv.livetv.ondemand.PlaylistDownloadFolderPicker(
            profile = folderProfile,
            onChosen = { MusicDownloads.folderAnswered(true) },
            onDismiss = { MusicDownloads.folderAnswered(false) },
        )
    }

    if (showParty) {
        MusicOverlayDialog(onDismiss = { showParty = false }) {
            MusicPartyScreen(onClose = { showParty = false })
        }
    }

    if (showAccount) {
        MusicOverlayDialog(onDismiss = { showAccount = false }) {
            MusicAccountScreen(
                account = account,
                onClose = { showAccount = false },
                onSignIn = { accountViewModel.startSignIn() },
                onCheckSignIn = accountViewModel::checkSignIn,
                onCancelSignIn = { accountViewModel.cancelSignIn() },
                onSelectAccount = { id ->
                    accountViewModel.selectAccount(id) { viewModel.reloadForAccount() }
                },
                onAddAccount = { accountViewModel.startSignIn() },
                onSignOut = {
                    accountViewModel.signOut { viewModel.reloadForAccount() }
                }
            )
        }
    }
}

@Composable
internal fun MusicTextTheme(content: @Composable () -> Unit) {
    val base = LocalTextStyle.current
    val density = LocalDensity.current
    // Music's text follows the app's font (Settings > Appearance > Fonts) like the other pages.
    androidx.tv.material3.MaterialTheme.typography.bodyMedium.fontFamily?.let { MusicFonts.family = it }
    CompositionLocalProvider(
        LocalNuvioDensity provides density,
        LocalTextStyle provides base.copy(fontFamily = MusicSans),
        // Music is a dense, editorial section; the TV UI reads better slightly tighter than
        // the host shell. One scale here keeps every screen, row and overlay consistent.
        // Interface size (Settings) makes the whole section bigger or smaller, like the other pages.
        LocalDensity provides Density(
            density = density.density * MUSIC_UI_SCALE * ModernPrefs.sizeFactor,
            fontScale = density.fontScale
        )
    ) {
        content()
    }
}

/** A page opened from a card of a tab, which it goes back to: Liked Songs from Home, New from Discover. */
private enum class MusicCardPage { LIKED, NEW }

internal class NowPlayingPanels {
    var showPlaylistPicker by mutableStateOf(false)
    /** Upright: what takes the artwork's place. */
    var inPlaceOfArt by mutableStateOf<NowPlayingTab?>(null)
    var lyricsExpanded by mutableStateOf(false)
    /** Karaoke Mode ([MusicKaraoke]), which stays open from song to song. */
    var karaoke by mutableStateOf(false)
}

// Keep Back registration in the dialog window, outside the rapidly recomposing
// player. Read the current panel at dispatch time, including during track changes.
@Composable
internal fun MusicNowPlayingDialog(
    onClose: () -> Unit,
    content: @Composable (NowPlayingPanels) -> Unit
) {
    val panels = remember { NowPlayingPanels() }
    MusicOverlayDialog(
        dismissOnBackPress = true,
        holdScreenSaver = true,
        onDismiss = {
            when {
                panels.showPlaylistPicker -> panels.showPlaylistPicker = false
                panels.karaoke -> panels.karaoke = false
                panels.lyricsExpanded -> panels.lyricsExpanded = false
                panels.inPlaceOfArt != null -> panels.inPlaceOfArt = null
                else -> onClose()
            }
        }
    ) {
        content(panels)
    }
}

@Composable
private fun MusicOverlayDialog(
    onDismiss: () -> Unit,
    dismissOnBackPress: Boolean = false,
    holdScreenSaver: Boolean = false,
    content: @Composable () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = false
        )
    ) {
        // Remote presses here count as activity; Now playing also keeps the screen saver away while open.
        com.nuvio.tv.ui.screens.ambient.AmbientWatchingWindow(watching = holdScreenSaver)
        // On a phone or tablet, held either way, the clock (and upright the camera's hole) is at the top: the page's background goes behind them, the rest stays clear.
        val top = if (rememberIsMobileView() || rememberIsPhoneDevice()) WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top) else WindowInsets(0)
        val room = rememberUpdatedState(top.getTop(LocalDensity.current))
        CompositionLocalProvider(LocalStatusBarRoom provides remember { { room.value } }) {
            MusicTextTheme {
                Box(Modifier.fillMaxSize().windowInsetsPadding(top)) {
                    content()
                }
            }
        }
    }
}

/** The browse id prefixes YouTube Music uses, for cards that don't carry a type. */
private fun browseTypeOf(browseId: String): BrowseType = when {
    browseId.startsWith("MPREb") -> BrowseType.ALBUM
    browseId.startsWith("UC") -> BrowseType.ARTIST
    browseId.startsWith("VL") || browseId.startsWith("PL") ||
        browseId.startsWith("OLAK5uy_") -> BrowseType.PLAYLIST
    else -> BrowseType.OTHER
}
