@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
package com.nuvio.tv.ui.screens.settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.livetv.ui.LiveTvSettingsViewModel
import com.nuvio.tv.settings.sharing.*
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import java.text.DateFormat
import java.util.Date

/** Sections of Settings › Sync; the names are also the search catalogue's section keys. */
internal object SharingSections {
    const val SYNC = "sync"
    const val BACKUPS = "backups"
}

/** Asks before something that can't simply be undone, PIN for logins, and the backup pickers. */
private sealed interface SyncDialog {
    data class Confirm(val title: String, val message: String, val label: String, val action: () -> Unit) : SyncDialog
    data class LoginPin(val then: () -> Unit) : SyncDialog
    data object DriveRestore : SyncDialog
    data object BackupPhone : SyncDialog
    data object BackupsOnTv : SyncDialog
    data class RestoreBackup(val backup: com.nuvio.tv.livetv.sync.LiveTvBackupFile.Backup) : SyncDialog
}

/**
 * Settings › Sync: one switch for sync, one switch per topic, and the rare things (single settings,
 * backups) a step further in. A topic's switch covers all of it, however it travels ([SyncGroup]).
 */
@Composable
internal fun SharingSettingsContent(
    initialFocusRequester: FocusRequester? = null,
    vm: SharingViewModel = hiltViewModel(),
    live: LiveTvSettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val rules by vm.rules.collectAsState(); val active by vm.profileManager.activeProfileId.collectAsState()
    val busy by vm.busy.collectAsState(); val message by vm.message.collectAsState()
    val auth by vm.authState.collectAsStateWithLifecycle()
    val cloud by live.cloudSync.state.collectAsStateWithLifecycle()
    val drive by live.driveSync.state.collectAsStateWithLifecycle()
    val liveSettings by live.settings.collectAsStateWithLifecycle()
    val jump = LocalSettingsSearchJump.current

    var singles by remember { mutableStateOf(false) }
    var backupsOpen by remember(jump) { mutableStateOf(jump?.destination?.section == SharingSections.BACKUPS) }
    var dialog by remember { mutableStateOf<SyncDialog?>(null) }
    var backupMessage by remember { mutableStateOf<String?>(null) }
    var pinWrong by remember { mutableStateOf(false) }
    // Back from the single settings: the highlight returns to the row that opened them.
    var backFromSingles by remember { mutableStateOf(false) }
    val singlesRow = remember { FocusRequester() }

    val launch by SharingLaunch.pending.collectAsState()
    LaunchedEffect(launch) { if (launch == SharingLaunch.Mode.SYNC || launch != null && active != 1) { SharingLaunch.pending.value = null; SharingLaunch.copyTarget = null; singles = false } }

    if (singles) {
        SingleSyncSettings(vm, rules, active, busy, onClose = { singles = false; backFromSingles = true })
        return
    }
    LaunchedEffect(backFromSingles) { if (backFromSingles) { singlesRow.requestFocusAfterFrames(); backFromSingles = false } }

    fun confirm(title: String, message: String, label: String, action: () -> Unit) { dialog = SyncDialog.Confirm(title, message, label, action) }
    fun withLogins(go: () -> Unit) {
        if (com.nuvio.tv.livetv.parental.ParentalControls.loginsLocked(liveSettings)) { pinWrong = false; dialog = SyncDialog.LoginPin(go) } else go()
    }
    fun lastSynced(ms: Long) = context.getString(R.string.iptv_settings_last_synced_at, DateFormat.getTimeInstance(DateFormat.SHORT, context.settingsLocale).format(Date(ms)))
    val syncStatus = when {
        !cloud.enabled -> context.getString(R.string.sync_this_tv_off)
        cloud.busy -> context.getString(R.string.iptv_settings_syncing)
        cloud.lastSyncMs > 0 -> lastSynced(cloud.lastSyncMs)
        else -> context.getString(R.string.iptv_settings_save_this_tv_s_setup_and_keep_every)
    }
    val setupSync = cloud.available && cloud.signedIn
    // With Setup Sync off (or not there, on your own server) the Nuvio account still carries some topics.
    val topics = when {
        setupSync && cloud.enabled -> SyncGroup.entries
        auth is AuthState.FullAccount -> SyncGroup.entries.filter { it.followsAccount }
        else -> emptyList()
    }
    // Each topic, whether it's on, and how many of its settings were chosen separately.
    val topicStates = remember(rules, active, topics) {
        topics.map { group -> val on = vm.syncs(group); Triple(group, on, rules.exceptions(group, active, on)) }
    }
    val indent = Modifier.padding(start = NuvioTheme.spacing.lg)

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        SettingsDetailHeader(title = stringResource(R.string.settings_sync_title), subtitle = stringResource(R.string.sync_page_subtitle))
        val listState = rememberSettingsSearchListState()
        LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
            // The page's first row takes the focus, whichever it is for this account.
            var firstGiven = false
            fun first(): Modifier = if (firstGiven || initialFocusRequester == null) Modifier else Modifier.focusRequester(initialFocusRequester).also { firstGiven = true }

            message?.let { m -> item(key = "message") {
                SettingsActionRow(context.getString(SharingMessages.of(m)), context.getString(R.string.sharing_dismiss), onClick = vm::clearMessage)
            } }

            // ------------------------------------------------ Sync on or off
            if (setupSync) {
                val firstRow = first()
                item(key = "sync_on") {
                    SettingsToggleRow(context.getString(R.string.sync_this_tv), syncStatus, cloud.enabled,
                        { if (cloud.enabled) live.cloudSync.turnOff() else live.cloudSync.turnOn() }, modifier = firstRow)
                }
                if (cloud.enabled) item(key = "sync_now") {
                    SettingsActionRow(context.getString(R.string.iptv_settings_sync_now), context.getString(R.string.iptv_settings_changes_also_sync_by_themselves_a_few_seconds), onClick = { live.cloudSync.syncNow() })
                }
                cloud.message?.let { m -> item(key = "cloud_message") { SettingsNote(m) } }
            } else if (topics.isEmpty()) item(key = "sync_sign_in") { SettingsNote(context.getString(R.string.sync_sign_in_note)) }

            // ------------------------------------------------ What to sync
            if (topics.isNotEmpty()) {
                item(key = "topics_label") {
                    SettingsSectionLabel(context.getString(R.string.sync_topics_label),
                        description = context.getString(if (setupSync && cloud.enabled) R.string.sync_topics_note else R.string.sync_topics_account_note))
                }
                topicStates.forEach { (group, on, exceptions) ->
                    val firstRow = first()
                    item(key = "topic_" + group.name) {
                        val about = context.getString(SyncGroupStrings.description(group))
                        SettingsToggleRow(context.getString(SyncGroupStrings.title(group)),
                            if (exceptions == 0) about else about + " " + context.resources.getQuantityString(R.plurals.sync_topic_exceptions, exceptions, exceptions),
                            on, { vm.setGroup(group, !on) }, modifier = firstRow)
                    }
                }
            }
            val singlesFirst = first()
            item(key = "singles") {
                SettingsActionRow(context.getString(R.string.sync_single_settings), context.getString(R.string.sync_single_settings_summary),
                    onClick = { singles = true }, leadingIcon = Icons.Default.Tune, modifier = singlesFirst.focusRequester(singlesRow))
            }

            // ------------------------------------------------ Google Drive, in builds without Setup Sync
            if (!cloud.available && drive.available) {
                item(key = "drive_label") { SettingsSectionLabel(context.getString(R.string.sharing_google_drive)) }
                if (!drive.connected) {
                    item(key = "drive_about") { SettingsNote(context.getString(R.string.iptv_settings_your_playlists_guides_favorites_hidden_channels_and_live)) }
                    item(key = "drive_connect") {
                        SettingsActionRow(context.getString(R.string.iptv_settings_connect_google_drive), context.getString(R.string.iptv_settings_keeps_your_live_tv_setup_the_same_on), onClick = { live.driveSync.beginSignIn() })
                    }
                } else {
                    item(key = "drive_account") {
                        SettingsActionRow(context.getString(R.string.iptv_settings_account_2), context.getString(R.string.iptv_settings_the_google_account_your_live_tv_setup_is),
                            drive.email ?: context.getString(R.string.iptv_settings_connected), onClick = {})
                    }
                    item(key = "drive_auto") {
                        SettingsToggleRow(context.getString(R.string.iptv_settings_sync_automatically), context.getString(R.string.iptv_settings_back_up_changes_and_pick_up_changes_made),
                            drive.autoSync, { live.driveSync.setAutoSync(!drive.autoSync) })
                    }
                    item(key = "drive_backup") {
                        SettingsActionRow(context.getString(R.string.iptv_settings_back_up_now_2), context.getString(R.string.iptv_settings_save_this_tv_s_setup_to_google_drive), onClick = {
                            confirm(context.getString(R.string.iptv_settings_back_up_now), context.getString(R.string.iptv_settings_the_copy_in_your_google_drive_is_replaced), context.getString(R.string.iptv_settings_back_up)) { live.driveSync.backUpNow() }
                        })
                    }
                    item(key = "drive_restore") {
                        SettingsActionRow(context.getString(R.string.iptv_settings_restore_from_google_drive_2), context.getString(R.string.iptv_settings_replace_this_tv_s_setup_with_the_saved), onClick = { dialog = SyncDialog.DriveRestore })
                    }
                    item(key = "drive_disconnect") { DriveDisconnectRow(Modifier) { confirm(context.getString(R.string.iptv_settings_disconnect_google_drive), context.getString(R.string.iptv_settings_this_tv_stops_syncing_your_backup_stays_in), context.getString(R.string.iptv_settings_disconnect)) { live.driveSync.disconnect() } } }
                }
                drive.message?.let { m -> item(key = "drive_message") { SettingsNote(m) } }
            }

            // ------------------------------------------------ Backups
            item(key = "section_backups") {
                SettingsExpandRow(context.getString(R.string.sharing_section_backups), backupMessage ?: context.getString(R.string.iptv_backup_file_summary), backupsOpen,
                    icon = Icons.Default.Backup, onClick = { backupsOpen = !backupsOpen })
            }
            if (backupsOpen) {
                item(key = "backup_about") { SettingsNote(context.getString(R.string.iptv_backup_file_description), indent) }
                item(key = "backup_save") {
                    SettingsActionRow(context.getString(R.string.iptv_backup_save_on_tv), context.getString(R.string.iptv_backup_save_on_tv_description), modifier = indent, onClick = {
                        withLogins {
                            backupMessage = context.getString(R.string.iptv_backup_saving)
                            live.saveBackupOnTv { where ->
                                backupMessage = if (where != null) context.getString(R.string.iptv_backup_saved_to, where) else context.getString(R.string.iptv_backup_save_failed)
                            }
                        }
                    })
                }
                item(key = "backup_restore") {
                    SettingsActionRow(context.getString(R.string.iptv_backup_restore_on_tv), context.getString(R.string.iptv_backup_restore_on_tv_description), onClick = { dialog = SyncDialog.BackupsOnTv }, modifier = indent)
                }
                item(key = "backup_phone") {
                    SettingsActionRow(context.getString(R.string.iptv_backup_with_phone), context.getString(R.string.iptv_backup_with_phone_description), onClick = { withLogins { dialog = SyncDialog.BackupPhone } }, modifier = indent)
                }
                if (setupSync && cloud.enabled) {
                    item(key = "restore_prev") {
                        SettingsActionRow(context.getString(R.string.iptv_settings_restore_earlier_copy), context.getString(R.string.iptv_settings_go_back_to_the_copy_saved_before_the), modifier = indent, onClick = {
                            confirm(context.getString(R.string.iptv_settings_restore_the_earlier_copy), context.getString(R.string.iptv_settings_this_tv_s_setup_is_replaced_with_the), context.getString(R.string.iptv_settings_restore)) { live.cloudSync.restorePrevious() }
                        })
                    }
                    item(key = "cloud_delete") {
                        SettingsActionRow(context.getString(R.string.iptv_settings_delete_saved_setup), context.getString(R.string.iptv_settings_remove_the_saved_copy_and_stop_syncing), modifier = indent, onClick = {
                            confirm(context.getString(R.string.iptv_settings_delete_the_saved_setup), context.getString(R.string.iptv_settings_the_saved_copy_is_deleted_and_this_tv), context.getString(R.string.action_delete)) { live.cloudSync.deleteCloudCopy() }
                        })
                    }
                }
                if (setupSync && drive.available) item(key = "import_drive") {
                    SettingsActionRow(context.getString(R.string.iptv_settings_import_from_google_drive_2), context.getString(R.string.iptv_settings_bring_your_google_drive_backup_over_to_this), modifier = indent, onClick = {
                        confirm(context.getString(R.string.iptv_settings_import_from_google_drive),
                            context.getString(if (drive.connected) R.string.iptv_settings_your_google_drive_backup_is_combined_with_this else R.string.iptv_settings_you_sign_in_to_google_with_a_code),
                            context.getString(R.string.iptv_settings_import)) { live.cloudSync.importFromDrive() }
                    })
                }
                // Still connected to Google Drive from before Setup Sync: a way to stop.
                if (cloud.available && drive.connected) item(key = "drive_disconnect_old") {
                    DriveDisconnectRow(indent) { confirm(context.getString(R.string.iptv_settings_disconnect_google_drive), context.getString(R.string.iptv_settings_this_tv_stops_syncing_your_backup_stays_in), context.getString(R.string.iptv_settings_disconnect)) { live.driveSync.disconnect() } }
                }
            }
        }
    }

    // ---------------------------------------------------------------- sync and backup dialogs
    drive.signIn?.let { prompt -> DriveSignInDialog(prompt = prompt, onCancel = { live.driveSync.cancelSignIn() }) }
    val close = { dialog = null }
    when (val d = dialog) {
        null -> Unit
        is SyncDialog.Confirm -> ConfirmDeleteDialog(title = d.title, message = d.message, onDismiss = close, onConfirm = { d.action(); close() }, confirmLabel = d.label)
        is SyncDialog.LoginPin -> com.nuvio.tv.livetv.ui.TextInputDialog(
            title = if (pinWrong) context.getString(R.string.iptv_settings_wrong_pin_try_again) else context.getString(R.string.iptv_settings_enter_pin_for_logins),
            initial = "", hint = "PIN", confirmLabel = context.getString(R.string.iptv_settings_next), numeric = true,
            onDismiss = close,
            onConfirm = {
                if (com.nuvio.tv.livetv.parental.ParentalControls.unlockLogins(it, liveSettings)) { pinWrong = false; close(); d.then() }
                else pinWrong = true
            }
        )
        SyncDialog.DriveRestore -> {
            var loaded by remember { mutableStateOf(false) }
            var info by remember { mutableStateOf<com.nuvio.tv.livetv.sync.LiveTvDriveSync.BackupInfo?>(null) }
            LaunchedEffect(Unit) { info = runCatching { live.driveSync.backupInfo() }.getOrNull(); loaded = true }
            ConfirmDeleteDialog(title = context.getString(R.string.iptv_settings_restore_from_google_drive), message = restoreMessage(context, loaded, info, live.driveSync.localChangedAt()),
                onDismiss = close, onConfirm = { live.driveSync.restoreNow(); close() }, confirmLabel = context.getString(R.string.iptv_settings_restore))
        }
        SyncDialog.BackupPhone -> BackupPhoneDialog(viewModel = live, onBackup = { b -> dialog = SyncDialog.RestoreBackup(b) }, onDismiss = close)
        SyncDialog.BackupsOnTv -> BackupsOnTvDialog(viewModel = live, onPick = { b -> dialog = SyncDialog.RestoreBackup(b) }, onDismiss = close)
        is SyncDialog.RestoreBackup -> {
            val b = d.backup
            val whenText = if (b.createdAt > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, context.settingsLocale).format(Date(b.createdAt)) else ""
            ConfirmDeleteDialog(
                title = context.getString(R.string.iptv_backup_restore_confirm_title),
                message = context.getString(R.string.iptv_backup_restore_confirm_message, whenText, b.device.ifBlank { "?" }),
                confirmLabel = context.getString(R.string.iptv_backup_restore_confirm_button),
                onConfirm = {
                    close()
                    backupMessage = context.getString(R.string.iptv_backup_restoring)
                    live.restoreBackup(b) { ok -> backupMessage = context.getString(if (ok) R.string.iptv_backup_restored else R.string.iptv_backup_restore_failed) }
                },
                onDismiss = close
            )
        }
    }
}

/** A heading row that opens in place, like Nuvio's other settings sections. */
@Composable
internal fun SettingsExpandRow(title: String, summary: String?, isOpen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    SettingsActionRow(
        title = title, subtitle = summary,
        value = stringResource(if (isOpen) R.string.layout_open else R.string.layout_closed),
        onClick = onClick, leadingIcon = icon,
        trailingIcon = if (isOpen) Icons.Default.ExpandMore else Icons.AutoMirrored.Filled.KeyboardArrowRight,
        modifier = modifier
    )
}

/** Sync › Single Settings: every setting under its topic, with its own sync and profile choice. */
@Composable
private fun SingleSyncSettings(vm: SharingViewModel, rules: SharingRules, active: Int, busy: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val primary = active == 1
    var open by remember { mutableStateOf<SyncGroup?>(null) }
    var field by remember { mutableStateOf<SharingField?>(null) }
    var pickScope by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusAfterFrames() }
    BackHandler { onClose() }

    fun label(f: SharingField) = context.getString(SharingStrings.label(f))
    fun section(f: SharingField) = context.getString(SharingStrings.section(f.section))
    fun title(g: SyncGroup) = context.getString(SyncGroupStrings.title(g))
    fun scopeValue(f: SharingField) = context.getString(if (!f.profiled || rules.scope(f, active) == SharingScope.ALL_PROFILES) R.string.sharing_all_profiles else R.string.sharing_this_profile)
    val indent = Modifier.padding(start = NuvioTheme.spacing.lg)

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        SettingsDetailHeader(title = stringResource(R.string.sync_single_settings), subtitle = stringResource(R.string.sync_single_settings_subtitle))
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
            SyncGroup.entries.filter { it.fields.isNotEmpty() }.forEachIndexed { index, group ->
                val isOpen = group == open
                item(key = "group_" + group.name) {
                    SettingsExpandRow(title(group), context.resources.getQuantityString(R.plurals.sharing_settings_count, group.fields.size, group.fields.size), isOpen,
                        onClick = { open = if (isOpen) null else group }, modifier = if (index == 0) Modifier.focusRequester(first) else Modifier)
                }
                if (isOpen) group.fields.groupBy { it.section }.forEach { (name, fields) ->
                    item(key = "sec_" + name) { SettingsSectionLabel(section(fields.first()), indent) }
                    items(fields, key = { "f_" + it.id }) { f ->
                        val value = when {
                            f.ownerManaged -> context.getString(R.string.sharing_managed_separately)
                            f.deviceOnly != null -> context.getString(R.string.sharing_device_only)
                            else -> context.getString(R.string.sharing_value_pair, scopeValue(f), context.getString(if (rules.canSync(f, active)) R.string.sharing_syncs else R.string.sharing_no_sync))
                        }
                        SettingsActionRow(label(f), null, value = value, onClick = { field = f }, modifier = indent)
                    }
                }
            }
        }
    }

    field?.let { f ->
        SettingChoicesDialog(
            title = label(f), where = title(f.syncGroup) + " › " + section(f), field = f, active = active, rules = rules, busy = busy,
            followsTopic = title(f.syncGroup).takeIf { !f.performance && rules.syncChoice(f, active) == null },
            onScope = { pickScope = true },
            onSync = { vm.run { setSync(f, !rules.canSync(f, active)) } },
            scopeValue = scopeValue(f),
            onDismiss = { field = null }
        )
        if (pickScope) SettingsSingleChoiceDialog(context.getString(R.string.sharing_use_for),
            options = SharingScope.entries.filter { it == SharingScope.THIS_PROFILE || primary || f.id in rules.allProfiles }
                .map { SettingsPickerOption(it, context.getString(if (it == SharingScope.THIS_PROFILE) R.string.sharing_this_profile else R.string.sharing_all_profiles)) },
            selectedValue = rules.scope(f, active), onOptionSelected = { value -> pickScope = false; vm.run { setScope(f, value) } }, onDismiss = { pickScope = false })
    }
}

@Composable
private fun DriveDisconnectRow(modifier: Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    SettingsActionRow(context.getString(R.string.sharing_drive_disconnect), context.getString(R.string.iptv_settings_stop_syncing_on_this_tv_your_backup_stays), onClick = onClick, modifier = modifier)
}

/** One setting's choices: which profiles use it and whether it goes to your other devices. */
@Composable
private fun SettingChoicesDialog(
    title: String, where: String, field: SharingField, active: Int, rules: SharingRules, busy: Boolean, followsTopic: String?,
    scopeValue: String, onScope: () -> Unit, onSync: () -> Unit, onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { first.requestFocus() } }
    NuvioDialog(onDismiss = onDismiss, title = title, subtitle = where, width = 600.dp) {
        when {
            field.ownerManaged -> {
                SettingsActionRow(context.getString(R.string.sharing_managed_separately), field.deviceOnly?.let { SharingStrings.device(it) }?.let { context.getString(it) }, onClick = onDismiss, modifier = Modifier.focusRequester(first))
            }
            else -> {
                SettingsActionRow(context.getString(R.string.sharing_use_for),
                    context.getString(if (!field.profiled) R.string.sharing_use_for_device_wide else R.string.sharing_use_for_note),
                    value = scopeValue, onClick = onScope, enabled = field.profiled && !busy, modifier = Modifier.focusRequester(first))
                if (field.deviceOnly != null) {
                    SettingsActionRow(context.getString(R.string.sharing_kept_on_device), SharingStrings.device(field.deviceOnly!!)?.let { context.getString(it) }, onClick = {}, enabled = false)
                } else {
                    val note = when {
                        followsTopic != null -> context.getString(R.string.sharing_sync_follows_part, followsTopic)
                        field.performance -> context.getString(R.string.sharing_sync_performance_note)
                        else -> context.getString(R.string.sharing_sync_note)
                    }
                    SettingsToggleRow(context.getString(R.string.sharing_sync_devices), note, rules.canSync(field, active), onSync, enabled = !busy)
                }
            }
        }
        SettingsDialogActionRow {
            SettingsDialogActionButton(text = context.getString(R.string.action_close), onClick = onDismiss, primary = true)
        }
    }
}

