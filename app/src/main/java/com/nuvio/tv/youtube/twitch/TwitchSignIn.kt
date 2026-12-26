package com.nuvio.tv.youtube.twitch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.Message
import com.nuvio.tv.youtube.SignInPanel
import com.nuvio.tv.youtube.YouTubeAccountState
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.YtKind

/** Where the code is typed. */
private const val ACTIVATE = "twitch.tv/activate"

/** The Twitch tab's sign-in: how it stands and what its buttons do. */
internal class TwitchSignInControls(val state: TwitchAccountState, val start: () -> Unit, val cancel: () -> Unit)

/** The Twitch sign-in while its tab is showing; signing in, out or changing profile loads the tab again. */
@Composable
internal fun rememberTwitchSignIn(feed: YouTubeViewModel): TwitchSignInControls {
    val account: TwitchAccountViewModel = hiltViewModel()
    val state by account.state.collectAsState()
    LaunchedEffect(state.checked, state.profileId, state.login) {
        if (state.checked) feed.twitchAccountIs(state.profileId, state.login)
    }
    return TwitchSignInControls(state, account::startSignIn, account::cancelSignIn)
}

/** The Twitch tab while signed out: the offer to sign in, then the code. */
@Composable
internal fun TwitchSignIn(signIn: TwitchSignInControls, tabsFocus: FocusRequester?) {
    val code = signIn.state.code
    when {
        !signIn.state.checked -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
        code != null -> SignInPanel(
            YouTubeAccountState(code = code.userCode, url = ACTIVATE, link = code.link),
            onReturn = {}, // Twitch is asked every few seconds anyway
            onCancel = signIn.cancel,
            title = stringResource(R.string.nutube_twitch_link),
            service = "Twitch"
        )
        else -> Message(
            stringResource(R.string.nutube_twitch_sign_in),
            stringResource(if (signIn.state.failed) R.string.nutube_sign_in_start_failed else R.string.nutube_code_hint, ACTIVATE),
            stringResource(R.string.nutube_sign_in),
            upFocusRequester = tabsFocus,
            onAction = signIn.start
        )
    }
}

/** Hold OK on a Twitch card. */
@Composable
internal fun TwitchCardMenu(item: YtItem, onOpen: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val live = item.kind == YtKind.TWITCH_LIVE
    NuvioMenuDialog(title = item.author ?: item.title, onDismiss = onClose) {
        NuvioMenuRow(
            stringResource(if (live) R.string.mui_watch else R.string.app_action_open),
            onClick = { onClose(); onOpen() }
        )
        if (live) NuvioMenuRow(
            stringResource(R.string.nutube_twitch_open_app),
            onClick = { onClose(); openTwitchApp(context, item.twitchId.orEmpty()) }
        )
    }
}

/** Your Twitch account, under YouTube's in nuTube's settings. */
@Composable
internal fun TwitchSettingsRow(account: TwitchAccountViewModel = hiltViewModel()) {
    val state by account.state.collectAsState()
    var menuOpen by remember { mutableStateOf(false) }
    val code = state.code
    val login = state.login
    if (code != null) {
        Text(
            stringResource(R.string.iptv_gp_nutube_go_to, ACTIVATE),
            style = MaterialTheme.typography.bodyLarge,
            color = NuvioTheme.colors.TextSecondary,
            modifier = Modifier.padding(vertical = NuvioTheme.spacing.sm)
        )
        Text(
            code.userCode,
            style = MaterialTheme.typography.displaySmall,
            color = NuvioTheme.colors.TextPrimary,
            modifier = Modifier.padding(vertical = NuvioTheme.spacing.sm)
        )
    }
    // One row whichever way it stands, so the highlight stays on it when a sign-in starts or ends.
    SettingsActionRow(
        title = stringResource(if (code != null) R.string.nutube_settings_cancel else R.string.nutube_twitch_account),
        subtitle = when {
            code != null -> stringResource(R.string.nutube_settings_waiting_for_you_to_approve_on_your_other)
            login != null -> login
            state.failed -> stringResource(R.string.nutube_sign_in_start_failed)
            else -> stringResource(R.string.nutube_code_hint, ACTIVATE)
        },
        onClick = {
            when {
                code != null -> account.cancelSignIn()
                login != null -> menuOpen = true
                else -> account.startSignIn()
            }
        }
    )
    if (menuOpen) NuvioMenuDialog(title = stringResource(R.string.nutube_twitch_account), onDismiss = { menuOpen = false }, suppressFirstKeyUp = false) {
        NuvioMenuRow(
            label = stringResource(R.string.nutube_settings_sign_out),
            description = stringResource(R.string.nutube_settings_removes_the_account_from_this_device),
            onClick = { menuOpen = false; account.signOut() }
        )
    }
}
