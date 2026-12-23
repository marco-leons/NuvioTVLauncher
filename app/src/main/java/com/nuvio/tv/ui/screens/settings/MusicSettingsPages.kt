package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.music.bitchord.data.model.Song
import com.nuvio.tv.R
import com.nuvio.tv.music.EmbyMusicSetupDialog
import com.nuvio.tv.music.MusicAccountScreen
import com.nuvio.tv.music.MusicAddonRegistry
import com.nuvio.tv.music.MusicEmby
import com.nuvio.tv.music.MusicEmbyScreen
import com.nuvio.tv.music.MusicGeminiViewModel
import com.nuvio.tv.music.MusicIntegrationsScreen
import com.nuvio.tv.music.MusicNavidrome
import com.nuvio.tv.music.MusicNavidromeScreen
import com.nuvio.tv.music.MusicOverlayDialog
import com.nuvio.tv.music.MusicPlayer
import com.nuvio.tv.music.MusicScrobbler
import com.nuvio.tv.music.MusicSettingsList
import com.nuvio.tv.music.MusicSourcesScreen
import com.nuvio.tv.music.MusicSpotifyWebSession
import com.nuvio.tv.music.MusicWebDav
import com.nuvio.tv.music.MusicWebDavScreen
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.AccountScope
import com.nuvio.tv.youtube.YouTubeAccountViewModel

/** Settings → nuTube & Music → Music: the same settings the music player's own button opens. */
@Composable
internal fun MusicSettingsPage(initialFocusRequester: FocusRequester?) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.settings_music),
            subtitle = stringResource(R.string.settings_music_subtitle)
        )
        SettingsGroupCard(modifier = Modifier.fillMaxWidth().weight(1f)) {
            MusicSettingsList(initialFocusRequester)
        }
    }
}

private enum class MusicAccountPanel { YOUTUBE, SERVICES, NAVIDROME, EMBY, EMBY_SETUP, WEBDAV, SOURCES }

/** Settings → nuTube & Music → Music Accounts: each service and server, opening Music's own panel for it. */
@Composable
internal fun MusicAccountsSettingsContent(initialFocusRequester: FocusRequester?) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        MusicWebDav.init(context)
        MusicNavidrome.init(context)
        MusicEmby.init(context)
        MusicScrobbler.init(context)
        MusicAddonRegistry.init(context)
        MusicSpotifyWebSession.init(context)
    }
    // Its own copy: Music keeps a YouTube profile choice separate from nuTube's.
    val youTube: YouTubeAccountViewModel = hiltViewModel(key = "music_account")
    remember(youTube) { youTube.useScope(AccountScope.MUSIC) }
    LaunchedEffect(youTube) { youTube.refresh() }
    val account by youTube.state.collectAsState()
    val spotify by MusicSpotifyWebSession.state.collectAsState()
    val lastFm by MusicScrobbler.config.collectAsState()
    val geminiViewModel: MusicGeminiViewModel = hiltViewModel()
    val gemini by geminiViewModel.state.collectAsState()
    val navidrome by MusicNavidrome.config.collectAsState()
    val emby by MusicEmby.config.collectAsState()
    val webDav by MusicWebDav.config.collectAsState()
    val sources by MusicAddonRegistry.configs.collectAsState()
    var panel by remember { mutableStateOf<MusicAccountPanel?>(null) }

    val connected = stringResource(R.string.settings_music_connected)
    val notConnected = stringResource(R.string.settings_music_not_connected)
    fun state(on: Boolean, name: String? = null) = if (on) name?.takeIf { it.isNotBlank() } ?: connected else notConnected

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.settings_music_accounts),
            subtitle = stringResource(R.string.settings_music_accounts_subtitle)
        )
        SettingsGroupCard(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)
            ) {
                SettingsActionRow(
                    title = stringResource(R.string.music_account_title),
                    subtitle = stringResource(R.string.settings_music_youtube_desc),
                    value = state(account.signedIn, account.accountName),
                    onClick = { panel = MusicAccountPanel.YOUTUBE },
                    modifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
                )
                SettingsActionRow(
                    title = stringResource(R.string.settings_music_spotify),
                    subtitle = stringResource(R.string.settings_music_spotify_desc),
                    value = state(spotify.connected, spotify.accountName),
                    onClick = { panel = MusicAccountPanel.SERVICES }
                )
                SettingsActionRow(
                    title = stringResource(R.string.music_integrations_lastfm),
                    subtitle = stringResource(R.string.settings_music_lastfm_desc),
                    value = state(lastFm.configured, lastFm.username),
                    onClick = { panel = MusicAccountPanel.SERVICES }
                )
                SettingsActionRow(
                    title = stringResource(R.string.settings_music_gemini),
                    subtitle = stringResource(R.string.settings_music_gemini_desc),
                    value = state(gemini.configured),
                    onClick = { panel = MusicAccountPanel.SERVICES }
                )
                SettingsSectionLabel(stringResource(R.string.settings_music_own_servers))
                SettingsActionRow(
                    title = stringResource(R.string.music_integrations_navidrome),
                    subtitle = stringResource(R.string.music_integrations_navidrome_help),
                    value = state(navidrome.configured),
                    onClick = { panel = MusicAccountPanel.NAVIDROME }
                )
                SettingsActionRow(
                    title = stringResource(R.string.settings_music_emby),
                    subtitle = stringResource(R.string.settings_music_emby_desc),
                    value = state(emby.configured),
                    onClick = { panel = if (emby.configured) MusicAccountPanel.SERVICES else MusicAccountPanel.EMBY_SETUP }
                )
                SettingsActionRow(
                    title = stringResource(R.string.music_integrations_webdav),
                    subtitle = stringResource(R.string.music_integrations_webdav_help),
                    value = state(webDav.configured),
                    onClick = { panel = MusicAccountPanel.WEBDAV }
                )
                SettingsActionRow(
                    title = stringResource(R.string.settings_music_sources),
                    subtitle = stringResource(R.string.settings_music_sources_desc),
                    value = if (sources.isEmpty()) null else sources.count { it.enabled }.toString(),
                    onClick = { panel = MusicAccountPanel.SOURCES }
                )
            }
        }
    }

    val close = { panel = null }
    fun play(songs: List<Song>, index: Int) {
        MusicPlayer.init(context)
        MusicPlayer.playQueue(songs, index)
        close()
    }
    when (panel) {
        null -> Unit
        MusicAccountPanel.EMBY_SETUP -> EmbyMusicSetupDialog(initial = emby, onDismiss = close)
        else -> MusicOverlayDialog(onDismiss = close) {
            when (panel) {
                MusicAccountPanel.YOUTUBE -> MusicAccountScreen(
                    account = account,
                    onClose = close,
                    onSignIn = { youTube.startSignIn() },
                    onCancelSignIn = { youTube.cancelSignIn() },
                    onSelectAccount = { id -> youTube.selectAccount(id) },
                    onAddAccount = { youTube.startSignIn() },
                    onSignOut = { youTube.signOut() }
                )
                MusicAccountPanel.SERVICES -> MusicIntegrationsScreen(
                    onClose = close,
                    onOpenWebDav = { panel = MusicAccountPanel.WEBDAV },
                    onOpenNavidrome = { panel = MusicAccountPanel.NAVIDROME },
                    onOpenEmby = { panel = MusicAccountPanel.EMBY },
                    onOpenSources = { panel = MusicAccountPanel.SOURCES }
                )
                MusicAccountPanel.NAVIDROME -> MusicNavidromeScreen(onClose = close, onPlay = ::play)
                MusicAccountPanel.EMBY -> MusicEmbyScreen(onClose = close, onPlay = ::play)
                MusicAccountPanel.WEBDAV -> MusicWebDavScreen(onClose = close, onPlay = ::play)
                MusicAccountPanel.SOURCES -> MusicSourcesScreen(onClose = close)
                MusicAccountPanel.EMBY_SETUP, null -> Unit
            }
        }
    }
}
