package com.nuvio.tv.ui.screens.gaming

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.gaming.GamingParts
import com.nuvio.tv.livetv.ui.rememberHomeWideCardSize
import com.nuvio.tv.mobile.MobileTopLine
import com.nuvio.tv.mobile.besideMenuPill
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.components.TabLine
import com.nuvio.tv.ui.components.menuReturn
import com.nuvio.tv.ui.screens.ambient.LocalAmbientIdleController
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.screens.today.WhileSeen
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.flow.MutableStateFlow

internal enum class GamingTab(@param:StringRes val title: Int) {
    PC(R.string.gaming_tab_pc), RETRO(R.string.gaming_tab_retro), CHESS(R.string.gaming_tab_chess)
}

/** Games: from a PC, from old consoles, and chess on Lichess. */
@Composable
internal fun GamingScreen(onAllSettings: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(GamingTab.PC) }
    val content = remember { FocusRequester() }
    GamingPage(tab, { tab = it }, onAllSettings) {
        when (tab) {
            GamingTab.PC -> PcGamesTab(rememberHomeWideCardSize().width * COVER_SHARE, content)
            GamingTab.RETRO -> RetroTab(content)
            GamingTab.CHESS -> ChessTab(content)
        }
    }
}

/** The page's line of tabs over [content]. Old games aren't there where their engine can't be downloaded. */
@Composable
internal fun GamingPage(tab: GamingTab, onTab: (GamingTab) -> Unit, onSettings: () -> Unit, content: @Composable () -> Unit) {
    val upright = rememberIsMobileView()
    val edge = if (upright) NuvioTheme.spacing.lg else NuvioTheme.spacing.xl
    val tabFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(tabFocus) }
    Column(Modifier.fillMaxSize().menuReturn().padding(start = edge, end = edge, top = edge)) {
        val tabs: @Composable () -> Unit = {
            GamingTab.entries.filter { it != GamingTab.RETRO || GamingParts.supported }.forEach { NuvioTab(stringResource(it.title), it == tab, { onTab(it) }) }
        }
        val settings: @Composable () -> Unit = { NuvioRoundButton(Icons.Filled.Settings, stringResource(R.string.top_bar_settings), onSettings) }
        if (upright) MobileTopLine(buttons = settings, tabs = tabs)
        else TabLine(selectedTab = tabFocus) {
            Row(
                Modifier.fillMaxWidth().besideMenuPill(edge).padding(horizontal = NUVIO_TAB_LIFT_ROOM), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
            ) {
                tabs()
                Box(Modifier.weight(1f))
                settings()
            }
        }
        content()
    }
}

/** Runs [work] while the page is what the TV shows, so not behind a game, another app or the screensaver. */
@Composable
internal fun WhileOnPage(key: Any, work: suspend () -> Unit) {
    val idle = LocalAmbientIdleController.current
    val saver by remember(idle) { idle?.isShowing ?: MutableStateFlow(false) }.collectAsState()
    WhileSeen(!saver, key, work)
}

/** A PC game's upright cover beside Home's wide cards. */
private const val COVER_SHARE = 0.6f
