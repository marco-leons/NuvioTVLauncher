package com.nuvio.tv.ui.screens.gaming

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.gaming.GamingParts
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioRowCard
import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.ui.components.skinShape
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.screens.settings.PanelSwitch
import com.nuvio.tv.ui.screens.today.Line
import com.nuvio.tv.ui.screens.today.SmallLine
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlin.math.roundToInt

/** A row of the Gaming page that opens something. */
@Composable
internal fun GamingEntry(
    icon: ImageVector, title: String, about: String, onClick: () -> Unit, modifier: Modifier = Modifier, end: @Composable RowScope.() -> Unit = {}
) = NuvioRowCard(onClick, modifier) {
    Row(
        Modifier.fillMaxWidth().padding(NuvioTheme.spacing.lg), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        Icon(icon, contentDescription = null, tint = NuvioTheme.colors.Secondary, modifier = Modifier.size(NuvioTheme.spacing.xxl))
        Column(Modifier.weight(1f)) {
            Line(title, style = MaterialTheme.typography.titleMedium)
            SmallLine(about, lines = 3)
        }
        end()
    }
}

/** "5 MB". */
@Composable
internal fun megabytes(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

/** Downloads [parts] one after another, then says so and closes. Back stops it. */
@Composable
internal fun DownloadDialog(title: String, parts: List<String>, onDone: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var attempt by remember { mutableStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        failed = false
        for (part in parts) if (GamingParts.download(context, part) != null) { failed = true; return@LaunchedEffect }
        onDone()
    }
    val progress by GamingParts.progress.collectAsState()
    val done = parts.count { it !in progress && GamingParts.has(context, it) }
    DownloadContent(title, (done + parts.sumOf { (progress[it] ?: 0f).toDouble() }).toFloat() / parts.size, failed, { attempt++ }, onDismiss)
}

@Composable
internal fun DownloadContent(title: String, share: Float, failed: Boolean, onAgain: () -> Unit, onDismiss: () -> Unit) =
    NuvioDialog(onDismiss, title, stringResource(if (failed) R.string.gaming_download_failed else R.string.gaming_download_about), suppressFirstKeyUp = false) {
        val first = remember { FocusRequester() }
        LaunchedEffect(failed) { requestFocusWhenReady(first) }
        if (!failed) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            LoadingIndicator(size = NuvioTheme.spacing.xl)
            Line(stringResource(R.string.gaming_percent, (share * 100).roundToInt().coerceIn(0, 100)))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            if (failed) NuvioActionButton(stringResource(R.string.action_retry), onAgain, Modifier.focusRequester(first), primary = true)
            NuvioActionButton(stringResource(R.string.action_cancel), onDismiss, if (failed) Modifier else Modifier.focusRequester(first))
        }
    }

// ---- Over a running game ----

/** What went wrong with a game, and the way back. [said] is what the PC itself said. */
@Composable
internal fun GameProblemDialog(name: String, @StringRes why: Int, said: String? = null, onClose: () -> Unit) = NuvioDialog(onClose, name, stringResource(why), suppressFirstKeyUp = false) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(first) }
    if (said != null) SmallLine(said, lines = 4)
    NuvioActionButton(stringResource(R.string.action_close), onClose, Modifier.focusRequester(first), primary = true)
}

@Composable
internal fun StreamWaiting(game: String, pc: String) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)) {
    LoadingIndicator()
    Text(stringResource(R.string.gaming_stream_starting, game, pc), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary, textAlign = TextAlign.Center)
}

/** A short line over the picture. */
@Composable
internal fun GameNotice(@StringRes text: Int, modifier: Modifier = Modifier) = Box(
    modifier.padding(NuvioTheme.spacing.lg).skinCard(skinShape(NuvioTheme.skin.parts.rowCorner), NuvioTheme.colors.BackgroundCard).padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm)
) { Line(stringResource(text)) }

@Composable
internal fun StreamMenu(game: String, remoteIsMouse: Boolean, onResume: () -> Unit, onMouse: () -> Unit, onLeave: () -> Unit, onQuit: () -> Unit) =
    GamingMenu(game, stringResource(R.string.gaming_stream_menu_sub), onResume) { first ->
        NuvioMenuRow(stringResource(R.string.gaming_go_on), onResume, Modifier.focusRequester(first))
        PanelSwitch(stringResource(R.string.gaming_remote_mouse), remoteIsMouse, onClick = onMouse)
        NuvioMenuRow(stringResource(R.string.gaming_stream_leave), onLeave, description = stringResource(R.string.gaming_stream_leave_sub))
        NuvioMenuRow(stringResource(R.string.gaming_stream_quit), onQuit, description = stringResource(R.string.gaming_stream_quit_sub))
    }

@Composable
internal fun RetroMenu(game: String, hasKept: Boolean, onResume: () -> Unit, onKeep: () -> Unit, onReturn: () -> Unit, onRestart: () -> Unit, onLeave: () -> Unit) =
    GamingMenu(game, stringResource(R.string.gaming_retro_menu_sub), onResume) { first ->
        NuvioMenuRow(stringResource(R.string.gaming_go_on), onResume, Modifier.focusRequester(first))
        NuvioMenuRow(stringResource(R.string.gaming_retro_keep), onKeep)
        if (hasKept) NuvioMenuRow(stringResource(R.string.gaming_retro_return), onReturn)
        NuvioMenuRow(stringResource(R.string.gaming_retro_restart), onRestart)
        NuvioMenuRow(stringResource(R.string.gaming_retro_leave), onLeave, description = stringResource(R.string.gaming_retro_leave_sub))
    }

/** A menu of the Gaming page whose highlight starts on the row that gets the requester. */
@Composable
internal fun GamingMenu(title: String, about: String?, onDismiss: () -> Unit, rows: @Composable (FocusRequester) -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(first) }
    NuvioMenuDialog(title, onDismiss, subtitle = about, suppressFirstKeyUp = false) { rows(first) }
}
