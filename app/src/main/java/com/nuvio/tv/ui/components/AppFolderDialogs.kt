package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppFolderActions
import com.nuvio.tv.core.apps.InstalledApp
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.settings.SettingsToggleRow
import com.nuvio.tv.ui.theme.NuvioTheme

/** The folder rows of an app's menu: put it in one or take it out; on a folder, choose its apps or remove it. */
@Composable
internal fun AppFolderRows(app: InstalledApp, actions: AppFolderActions, onDone: () -> Unit) {
    var step by remember { mutableStateOf<FolderStep?>(null) }
    if (app.folder != null) {
        // What is in a locked folder needs the PIN to see or change.
        NuvioMenuRow(stringResource(R.string.app_folder_choose_apps), onClick = { step = if (app.locked) FolderStep.PIN_FOR_APPS else FolderStep.APPS })
        NuvioMenuRow(stringResource(R.string.app_folder_remove), onClick = { step = if (app.locked) FolderStep.PIN_TO_REMOVE else FolderStep.REMOVE })
    } else if (app.inFolder != null) {
        NuvioMenuRow(stringResource(R.string.app_folder_take_out), onClick = { onDone(); actions.takeOut() })
    } else {
        NuvioMenuRow(stringResource(R.string.app_folder_put_in), onClick = { step = if (actions.folders.isEmpty()) FolderStep.NEW else FolderStep.PICK })
    }
    val back = { step = null }
    when (step) {
        null -> Unit
        FolderStep.PICK -> FolderPicker(app, actions, onNew = { step = FolderStep.NEW }, onDone = onDone, onDismiss = back)
        FolderStep.NEW -> {
            val usual = stringResource(R.string.app_folder_default_name)
            AppNameDialog(
                title = stringResource(R.string.app_folder_new_name), initial = "",
                onSave = { name -> onDone(); actions.create(name.ifBlank { usual }) }, onDismiss = back
            )
        }
        FolderStep.PIN_FOR_APPS -> AppPinDialog(app.label, stringResource(R.string.app_pin_open_sub), onUnlocked = { step = FolderStep.APPS }, onDismiss = back)
        FolderStep.PIN_TO_REMOVE -> AppPinDialog(app.label, stringResource(R.string.app_pin_open_sub), onUnlocked = { step = FolderStep.REMOVE }, onDismiss = back)
        FolderStep.APPS -> FolderAppsDialog(app, actions, onDismiss = onDone)
        FolderStep.REMOVE -> {
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
            NuvioDialog(onDismiss = back, title = stringResource(R.string.app_folder_remove), subtitle = stringResource(R.string.app_folder_remove_sub), width = NuvioMenuWidth) {
                NuvioMenuRow(stringResource(R.string.app_folder_remove), modifier = Modifier.focusRequester(first), onClick = { onDone(); actions.setApps(emptyList()) })
                NuvioMenuRow(stringResource(R.string.action_cancel), onClick = back)
            }
        }
    }
}

private enum class FolderStep { PICK, NEW, PIN_FOR_APPS, PIN_TO_REMOVE, APPS, REMOVE }

@Composable
private fun FolderPicker(app: InstalledApp, actions: AppFolderActions, onNew: () -> Unit, onDone: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    NuvioMenuDialog(title = stringResource(R.string.app_folder_put_in), subtitle = app.label, onDismiss = onDismiss, suppressFirstKeyUp = false) {
        actions.folders.forEachIndexed { i, folder ->
            NuvioMenuRow(folder.name, onClick = { onDone(); actions.put(folder.id) }, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier)
        }
        NuvioMenuRow(stringResource(R.string.app_folder_new), onClick = onNew)
    }
}

/** Every app with a switch: on is in [folder]. Kept until closed, so switching the last one off doesn't take the folder away at once. */
@Composable
internal fun FolderAppsDialog(folder: InstalledApp, actions: AppFolderActions, onDismiss: () -> Unit) {
    val before = folder.folder?.apps.orEmpty()
    var chosen by remember { mutableStateOf(before) }
    val apps by actions.choices.collectAsState(initial = emptyList())
    // The ones in it first, as they were when this opened.
    val listed = remember(apps) { apps.sortedBy { it.packageName !in before } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(listed.isNotEmpty()) { if (listed.isNotEmpty()) focus.requestFocusAfterFrames() }
    val close = { if (chosen != before) actions.setApps(chosen); onDismiss() }
    NuvioDialog(onDismiss = close, title = folder.label, subtitle = stringResource(R.string.app_folder_choose_apps_sub), suppressFirstKeyUp = false) {
        LazyColumn(
            Modifier.weight(1f, fill = false),
            contentPadding = PaddingValues(vertical = NuvioTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            itemsIndexed(listed, key = { _, app -> app.packageName }) { i, app ->
                val on = app.packageName in chosen
                SettingsToggleRow(
                    title = app.label,
                    // In another folder now: switched on, it moves here.
                    subtitle = actions.folders.firstOrNull { !on && it.id == app.inFolder && it.id != folder.packageName }?.name,
                    checked = on,
                    onToggle = { chosen = if (on) chosen - app.packageName else chosen + app.packageName },
                    modifier = if (i == 0) Modifier.focusRequester(focus) else Modifier
                )
            }
        }
    }
}
