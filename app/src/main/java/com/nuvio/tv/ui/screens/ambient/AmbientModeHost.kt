package com.nuvio.tv.ui.screens.ambient

import android.content.Context
import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

@Composable
fun AmbientModeHost(
    controller: AmbientIdleController,
    allowed: Boolean,
    musicActive: Boolean = false,
    onShown: () -> Unit,
    viewModel: AmbientModeViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isShowing by controller.isShowing.collectAsStateWithLifecycle()
    val slides by viewModel.slides.collectAsStateWithLifecycle()
    val scene = SCREENSAVER_SCENE.of(SCREENSAVER_SCENE.saved(LocalContext.current).collectAsStateWithLifecycle().value)
    val offAfter = SCREENSAVER_OFF_AFTER.of(SCREENSAVER_OFF_AFTER.saved(LocalContext.current).collectAsStateWithLifecycle().value)
    val rest by controller.rest.collectAsStateWithLifecycle()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    // Music playing in the background blocks the screensaver unless the viewer has allowed it.
    val active = settings.enabled && allowed &&
        !(musicActive && !settings.showDuringMusic) &&
        lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val timeoutMs = settings.timeoutMinutes * 60_000L
    androidx.compose.runtime.SideEffect { controller.enabled = settings.enabled }

    // While music blocks the screensaver, the idle wait starts over when it stops. Not when music is
    // allowed: the gap between songs would keep restarting the wait.
    LaunchedEffect(musicActive) {
        if (!musicActive && !settings.showDuringMusic) controller.onInteraction()
    }

    LaunchedEffect(active, timeoutMs) {
        if (!active) {
            if (controller.isShowing.value) controller.dismiss()
            return@LaunchedEffect
        }
        controller.lastInteractionAt.collectLatest { interactedAt ->
            delay(interactedAt + timeoutMs - SystemClock.uptimeMillis())
            controller.show()
        }
    }

    val keyboardController = LocalSoftwareKeyboardController.current
    val localView = LocalView.current
    LaunchedEffect(isShowing) {
        if (isShowing) {
            keyboardController?.hide()
            (localView.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(localView.windowToken, 0)
            onShown()
            viewModel.onShown()
        }
    }

    // Off: whatever the screensaver shows, the TV may go to sleep.
    val off = rest == AmbientIdleController.Rest.OFF
    if (isShowing && !off) {
        val view = LocalView.current
        DisposableEffect(view) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
    }

    AnimatedVisibility(
        visible = isShowing,
        enter = fadeIn(tween(900)),
        exit = fadeOut(tween(400))
    ) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { controller.dismiss() } }) {
            when (scene) {
                ScreensaverScene.TITLES, ScreensaverScene.ART -> AmbientSlideshow(slides = slides)
                ScreensaverScene.AERIAL -> ScreensaverAerial(playing = isShowing && !off)
                ScreensaverScene.SKY -> ScreensaverSky()
                ScreensaverScene.CLOCK -> ScreensaverClockOnly()
            }
            // A large clock with the date and weather under it, top right where Home's clock is.
            if (scene != ScreensaverScene.CLOCK) com.nuvio.tv.ui.screens.home.ScreensaverClock(
                Modifier
                    .align(androidx.compose.ui.Alignment.TopEnd)
                    .padding(top = 28.dp, end = 48.dp) // Home bar spacing
            )
        }
    }

    // Not while a menu is open over the page: its presses don't reach the page. Phones look after themselves.
    val inFront = LocalWindowInfo.current.isWindowFocused
    ScreensaverSleep(
        controller,
        idle = allowed && !musicActive && inFront && lifecycleState.isAtLeast(Lifecycle.State.RESUMED),
        offAfterMinutes = if (com.nuvio.tv.mobile.rememberIsMobileView()) 0 else offAfter
    )
}
