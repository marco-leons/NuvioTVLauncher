package com.nuvio.tv.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.skinPanel
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus

/** A picture to set up the TV's own picture by, and what to look for in it. */
internal enum class TestPicture(@param:StringRes val title: Int, @param:StringRes val about: Int) {
    BRIGHTNESS(R.string.test_picture_brightness, R.string.test_picture_brightness_about),
    CONTRAST(R.string.test_picture_contrast, R.string.test_picture_contrast_about),
    MOTION(R.string.test_picture_motion, R.string.test_picture_motion_about)
}

/** Check My Device › Test Pictures. */
@Composable
internal fun TestPicturesRow() {
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(title = stringResource(R.string.test_pictures), subtitle = stringResource(R.string.test_pictures_sub), onClick = { open = true })
    if (open) Dialog(onDismissRequest = { open = false }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        TestPictures(onDone = { open = false })
    }
}

/** One picture at a time over the whole screen, with its explanation at the bottom. */
@Composable
internal fun TestPictures(onDone: () -> Unit) {
    var shown by remember { mutableStateOf(TestPicture.BRIGHTNESS) }
    val next = remember { FocusRequester() }
    LaunchedEffect(Unit) { next.tryRequestFocus() }
    Box(Modifier.fillMaxSize()) {
        if (shown == TestPicture.MOTION) Motion()
        else Canvas(Modifier.fillMaxSize()) { squares(shown) }
        Column(
            Modifier.align(Alignment.BottomCenter).padding(NuvioTheme.spacing.xl).widthIn(max = 720.dp)
                .skinPanel(RoundedCornerShape(NuvioTheme.radii.lg), fill = NuvioTheme.colors.BackgroundElevated)
                .padding(NuvioTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            Text(stringResource(shown.title), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary)
            Text(stringResource(shown.about), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                NuvioActionButton(
                    text = stringResource(R.string.test_pictures_next),
                    onClick = { shown = TestPicture.entries[(shown.ordinal + 1) % TestPicture.entries.size] },
                    modifier = Modifier.focusRequester(next)
                )
                NuvioActionButton(text = stringResource(R.string.cameras_done), onClick = onDone)
            }
        }
    }
}

/** How bright each square is, of 255: just above black, or just under white. */
internal fun squareLevels(picture: TestPicture): List<Int> = when (picture) {
    TestPicture.BRIGHTNESS -> listOf(4, 8, 12, 16, 20, 25)
    TestPicture.CONTRAST -> listOf(230, 235, 240, 244, 248, 251)
    TestPicture.MOTION -> emptyList()
}

private fun gray(level: Int) = Color(level, level, level)

private fun DrawScope.squares(picture: TestPicture) {
    drawRect(gray(if (picture == TestPicture.BRIGHTNESS) 0 else 255))
    val levels = squareLevels(picture)
    val step = size.width / (levels.size + 1)
    val side = step * 0.7f
    levels.forEachIndexed { i, level ->
        drawRect(gray(level), Offset(step * (i + 1) - side / 2, size.height * 0.3f - side / 2), Size(side, side))
    }
}

/** A white bar that crosses the screen at one speed, drawn anew for every picture the TV shows. */
@Composable
private fun Motion() {
    var now by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { now = it - start }
    }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(gray(40))
        val wide = size.width / 40
        val at = (now % CROSSING_NS) / CROSSING_NS.toFloat() * (size.width + wide) - wide
        drawRect(gray(235), Offset(at, 0f), Size(wide, size.height * 0.6f))
    }
}

private const val CROSSING_NS = 4_000_000_000L
