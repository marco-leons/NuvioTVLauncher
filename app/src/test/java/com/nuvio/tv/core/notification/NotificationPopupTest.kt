package com.nuvio.tv.core.notification

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.graphics.asImageBitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotificationPopupTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `a notification that is posted again and again pops up once`() {
        assertTrue(NotificationPopup.firstInAWhile("k", "Downloading", 1_000))
        assertFalse(NotificationPopup.firstInAWhile("k", "Downloading", 5_000))
        assertTrue("it says something else now", NotificationPopup.firstInAWhile("k", "Downloaded", 6_000))
        assertTrue("later it may again", NotificationPopup.firstInAWhile("k", "Downloading", 5_000_000))
    }

    @Test
    fun `the card fits in the corner with the longest of texts`() {
        val icon = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLUE) }
        val long = "What it says, over two lines when it needs them, and no more than that however long it is. ".repeat(3)
        val card = NotificationPopup.card(context, LauncherNotificationItem("k", "app", "Messages", icon.asImageBitmap(), "Anna", long, 0L, true))
        val open = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        card.measure(open, open)
        card.layout(0, 0, card.measuredWidth, card.measuredHeight)
        val density = context.resources.displayMetrics.density
        assertTrue("${card.measuredWidth / density} dp wide", card.measuredWidth <= 380 * density)
        assertTrue("${card.measuredHeight / density} dp high", card.measuredHeight <= 130 * density)
        System.getenv("TABLET_SHOTS")?.let { folder ->
            val picture = Bitmap.createBitmap(card.width, card.height, Bitmap.Config.ARGB_8888).also { card.draw(Canvas(it)) }
            File(folder, "popup.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    @Test
    fun `a camera goes above the words, and is let go when the next card comes`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val gone = mutableListOf<String>()
        val picture = View(context).apply { minimumWidth = 640; minimumHeight = 360 }
        fun item(title: String) = LauncherNotificationItem(title, "app", "door", null, title, "", 0L, true)
        NotificationPopup.show(activity, item("First"), picture, onGone = { gone += "first" })
        ShadowLooper.idleMainLooper()
        assertTrue("on screen", picture.isAttachedToWindow)
        NotificationPopup.show(activity, item("Second"), onGone = { gone += "second" })
        assertFalse(picture.isAttachedToWindow)
        assertEquals(listOf("first"), gone)
        ShadowLooper.idleMainLooper(20, TimeUnit.SECONDS)
        assertEquals(listOf("first", "second"), gone)
    }
}
