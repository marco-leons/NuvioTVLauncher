package com.nuvio.tv.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.music.MusicHomeRow
import com.nuvio.tv.music.MusicHomeRows
import com.nuvio.tv.youtube.YouTubeSettings
import com.nuvio.tv.youtube.YtTab

/** The row that opens the page where things are moved and hidden: it stands alone and in the theme's colour. */
@Composable
internal fun EditPageRow(@StringRes title: Int, @StringRes about: Int, modifier: Modifier, onClick: () -> Unit) = NarrowSettingsGroup(null, accent = true) {
    NarrowSettingsRow(stringResource(title), onClick, modifier, value = stringResource(about), icon = Icons.Default.Edit)
}

/** Edit Music Home: the rows of Music's own Home. */
@Composable
internal fun EditMusicHomeRow(profile: Int, modifier: Modifier) {
    val context = LocalContext.current
    LaunchedEffect(profile) {
        MusicHomeRows.init(context)
        MusicHomeRows.useProfile(profile)
    }
    val config by MusicHomeRows.config.collectAsState()
    var open by remember { mutableStateOf(false) }
    EditPageRow(R.string.popout_edit_music, R.string.popout_edit_rows_about, modifier) { open = true }
    if (!open) return
    EditListPage(
        title = stringResource(R.string.popout_edit_music), about = stringResource(R.string.popout_edit_rows_about),
        lines = config.order.map { row -> EditLine(row.id, stringResource(row.labelRes), row.icon, on = row !in config.hidden) { MusicHomeRows.toggleHidden(row) } },
        tiles = true,
        onMove = { key, by -> MusicHomeRow.fromId(key)?.let { MusicHomeRows.move(it, by) } },
        onReset = { MusicHomeRows.reset() }, onClose = { open = false }
    )
}

/** Edit nuTube: the tabs at the top of its page. One always stays. */
@Composable
internal fun EditNuTubeRow(modifier: Modifier) {
    val context = LocalContext.current
    var order by remember { mutableStateOf(YouTubeSettings.tabOrder(context)) }
    var hidden by remember { mutableStateOf(YouTubeSettings.hiddenTabs(context)) }
    var open by remember { mutableStateOf(false) }
    EditPageRow(R.string.popout_edit_nutube, R.string.popout_edit_tabs_about, modifier) { open = true }
    if (!open) return
    fun show(tab: YtTab, on: Boolean) {
        YouTubeSettings.setTabVisible(context, tab, on)
        hidden = YouTubeSettings.hiddenTabs(context)
    }
    fun put(next: List<YtTab>) {
        order = next
        YouTubeSettings.setTabOrder(context, next)
    }
    val left = order.count { it.name !in hidden }
    EditListPage(
        title = stringResource(R.string.popout_edit_nutube), about = stringResource(R.string.popout_edit_tabs_about),
        lines = order.map { tab ->
            val on = tab.name !in hidden
            EditLine(
                tab.name, stringResource(tab.titleRes), tab.icon, on, about = if (on && tab.needsSignIn) stringResource(R.string.nutube_needs_account) else "",
                canToggle = !on || left > 1
            ) { show(tab, !on) }
        },
        tiles = true,
        onMove = { key, by ->
            val at = order.indexOfFirst { it.name == key }
            put(order.toMutableList().apply { add(at + by, removeAt(at)) })
        },
        onReset = {
            put(YtTab.entries)
            YtTab.entries.forEach { show(it, on = true) }
        },
        onClose = { open = false }
    )
}

/** Edit Sidebar: its pages and the apps pinned to it. */
@Composable
internal fun EditSidebarRow(lines: List<EditLine>, modifier: Modifier, onMove: (String, Int) -> Unit, onReset: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    EditPageRow(R.string.popout_edit_sidebar, R.string.popout_edit_sidebar_about, modifier) { open = true }
    if (open) EditListPage(
        title = stringResource(R.string.popout_edit_sidebar), about = stringResource(R.string.popout_edit_sidebar_about), lines = lines, tiles = false,
        onMove = onMove, onReset = onReset, onClose = { open = false }
    )
}

private val MusicHomeRow.icon: ImageVector
    get() = when (this) {
        MusicHomeRow.PINS -> Icons.Default.PushPin
        MusicHomeRow.PLAYLISTS -> Icons.Default.QueueMusic
        MusicHomeRow.QUICK_PICKS -> Icons.Default.Bolt
        MusicHomeRow.DAILY_MIXES -> Icons.Default.Shuffle
        MusicHomeRow.JUMP_BACK -> Icons.Default.History
        MusicHomeRow.ON_REPEAT -> Icons.Default.Repeat
        MusicHomeRow.BECAUSE -> Icons.Default.ThumbUp
        MusicHomeRow.FORGOTTEN -> Icons.Default.Restore
        MusicHomeRow.GEMINI_TRACKS -> Icons.Default.AutoAwesome
        MusicHomeRow.GEMINI_ALBUMS -> Icons.Default.Album
        MusicHomeRow.RADIO -> Icons.Default.Radio
        MusicHomeRow.MOODS -> Icons.Default.Mood
    }

private val YtTab.icon: ImageVector
    get() = when (this) {
        YtTab.HOME -> Icons.Default.Home
        YtTab.SUBSCRIPTIONS -> Icons.Default.Subscriptions
        YtTab.LIBRARY -> Icons.Default.VideoLibrary
        YtTab.LIVE -> Icons.Default.LiveTv
        YtTab.MUSIC -> Icons.Default.MusicNote
        YtTab.GAMING -> Icons.Default.SportsEsports
        YtTab.NEWS -> Icons.Default.Newspaper
        YtTab.SPORTS -> Icons.Default.EmojiEvents
        YtTab.SHORTS -> Icons.Default.Bolt
    }
