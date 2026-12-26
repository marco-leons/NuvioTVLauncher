package com.nuvio.tv.mobile

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.phonelink.LinkedTv
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.TvLink
import com.nuvio.tv.core.phonelink.TvLinkState
import com.nuvio.tv.core.tvremote.EverywhereState
import com.nuvio.tv.core.tvremote.TvRemote
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.nuvioFieldLook
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.spokenHeading
import com.nuvio.tv.ui.util.textBoxKeys
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What is open over the remote: the TVs, an address to type, or one of the two codes. */
@Composable
internal fun RemoteSteps(step: RemoteStep?, link: TvLink, remote: TvRemote, onStep: (RemoteStep?) -> Unit) {
    val choose: (LinkedTv) -> Unit = { tv ->
        if (tv.paired) { link.select(tv.id); onStep(null) } else onStep(RemoteStep.Pair(tv))
    }
    when (step) {
        null -> Unit
        RemoteStep.Tvs -> RemoteTvs(link, remote, choose, onStep)
        RemoteStep.Address -> RemoteAddress(link, choose) { onStep(null) }
        is RemoteStep.Pair -> RemoteCode(
            title = stringResource(R.string.phone_remote_code_title, step.tv.name),
            letters = false,
            unreachable = R.string.phone_remote_error_reach,
            start = { link.startPairing(step.tv) },
            enter = { pairing, code -> link.finishPairing(pairing, code) },
            close = { it.close() },
            closed = { it.closed },
            onEnd = { onStep(null) }
        )
        RemoteStep.Home -> MobileTvHome({ type, body -> link.request(type, body) }) { onStep(null) }
        RemoteStep.Everywhere -> RemoteCode(
            title = stringResource(R.string.phone_remote_everywhere),
            subtitle = stringResource(R.string.phone_remote_everywhere_help),
            letters = true,
            unreachable = R.string.phone_remote_error_service,
            start = { remote.startEverywhere() },
            enter = { pairing, code -> remote.finishEverywhere(pairing, code) },
            close = { it.close() },
            closed = { null },
            onEnd = { onStep(null) }
        )
    }
}

@Composable
private fun RemoteTvs(link: TvLink, remote: TvRemote, onChoose: (LinkedTv) -> Unit, onStep: (RemoteStep?) -> Unit) {
    DisposableEffect(link) {
        val search = link.search()
        onDispose { search.close() }
    }
    val tvs by link.tvs.collectAsState()
    val chosen by link.selectedId.collectAsState()
    val connection by link.state.collectAsState()
    val state by remote.state.collectAsState()
    MobileSheet({ onStep(null) }) { close ->
        Text(
            stringResource(R.string.phone_remote_tvs), Modifier.padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.sm),
            style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary
        )
        tvs.forEach { tv ->
            SheetRow(tv.name, Icons.Default.Tv, selected = tv.id == chosen) { close { onChoose(tv) } }
        }
        Text(
            stringResource(if (tvs.none { it.nearby }) R.string.phone_remote_searching_help else R.string.phone_remote_searching),
            Modifier.padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.sm),
            style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary
        )
        if (connection is TvLinkState.Connected && state.everywhere == EverywhereState.NOT_PAIRED)
            SheetRow(stringResource(R.string.phone_remote_everywhere), Icons.Default.Widgets) { close { onStep(RemoteStep.Everywhere) } }
        SheetRow(stringResource(R.string.phone_remote_address), Icons.Default.Add) { close { onStep(RemoteStep.Address) } }
        chosen?.let { id -> SheetRow(stringResource(R.string.phone_remote_remove), Icons.Default.Delete) { link.forget(id) } }
    }
}

@Composable
private fun SheetRow(label: String, icon: ImageVector, selected: Boolean = false, onClick: () -> Unit) =
    MobileSheetRow(label, selected, onClick = onClick) { Icon(icon, contentDescription = null, tint = if (selected) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary) }

@Composable
private fun RemoteAddress(link: TvLink, onFound: (LinkedTv) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val look: () -> Unit = {
        if (!busy && address.isNotBlank()) {
            busy = true
            error = null
            scope.launch {
                try { onFound(link.lookUp(address)) } catch (e: PhoneLinkException) { error = e.words(R.string.phone_remote_error_reach) }
                busy = false
            }
        }
    }
    RemoteSheet(stringResource(R.string.phone_remote_address), stringResource(R.string.phone_remote_address_help), onDismiss) {
        CodeField(address, { address = it; error = null }, KeyboardType.Uri, spaced = false, look)
        RemoteError(error)
        RemoteDialogButtons(stringResource(R.string.servers_connect).takeIf { address.isNotBlank() && !busy }, look, onDismiss)
    }
}

/**
 * Has the TV show a code ([start]) and takes what is typed ([enter]), as soon as it is long enough. When the TV keeps
 * showing codes after a wrong one ([closed] tells when it stops) typing goes on; otherwise Try Again starts over.
 */
@Composable
private fun <P : Any> RemoteCode(
    title: String,
    letters: Boolean,
    @StringRes unreachable: Int,
    start: suspend () -> P,
    enter: suspend (P, String) -> Unit,
    close: (P) -> Unit,
    closed: (P) -> Job?,
    onEnd: () -> Unit,
    subtitle: String? = null,
) {
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var pairing by remember { mutableStateOf<P?>(null) }
    var code by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(attempt) {
        try { pairing = start() } catch (e: PhoneLinkException) { error = e.words(unreachable) }
    }
    val now = rememberUpdatedState(pairing)
    DisposableEffect(Unit) { onDispose { now.value?.let(close) } }
    LaunchedEffect(pairing) {
        val open = pairing ?: return@LaunchedEffect
        (closed(open) ?: return@LaunchedEffect).join()
        if (!checking) {
            pairing = null
            error = R.string.phone_remote_error_closed
        }
    }
    val type: (String) -> Unit = { typed ->
        val open = pairing
        val clean = typed.filter { it in '0'..'9' || letters && it.uppercaseChar() in 'A'..'F' }.take(CODE_LENGTH).uppercase()
        if (open != null && !checking) {
            if (clean.isNotEmpty()) error = null
            code = clean
            if (clean.length == CODE_LENGTH) {
                checking = true
                scope.launch {
                    try {
                        enter(open, clean)
                        onEnd()
                    } catch (e: PhoneLinkException) {
                        val another = e.code == PhoneLinkException.WRONG_CODE && closed(open)?.isActive == true
                        error = if (e.code == PhoneLinkException.WRONG_CODE && !another) R.string.phone_remote_code_wrong_again else e.words(R.string.phone_remote_error_closed)
                        code = ""
                        checking = false
                        if (!another) { close(open); pairing = null }
                    }
                }
            }
        }
    }
    RemoteSheet(title, subtitle, onEnd) {
        if (pairing != null) CodeField(code, type, if (letters) KeyboardType.Ascii else KeyboardType.Number, spaced = true)
        else if (error == null) Text(stringResource(R.string.phone_remote_connecting), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
        RemoteError(error)
        RemoteDialogButtons(
            stringResource(R.string.setup_sync_retry).takeIf { pairing == null && error != null },
            { error = null; code = ""; attempt++ }, onEnd
        )
    }
}

/** Something to type, in a sheet that stays above the keyboard. */
@Composable
private fun RemoteSheet(title: String, subtitle: String?, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) = MobileSheet(onDismiss) {
    Column(
        Modifier.fillMaxWidth().imePadding().padding(horizontal = NuvioTheme.spacing.xl, vertical = NuvioTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        Text(title, Modifier.spokenHeading(), style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
        content()
    }
}

@Composable
private fun CodeField(value: String, onChange: (String) -> Unit, type: KeyboardType, spaced: Boolean, onDone: () -> Unit = {}) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        requestFocusWhenReady(focus)
        keyboard?.show()
    }
    BasicTextField(
        value, onChange,
        Modifier.fillMaxWidth().nuvioFieldLook(true).padding(NuvioTheme.spacing.lg).focusRequester(focus).textBoxKeys(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = if (type == KeyboardType.Ascii) KeyboardCapitalization.Characters else KeyboardCapitalization.None,
            autoCorrectEnabled = false, keyboardType = type, imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        textStyle = (if (spaced) MaterialTheme.typography.headlineMedium.copy(letterSpacing = 8.sp, textAlign = TextAlign.Center) else MaterialTheme.typography.bodyLarge) // theme-check: ok: room between the digits of a code
            .copy(color = NuvioTheme.colors.TextPrimary),
        cursorBrush = SolidColor(NuvioTheme.colors.Secondary),
    )
}

@Composable
private fun RemoteError(@StringRes error: Int?) {
    if (error != null) Text(stringResource(error), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.Error)
}

@Composable
private fun RemoteDialogButtons(action: String?, onAction: () -> Unit, onCancel: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md, Alignment.End)) {
        NuvioActionButton(stringResource(R.string.action_cancel), onClick = onCancel)
        if (action != null) NuvioActionButton(action, onClick = onAction, primary = true)
    }
}

/** What went wrong, in words; [otherwise] for a TV that can't be reached or hung up. */
@StringRes
private fun PhoneLinkException.words(@StringRes otherwise: Int): Int = when (code) {
    PhoneLinkException.WRONG_CODE -> R.string.phone_remote_code_wrong
    PhoneLinkException.NOT_ON_SCREEN -> R.string.phone_remote_error_screen
    PhoneLinkException.TOO_MANY_TRIES -> R.string.phone_remote_error_tries
    PhoneLinkException.UNREACHABLE, PhoneLinkException.TIMEOUT -> otherwise
    else -> R.string.phone_remote_error
}

/** Both the TV's own code and Google's have six characters. */
private const val CODE_LENGTH = 6
