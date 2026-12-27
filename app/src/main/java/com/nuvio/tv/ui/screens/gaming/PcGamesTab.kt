package com.nuvio.tv.ui.screens.gaming

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.openIntent
import com.nuvio.tv.core.gaming.GamingParts
import com.nuvio.tv.core.gaming.moonlight.GamingPc
import com.nuvio.tv.core.gaming.moonlight.MoonlightPcs
import com.nuvio.tv.core.gaming.moonlight.PairResult
import com.nuvio.tv.core.gaming.moonlight.PcGame
import com.nuvio.tv.core.gaming.moonlight.StreamActivity
import com.nuvio.tv.launcher.launcherApps
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioGroupHeading
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioTile
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.screens.settings.SettingsLockGate
import com.nuvio.tv.ui.screens.today.AskDialog
import com.nuvio.tv.ui.screens.today.Line
import com.nuvio.tv.ui.screens.today.SmallLine
import com.nuvio.tv.ui.theme.NuvioTheme
import java.io.File
import kotlinx.coroutines.launch

/** The apps that play PC games outside the launcher. */
internal enum class GameApp(val packageName: String, val icon: ImageVector, @param:StringRes val title: Int, @param:StringRes val about: Int) {
    STEAM_LINK("com.valvesoftware.steamlink", Icons.Filled.SportsEsports, R.string.gaming_steam_link, R.string.gaming_steam_link_sub),
    GEFORCE_NOW("com.nvidia.geforcenow", Icons.Filled.Cloud, R.string.gaming_geforce_now, R.string.gaming_geforce_now_sub)
}

/** What the tab's buttons do. */
internal class PcActions(
    val onSetUp: () -> Unit = {}, val onAdd: () -> Unit = {}, val onPc: (ShownPc) -> Unit = {}, val onNearby: (GamingPc) -> Unit = {},
    val onGame: (ShownPc, PcGame) -> Unit = { _, _ -> }, val onApp: (GameApp) -> Unit = {}, val cover: suspend (GamingPc, PcGame) -> File? = { _, _ -> null }
)

private sealed interface PcPopup {
    data object Download : PcPopup
    data object Add : PcPopup
    data class Pair(val pc: GamingPc) : PcPopup
    data class Menu(val id: String) : PcPopup
    data class Store(val app: GameApp) : PcPopup
}

@Composable
internal fun PcGamesTab(coverWidth: Dp, focus: FocusRequester, viewModel: PcGamesViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved by viewModel.saved.collectAsState()
    val answers by viewModel.answers.collectAsState()
    val nearby by viewModel.nearby.collectAsState()
    val changes by GamingParts.changed.collectAsState()
    val hasMoonlight = remember(changes) { GamingParts.has(context, GamingParts.MOONLIGHT) }
    var popup by remember { mutableStateOf<PcPopup?>(null) }
    WhileOnPage(hasMoonlight) { viewModel.whileOpen() }
    val shown = saved.map { answers[it.id] ?: ShownPc(it) }
    val refused = stringResource(R.string.gaming_pc_quit_failed)
    PcGamesContent(
        GamingParts.supported, hasMoonlight, shown, nearby, coverWidth, focus,
        PcActions(
            onSetUp = { popup = PcPopup.Download }, onAdd = { popup = PcPopup.Add }, onNearby = { popup = PcPopup.Pair(it) },
            onPc = { popup = if (it.answers && !it.paired) PcPopup.Pair(it.pc) else PcPopup.Menu(it.pc.id) },
            onGame = { pc, game -> StreamActivity.open(context, pc.pc, game) }, onApp = { app ->
                if (context.openIntent(app.packageName) != null) launcherApps(context).launch(app.packageName) else popup = PcPopup.Store(app)
            }, cover = viewModel::cover
        )
    )
    val close = { popup = null }
    val noStore = stringResource(R.string.gaming_no_store)
    when (val open = popup) {
        null -> Unit
        PcPopup.Download -> SettingsLockGate(close) { DownloadDialog(stringResource(R.string.gaming_moonlight_setup), listOf(GamingParts.MOONLIGHT), close, close) }
        PcPopup.Add -> SettingsLockGate(close) {
            AskDialog(R.string.gaming_pc_add, R.string.gaming_pc_add_sub, R.string.gaming_pc_add_hint, R.string.gaming_pc_find, close) { typed ->
                val found = viewModel.find(typed)
                if (found != null) popup = PcPopup.Pair(saved.firstOrNull { it.id == found.id } ?: found)
                if (found == null) R.string.gaming_pc_not_found else null
            }
        }
        is PcPopup.Pair -> SettingsLockGate(close) { PairDialog(open.pc, viewModel::pair, close) }
        is PcPopup.Store -> SettingsLockGate(close) {
            LaunchedEffect(open) { close(); if (!viewModel.openStore(open.app.packageName)) Toast.makeText(context, noStore, Toast.LENGTH_LONG).show() }
        }
        is PcPopup.Menu -> shown.firstOrNull { it.pc.id == open.id }?.let { pc ->
            PcMenu(
                pc, onWake = { viewModel.wake(pc.pc); close() },
                onQuit = { close(); scope.launch { if (!viewModel.quit(pc.pc)) Toast.makeText(context, refused, Toast.LENGTH_LONG).show() } },
                onPair = { popup = PcPopup.Pair(pc.pc) }, onRemove = { viewModel.remove(pc.pc); close() }, onDismiss = close
            )
        }
    }
}

@Composable
internal fun PcGamesContent(
    supported: Boolean, hasMoonlight: Boolean, pcs: List<ShownPc>, nearby: List<GamingPc>, coverWidth: Dp, focus: FocusRequester, actions: PcActions
) = LazyColumn(
    Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
    contentPadding = PaddingValues(start = NUVIO_TAB_LIFT_ROOM, end = NUVIO_TAB_LIFT_ROOM, top = NuvioTheme.spacing.md, bottom = NuvioTheme.spacing.xxxl)
) {
    val whole = Modifier.fillMaxWidth()
    if (supported && !hasMoonlight) item {
        GamingEntry(
            Icons.Filled.Download, stringResource(R.string.gaming_moonlight_setup), stringResource(R.string.gaming_moonlight_setup_sub, megabytes(GamingParts.size(GamingParts.MOONLIGHT))),
            actions.onSetUp, whole.focusRequester(focus)
        )
    }
    if (supported && hasMoonlight) {
        pcs.forEachIndexed { i, pc ->
            item(key = pc.pc.id) {
                GamingEntry(Icons.Filled.Computer, pc.pc.name, pcLine(pc), { actions.onPc(pc) }, if (i == 0) whole.focusRequester(focus) else whole)
            }
            if (pc.answers && pc.paired && pc.games.isNotEmpty()) item(key = pc.pc.id + " games") {
                val games = remember(pc.games, pc.running) { listOfNotNull(pc.running) + pc.games.filter { it != pc.running } }
                LazyRow(
                    contentPadding = PaddingValues(vertical = NuvioTheme.spacing.md, horizontal = NUVIO_TAB_LIFT_ROOM), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                ) {
                    items(games, key = { it.id }) { game -> GameCover(pc.pc, game, coverWidth, playing = game == pc.running, actions.cover) { actions.onGame(pc, game) } }
                }
            }
        }
        items(nearby, key = { "nearby " + it.id }) { pc ->
            GamingEntry(Icons.Filled.Computer, pc.name, stringResource(R.string.gaming_pc_nearby), { actions.onNearby(pc) }, whole)
        }
        item {
            if (pcs.isEmpty()) SmallLine(stringResource(R.string.gaming_moonlight_about), Modifier.padding(vertical = NuvioTheme.spacing.sm), lines = 4)
            NuvioActionButton(stringResource(R.string.gaming_pc_add), actions.onAdd, if (pcs.isEmpty()) Modifier.focusRequester(focus) else Modifier, icon = Icons.Filled.Add)
        }
    }
    item { NuvioGroupHeading(stringResource(R.string.gaming_other_ways), Modifier.padding(top = NuvioTheme.spacing.md)) }
    item {
        val apps: @Composable (GameApp, Modifier) -> Unit = { app, modifier -> GamingEntry(app.icon, stringResource(app.title), stringResource(app.about), { actions.onApp(app) }, modifier) }
        val steam = if (supported) Modifier else Modifier.focusRequester(focus)
        if (rememberIsMobileView()) Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
            apps(GameApp.STEAM_LINK, whole.then(steam))
            apps(GameApp.GEFORCE_NOW, whole)
        } else Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)) {
            apps(GameApp.STEAM_LINK, Modifier.weight(1f).fillMaxHeight().then(steam))
            apps(GameApp.GEFORCE_NOW, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun pcLine(pc: ShownPc): String = when {
    !pc.asked -> stringResource(R.string.gaming_pc_looking)
    !pc.answers -> stringResource(R.string.gaming_pc_off)
    !pc.paired -> stringResource(R.string.gaming_pc_unpaired)
    pc.running != null -> stringResource(R.string.gaming_pc_playing, pc.running?.name.orEmpty())
    else -> stringResource(R.string.gaming_pc_on)
}

@Composable
private fun GameCover(pc: GamingPc, game: PcGame, width: Dp, playing: Boolean, cover: suspend (GamingPc, PcGame) -> File?, onClick: () -> Unit) {
    val file by produceState<File?>(null, pc.id, game.id) { value = cover(pc, game) }
    NuvioTile(onClick, Modifier.width(width)) {
        Box(Modifier.fillMaxWidth().aspectRatio(COVER), Alignment.Center) {
            Text(game.name, Modifier.padding(NuvioTheme.spacing.sm), style = MaterialTheme.typography.titleSmall, color = NuvioTheme.colors.TextPrimary, textAlign = TextAlign.Center)
            file?.let { AsyncImage(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Column(Modifier.fillMaxWidth().padding(NuvioTheme.spacing.sm)) {
            Line(game.name, style = MaterialTheme.typography.labelLarge)
            SmallLine(stringResource(if (playing) R.string.gaming_playing_now else R.string.gaming_start))
        }
    }
}

@Composable
internal fun PcMenu(pc: ShownPc, onWake: () -> Unit, onQuit: () -> Unit, onPair: () -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    var removing by remember { mutableStateOf(false) }
    if (removing) return SettingsLockGate({ removing = false }) {
        NuvioDialog({ removing = false }, stringResource(R.string.gaming_pc_remove), stringResource(R.string.gaming_pc_remove_sub, pc.pc.name), suppressFirstKeyUp = false) {
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) { requestFocusWhenReady(first) }
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                NuvioActionButton(stringResource(R.string.action_cancel), { removing = false }, Modifier.focusRequester(first))
                NuvioActionButton(stringResource(R.string.gaming_pc_remove), onRemove, danger = true)
            }
        }
    }
    GamingMenu(pc.pc.name, pcLine(pc), onDismiss) { first ->
        val rows = buildList<Pair<Int, () -> Unit>> {
            if (pc.running != null) add(R.string.gaming_stream_quit to onQuit)
            if (!pc.answers && pc.pc.mac != null) add(R.string.gaming_pc_wake to onWake)
            if (!pc.paired) add(R.string.gaming_pc_pair to onPair)
            add(R.string.gaming_pc_remove to { removing = true })
        }
        rows.forEachIndexed { i, (label, onClick) -> NuvioMenuRow(stringResource(label), onClick, if (i == 0) Modifier.focusRequester(first) else Modifier) }
    }
}

/** Shows the four numbers to type on the PC, and waits for that. */
@Composable
internal fun PairDialog(pc: GamingPc, pair: suspend (GamingPc, String) -> PairResult, onDismiss: () -> Unit) {
    var pin by remember { mutableStateOf(MoonlightPcs.pin()) }
    var result by remember { mutableStateOf<PairResult?>(null) }
    LaunchedEffect(pin) {
        val outcome = pair(pc, pin)
        if (outcome == PairResult.PAIRED) onDismiss() else result = outcome
    }
    PairContent(pc.name, pin, result, { result = null; pin = generateSequence { MoonlightPcs.pin() }.first { it != pin } }, onDismiss)
}

@Composable
internal fun PairContent(name: String, pin: String, result: PairResult?, onAgain: () -> Unit, onDismiss: () -> Unit) = NuvioDialog(
    onDismiss, stringResource(R.string.gaming_pair_title, name),
    stringResource(
        when (result) {
            null, PairResult.PAIRED -> R.string.gaming_pair_sub
            PairResult.WRONG_PIN -> R.string.gaming_pair_wrong
            PairResult.BUSY -> R.string.gaming_pair_busy
            PairResult.FAILED -> R.string.gaming_pair_failed
        }
    ), suppressFirstKeyUp = false
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(result) { requestFocusWhenReady(first) }
    if (result == null) Text(pin.toList().joinToString("  "), Modifier.fillMaxWidth(), style = MaterialTheme.typography.displayMedium, color = NuvioTheme.colors.TextPrimary, textAlign = TextAlign.Center)
    Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        if (result != null) NuvioActionButton(stringResource(R.string.action_retry), onAgain, Modifier.focusRequester(first), primary = true)
        NuvioActionButton(stringResource(R.string.action_cancel), onDismiss, if (result == null) Modifier.focusRequester(first) else Modifier)
    }
}

/** How wide a PC game's cover is for its height. */
private const val COVER = 3f / 4f
