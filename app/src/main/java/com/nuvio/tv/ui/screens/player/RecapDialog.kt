package com.nuvio.tv.ui.screens.player

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Whether the player has its Recap button: it is turned on and an AI is set up to write one. */
@Composable
internal fun rememberRecapReady(): Boolean {
    val context = LocalContext.current
    val on by remember { RECAP_IN_PLAYER.on(context) }.collectAsState()
    val ready by produceState(false, on) { value = on && withContext(Dispatchers.IO) { playerAsk(context).ready() } }
    return ready
}

/** What happened up to here, over the paused video. */
@Composable
internal fun RecapDialog(recap: PlayerRecap, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocusAfterFrames() }
    NuvioDialog(onDismiss = onClose, title = stringResource(R.string.recap_title)) {
        Text(
            recap.text ?: stringResource(R.string.recap_writing),
            style = MaterialTheme.typography.bodyLarge,
            color = if (recap.text == null) NuvioTheme.colors.TextSecondary else NuvioTheme.colors.TextPrimary
        )
        Row { NuvioActionButton(text = stringResource(R.string.action_close), onClick = onClose, modifier = Modifier.focusRequester(focus)) }
    }
}
