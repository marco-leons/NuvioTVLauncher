package com.nuvio.tv.ui.screens.experimental

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.ownfiles.OWN_FILES
import com.nuvio.tv.core.ownfiles.OwnFolder
import com.nuvio.tv.core.ownfiles.OwnFolders
import com.nuvio.tv.core.ownfiles.ownFiles
import com.nuvio.tv.livetv.record.DriveFolders
import com.nuvio.tv.livetv.record.NetworkFolderConfig
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.settings.DriveFolderDialog
import com.nuvio.tv.ui.screens.settings.NetworkFolderDialog
import com.nuvio.tv.ui.screens.settings.NetworkFolderUse
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsLockGate
import java.util.Locale

/** Experimental › Settings: what is new in Library. */
val LIBRARY_EXPERIMENTS = ExperimentalSection(R.string.experimental_section_library, listOf(OWN_FILES)) { OwnFoldersRow() }

@Composable
private fun OwnFoldersRow() {
    val context = LocalContext.current
    if (!remember { OWN_FILES.on(context) }.collectAsState().value) return
    val folders by remember { OwnFolders.all(context) }.collectAsState()
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(
        title = stringResource(R.string.own_files_folders),
        subtitle = stringResource(R.string.own_files_folders_sub),
        value = if (folders.isEmpty()) stringResource(R.string.own_files_folders_none) else folders.size.toString(),
        onClick = { open = true }
    )
    if (open) OwnFoldersDialog(onDismiss = { open = false })
}

private enum class OwnFoldersStep { LIST, NETWORK, DRIVE }

/** The folders My Files looks in: add one, or pick one to remove it. A locked profile asks for the PIN first. */
@Composable
internal fun OwnFoldersDialog(onDismiss: () -> Unit) = SettingsLockGate(onDismiss) {
    val context = LocalContext.current
    val folders by remember { OwnFolders.all(context) }.collectAsState()
    var step by remember { mutableStateOf(OwnFoldersStep.LIST) }
    var removing by remember { mutableStateOf<OwnFolder?>(null) }
    var problem by remember { mutableStateOf<Int?>(null) }

    fun add(folder: OwnFolder): Boolean {
        val saved = OwnFolders.add(context, folder)
        if (saved) ownFiles(context).refresh(now = true)
        return saved
    }
    val leaving = removing
    when {
        leaving != null -> NuvioMenuDialog(leaving.label(context), { removing = null }, subtitle = stringResource(R.string.own_files_remove_sub), suppressFirstKeyUp = false) {
            NuvioMenuRow(stringResource(R.string.own_files_remove), {
                if (OwnFolders.remove(context, leaving)) ownFiles(context).forget(leaving) else problem = R.string.own_files_not_saved
                removing = null
            })
        }
        step == OwnFoldersStep.NETWORK -> NetworkFolderDialog(
            onDismiss = { step = OwnFoldersStep.LIST }, onSaved = { step = OwnFoldersStep.LIST }, onRemoved = {},
            use = remember {
                NetworkFolderUse(
                    saved = { null }, save = { _: Context, config: NetworkFolderConfig? -> config != null && add(OwnFolder.of(config)) },
                    title = R.string.own_files_network_title, subtitle = R.string.own_files_network_subtitle, pickComputer = R.string.own_files_pick_computer,
                    pickFolder = R.string.own_files_pick_folder, tips = R.string.own_files_network_tips, onlyReads = true
                )
            }
        )
        step == OwnFoldersStep.DRIVE -> DriveFolderDialog(Locale.getDefault(), onDismiss = { step = OwnFoldersStep.LIST }, onlyReads = true, onChosen = { id ->
            if (!add(OwnFolder(id))) problem = R.string.own_files_not_saved
            step = OwnFoldersStep.LIST
        })
        else -> OwnFoldersMenu(
            folders.map { it to it.label(context) }, stringResource(problem ?: R.string.own_files_folders_sub), onDismiss,
            onNetwork = { problem = null; step = OwnFoldersStep.NETWORK },
            onDrive = {
                if (DriveFolders.hasAccess(context)) { problem = null; step = OwnFoldersStep.DRIVE }
                else problem = if (DriveFolders.openAccessSettings(context)) R.string.own_files_no_access else R.string.own_files_no_access_page
            },
            onFolder = { problem = null; removing = it }
        )
    }
}

@Composable
internal fun OwnFoldersMenu(
    folders: List<Pair<OwnFolder, String>>, note: String, onDismiss: () -> Unit, onNetwork: () -> Unit, onDrive: () -> Unit, onFolder: (OwnFolder) -> Unit
) {
    NuvioMenuDialog(stringResource(R.string.own_files_folders), onDismiss, subtitle = note, suppressFirstKeyUp = false) {
        folders.forEach { (folder, label) -> NuvioMenuRow(label, { onFolder(folder) }) }
        NuvioMenuRow(stringResource(R.string.own_files_add_network), onNetwork, description = stringResource(R.string.own_files_add_network_sub))
        NuvioMenuRow(stringResource(R.string.own_files_add_drive), onDrive, description = stringResource(R.string.own_files_add_drive_sub))
    }
}
