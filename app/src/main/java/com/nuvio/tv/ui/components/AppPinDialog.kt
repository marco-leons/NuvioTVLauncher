package com.nuvio.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppPin
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.textBoxKeys
import com.nuvio.tv.ui.util.tryRequestFocus
import kotlinx.coroutines.launch

/**
 * Asks for the PIN of everything locked on this TV ([AppPin]) and calls [onUnlocked] once it is right. Without a PIN yet,
 * one is chosen here first. Needs no profile. [onUnlocked] doesn't close it: the caller does.
 */
@Composable
fun AppPinDialog(title: String, subtitle: String?, onUnlocked: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Read once: choosing one must not turn this into asking for it.
    val hasPin by produceState<Boolean?>(null) { value = AppPin.awaitSet(context) }
    var chosen by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    val asking = hasPin ?: return
    AppPinEntry(
        title = if (asking) title else stringResource(if (chosen == null) R.string.iptv_settings_choose_a_pin_4_to_8_digits else R.string.app_pin_again),
        subtitle = if (asking) subtitle else stringResource(R.string.app_pin_choose_sub),
        confirmLabel = stringResource(if (asking) R.string.app_pin_unlock else if (chosen == null) R.string.iptv_settings_next else R.string.action_save),
        error = error?.let { stringResource(it) },
        onTyped = { error = null },
        onDone = { typed ->
            val first = chosen
            when {
                asking -> scope.launch { if (AppPin.matches(context, typed)) onUnlocked() else error = R.string.servers_pin_wrong }
                first == null -> if (AppPin.valid(typed)) chosen = typed else error = R.string.iptv_settings_the_pin_needs_4_to_8_digits
                typed != first -> { chosen = null; error = R.string.app_pin_differs }
                else -> scope.launch { if (AppPin.choose(context, typed)) onUnlocked() else onDismiss() }
            }
        },
        onDismiss = onDismiss
    )
}

/** The digits as dots in one box, with a button under it. The box empties itself after each try. */
@Composable
internal fun AppPinEntry(
    title: String,
    subtitle: String?,
    confirmLabel: String,
    error: String?,
    onTyped: () -> Unit,
    onDone: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var typed by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { field.tryRequestFocus() }
    val done = { val pin = typed; typed = ""; field.tryRequestFocus(); onDone(pin) }
    NuvioDialog(onDismiss = onDismiss, title = title, subtitle = subtitle, width = NuvioMenuWidth) {
        BasicTextField(
            value = typed,
            onValueChange = { text -> typed = text.filter { it.isDigit() }.take(AppPin.MAX_DIGITS); if (typed.isNotEmpty()) onTyped() },
            singleLine = true,
            // The digits are never drawn: the dots stand for them.
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.Transparent),
            cursorBrush = SolidColor(Color.Transparent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { done() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(field)
                .onFocusChanged { focused = it.isFocused }
                .skinCard(RoundedCornerShape(NuvioTheme.radii.md), NuvioTheme.colors.BackgroundCard)
                .then(if (focused) Modifier.border(NuvioTheme.skin.parts.tileRing, NuvioTheme.colors.FocusRing, RoundedCornerShape(NuvioTheme.radii.md)) else Modifier)
                .padding(horizontal = NuvioTheme.spacing.lg)
                .textBoxKeys(),
            decorationBox = {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(maxOf(AppPin.MIN_DIGITS, typed.length)) { i ->
                        val dot = if (i < typed.length) NuvioTheme.colors.TextPrimary else Color.Transparent
                        Box(Modifier.size(14.dp).background(dot, CircleShape).border(2.dp, if (i < typed.length) dot else NuvioTheme.colors.TextTertiary, CircleShape))
                    }
                }
            }
        )
        if (error != null) Text(error, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.Error)
        NuvioMenuRow(confirmLabel, onClick = { done() }, enabled = typed.length >= AppPin.MIN_DIGITS)
        NuvioMenuRow(stringResource(R.string.action_cancel), onClick = onDismiss)
    }
}
