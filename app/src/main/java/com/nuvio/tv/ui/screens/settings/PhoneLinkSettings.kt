package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Smartphone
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.phonelink.PairedPhone
import com.nuvio.tv.core.phonelink.PhoneLinkHost
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface PhoneLinkEntryPoint {
    fun phoneLinkHost(): PhoneLinkHost
}

@Composable
private fun rememberPhoneLinkHost(): PhoneLinkHost {
    val context = LocalContext.current.applicationContext
    return remember(context) { EntryPointAccessors.fromApplication(context, PhoneLinkEntryPoint::class.java).phoneLinkHost() }
}

/** Settings › Launcher › Phone Remote: whether phones may connect, and the ones that did. */
@Composable
internal fun PhoneLinkSettings() {
    val host = rememberPhoneLinkHost()
    val on by host.enabled.collectAsState()
    val phones by host.phones.collectAsState()
    var removing by remember { mutableStateOf<PairedPhone?>(null) }
    SettingsToggleRow(
        title = stringResource(R.string.phone_remote_allow),
        subtitle = stringResource(if (phones.isEmpty()) R.string.phone_remote_no_phones else R.string.phone_remote_allow_desc),
        checked = on,
        onToggle = { host.setEnabled(!on) }
    )
    phones.forEach { phone ->
        PageRow(
            label = phone.name,
            icon = Icons.Default.Smartphone,
            description = stringResource(R.string.phone_remote_remove_phone),
            value = if (phone.connected) stringResource(R.string.debrid_connected) else null,
            onClick = { removing = phone }
        )
    }
    removing?.let { phone ->
        val cancel = remember { FocusRequester() }
        LaunchedEffect(Unit) { requestFocusWhenReady(cancel) }
        NuvioDialog(
            onDismiss = { removing = null },
            title = stringResource(R.string.phone_remote_remove_title, phone.name),
            subtitle = stringResource(R.string.phone_remote_remove_body)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                NuvioActionButton(stringResource(R.string.action_cancel), onClick = { removing = null }, modifier = Modifier.focusRequester(cancel))
                NuvioActionButton(stringResource(R.string.cd_remove), onClick = { host.forget(phone.id); removing = null }, danger = true)
            }
        }
    }
}

/** On the TV, over whatever Nuvio shows: the code a new phone has to enter. Back keeps the phone out. */
@Composable
internal fun PhonePairingCode() {
    val host = rememberPhoneLinkHost()
    val prompt by host.prompt.collectAsState()
    val now = prompt ?: return
    val cancel = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(cancel) }
    NuvioDialog(
        onDismiss = host::refusePairing,
        title = stringResource(R.string.phone_remote_prompt_title, now.phoneName),
        subtitle = stringResource(R.string.phone_remote_prompt_body)
    ) {
        Text(
            now.code.chunked(3).joinToString(" "),
            Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.displayMedium.copy(letterSpacing = 6.sp), // theme-check: ok: room between the digits of a code
            color = NuvioTheme.colors.TextPrimary,
            textAlign = TextAlign.Center
        )
        NuvioActionButton(stringResource(R.string.action_cancel), onClick = host::refusePairing, modifier = Modifier.align(Alignment.CenterHorizontally).focusRequester(cancel))
    }
}
