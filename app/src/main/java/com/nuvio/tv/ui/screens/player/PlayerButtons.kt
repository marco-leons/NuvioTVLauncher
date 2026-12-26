package com.nuvio.tv.ui.screens.player

import android.content.Context
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ActiveProfile
import com.nuvio.tv.ui.screens.home.parseStoredOrder
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The player's buttons after Play, in their stock order. The names are saved, so they must never change. What comes after
 * [MORE], the arrow, only shows once the arrow is pressed.
 */
internal enum class PlayerButton(@param:StringRes val label: Int, val icon: ImageVector, @param:RawRes val drawing: Int? = null) {
    NEXT_EPISODE(R.string.next_episode_label, Icons.Default.SkipNext),
    SUBTITLES(R.string.cd_subtitles, Icons.Default.ClosedCaption, R.raw.ic_player_subtitles),
    AUDIO(R.string.cd_audio_tracks, Icons.AutoMirrored.Filled.VolumeUp, R.raw.ic_player_audio_filled),
    CHAPTERS(R.string.player_chapters, Icons.AutoMirrored.Filled.Toc),
    SOURCES(R.string.cd_sources, Icons.Default.SwapHoriz, R.raw.ic_player_source),
    // In the main row: a disc's extras are easy to miss behind the arrow.
    DISC_TITLES(R.string.player_disc_titles, Icons.Default.Album),
    EPISODES(R.string.cd_episodes, Icons.AutoMirrored.Filled.List, R.raw.ic_player_episodes),
    WATCH_PARTY(R.string.party_title, Icons.Rounded.Groups),
    RECAP(R.string.recap_title, Icons.Default.AutoStories),
    MORE(R.string.cd_more_actions, Icons.AutoMirrored.Filled.KeyboardArrowRight),
    SPEED(R.string.cd_playback_speed, Icons.Default.Speed),
    ASPECT_RATIO(R.string.cd_aspect_ratio, Icons.Default.AspectRatio, R.raw.ic_player_aspect_ratio),
    SAVE_TO_PLAYLIST(R.string.nutube_save_to_playlist, Icons.Default.PlaylistAdd),
    ZOOM(R.string.player_zoom_title, Icons.Default.ZoomIn),
    PLAYER_ENGINE(R.string.cd_switch_player_engine, Icons.Default.SwapHoriz),
    EXTERNAL_PLAYER(R.string.cd_open_external_player, Icons.AutoMirrored.Filled.OpenInNew),
    STREAM_INFO(R.string.cd_stream_info, Icons.Default.Info),
    DEAD_LINK(R.string.player_mark_link_not_working, Icons.Default.Close),
    REPORT(R.string.player_report_issue, Icons.Default.BugReport)
}

/** The buttons in the viewer's [order], and those they took away. */
internal data class PlayerButtonLayout(val order: List<PlayerButton>, val hidden: Set<PlayerButton> = emptySet()) {
    private val shown get() = order.filterNot { it in hidden && it != PlayerButton.MORE }
    /** What is always in the row. */
    val front: List<PlayerButton> get() = shown.takeWhile { it != PlayerButton.MORE }
    /** What the arrow brings up. */
    val behind: List<PlayerButton> get() = shown.dropWhile { it != PlayerButton.MORE }.drop(1)
}

/** How each profile arranged the player's buttons (Experimental › Settings › Player Buttons). Setup Sync carries it. */
internal object PlayerButtons {
    const val PREFS = "launcher_player_buttons"
    private const val ORDER = "order"
    private const val HIDDEN = "hidden"
    private val changes = MutableStateFlow(0)

    fun get(context: Context): PlayerButtonLayout {
        val prefs = ActiveProfile.prefsFor(context, PREFS, ActiveProfile.id)
        val hidden = prefs.getString(HIDDEN, null).orEmpty().split(',').mapNotNull { name -> PlayerButton.entries.firstOrNull { it.name == name } }.toSet()
        return PlayerButtonLayout(parseStoredOrder(prefs.getString(ORDER, null), PlayerButton.entries), hidden)
    }

    fun set(context: Context, layout: PlayerButtonLayout) {
        ActiveProfile.prefsFor(context, PREFS, ActiveProfile.id).edit()
            .putString(ORDER, layout.order.joinToString(",") { it.name })
            .putString(HIDDEN, layout.hidden.joinToString(",") { it.name })
            .apply()
        reload()
    }

    /** Back to the app's own order, with every button shown. */
    fun reset(context: Context) {
        ActiveProfile.prefsFor(context, PREFS, ActiveProfile.id).edit().remove(ORDER).remove(HIDDEN).apply()
        reload()
    }

    /** Settings Sync wrote this from another TV: read it again. */
    fun reload() { changes.value++ }

    @Composable
    fun remembered(): PlayerButtonLayout {
        val context = LocalContext.current
        val change by changes.collectAsState()
        return remember(change) { get(context) }
    }
}
