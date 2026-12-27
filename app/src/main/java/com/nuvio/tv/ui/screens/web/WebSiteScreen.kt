package com.nuvio.tv.ui.screens.web

import android.Manifest
import android.net.Uri
import android.webkit.PermissionRequest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.media.SleepTimer
import com.nuvio.tv.core.profile.KidsTime
import com.nuvio.tv.core.web.WebSite
import com.nuvio.tv.core.web.WebSites
import com.nuvio.tv.core.web.hostOf
import com.nuvio.tv.launcher.ExperimentalPage
import com.nuvio.tv.livetv.ui.KeepScreenAwake
import com.nuvio.tv.mobile.mobilePage
import com.nuvio.tv.mobile.rememberIsPhoneDevice
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.SkinPanelKind
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.screens.ambient.AmbientWatching
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.screens.today.Line
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update

private val ROUTE = ExperimentalPage.WEB.route + "/site"

internal fun webSiteRoute(address: String): String = "$ROUTE?address=${Uri.encode(address)}"

internal fun NavGraphBuilder.webSite(nav: NavHostController) = mobilePage(
    "$ROUTE?address={address}", arguments = listOf(navArgument("address") { type = NavType.StringType; defaultValue = "" })
) { entry ->
    val leave: () -> Unit = { nav.popBackStack() }
    WebGate(leave) { WebSiteScreen(entry.arguments?.getString("address").orEmpty(), leave) }
}

/** A website over the whole screen. On a TV the remote moves a pointer over it, a phone touches it. */
@Composable
internal fun WebSiteScreen(address: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val phone = rememberIsPhoneDevice()
    // Coming back to a page that was put away opens the site where it was.
    var last by rememberSaveable { mutableStateOf(address) }
    val page = remember { WebPage(context, last, desktop = !phone) }
    var menu by remember { mutableStateOf(false) }
    val frame = remember { page.view?.let { PointerFrame(context, it, onMenu = { menu = true }, onPlayPause = page::playPause).apply { pointer = !phone } } }
    DisposableEffect(page) { onDispose { page.release() } }
    LifecycleStartEffect(page) {
        page.resume()
        KidsTime.siteOpen = true
        onStopOrDispose {
            KidsTime.siteOpen = false
            page.suspend()
        }
    }
    LaunchedEffect(page.address) { last = page.address }
    LaunchedEffect(page) { SleepTimer.fired.collect { page.pause() } }
    // Closed for good: a pause wouldn't stop every site.
    val timeUp by KidsTime.timeUp.collectAsState()
    LaunchedEffect(timeUp) { if (timeUp != null) onClose() }
    StaysAwake(page)

    BackHandler { if (!page.back()) onClose() }
    LaunchedEffect(page.fullScreen) { frame?.over = page.fullScreen }
    val focus = remember { FocusRequester() }
    LaunchedEffect(page.failed) { if (!page.failed) requestFocusWhenReady(focus) }

    Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).imePadding()) {
        if (phone && page.fullScreen == null) Row(
            Modifier.fillMaxWidth().padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.xs),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            Line(hostOf(page.address), Modifier.weight(1f))
            NuvioRoundButton(Icons.Filled.MoreVert, stringResource(R.string.web_menu), { menu = true })
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                page.failed || frame == null -> Failed(page, onClose)
                else -> AndroidView(factory = { frame }, modifier = Modifier.fillMaxSize().focusRequester(focus))
            }
            if (page.loading && !page.failed) Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
            if (!phone) Hint(Modifier.align(Alignment.BottomCenter))
        }
    }
    page.asking?.let { CaptureQuestion(page, it) }
    if (menu) SiteMenu(page, onClose) { menu = false }
}

/** The screen stays on, and the screensaver away, while the site plays something or is in a call. */
@Composable
private fun StaysAwake(page: WebPage) {
    val context = LocalContext.current
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            playing = KidsTime.videoPlaying(context)
            delay(LISTEN_MS)
        }
    }
    val awake = playing || page.calling || page.fullScreen != null
    KeepScreenAwake(awake)
    if (awake) DisposableEffect(Unit) {
        AmbientWatching.holds.update { it + 1 }
        onDispose { AmbientWatching.holds.update { it - 1 } }
    }
}

@Composable
private fun Failed(page: WebPage, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(focus) }
    NuvioMessage(
        stringResource(if (page.broken) R.string.web_broken else R.string.web_failed), stringResource(if (page.broken) R.string.web_broken_sub else R.string.web_failed_sub, hostOf(page.address)),
        Modifier.fillMaxSize(), action = stringResource(if (page.broken) R.string.action_close else R.string.action_retry), actionFocus = focus,
        onAction = { if (page.broken) onClose() else page.reload() }
    )
}

/** For a moment, how to get to the menu. */
@Composable
private fun Hint(modifier: Modifier) {
    var shown by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(HINT_MS); shown = false }
    if (shown) Line(
        stringResource(R.string.web_hint),
        modifier.padding(NuvioTheme.spacing.xl).skinPanel(RoundedCornerShape(NuvioTheme.radii.xl), kind = SkinPanelKind.OVER_VIDEO).padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm),
        MaterialTheme.typography.labelLarge
    )
}

@Composable
private fun SiteMenu(page: WebPage, onClose: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var typing by remember { mutableStateOf(false) }
    if (typing) return AddressDialog(onDismiss) { onDismiss(); page.open(it) }
    val saved = WebSites.choices(context).collectAsState().value.has(page.address)
    val name = siteName(page.title, page.address)
    NuvioMenuDialog(name, onDismiss, subtitle = hostOf(page.address)) {
        SiteMenuRows(
            page.desktop, saved, onTyping = { typing = true }, onReload = { onDismiss(); page.reload() }, onDesktop = { onDismiss(); page.useDesktop(!page.desktop) },
            onSave = { onDismiss(); WebSites.update(context) { it.with(WebSite(name, page.address)) } }, onClose = { onDismiss(); onClose() }
        )
    }
}

@Composable
internal fun SiteMenuRows(desktop: Boolean, saved: Boolean, onTyping: () -> Unit, onReload: () -> Unit, onDesktop: () -> Unit, onSave: () -> Unit, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(first) }
    NuvioMenuRow(stringResource(R.string.web_close), onClose, Modifier.focusRequester(first))
    NuvioMenuRow(stringResource(R.string.web_go_to), onTyping)
    NuvioMenuRow(stringResource(R.string.web_reload), onReload)
    NuvioMenuRow(stringResource(if (desktop) R.string.web_mobile else R.string.web_desktop), onDesktop, description = stringResource(R.string.web_other_sub))
    if (!saved) NuvioMenuRow(stringResource(R.string.web_add), onSave)
}

/** Asks whether the site may use the camera and microphone, and then lets Android ask for this app. */
@Composable
private fun CaptureQuestion(page: WebPage, request: PermissionRequest) {
    val host = request.origin?.host.orEmpty()
    val resources = request.resources.filter { it in WebPage.CAPTURE }
    val android = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { given ->
        page.answer(resources.filter { given[permissionFor(it)] == true })
    }
    val title = when (resources.singleOrNull()) {
        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> R.string.web_ask_camera
        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> R.string.web_ask_microphone
        else -> R.string.web_ask_both
    }
    var asked by remember(request) { mutableStateOf(false) }
    if (!asked) NuvioMenuDialog(stringResource(title, host), { page.answer(emptyList()) }, suppressFirstKeyUp = false) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { requestFocusWhenReady(first) }
        NuvioMenuRow(stringResource(R.string.web_ask_no), { page.answer(emptyList()) }, Modifier.focusRequester(first))
        NuvioMenuRow(stringResource(R.string.web_ask_yes), { asked = true; android.launch(resources.map(::permissionFor).toTypedArray()) })
    }
}

private fun permissionFor(resource: String): String =
    if (resource == PermissionRequest.RESOURCE_VIDEO_CAPTURE) Manifest.permission.CAMERA else Manifest.permission.RECORD_AUDIO

private const val LISTEN_MS = 3_000L
private const val HINT_MS = 6_000L
