@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
package com.nuvio.tv.ui.screens.settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Sync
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
import com.nuvio.tv.livetv.sync.SyncPart
import com.nuvio.tv.livetv.ui.LiveTvSettingsViewModel
import com.nuvio.tv.settings.sharing.*
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import java.text.DateFormat
import java.util.Date

/** Sections of Settings › Sync; the names are also the search catalogue's section keys. */
internal object SharingSections {
    const val SYNC = "sync"
    const val BACKUPS = "backups"
    const val CHOICES = "choices"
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
 * Settings › Sync: sync to your other devices, backups and every setting's own choice. Sections open in place like
 * Nuvio's other settings pages; one setting's choices open in a pop-up.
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
    val cloud by live.cloudSync.state.collectAsStateWithLifecycle()
    val drive by live.driveSync.state.collectAsStateWithLifecycle()
    val liveSettings by live.settings.collectAsStateWithLifecycle()
    val jump = LocalSettingsSearchJump.current

    var open by remember(jump) { mutableStateOf(setOfNotNull(jump?.destination?.section)) }
    var openCategories by remember { mutableStateOf(setOf<SharingCategory>()) }
    var field by remember { mutableStateOf<SharingField?>(null) }
    var pickScope by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<SyncDialog?>(null) }
    var backupMessage by remember { mutableStateOf<String?>(null) }
    var pinWrong by remember { mutableStateOf(false) }

    val launch by SharingLaunch.pending.collectAsState()
    LaunchedEffect(launch) {
        if (launch == SharingLaunch.Mode.SYNC || launch != null && active != 1) {
            SharingLaunch.pending.value = null; SharingLaunch.copyTarget = null
            open = open + SharingSections.SYNC
        }
    }

    fun label(f: SharingField) = context.getString(SharingStrings.label(f))
    fun section(f: SharingField) = context.getString(SharingStrings.section(f.section))
    fun categoryTitle(c: SharingCategory) = context.getString(SharingStrings.category(c))
    fun scopeValue(f: SharingField) = context.getString(if (!f.profiled || rules.scope(f, active) == SharingScope.ALL_PROFILES) R.string.sharing_all_profiles else R.string.sharing_this_profile)
    fun toggle(key: String) { open = if (key in open) open - key else open + key }
    fun confirm(title: String, message: String, label: String, action: () -> Unit) { dialog = SyncDialog.Confirm(title, message, label, action) }
    fun withLogins(go: () -> Unit) {
        if (com.nuvio.tv.livetv.parental.ParentalControls.loginsLocked(liveSettings)) { pinWrong = false; dialog = SyncDialog.LoginPin(go) } else go()
    }
    fun lastSynced(ms: Long) = context.getString(R.string.iptv_settings_last_synced_at, DateFormat.getTimeInstance(DateFormat.SHORT, context.settingsLocale).format(Date(ms)))
    val syncStatus = when {
        cloud.available -> when {
            !cloud.signedIn -> context.getString(R.string.iptv_settings_sign_in_to_nuvio_to_use_it)
            !cloud.enabled -> context.getString(R.string.playback_afr_off)
            cloud.busy -> context.getString(R.string.iptv_settings_syncing)
            cloud.lastSyncMs > 0 -> lastSynced(cloud.lastSyncMs)
            else -> context.getString(R.string.iptv_settings_on)
        }
        drive.available -> when {
            !drive.connected -> context.getString(R.string.playback_afr_off)
            drive.busy -> context.getString(R.string.iptv_settings_syncing)
            drive.lastSyncMs > 0 -> lastSynced(drive.lastSyncMs)
            else -> context.getString(R.string.iptv_settings_on)
        }
        else -> context.getString(R.string.iptv_settings_not_available_in_this_build)
    }
    // Which parts are on, read again when a choice changes.
    val partsOn = remember(rules) { SyncPart.values().filter { vm.syncs(it) } }
    val indent = Modifier.padding(start = NuvioTheme.spacing.lg)
    val deeper = Modifier.padding(start = NuvioTheme.spacing.lg * 2)

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        SettingsDetailHeader(title = stringResource(R.string.settings_sync_title), subtitle = stringResource(R.string.sync_page_subtitle))
        val listState = rememberSettingsSearchListState()
        LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
            message?.let { m -> item(key = "message") {
                SettingsActionRow(context.getString(SharingMessages.of(m)), context.getString(R.string.sharing_dismiss), onClick = vm::clearMessage)
            } }
            // ------------------------------------------------ Sync to your other devices
            item(key = "section_sync") {
                SettingsExpandRow(context.getString(R.string.sharing_group_sync), syncStatus, SharingSections.SYNC in open, icon = Icons.Default.Sync,
                    onClick = { toggle(SharingSections.SYNC) }, modifier = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier)
            }
            if (SharingSections.SYNC in open) {
                if (cloud.available) {
                    when {
                        !cloud.signedIn -> item(key = "cloud_sign_in") { SettingsNote(context.getString(R.string.iptv_settings_sign_in_to_your_nuvio_account_settings_account), indent) }
                        !cloud.enabled -> {
                            item(key = "cloud_about") { SettingsNote(context.getString(R.string.iptv_settings_your_playlists_including_their_logins_guides_favorites_sports), indent) }
                            item(key = "cloud_on") {
                                SettingsActionRow(context.getString(R.string.iptv_settings_turn_on), context.getString(R.string.iptv_settings_save_this_tv_s_setup_and_keep_every), onClick = { live.cloudSync.turnOn() }, modifier = indent)
                            }
                        }
                        else -> {
                            item(key = "cloud_account") {
                                SettingsActionRow(context.getString(R.string.iptv_settings_account_2), context.getString(R.string.iptv_settings_the_nuvio_sign_in_this_setup_follows),
                                    cloud.email ?: context.getString(R.string.iptv_settings_signed_in), onClick = {}, modifier = indent)
                            }
                            item(key = "parts_label") { SettingsSectionLabel(context.getString(R.string.iptv_settings_what_to_sync), indent) }
                            items(SyncPart.values().toList(), key = { "part_" + it.name }) { p ->
                                val on = p in partsOn
                                SettingsToggleRow(context.getString(SyncPartStrings.title(p)), context.getString(SyncPartStrings.description(p)), on, { vm.setPart(p, !on) }, modifier = indent)
                            }
                            item(key = "more_label") { SettingsSectionLabel(context.getString(R.string.sharing_more), indent) }
                            item(key = "sync_now") {
                                SettingsActionRow(context.getString(R.string.iptv_settings_sync_now), context.getString(R.string.iptv_settings_changes_also_sync_by_themselves_a_few_seconds), onClick = { live.cloudSync.syncNow() }, modifier = indent)
                            }
                            item(key = "restore_prev") {
                                SettingsActionRow(context.getString(R.string.iptv_settings_restore_earlier_copy), context.getString(R.string.iptv_settings_go_back_to_the_copy_saved_before_the), modifier = indent, onClick = {
                                    confirm(context.getString(R.string.iptv_settings_restore_the_earlier_copy), context.getString(R.string.iptv_settings_this_tv_s_setup_is_replaced_with_the), context.getString(R.string.iptv_settings_restore)) { live.cloudSync.restorePrevious() }
                                })
                            }
                        }
                    }
                    if (cloud.signedIn && drive.available) item(key = "import_drive") {
                        SettingsActionRow(context.getString(R.string.iptv_settings_import_from_google_drive_2), context.getString(R.string.iptv_settings_bring_your_google_drive_backup_over_to_this), modifier = indent, onClick = {
                            confirm(context.getString(R.string.iptv_settings_import_from_google_drive),
                                context.getString(if (drive.connected) R.string.iptv_settings_your_google_drive_backup_is_combined_with_this else R.string.iptv_settings_you_sign_in_to_google_with_a_code),
                                context.getString(R.string.iptv_settings_import)) { live.cloudSync.importFromDrive() }
                        })
                    }
                    if (cloud.signedIn && cloud.enabled) {
                        item(key = "cloud_off") {
                            SettingsActionRow(context.getString(R.string.iptv_settings_turn_off_setup_sync), context.getString(R.string.iptv_settings_stop_syncing_on_this_tv_the_saved_copy), onClick = { live.cloudSync.turnOff() }, modifier = indent)
                        }
                        item(key = "cloud_delete") {
                            SettingsActionRow(context.getString(R.string.iptv_settings_delete_saved_setup), context.getString(R.string.iptv_settings_remove_the_saved_copy_and_stop_syncing), modifier = indent, onClick = {
                                confirm(context.getString(R.string.iptv_settings_delete_the_saved_setup), context.getString(R.string.iptv_settings_the_saved_copy_is_deleted_and_this_tv), context.getString(R.string.action_delete)) { live.cloudSync.deleteCloudCopy() }
                            })
                        }
                    }
                    cloud.message?.let { m -> item(key = "cloud_message") { SettingsNote(m, indent) } }
                    // Still connected to Google Drive from before Setup Sync: say so, with a way to stop.
                    if (drive.connected) {
                        item(key = "drive_account") {
                            SettingsActionRow(context.getString(R.string.sharing_google_drive), context.getString(R.string.iptv_settings_the_google_account_your_live_tv_setup_is),
                                drive.email ?: context.getString(R.string.iptv_settings_connected), onClick = {}, modifier = indent)
                        }
                        item(key = "drive_disconnect") { DriveDisconnectRow(indent) { confirm(context.getString(R.string.iptv_settings_disconnect_google_drive), context.getString(R.string.iptv_settings_this_tv_stops_syncing_your_backup_stays_in), context.getString(R.string.iptv_settings_disconnect)) { live.driveSync.disconnect() } } }
                    }
                } else if (drive.available) {
                    // Builds without Setup Sync keep the Google Drive sync.
                    if (!drive.connected) {
                        item(key = "drive_about") { SettingsNote(context.getString(R.string.iptv_settings_your_playlists_guides_favorites_hidden_channels_and_live), indent) }
                        item(key = "drive_connect") {
                            SettingsActionRow(context.getString(R.string.iptv_settings_connect_google_drive), context.getString(R.string.iptv_settings_keeps_your_live_tv_setup_the_same_on), onClick = { live.driveSync.beginSignIn() }, modifier = indent)
                        }
                    } else {
                        item(key = "drive_account") {
                            SettingsActionRow(context.getString(R.string.iptv_settings_account_2), context.getString(R.string.iptv_settings_the_google_account_your_live_tv_setup_is),
                                drive.email ?: context.getString(R.string.iptv_settings_connected), onClick = {}, modifier = indent)
                        }
                        item(key = "drive_auto") {
                            SettingsToggleRow(context.getString(R.string.iptv_settings_sync_automatically), context.getString(R.string.iptv_settings_back_up_changes_and_pick_up_changes_made),
                                drive.autoSync, { live.driveSync.setAutoSync(!drive.autoSync) }, modifier = indent)
                        }
                        item(key = "drive_backup") {
                            SettingsActionRow(context.getString(R.string.iptv_settings_back_up_now_2), context.getString(R.string.iptv_settings_save_this_tv_s_setup_to_google_drive), modifier = indent, onClick = {
                                confirm(context.getString(R.string.iptv_settings_back_up_now), context.getString(R.string.iptv_settings_the_copy_in_your_google_drive_is_replaced), context.getString(R.string.iptv_settings_back_up)) { live.driveSync.backUpNow() }
                            })
                        }
                        item(key = "drive_restore") {
                            SettingsActionRow(context.getString(R.string.iptv_settings_restore_from_google_drive_2), context.getString(R.string.iptv_settings_replace_this_tv_s_setup_with_the_saved), onClick = { dialog = SyncDialog.DriveRestore }, modifier = indent)
                        }
                        item(key = "drive_disconnect") { DriveDisconnectRow(indent) { confirm(context.getString(R.string.iptv_settings_disconnect_google_drive), context.getString(R.string.iptv_settings_this_tv_stops_syncing_your_backup_stays_in), context.getString(R.string.iptv_settings_disconnect)) { live.driveSync.disconnect() } } }
                    }
                    drive.message?.let { m -> item(key = "drive_message") { SettingsNote(m, indent) } }
                } else {
                    item(key = "sync_unavailable") { SettingsNote(context.getString(R.string.iptv_settings_google_drive_sync_needs_to_be_set_up), indent) }
                }
            }
            // ------------------------------------------------ Backups
            item(key = "section_backups") {
                SettingsExpandRow(context.getString(R.string.sharing_section_backups), backupMessage ?: context.getString(R.string.iptv_backup_file_summary), SharingSections.BACKUPS in open,
                    icon = Icons.Default.Backup, onClick = { toggle(SharingSections.BACKUPS) })
            }
            if (SharingSections.BACKUPS in open) {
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
            }
            // ------------------------------------------------ Choices for each setting
            item(key = "section_choices") {
                SettingsExpandRow(context.getString(R.string.sharing_section_choices), context.getString(R.string.sharing_section_choices_summary), SharingSections.CHOICES in open,
                    icon = Icons.Default.Tune, onClick = { toggle(SharingSections.CHOICES) })
            }
            if (SharingSections.CHOICES in open) {
                SharingCategory.entries.filter { c -> SharingCatalog.fields.any { it.category == c } }.forEach { c ->
                    val isOpen = c in openCategories
                    val fields = SharingCatalog.fields.filter { it.category == c }
                    item(key = "cat_" + c.name) {
                        SettingsExpandRow(categoryTitle(c), context.resources.getQuantityString(R.plurals.sharing_settings_count, fields.size, fields.size), isOpen, modifier = indent,
                            onClick = { openCategories = if (isOpen) openCategories - c else openCategories + c })
                    }
                    if (isOpen) fields.forEachIndexed { i, f ->
                        if (i == 0 || fields[i - 1].section != f.section) item(key = "sec_" + c.name + "_" + i) { SettingsSectionLabel(section(f), deeper) }
                        item(key = "f_" + f.id) {
                            val value = when {
                                f.ownerManaged -> context.getString(R.string.sharing_managed_separately)
                                f.deviceOnly != null -> context.getString(R.string.sharing_device_only)
                                else -> context.getString(R.string.sharing_value_pair, scopeValue(f), context.getString(if (rules.canSync(f, active)) R.string.sharing_syncs else R.string.sharing_no_sync))
                            }
                            SettingsActionRow(label(f), null, value = value, onClick = { field = f }, modifier = deeper)
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- one setting's choices
    field?.let { f ->
        SettingChoicesDialog(
            title = label(f), where = categoryTitle(f.category) + " › " + section(f), field = f, active = active, rules = rules, busy = busy,
            followsPart = f.syncPart?.takeIf { !f.performance && rules.syncChoice(f, active) == null }?.let { context.getString(SyncPartStrings.title(it)) },
            onScope = { pickScope = true },
            onSync = { vm.run { setSync(f, !rules.canSync(f, active)) } },
            scopeValue = scopeValue(f),
            onDismiss = { field = null }
        )
        if (pickScope) SettingsSingleChoiceDialog(context.getString(R.string.sharing_use_for),
            options = SharingScope.entries.filter { it == SharingScope.THIS_PROFILE || active == 1 || f.id in rules.allProfiles }
                .map { SettingsPickerOption(it, context.getString(if (it == SharingScope.THIS_PROFILE) R.string.sharing_this_profile else R.string.sharing_all_profiles)) },
            selectedValue = rules.scope(f, active), onOptionSelected = { value -> pickScope = false; vm.run { setScope(f, value) } }, onDismiss = { pickScope = false })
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

@Composable
private fun DriveDisconnectRow(modifier: Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    SettingsActionRow(context.getString(R.string.sharing_drive_disconnect), context.getString(R.string.iptv_settings_stop_syncing_on_this_tv_your_backup_stays), onClick = onClick, modifier = modifier)
}

/** One setting's choices: which profiles use it and whether it goes to your other devices. */
@Composable
private fun SettingChoicesDialog(
    title: String, where: String, field: SharingField, active: Int, rules: SharingRules, busy: Boolean, followsPart: String?,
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
                        followsPart != null -> context.getString(R.string.sharing_sync_follows_part, followsPart)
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

