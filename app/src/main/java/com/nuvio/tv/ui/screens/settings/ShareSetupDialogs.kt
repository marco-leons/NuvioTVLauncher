package com.nuvio.tv.ui.screens.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nuvio.tv.R
import com.nuvio.tv.core.setupshare.SetupPart
import com.nuvio.tv.core.setupshare.SharedRow
import com.nuvio.tv.core.setupshare.SharedRowKind
import com.nuvio.tv.core.setupshare.SharedSetup
import com.nuvio.tv.livetv.crash.PhoneInputServer
import com.nuvio.tv.livetv.crash.ReportServer
import com.nuvio.tv.livetv.ui.TextInputDialog
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioScrollDefaults
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay

/** More add-on names than this would push the list out of the dialog. */
private const val MOST_ADDONS_NAMED = 6

internal enum class ShareSetupStep { SHARE, LOAD, UNDO }

/** The Share Your Setup rows in Settings › Account & Profiles › Backups. */
internal fun LazyListScope.shareSetupRows(message: ShareSetupMessage?, busy: Boolean, canUndo: Boolean, modifier: Modifier, onStep: (ShareSetupStep) -> Unit) {
    item(key = "setup_label") { SettingsSectionLabel(stringResource(R.string.share_setup_title), modifier) }
    item(key = "setup_share") {
        SettingsActionRow(stringResource(R.string.share_setup_make), stringResource(R.string.share_setup_make_summary), onClick = { onStep(ShareSetupStep.SHARE) }, enabled = !busy, modifier = modifier)
    }
    item(key = "setup_load") {
        SettingsActionRow(stringResource(R.string.share_setup_load), stringResource(R.string.share_setup_load_summary), onClick = { onStep(ShareSetupStep.LOAD) }, enabled = !busy, modifier = modifier)
    }
    if (canUndo) item(key = "setup_undo") {
        SettingsActionRow(stringResource(R.string.share_setup_undo), stringResource(R.string.share_setup_undo_summary), onClick = { onStep(ShareSetupStep.UNDO) }, enabled = !busy, modifier = modifier)
    }
    message?.let { m ->
        item(key = "setup_message") {
            val bad = m == ShareSetupMessage.NOT_A_CODE || m == ShareSetupMessage.FAILED
            SettingsNote(stringResource(m.text), modifier, if (bad) SettingsNoteTone.Warning else SettingsNoteTone.Info)
        }
    }
}

private val ShareSetupMessage.text: Int
    get() = when (this) {
        ShareSetupMessage.NOT_A_CODE -> R.string.share_setup_not_a_code
        ShareSetupMessage.FAILED -> R.string.share_setup_failed
        ShareSetupMessage.LOADED -> R.string.share_setup_loaded
        ShareSetupMessage.UNDONE -> R.string.share_setup_undone
    }

/** The dialogs for [step]; [onDone] closes them. */
@Composable
internal fun ShareSetupDialogs(vm: ShareSetupViewModel, step: ShareSetupStep?, onDone: () -> Unit) {
    val mine by vm.mine.collectAsState()
    val received by vm.received.collectAsState()
    val busy by vm.busy.collectAsState()
    fun close() { vm.close(); onDone() }
    // When a step fails, the page says so under its rows.
    val message by vm.message.collectAsState()
    LaunchedEffect(step, message) { if (step != null && message != null) close() }
    when (step) {
        null -> Unit
        ShareSetupStep.SHARE -> {
            var code by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(Unit) { vm.collect() }
            val setup = mine
            when {
                code != null -> CodeDialog(code.orEmpty(), ::close)
                setup != null -> ChooseSharedDialog(setup, onMake = { parts, leftOut -> code = vm.code(parts, leftOut) }, onDismiss = ::close)
            }
        }
        ShareSetupStep.LOAD -> {
            val setup = received
            when {
                setup != null -> ChooseLoadedDialog(setup, onLoad = { vm.load(it); onDone() }, onDismiss = ::close)
                !busy -> ReceiveCodeDialog(onCode = vm::read, onDismiss = ::close)
            }
        }
        ShareSetupStep.UNDO -> ConfirmDeleteDialog(
            title = stringResource(R.string.share_setup_undo), message = stringResource(R.string.share_setup_undo_confirm),
            confirmLabel = stringResource(R.string.share_setup_undo_button), onConfirm = { vm.undo(); onDone() }, onDismiss = onDone
        )
    }
}

@Composable
private fun partTitle(part: SetupPart) = stringResource(
    when (part) {
        SetupPart.THEME -> R.string.share_setup_part_theme
        SetupPart.LOOK -> R.string.share_setup_part_look
        SetupPart.ROWS -> R.string.share_setup_part_rows
        SetupPart.COLLECTIONS -> R.string.share_setup_part_collections
        SetupPart.APPS -> R.string.share_setup_part_apps
    }
)

@Composable
private fun partSummary(part: SetupPart, setup: SharedSetup): String = when (part) {
    SetupPart.THEME -> stringResource(R.string.share_setup_part_theme_summary)
    SetupPart.LOOK -> stringResource(R.string.share_setup_part_look_summary)
    SetupPart.ROWS -> pluralStringResource(R.plurals.share_setup_rows, setup.rows.size, setup.rows.size)
    SetupPart.COLLECTIONS -> pluralStringResource(R.plurals.share_setup_collections, setup.collections.size, setup.collections.size)
    SetupPart.APPS -> stringResource(R.string.share_setup_part_apps_summary)
}

@Composable
private fun rowTitle(row: SharedRow): String = row.title.ifBlank {
    row.name.ifBlank { stringResource(if (row.kind == SharedRowKind.KEY) R.string.share_setup_row_apps else R.string.share_setup_row_unnamed) }
}

/** What goes in the code. Apps start off, because they show what someone has installed. */
@Composable
internal fun ChooseSharedDialog(setup: SharedSetup, onMake: (Set<SetupPart>, Set<Int>) -> Unit, onDismiss: () -> Unit) {
    var parts by remember(setup) { mutableStateOf(setup.parts - SetupPart.APPS) }
    var leftOut by remember(setup) { mutableStateOf(emptySet<Int>()) }
    var rows by remember { mutableStateOf(false) }
    if (rows) {
        SettingsMultiChoiceDialog(
            title = stringResource(R.string.share_setup_rows_to_share),
            options = setup.rows.mapIndexed { i, row -> SettingsPickerOption(i, rowTitle(row), row.addon.ifBlank { null }) },
            selectedValues = setup.rows.indices.filter { it !in leftOut },
            onValuesSelected = { chosen -> leftOut = setup.rows.indices.toSet() - chosen.toSet(); rows = false },
            onDismiss = { rows = false }
        )
        return
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.share_setup_make), subtitle = stringResource(R.string.share_setup_private), width = 600.dp) {
        SetupParts(setup, setup.parts, parts, first, onChange = { parts = it }) {
            if (SetupPart.ROWS in parts) SettingsActionRow(
                stringResource(R.string.share_setup_rows_to_share), stringResource(R.string.share_setup_rows_to_share_summary),
                value = stringResource(R.string.share_setup_rows_count, setup.rows.size - leftOut.size, setup.rows.size), onClick = { rows = true }
            )
        }
        SettingsDialogActionRow {
            SettingsDialogActionButton(text = stringResource(R.string.action_cancel), onClick = onDismiss)
            SettingsDialogActionButton(text = stringResource(R.string.share_setup_make_button), onClick = { onMake(parts, leftOut) }, primary = true, enabled = parts.isNotEmpty())
        }
    }
}

/** The parts to choose from, then [more]. They scroll, so the text above and the buttons below always keep their room. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColumnScope.SetupParts(
    setup: SharedSetup, shown: Set<SetupPart>, chosen: Set<SetupPart>, first: FocusRequester,
    onChange: (Set<SetupPart>) -> Unit, more: @Composable () -> Unit = {}
) {
    // Room for the ring of the highlighted row, which the edges of the list would shave off.
    val room = NuvioTheme.spacing.xs
    val roomPx = with(LocalDensity.current) { room.toPx() }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(roomPx) { NuvioScrollDefaults.keepRoom(roomPx) }) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = room),
            verticalArrangement = Arrangement.spacedBy(room)
        ) {
            SetupPart.entries.filter { it in shown }.forEachIndexed { i, part ->
                SettingsToggleRow(
                    partTitle(part), partSummary(part, setup), part in chosen, { onChange(if (part in chosen) chosen - part else chosen + part) },
                    modifier = if (i == 0) Modifier.focusRequester(first) else Modifier
                )
            }
            more()
        }
    }
}

/** The finished code: the share menu on a phone, a page for the phone from a TV. */
@Composable
private fun CodeDialog(code: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    if (rememberIsMobileView()) {
        NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.share_setup_ready), subtitle = stringResource(R.string.share_setup_ready_phone)) {
            SettingsDialogActionRow {
                SettingsDialogActionButton(text = stringResource(R.string.action_close), onClick = onDismiss)
                SettingsDialogActionButton(text = stringResource(R.string.share_setup_send), onClick = { sendCode(context, code) }, primary = true)
            }
        }
        return
    }
    val title = stringResource(R.string.share_setup_title)
    val labels = ReportServer.Labels(
        stringResource(R.string.share_setup_page_copy), stringResource(R.string.share_setup_page_hint), stringResource(R.string.share_setup_page_copied)
    )
    var url by remember { mutableStateOf<String?>(null) }
    var noNetwork by remember { mutableStateOf(false) }
    DisposableEffect(code) {
        val handle = ReportServer.start(title, text = { code }, context = context, labels = labels)
        url = handle?.url
        noNetwork = handle == null
        onDispose { handle?.stop() }
    }
    PhonePageDialog(stringResource(R.string.share_setup_ready), url, noNetwork, stringResource(R.string.share_setup_ready_tv), stringResource(R.string.share_setup_private), onDismiss)
}

private fun sendCode(context: Context, code: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code)
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

/** Takes a friend's code: pasted on a phone, or on a page the phone opens for a TV. */
@Composable
private fun ReceiveCodeDialog(onCode: (String) -> Unit, onDismiss: () -> Unit) {
    val title = stringResource(R.string.share_setup_load)
    val prompt = stringResource(R.string.share_setup_paste)
    val button = stringResource(R.string.share_setup_check)
    if (rememberIsMobileView()) {
        TextInputDialog(title = title, initial = "", hint = prompt, confirmLabel = button, onDismiss = onDismiss, onConfirm = onCode)
        return
    }
    val context = LocalContext.current
    val current by rememberUpdatedState(onCode)
    var received by remember { mutableStateOf<String?>(null) }
    var url by remember { mutableStateOf<String?>(null) }
    var noNetwork by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val handle = PhoneInputServer.start(
            title = title, prompt = prompt, placeholder = "NUVIO1.…", // theme-check: ok (how a code starts, on the phone's web page)
            sendLabel = context.getString(R.string.iptv_phone_send), sentMessage = context.getString(R.string.share_setup_check_tv),
            nothingMessage = context.getString(R.string.iptv_phone_nothing_to_send)
        ) { received = it }
        url = handle?.url
        noNetwork = handle == null
        onDispose { handle?.stop() }
    }
    LaunchedEffect(received) { received?.let { current(it) } }
    PhonePageDialog(title, url, noNetwork, stringResource(R.string.share_setup_load_tv), null, onDismiss)
}

/** What is in a friend's code, and which parts of it to use. */
@Composable
internal fun ChooseLoadedDialog(received: ReceivedSetup, onLoad: (Set<SetupPart>) -> Unit, onDismiss: () -> Unit) {
    val setup = received.setup
    val usable = if (received.rowsBlocked) setup.parts - SetupPart.ROWS else setup.parts
    var parts by remember(received) { mutableStateOf(usable) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { first.requestFocus() } }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.share_setup_load), subtitle = stringResource(R.string.share_setup_load_keeps), width = 600.dp) {
        // Above the list: the remote can't reach a note, so under it a note could stay out of sight.
        if (received.rowsBlocked && SetupPart.ROWS in setup.parts) SettingsNote(stringResource(R.string.share_setup_rows_follow_main), Modifier)
        if (SetupPart.ROWS in parts && received.missingAddons.isNotEmpty())
            SettingsNote(stringResource(R.string.share_setup_missing_addons, received.missingAddons.joinToString(limit = MOST_ADDONS_NAMED)), Modifier)
        SetupParts(setup, usable, parts, first, onChange = { parts = it })
        SettingsDialogActionRow {
            SettingsDialogActionButton(text = stringResource(R.string.action_cancel), onClick = onDismiss)
            SettingsDialogActionButton(text = stringResource(R.string.share_setup_use), onClick = { onLoad(parts) }, primary = true, enabled = parts.isNotEmpty())
        }
    }
}
