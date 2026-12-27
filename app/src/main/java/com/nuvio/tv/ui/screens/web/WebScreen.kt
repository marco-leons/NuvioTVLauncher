package com.nuvio.tv.ui.screens.web

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppPin
import com.nuvio.tv.core.profile.ActiveProfile
import com.nuvio.tv.core.ratinglimit.ratingLimitGateOrNull
import com.nuvio.tv.core.web.BUILT_IN_SITES
import com.nuvio.tv.core.web.WebChoices
import com.nuvio.tv.core.web.WebGuard
import com.nuvio.tv.core.web.WebSite
import com.nuvio.tv.core.web.WebSites
import com.nuvio.tv.core.web.webAddress
import com.nuvio.tv.mobile.besideMenuPill
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.AppPinDialog
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.components.NuvioTile
import com.nuvio.tv.ui.components.menuReturn
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.screens.today.AskForm
import com.nuvio.tv.ui.screens.today.Line
import com.nuvio.tv.ui.theme.NuvioTheme

/** The Web page: shortcuts to websites, and any address. [onOpen] opens one, after the PIN of a locked app's site. */
@Composable
internal fun WebScreen(onOpen: (String) -> Unit, onLeave: () -> Unit) = WebGate(onLeave) {
    val context = LocalContext.current
    val choices by remember { WebSites.choices(context) }.collectAsState()
    var typing by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<WebSite?>(null) }
    val open: (String) -> Unit = { address -> if (!WebGuard.holds(context, address) { onOpen(address) }) onOpen(address) }
    WebContent(
        choices, { open(it.address) }, { removing = it }, { typing = true },
        { WebSites.update(context) { it.copy(hidden = emptySet()) } }
    )
    if (typing) AddressDialog({ typing = false }) { typing = false; open(it) }
    removing?.let { site ->
        NuvioMenuDialog(site.name, { removing = null }) {
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) { requestFocusWhenReady(first) }
            NuvioMenuRow(stringResource(R.string.web_remove), { removing = null; WebSites.update(context) { it.without(site) } }, Modifier.focusRequester(first))
        }
    }
}

@Composable
internal fun WebContent(choices: WebChoices, onOpen: (WebSite) -> Unit, onHold: (WebSite) -> Unit, onAddress: () -> Unit, onPutBack: () -> Unit) {
    val upright = rememberIsMobileView()
    val edge = if (upright) NuvioTheme.spacing.lg else NuvioTheme.spacing.xl
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(start) }
    Column(Modifier.fillMaxSize().menuReturn().padding(start = edge, end = edge, top = edge)) {
        NuvioSectionHeading(stringResource(R.string.cloud_library_type_web), Modifier.besideMenuPill(edge).padding(horizontal = NUVIO_TAB_LIFT_ROOM))
        LazyVerticalGrid(
            GridCells.Fixed(if (upright) 3 else 5), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = NUVIO_TAB_LIFT_ROOM, end = NUVIO_TAB_LIFT_ROOM, top = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.xxxl),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box { NuvioActionButton(stringResource(R.string.web_go_to), onAddress, Modifier.focusRequester(start), icon = Icons.Filled.Language) }
            }
            items(choices.sites, key = { it.address }) { site -> SiteTile(site, { onOpen(site) }, { onHold(site) }) }
            if (choices.hidden.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Box { NuvioActionButton(stringResource(R.string.web_put_back), onPutBack) }
            }
        }
    }
}

@Composable
private fun SiteTile(site: WebSite, onClick: () -> Unit, onHold: () -> Unit) {
    val look = BUILT_IN_SITES[site]
    NuvioTile(onClick, Modifier.fillMaxWidth(), onLongClick = onHold) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(look?.let { Color(it.color) } ?: NuvioTheme.colors.BackgroundElevated), contentAlignment = Alignment.Center
        ) {
            if (look != null) Icon(
                painterResource(look.icon), contentDescription = null, modifier = Modifier.size(ICON),
                tint = Color.White // theme-check: ok: the site's own logo on its own colour
            ) else Line(site.name.take(1).uppercase(), style = MaterialTheme.typography.headlineMedium)
        }
        Line(site.name, Modifier.padding(NuvioTheme.spacing.sm), MaterialTheme.typography.labelLarge)
    }
}

private val ICON = 40.dp

/** Asks for an address or something to search for. */
@Composable
internal fun AddressDialog(onDismiss: () -> Unit, onGo: (String) -> Unit) =
    NuvioDialog(onDismiss, stringResource(R.string.web_go_to), stringResource(R.string.web_go_to_sub), suppressFirstKeyUp = false, contentSpacing = NuvioTheme.spacing.md) {
        AskForm(R.string.web_go_to_hint, R.string.web_go, onDismiss, secret = false) { typed -> onGo(webAddress(typed)); null }
    }

/**
 * [content] for a profile that may use the web. Websites have no age rating, so a profile with an age limit needs the PIN
 * first, or can't use them while there is no PIN. Also keeps [WebGuard] up to date.
 */
@Composable
internal fun WebGate(onLeave: () -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        WebGuard.entered()
        onDispose { WebGuard.left() }
    }
    val gate = remember { ratingLimitGateOrNull(context) } ?: return content()
    val limit by remember { gate.activeLimitFlow() }.collectAsState(remember { gate.activeLimit() })
    var opened by remember { mutableStateOf(WebGuard.isOpenFor(ActiveProfile.id)) }
    if (limit == null || opened) return content()
    val hasPin by produceState<Boolean?>(null) { value = AppPin.awaitSet(context) }
    Box(Modifier.fillMaxSize().pageBackground()) {
        when (hasPin) {
            true -> AppPinDialog(
                stringResource(R.string.cloud_library_type_web), stringResource(R.string.web_age_limit_pin),
                onUnlocked = { WebGuard.openFor(ActiveProfile.id); opened = true }, onDismiss = onLeave
            )
            false -> Blocked(onLeave)
            null -> Unit
        }
    }
}

@Composable
private fun Blocked(onLeave: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(focus) }
    NuvioMessage(
        stringResource(R.string.age_limits_blocked), stringResource(R.string.web_age_limit), Modifier.fillMaxSize(),
        action = stringResource(R.string.player_go_back), actionFocus = focus, onAction = onLeave
    )
}
