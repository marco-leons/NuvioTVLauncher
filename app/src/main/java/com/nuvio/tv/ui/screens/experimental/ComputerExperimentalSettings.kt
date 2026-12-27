package com.nuvio.tv.ui.screens.experimental

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.core.server.computer.ComputerPage
import com.nuvio.tv.core.server.computer.ComputerServer
import com.nuvio.tv.core.server.computer.ComputerSettings
import com.nuvio.tv.core.server.computer.ComputerSwitches
import com.nuvio.tv.core.util.readAppLogoBytes
import com.nuvio.tv.livetv.ui.KeepScreenAwake
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.OpenLinkButton
import com.nuvio.tv.ui.screens.addon.AddonManagerViewModel
import com.nuvio.tv.ui.screens.plugin.PluginViewModel
import com.nuvio.tv.ui.screens.settings.DebridSettingsViewModel
import com.nuvio.tv.ui.screens.settings.LayoutSettingsViewModel
import com.nuvio.tv.ui.screens.settings.MyThemesViewModel
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsLockGate
import com.nuvio.tv.ui.screens.settings.SubtitleFontsViewModel
import com.nuvio.tv.ui.screens.settings.UsenetSourcesViewModel
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Experimental › Settings: the settings page for a computer's browser. */
val COMPUTER_EXPERIMENTS = ExperimentalSection(R.string.experimental_section_computer, emptyList()) {
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(title = stringResource(R.string.computer_title), subtitle = stringResource(R.string.computer_row_sub), onClick = { open = true })
    if (open) ComputerDialog(onDismiss = { open = false })
}

/** Where the pop-up stands: [link] is null until the page is up, or [problem] says why it can't be. */
internal data class ComputerState(val address: String? = null, val link: String? = null, val code: String? = null, val connected: Boolean = false, val problem: Int? = null)

/** Runs the page for as long as [run] does. */
@HiltViewModel
internal class ComputerViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val settings: ComputerSettings
) : ViewModel(), ComputerSwitches {
    private val shown = MutableStateFlow(ComputerState())
    val state: StateFlow<ComputerState> = shown.asStateFlow()
    private val logo by lazy { context.readAppLogoBytes() }

    override suspend fun groups() = settings.groups(experiments())
    override suspend fun set(id: String, on: Boolean) = settings.set(id, on, experiments())
    private fun experiments() = EXPERIMENTAL_SECTIONS.map { it.title to it.switches }

    /** [fill] gives the server its pages, on the main thread. */
    suspend fun run(fill: suspend (ComputerServer) -> Unit) {
        shown.value = ComputerState()
        val ip = DeviceIpAddress.get(context) ?: return fail(R.string.error_network_required)
        val server = withContext(Dispatchers.IO) { ComputerServer.start(context, this@ComputerViewModel) { logo } }
            ?: return fail(R.string.error_server_ports_unavailable)
        try {
            fill(server)
            combine(server.lock.code, server.lock.entered) { code, entered ->
                ComputerState(server.address(ip), code?.let { server.address(ip, it) }, code, entered, if (code == null && !entered) R.string.computer_locked else null)
            }.collect { shown.value = it }
        } finally {
            server.stop()
        }
    }

    private fun fail(problem: Int) { shown.value = ComputerState(problem = problem) }
}

/** The address and the code to type there. A locked profile asks for the PIN first, as this opens every setting. */
@Composable
private fun ComputerDialog(onDismiss: () -> Unit) = SettingsLockGate(onDismiss) {
    val computer: ComputerViewModel = hiltViewModel()
    val addons: AddonManagerViewModel = hiltViewModel()
    val plugins: PluginViewModel = hiltViewModel()
    val layout: LayoutSettingsViewModel = hiltViewModel()
    val debrid: DebridSettingsViewModel = hiltViewModel()
    val usenet: UsenetSourcesViewModel = hiltViewModel()
    val fonts: SubtitleFontsViewModel = hiltViewModel()
    val themes: MyThemesViewModel = hiltViewModel()
    LaunchedEffect(Unit) {
        computer.run { server ->
            fun page(path: String, title: Int, about: Int, of: fi.iki.elonen.NanoHTTPD?, query: String = "") = of?.let { ComputerPage(path, title, about, it, query) }
            // It reads the sources first, which a page that has just opened may still be doing.
            withTimeoutOrNull(2_000) { usenet.uiState.first { it.loaded || it.error } }
            val sources = usenet.computerPage()
            server.pages = listOfNotNull(
                page("addons", R.string.computer_addons, R.string.computer_addons_sub, addons.computerPage()),
                if (plugins.isReadOnly) null else page("plugins", R.string.computer_plugins, R.string.computer_plugins_sub, plugins.computerPage()),
                page("posters", R.string.computer_posters, R.string.computer_posters_sub, layout.customPosterPage()),
                page("badges", R.string.computer_badges, R.string.computer_badges_sub, layout.streamBadgePage()),
                page("formatter", R.string.computer_formatter, R.string.computer_formatter_sub, debrid.computerPage()),
                page("usenet", R.string.computer_usenet, R.string.computer_usenet_sub, sources, "?t=${sources?.token}"),
                page("themes", R.string.computer_themes, R.string.computer_themes_sub, themes.computerPage()),
                page("fonts", R.string.computer_fonts, R.string.computer_fonts_sub, fonts.computerPage())
            )
        }
    }
    val state by computer.state.collectAsState()
    KeepScreenAwake(true)
    NuvioDialog(onDismiss, stringResource(R.string.computer_title), stringResource(R.string.computer_dialog_sub), width = 640.dp, usePlatformDefaultWidth = false) {
        ComputerPopup(state, onDismiss)
    }
}

@Composable
internal fun ComputerPopup(state: ComputerState, onDismiss: () -> Unit) {
    val done = remember { FocusRequester() }
    val qr by produceState<Bitmap?>(null, state.link) { value = state.link?.let { withContext(Dispatchers.Default) { QrCodeGenerator.generate(it, 512) } } }
    LaunchedEffect(Unit) { done.tryRequestFocus() }
    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)) {
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)) {
                state.address?.let { Labelled(R.string.computer_address, it.removePrefix("http://")) }
                state.code?.let { Labelled(R.string.computer_code, it.chunked(3).joinToString(" ")) }
                val note = state.problem ?: if (state.address == null) R.string.computer_starting else if (state.connected) R.string.computer_connected else R.string.computer_scan
                Text(stringResource(note), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
            }
            qr?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.size(180.dp)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            NuvioActionButton(stringResource(R.string.action_close), onDismiss, Modifier.focusRequester(done))
            state.link?.let { OpenLinkButton(it) }
        }
    }
}

@Composable
private fun Labelled(label: Int, text: String) {
    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = NuvioTheme.colors.TextSecondary)
    Text(text, style = MaterialTheme.typography.headlineMedium, color = NuvioTheme.colors.TextPrimary)
}
