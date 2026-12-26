package com.nuvio.tv.core.notification

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.asAndroidBitmap
import com.nuvio.tv.R
import com.nuvio.tv.core.apps.AppLocks
import com.nuvio.tv.core.launcher.LauncherInFront
import com.nuvio.tv.launcher.ExperimentalSwitch
import java.lang.ref.WeakReference

/** A new notification shows for a moment in the corner while another app is on screen. */
val NOTIFICATION_POPUPS = ExperimentalSwitch("notification_popups", R.string.notification_popups, R.string.notification_popups_sub)

/**
 * The pop-up over other apps. Nuvio's accessibility service draws it, so it needs no permission of its own; without that
 * service, or without notification access, there is none. It never takes the remote: the app under it goes on as it was.
 */
object NotificationPopup {
    private const val TAG = "NotificationPopup"
    private const val SHOWN_MS = 7_000L
    private const val FADE_MS = 250L
    /** The same notification, posted again and again (a download's progress), pops up once in this time. */
    private const val AGAIN_AFTER_MS = 10 * 60_000L

    private val handler = Handler(Looper.getMainLooper())
    private var service: WeakReference<AccessibilityService>? = null
    private var view: View? = null
    /** Takes [view] off the screen. */
    private var close: () -> Unit = {}
    private val shownAt = LinkedHashMap<String, Long>()

    fun attach(service: AccessibilityService) { this.service = WeakReference(service) }

    /** Whether the accessibility service is kept on for this. */
    fun needsService(context: Context): Boolean = NOTIFICATION_POPUPS.on(context).value

    /** Where a card over other apps goes, or null without the accessibility service. */
    internal fun overApps(): Context? = service?.get()

    /** [item] has just been posted; it is in the bell's list too, so what that leaves out doesn't pop up either. */
    internal fun posted(context: Context, item: LauncherNotificationItem) {
        if (!needsService(context) || LauncherInFront.nuvioIsOn.value) return
        // What a locked app has to say is not for everyone in the room.
        if (AppLocks.isLocked(context, item.packageName)) return
        if (context.getSystemService(PowerManager::class.java)?.isInteractive == false) return
        if (!firstInAWhile(item.key, item.title, android.os.SystemClock.elapsedRealtime())) return
        handler.post { overApps()?.let { show(it, item) } }
    }

    /** False when this notification with this title popped up a short while ago. */
    @Synchronized
    internal fun firstInAWhile(key: String, title: String, now: Long): Boolean {
        shownAt.values.removeAll { now - it > AGAIN_AFTER_MS }
        val id = "$key|$title"
        if (id in shownAt) return false
        shownAt[id] = now
        return true
    }

    /**
     * Shows [item] over [over]: the accessibility service, or Nuvio's own activity. [picture] goes above the words, and
     * [onGone] runs once the card is gone, also when it could not be shown. On the main thread.
     */
    internal fun show(over: Context, item: LauncherNotificationItem, picture: View? = null, shownMs: Long = SHOWN_MS, onGone: () -> Unit = {}) {
        close()
        val windows = over.getSystemService(WindowManager::class.java) ?: return onGone()
        val card = card(over, item, picture)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (over is AccessibilityService) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_APPLICATION,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, // A camera's picture needs it
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(over, 32)
            y = dp(over, 28)
        }
        runCatching { windows.addView(card, params) }.onFailure { Log.w(TAG, "Could not show it", it); return onGone() }
        view = card
        close = {
            close = {}
            view = null
            runCatching { windows.removeViewImmediate(card) }
            onGone()
        }
        card.alpha = 0f
        card.animate().alpha(1f).setDuration(FADE_MS).start()
        handler.postDelayed({
            if (view === card) card.animate().alpha(0f).setDuration(FADE_MS).withEndAction { if (view === card) close() }.start()
        }, shownMs)
    }

    /** The app's icon and name, the title and two lines of the text, with [picture] above them. Plain views: Compose can't run in a service's window. */
    internal fun card(context: Context, item: LauncherNotificationItem, picture: View? = null): View {
        fun line(text: String, size: Float, colour: Int, lines: Int) = TextView(context).apply {
            this.text = text
            textSize = size
            setTextColor(colour)
            maxLines = lines
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(context, 280)
        }
        val words = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(line(item.appName, 11f, Color.LTGRAY, 1))
            if (item.title.isNotBlank() && item.title != item.appName) addView(line(item.title, 15f, Color.WHITE, 1))
            if (item.text.isNotBlank()) addView(line(item.text, 13f, Color.LTGRAY, 2))
        }
        val room = dp(context, 14)
        val row = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            item.appIcon?.let { icon ->
                addView(ImageView(context).apply { setImageBitmap(icon.asAndroidBitmap()) }, LinearLayout.LayoutParams(dp(context, 32), dp(context, 32)).apply { marginEnd = room })
            }
            addView(words)
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(Color.argb(0xF0, 0x1C, 0x1C, 0x20)); cornerRadius = dp(context, 14).toFloat() }
            setPadding(room, room, room, room)
            if (picture != null) addView(picture, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = room })
            addView(row)
        }
    }

    private fun dp(context: Context, of: Int) = (of * context.resources.displayMetrics.density).toInt()
}
