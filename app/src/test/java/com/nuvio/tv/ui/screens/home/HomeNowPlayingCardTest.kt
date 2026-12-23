package com.nuvio.tv.ui.screens.home

import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeNowPlayingCardTest {

    /** Where two lines, together [lineHeight] sp tall, end up in a space [height] dp high. */
    private fun textBounds(density: Density, lineHeight: Int, height: Int = 30): Rect {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        var bounds = Rect.Zero
        activity.setContent {
            CompositionLocalProvider(LocalDensity provides density) {
                Box(Modifier.width(220.dp).height(height.dp)) {
                    Column(Modifier.shrinkToHeight().onPlaced { bounds = it.boundsInRoot() }) {
                        repeat(2) { Text("Song", fontSize = 12.sp, lineHeight = (lineHeight / 2f).sp, maxLines = 1) }
                    }
                }
            }
        }
        val root = activity.window.decorView
        shadowOf(android.os.Looper.getMainLooper()).idle()
        root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1920, 1080)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        return bounds
    }

    @Test
    fun `both lines stay inside the card at every size`() {
        for (interfacePercent in HomeSize.INTERFACE_OPTIONS) for (textPercent in HomeSize.TEXT_OPTIONS) {
            val density = HomeSize(interfacePercent, textPercent).density(Density(2f, 1f))
            val bounds = textBounds(density, lineHeight = 36)
            assertTrue("$interfacePercent/$textPercent: $bounds", bounds.height > 0f && bounds.bottom <= 30 * density.density + 1f)
        }
    }

    @Test
    fun `text that fits keeps its size`() {
        assertEquals(56f, textBounds(Density(2f, 1f), lineHeight = 28).height, 1f)
    }

    @Test
    fun `a space of no height doesn't crash`() {
        textBounds(Density(2f, 1f), lineHeight = 28, height = 0)
    }
}
