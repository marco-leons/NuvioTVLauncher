package com.nuvio.tv.ui.screens.appstore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.appstore.InstalledPackage
import com.nuvio.tv.core.appstore.StoreFile
import com.nuvio.tv.core.appstore.StoreWork
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.skinShape
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady

/** The pop-up of one app: what it is, where it comes from, and its buttons: install, update, open, Google Play. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StoreDetailsDialog(details: StoreDetails, installed: InstalledPackage?, work: StoreWork?, actions: AppStoreActions) {
    val app = details.app
    val file = details.file
    val busy = work != null && work !is StoreWork.Failed
    NuvioDialog(onDismiss = actions.onClose, title = app.name, subtitle = app.summary.ifBlank { null }, width = DETAILS_WIDTH) {
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)) {
            StoreIcon(app, Modifier.size(ICON).clip(skinShape(NuvioTheme.skin.parts.rowCorner)))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                    if (busy || (details.looking && app.open)) LoadingIndicator(size = NuvioTheme.spacing.lg)
                    Text(status(details, installed, work), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextPrimary)
                }
                if (!app.tv) Text(stringResource(R.string.app_store_phone_app), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
                details.description?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, maxLines = DESCRIPTION_LINES, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        FlowRow(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) { Buttons(app.play, file.takeUnless { busy }, installed, details.looking || busy, actions) }
    }
}

@Composable
private fun Buttons(play: Boolean, file: StoreFile?, installed: InstalledPackage?, wait: Boolean, actions: AppStoreActions) {
    val first = remember { FocusRequester() }
    // Install or Update takes the highlight once it is there, else the first of the others.
    val top = when {
        file != null -> INSTALL
        installed != null -> OPEN
        play -> PLAY
        else -> CLOSE
    }
    LaunchedEffect(top, wait) { requestFocusWhenReady(first) }
    fun place(name: String) = if (name == top) Modifier.focusRequester(first) else Modifier
    if (file != null) NuvioActionButton(
        stringResource(if (installed == null) R.string.update_install else R.string.app_store_update), { actions.onInstall(file) }, place(INSTALL), primary = true
    )
    if (installed != null) NuvioActionButton(stringResource(R.string.app_action_open), actions.onLaunch, place(OPEN))
    if (play) NuvioActionButton(stringResource(R.string.app_store_open_play), actions.onPlay, place(PLAY))
    NuvioActionButton(stringResource(R.string.action_close), actions.onClose, place(CLOSE))
}

@Composable
private fun status(details: StoreDetails, installed: InstalledPackage?, work: StoreWork?): String {
    val app = details.app
    val file = details.file
    return when {
        work != null -> workText(work)
        installed?.fromPlay == true -> stringResource(R.string.app_store_from_play)
        file != null -> fileText(file, installed)
        details.looking && app.open -> stringResource(R.string.app_store_looking)
        installed != null -> stringResource(if (app.open) R.string.app_store_up_to_date else R.string.app_store_installed)
        app.play -> stringResource(R.string.app_store_google_play)
        else -> stringResource(R.string.app_store_no_file)
    }
}

private const val INSTALL = "install"
private const val OPEN = "open"
private const val PLAY = "play"
private const val CLOSE = "close"
private const val DESCRIPTION_LINES = 6
private val DETAILS_WIDTH = 640.dp
private val ICON = 112.dp
