package com.nuvio.tv.core.smarthome

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.nuvio.tv.cameras.Camera
import com.nuvio.tv.cameras.CameraView
import com.nuvio.tv.cameras.Cameras
import com.nuvio.tv.core.launcher.LauncherInFront
import com.nuvio.tv.core.notification.LauncherNotificationItem
import com.nuvio.tv.core.notification.NotificationPopup
import com.nuvio.tv.launcher.PipWindow
import com.nuvio.tv.mobile.MobileMode
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Listens to the topics on the Smart Home page and shows their alerts. Without a topic nothing runs. In standby it stops,
 * and what was missed is on the page afterwards. A phone only listens while Nuvio is on its screen.
 */
internal class HomeAlertWatch private constructor(private val activity: ComponentActivity, private val screensaver: () -> Boolean) {
    /** Closes the window an alert opened. */
    private var closing: Job? = null

    private suspend fun run() {
        val servers = HomeAlerts.book(activity).map { book -> book.topics.groupBy({ it.server }, { it.name }) }.distinctUntilChanged()
        val awake = if (MobileMode.isPhoneDevice(activity)) LauncherInFront.onScreen else LauncherInFront.screenIsOn
        combine(servers, awake) { topics, on -> if (on) topics else emptyMap() }.distinctUntilChanged().collectLatest { topics ->
            coroutineScope { topics.forEach { (server, names) -> launch { follow(server, names) } } }
        }
    }

    private suspend fun follow(server: String, names: List<String>) {
        var wait = FIRST_WAIT_MS
        while (true) {
            try {
                val book = HomeAlerts.book(activity).value
                val since = book.last[server] ?: book.topics.filter { it.server == server }.minOfOrNull { it.added }?.toString() ?: return
                Ntfy.lines(server, names, since).collect { line ->
                    // Not on "open": a server that hangs up at once would be asked again and again.
                    if (line.event != "open") wait = FIRST_WAIT_MS
                    if (line.event == "message") arrived(server, line)
                }
            } catch (_: IOException) {
                delay(wait)
                wait = (wait * 2).coerceAtMost(LONGEST_WAIT_MS)
            }
        }
    }

    private suspend fun arrived(server: String, line: NtfyLine) {
        val topic = HomeAlerts.book(activity).value.topics.firstOrNull { it.server == server && it.name == line.topic } ?: return
        val alert = HomeAlert(line.id, topic.link, line.title, line.message, line.time)
        if (!HomeAlerts.update(activity) { it.plus(server, alert) }) return
        if (shows(line, System.currentTimeMillis() / 1000)) withContext(Dispatchers.Main) { show(topic, alert) }
    }

    private fun show(topic: AlertTopic, alert: HomeAlert) {
        val inNuvio = LauncherInFront.nuvioIsOn.value
        val over: Context = if (inNuvio) activity else NotificationPopup.overApps().takeIf { ALERTS_OVER_APPS.on(activity).value } ?: return
        Cameras.load(activity)
        val camera = Cameras.saved.value.firstOrNull { it.link == topic.camera }
        val picture = camera?.takeUnless { inNuvio && inWindow(it) }?.let { AlertCameraPicture(over, it) }
        NotificationPopup.show(
            over, LauncherNotificationItem(alert.id, activity.packageName, topic.name, null, alert.title, alert.text, alert.at * 1000, true),
            picture = picture?.view, shownMs = if (picture == null) SHOWN_MS else CAMERA_SHOWN_MS, onGone = { picture?.release() }
        )
    }

    /** Opens [camera] in the picture-in-picture window for a while. False when that is in use, or behind the screensaver. */
    private fun inWindow(camera: Camera): Boolean {
        val open = CameraView.camera
        if (screensaver()) return false
        if (open?.link != camera.link) {
            if (open != null || PipWindow.showing) return false
            CameraView.open(camera, fullScreen = false)
        } else if (closing?.isActive != true) return true // Someone opened it: it is theirs to close
        closing?.cancel()
        closing = activity.lifecycleScope.launch {
            delay(WINDOW_MS)
            if (CameraView.camera?.link == camera.link && !CameraView.fullScreen && !PipWindow.focused) CameraView.close()
        }
        return true
    }

    companion object {
        private const val FIRST_WAIT_MS = 2_000L
        private const val LONGEST_WAIT_MS = 60_000L
        private const val SHOWN_MS = 10_000L
        private const val CAMERA_SHOWN_MS = 25_000L
        private const val WINDOW_MS = 60_000L
        /** An older alert (the TV was off) is only on the page. */
        private const val NEWS_S = 120L

        /** ntfy's "min" and "low" are for alerts that shouldn't disturb anyone. */
        fun shows(line: NtfyLine, now: Long) = line.priority >= 3 && now - line.time <= NEWS_S

        /** Called when the launcher starts. */
        fun start(activity: ComponentActivity, screensaver: () -> Boolean) {
            activity.lifecycleScope.launch(Dispatchers.Default) { HomeAlertWatch(activity, screensaver).run() }
        }
    }
}
