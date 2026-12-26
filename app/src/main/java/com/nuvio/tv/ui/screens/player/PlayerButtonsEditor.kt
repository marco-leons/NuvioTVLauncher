package com.nuvio.tv.ui.screens.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.mobile.touchHint
import com.nuvio.tv.ui.components.NUVIO_OVERLAY_HEIGHT
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.settings.ArrangeStrip
import com.nuvio.tv.ui.screens.settings.movedTo
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.rememberRawSvgPainter

/** Experimental › Settings › Player Buttons: the player's buttons after Play in a row, to put in order, move behind the arrow and hide. */
@Composable
internal fun PlayerButtonsEditor(onDone: () -> Unit) {
    val context = LocalContext.current
    val layout = PlayerButtons.remembered()
    var chosen by remember { mutableStateOf(layout.order.first()) }
    val isHidden = chosen in layout.hidden
    val name = stringResource(chosen.label)
    val shownName = if (isHidden) stringResource(R.string.top_bar_editor_hidden, name) else name
    NuvioDialog(
        onDismiss = onDone,
        title = stringResource(R.string.player_buttons),
        subtitle = stringResource(touchHint(R.string.top_bar_editor_hint, R.string.top_bar_editor_hint_touch)),
        width = 800.dp,
        usePlatformDefaultWidth = false
    ) {
        ArrangeStrip(
            pieces = layout.order,
            chosen = chosen,
            onChoose = { chosen = it },
            onMoveTo = { PlayerButtons.set(context, layout.copy(order = layout.order.movedTo(chosen, it))) },
            isHidden = { it in layout.hidden },
            spokenName = shownName
        ) { button ->
            Box(Modifier.size(NUVIO_OVERLAY_HEIGHT), contentAlignment = Alignment.Center) {
                val drawing = button.drawing?.let { rememberRawSvgPainter(it) }
                if (drawing != null) Icon(drawing, contentDescription = null, tint = NuvioTheme.colors.TextPrimary, modifier = Modifier.size(ICON))
                else Icon(button.icon, contentDescription = null, tint = NuvioTheme.colors.TextPrimary, modifier = Modifier.size(ICON))
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            Column(Modifier.weight(1f)) {
                Text(shownName, style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
                val note = when {
                    chosen == PlayerButton.MORE -> R.string.player_buttons_more_note
                    isHidden -> R.string.player_buttons_hidden_note
                    layout.order.indexOf(chosen) > layout.order.indexOf(PlayerButton.MORE) -> R.string.player_buttons_behind_note
                    else -> R.string.player_buttons_front_note
                }
                Text(stringResource(note), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
            }
            NuvioActionButton(
                text = stringResource(
                    when {
                        chosen == PlayerButton.MORE -> R.string.top_bar_editor_always
                        isHidden -> R.string.top_bar_editor_show
                        else -> R.string.top_bar_editor_hide
                    }
                ),
                onClick = { PlayerButtons.set(context, layout.copy(hidden = if (isHidden) layout.hidden - chosen else layout.hidden + chosen)) },
                enabled = chosen != PlayerButton.MORE
            )
            NuvioActionButton(text = stringResource(R.string.player_buttons_reset), onClick = { PlayerButtons.reset(context) })
            NuvioActionButton(text = stringResource(R.string.cameras_done), onClick = onDone)
        }
    }
}

private val ICON = 22.dp
