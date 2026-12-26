package com.nuvio.tv.mobile

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.tvremote.RemoteTextBox
import com.nuvio.tv.core.tvremote.TvRemote
import com.nuvio.tv.ui.components.nuvioFieldLook
import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.textBoxKeys
import kotlin.math.abs
import kotlinx.coroutines.delay

/** The phone's own volume buttons work the TV. */
internal fun TvRemote.takeVolumeKey(event: KeyEvent): Boolean {
    if (event.keyCode != KeyEvent.KEYCODE_VOLUME_UP && event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
    if (event.action == KeyEvent.ACTION_DOWN) tap(event.keyCode)
    return true
}

/** Whether the arrows are a touchpad instead; remembered. */
@Composable
internal fun rememberRemoteTouchpad(): MutableState<Boolean> {
    val prefs = LocalContext.current.let { context -> remember { context.getSharedPreferences("tv_remote", Context.MODE_PRIVATE) } }
    val state = remember { mutableStateOf(prefs.getBoolean(TOUCHPAD, false)) }
    LaunchedEffect(state.value) { prefs.edit().putBoolean(TOUCHPAD, state.value).apply() }
    return state
}

/** Held for as long as the finger is on it, like a real button: a held arrow keeps going, a held OK opens the menu. */
private fun Modifier.remoteKey(remote: TvRemote, code: Int, label: String): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    semantics {
        contentDescription = label
        role = Role.Button
        onClick { remote.tap(code); true }
    }.pointerInput(remote, code) {
        awaitEachGesture {
            awaitFirstDown().consume()
            haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            remote.down(code)
            try { waitForUpOrCancellation()?.consume() } finally { remote.up(code) }
        }
    }
}

@Composable
internal fun RowScope.RemoteKey(remote: TvRemote, code: Int, icon: ImageVector, @StringRes label: Int) {
    Box(
        Modifier.weight(1f).height(KEY_HEIGHT).skinCard(RoundedCornerShape(NuvioTheme.radii.lg), NuvioTheme.colors.BackgroundCard)
            .remoteKey(remote, code, stringResource(label)),
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = null, tint = NuvioTheme.colors.TextPrimary) }
}

/** Looks like a [RemoteKey] but does something of its own. */
@Composable
internal fun RowScope.RemoteWideButton(icon: ImageVector, @StringRes label: Int, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f).height(KEY_HEIGHT).skinCard(RoundedCornerShape(NuvioTheme.radii.lg), NuvioTheme.colors.BackgroundCard)
            .mobileClick(onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = stringResource(label), tint = NuvioTheme.colors.TextPrimary) }
}

@Composable
internal fun RemoteIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).mobileClick(onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = NuvioTheme.colors.TextPrimary)
    }
}

private fun Modifier.mobileClick(onClick: () -> Unit): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    clickable(role = Role.Button) { haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap); onClick() }
}

@Composable
internal fun RemoteDpad(remote: TvRemote, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val size = minOf(maxWidth, maxHeight, 340.dp)
        Box(Modifier.size(size).skinCard(CircleShape, NuvioTheme.colors.BackgroundCard)) {
            val side = size * 0.31f
            val across = size * 0.5f
            DpadArrow(remote, KeyEvent.KEYCODE_DPAD_UP, Icons.Default.KeyboardArrowUp, R.string.phone_remote_up, Modifier.align(Alignment.TopCenter).size(across, side))
            DpadArrow(remote, KeyEvent.KEYCODE_DPAD_DOWN, Icons.Default.KeyboardArrowDown, R.string.phone_remote_down, Modifier.align(Alignment.BottomCenter).size(across, side))
            DpadArrow(remote, KeyEvent.KEYCODE_DPAD_LEFT, Icons.AutoMirrored.Filled.KeyboardArrowLeft, R.string.phone_remote_left, Modifier.align(Alignment.CenterStart).size(side, across))
            DpadArrow(remote, KeyEvent.KEYCODE_DPAD_RIGHT, Icons.AutoMirrored.Filled.KeyboardArrowRight, R.string.phone_remote_right, Modifier.align(Alignment.CenterEnd).size(side, across))
            val ok = stringResource(R.string.phone_remote_ok)
            Box(
                Modifier.align(Alignment.Center).size(size * 0.36f).skinCard(CircleShape, NuvioTheme.colors.BackgroundElevated).remoteKey(remote, KeyEvent.KEYCODE_DPAD_CENTER, ok),
                contentAlignment = Alignment.Center
            ) { Text(ok, style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary, maxLines = 1) }
        }
    }
}

@Composable
private fun DpadArrow(remote: TvRemote, code: Int, icon: ImageVector, @StringRes label: Int, modifier: Modifier) {
    Box(modifier.remoteKey(remote, code, stringResource(label)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = NuvioTheme.colors.TextPrimary, modifier = Modifier.size(36.dp))
    }
}

/** Swipe to move the highlight, tap for OK, hold for the menu a held OK opens. */
@Composable
internal fun RemoteTouchpad(remote: TvRemote, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier.skinCard(RoundedCornerShape(NuvioTheme.radii.xl), NuvioTheme.colors.BackgroundCard).pointerInput(remote) {
            touchpad(remote) { haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap) }
        },
        contentAlignment = Alignment.Center
    ) {
        Text(
            stringResource(R.string.phone_remote_touchpad_help), Modifier.padding(NuvioTheme.spacing.xl),
            style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextTertiary, textAlign = TextAlign.Center
        )
    }
}

private suspend fun PointerInputScope.touchpad(remote: TvRemote, onPress: () -> Unit) {
    val step = SWIPE_STEP.toPx()
    awaitEachGesture {
        awaitFirstDown().consume()
        var travelled = Offset.Zero
        var moved = false
        var held = false
        val started = SystemClock.uptimeMillis()
        try {
            while (true) {
                val left = if (moved || held) Long.MAX_VALUE else viewConfiguration.longPressTimeoutMillis - (SystemClock.uptimeMillis() - started)
                val event = if (left <= 0) null else if (left == Long.MAX_VALUE) awaitPointerEvent() else withTimeoutOrNull(left) { awaitPointerEvent() }
                if (event == null) { // Long enough on one spot
                    held = true
                    onPress()
                    remote.down(KeyEvent.KEYCODE_DPAD_CENTER)
                    continue
                }
                val finger = event.changes.first()
                travelled += finger.positionChange()
                finger.consume()
                if (!finger.pressed) break
                if (!held) {
                    if (travelled.getDistance() > viewConfiguration.touchSlop) moved = true
                    val sideways = abs(travelled.x) > abs(travelled.y)
                    val far = if (sideways) travelled.x else travelled.y
                    if (abs(far) >= step) {
                        remote.tap(
                            if (sideways) { if (far > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT }
                            else if (far > 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP
                        )
                        onPress()
                        // What is left counts for the next step; a little drift to the other side doesn't
                        val rest = far - if (far > 0) step else -step
                        travelled = if (sideways) Offset(rest, 0f) else Offset(0f, rest)
                    }
                }
            }
            if (!moved && !held) {
                onPress()
                remote.tap(KeyEvent.KEYCODE_DPAD_CENTER)
            }
        } finally {
            if (held) remote.up(KeyEvent.KEYCODE_DPAD_CENTER)
        }
    }
}

/** The TV's open text box, typed in here. It opens with the phone's keyboard as soon as the TV has one. */
@Composable
internal fun RemoteTextField(box: RemoteTextBox, remote: TvRemote, focus: FocusRequester, modifier: Modifier = Modifier) {
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    var text by remember(box.key) { mutableStateOf(box.text.orEmpty().let { TextFieldValue(it, TextRange(it.length)) }) }
    var typedAt by remember(box.key) { mutableLongStateOf(0L) }
    LaunchedEffect(box.key) {
        requestFocusWhenReady(focus)
        keyboard?.show()
    }
    // Someone may also type with the TV's own keyboard; not while typing here, as the TV's answers run a little behind
    if (box.inNuvio) LaunchedEffect(box.key, box.text) {
        val onTv = box.text ?: return@LaunchedEffect
        while (true) {
            val left = typedAt + SETTLE_MS - SystemClock.uptimeMillis()
            if (typedAt == 0L || left <= 0) break
            delay(left)
        }
        if (onTv != text.text) text = TextFieldValue(onTv, TextRange(onTv.length))
    }
    val action = when (box.action) {
        EditorInfo.IME_ACTION_SEARCH -> ImeAction.Search
        EditorInfo.IME_ACTION_GO -> ImeAction.Go
        EditorInfo.IME_ACTION_SEND -> ImeAction.Send
        EditorInfo.IME_ACTION_NEXT -> ImeAction.Next
        else -> ImeAction.Done
    }
    BasicTextField(
        value = text,
        onValueChange = {
            val changed = it.text != text.text
            text = it
            if (changed) {
                typedAt = SystemClock.uptimeMillis()
                remote.type(box, it.text)
            }
        },
        modifier = modifier.fillMaxWidth().nuvioFieldLook(focused).padding(horizontal = NuvioTheme.spacing.lg, vertical = 14.dp)
            .focusRequester(focus).onFocusChanged { focused = it.isFocused }.textBoxKeys(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (box.secret) KeyboardType.Password else if (box.numbers) KeyboardType.Number else KeyboardType.Text, imeAction = action
        ),
        keyboardActions = KeyboardActions(onAny = {
            remote.done(box)
            if (action != ImeAction.Next) keyboard?.hide()
        }),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = NuvioTheme.colors.TextPrimary),
        cursorBrush = SolidColor(NuvioTheme.colors.Secondary),
        visualTransformation = if (box.secret) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox = { field ->
            if (text.text.isEmpty()) Text(
                box.label.ifBlank { stringResource(R.string.phone_remote_type) }, style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextTertiary, maxLines = 1
            )
            field()
        }
    )
}

private const val TOUCHPAD = "touchpad"
private const val SETTLE_MS = 1_500L
private val KEY_HEIGHT = 52.dp
private val SWIPE_STEP = 44.dp
