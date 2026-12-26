package com.nuvio.tv.ui.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioMotion
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.isRtlLayout
import com.nuvio.tv.ui.util.rememberRawSvgPainter
import com.nuvio.tv.ui.util.towardEnd

/** What one of the player's buttons does for the video that plays; [lit] draws it in the accent. */
internal class PlayerButtonAction(
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)? = null,
    val lit: Boolean = false,
    val focusRequester: FocusRequester? = null
)

/** The player's buttons after Play as the viewer arranged them: those with an action in [actions]. [report] draws the report button, which shows its code. */
@Composable
internal fun RowScope.PlayerButtonsRow(
    actions: Map<PlayerButton, PlayerButtonAction>,
    moreOpen: Boolean,
    onToggleMore: () -> Unit,
    upFocusRequester: FocusRequester,
    onHideControls: () -> Unit,
    onResetHideTimer: () -> Unit,
    report: @Composable () -> Unit
) {
    val layout = PlayerButtons.remembered()
    val behind = layout.behind.filter { it in actions }

    @Composable
    fun Draw(button: PlayerButton) {
        val action = actions[button] ?: return
        if (button == PlayerButton.REPORT) return report()
        ControlButton(
            icon = button.icon,
            iconPainter = button.drawing?.let { rememberRawSvgPainter(it) },
            contentDescription = stringResource(button.label),
            onClick = action.onClick,
            onLongClick = action.onLongClick,
            focusRequester = action.focusRequester,
            upFocusRequester = upFocusRequester,
            onDownKey = onHideControls,
            onFocused = onResetHideTimer,
            contentColor = if (action.lit) NuvioTheme.colors.Secondary else Color.White // theme-check: ok: over the video
        )
    }

    layout.front.forEach { androidx.compose.runtime.key(it) { Draw(it) } }
    if (behind.isEmpty()) return

    val rtl = isRtlLayout()
    AnimatedVisibility(
        visible = moreOpen,
        modifier = Modifier.focusProperties { if (!moreOpen) canFocus = false },
        enter = slideInHorizontally(
            animationSpec = tween(NuvioMotion.tokens.durations.fast),
            initialOffsetX = { (it / 2).towardEnd(rtl) }
        ) + fadeIn(animationSpec = tween(NuvioMotion.tokens.durations.fast)),
        exit = slideOutHorizontally(
            animationSpec = tween(160),
            targetOffsetX = { (it / 2).towardEnd(rtl) }
        ) + fadeOut(animationSpec = tween(160))
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            behind.forEach { androidx.compose.runtime.key(it) { Draw(it) } }
        }
    }
    ControlButton(
        icon = if (moreOpen) Icons.AutoMirrored.Filled.KeyboardArrowLeft else PlayerButton.MORE.icon,
        contentDescription = stringResource(if (moreOpen) R.string.cd_close_more_actions else PlayerButton.MORE.label),
        onClick = onToggleMore,
        upFocusRequester = upFocusRequester,
        onDownKey = onHideControls,
        onFocused = onResetHideTimer
    )
}
