package com.nuvio.tv.livetv.ondemand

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
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ActiveProfile
import com.nuvio.tv.livetv.calendar.CalendarEntryPoint
import com.nuvio.tv.livetv.calendar.CalendarRepository
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.util.tryRequestFocus
import dagger.hilt.android.EntryPointAccessors

/** Under [NEW_EPISODE_DOWNLOADS] while it is on: picks the shows, from those on the Calendar, and the folder when there is none yet. */
@Composable
internal fun NewEpisodeShowsRow() {
    val context = LocalContext.current
    val on by remember { NEW_EPISODE_DOWNLOADS.on(context) }.collectAsState()
    if (!on) return
    val calendar = remember { EntryPointAccessors.fromApplication(context.applicationContext, CalendarEntryPoint::class.java).liveCalendarRepository() }
    val profile = ActiveProfile.id
    val folder by remember(profile) { vodDownloads(context).folder(profile) }.collectAsState()
    val picked by remember(profile) { NewEpisodeShows.picked(context, profile) }.collectAsState()
    val following by calendar.following.collectAsState()
    val shows = remember(following) {
        following.map { it.follow }.filter { CalendarRepository.isSeries(it.type) && it.pickId.startsWith("tt") }.distinctBy { it.pickId }
    }
    var choosing by remember { mutableStateOf(false) }
    var choosingFolder by remember { mutableStateOf(false) }
    SettingsActionRow(
        title = stringResource(R.string.new_episode_shows),
        subtitle = stringResource(
            when {
                shows.isEmpty() -> R.string.new_episode_shows_empty
                folder == null -> R.string.new_episode_shows_folder
                else -> R.string.new_episode_shows_sub
            }
        ),
        value = shows.count { it.pickId in picked }.takeIf { it > 0 }?.toString(),
        enabled = shows.isNotEmpty(),
        onClick = { if (folder == null) choosingFolder = true else choosing = true }
    )
    if (choosingFolder) PlaylistDownloadFolderPicker(profile, onChosen = { choosingFolder = false; choosing = true }, onDismiss = { choosingFolder = false })
    if (!choosing) return
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.tryRequestFocus() }
    NuvioMenuDialog(title = stringResource(R.string.new_episode_shows), onDismiss = { choosing = false }, suppressFirstKeyUp = false) {
        shows.forEachIndexed { i, show ->
            val chosen = show.pickId in picked
            NuvioMenuRow(
                show.name,
                onClick = { NewEpisodeShows.set(context, profile, show.pickId, !chosen) },
                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                value = if (chosen) stringResource(R.string.new_episode_shows_picked) else null
            )
        }
    }
}
