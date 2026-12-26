package com.nuvio.tv.mobile.alerts

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nuvio.tv.livetv.data.BackgroundWork
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The phone's notifications: one alarm for the next, each said once, and the switches. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-port", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneAlertsTest {
    @get:Rule val compose = createComposeRule()
    private val app: Application = RuntimeEnvironment.getApplication()
    private val now = System.currentTimeMillis()
    private val minute = 60_000L

    @Before fun allow() { shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS) }

    @After fun leave() { BackgroundWork.appResumed.value = false }

    private fun alert(id: String, inMinutes: Long, source: AlertSource = AlertSource.REMINDER) =
        PhoneAlert(id, source, "Show $id", now + (inMinutes + 5) * minute, now + inMinutes * minute, "nuvio://livetv/channel/$id", "One")

    private fun nextAlarm(): Long? = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms.singleOrNull()?.triggerAtMs

    private fun titles() = shadowOf(app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications
        .map { shadowOf(it).contentTitle.toString() }

    @Test fun `the alarm is for the next one, and each is said once`() {
        PhoneAlerts.replace(app, AlertSource.REMINDER, listOf(alert("b", 20), alert("a", 10)))
        PhoneAlerts.replace(app, AlertSource.BELL, listOf(alert("a", 10, AlertSource.BELL)))
        assertEquals(now + 10 * minute, nextAlarm())
        PhoneAlerts.fire(app, now + 10 * minute)
        assertEquals(listOf("Show a"), titles())
        assertEquals(now + 20 * minute, nextAlarm())
        // Planned again by the open app: not said again.
        PhoneAlerts.replace(app, AlertSource.REMINDER, listOf(alert("a", 15), alert("b", 20)))
        assertEquals(now + 20 * minute, nextAlarm())
    }

    @Test fun `one that is long over says nothing`() {
        PhoneAlerts.replace(app, AlertSource.REMINDER, listOf(alert("a", 10)))
        PhoneAlerts.fire(app, now + 60 * minute)
        assertTrue(titles().isEmpty())
        assertEquals(null, nextAlarm())
    }

    @Test fun `a game is left to the app's own message while it is open`() {
        PhoneAlerts.replace(app, AlertSource.GAME, listOf(alert("g", 10, AlertSource.GAME)))
        PhoneAlerts.replace(app, AlertSource.REMINDER, listOf(alert("a", 10)))
        BackgroundWork.appResumed.value = true
        PhoneAlerts.fire(app, now + 10 * minute)
        assertEquals(listOf("Show a"), titles())
    }

    @Test fun `switching matches off takes their alarm away`() {
        PhoneAlerts.replace(app, AlertSource.GAME, listOf(alert("g", 10, AlertSource.GAME)))
        compose.setContent { NuvioTheme { PhoneAlertsDialog(hasTv = false, twitchSignedIn = false) {} } }
        compose.onNodeWithText("Shows").assertIsDisplayed()
        compose.onNodeWithText("Matches").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertFalse(PhoneAlerts.isOn(app, PhoneAlerts.Kind.GAMES))
        assertEquals(null, nextAlarm())
    }

    @Test fun `the TV's list counts too, and a show both know is said once`() {
        PhoneAlerts.useTv(app, "tv")
        PhoneAlerts.replace(app, AlertSource.REMINDER, listOf(alert("a", 10)))
        // The same show, on the TV's own playlist
        PhoneAlerts.replace(app, AlertSource.REMINDER, listOf(alert("a", 10).copy(id = "tv-a"), alert("b", 20)), PhoneAlerts.Plan.TV)
        PhoneAlerts.fire(app, now + 10 * minute)
        assertEquals(listOf("Show a"), titles())
        assertEquals(now + 20 * minute, nextAlarm())
        // The phone's list doesn't touch the TV's; another TV does.
        PhoneAlerts.replace(app, AlertSource.REMINDER, emptyList())
        assertEquals(now + 20 * minute, nextAlarm())
        PhoneAlerts.useTv(app, "other")
        assertEquals(null, nextAlarm())
    }

    @Test fun `a game only the TV knows is said with the app open`() {
        PhoneAlerts.replace(app, AlertSource.GAME, listOf(alert("g", 10, AlertSource.GAME)), PhoneAlerts.Plan.TV)
        BackgroundWork.appResumed.value = true
        PhoneAlerts.fire(app, now + 10 * minute)
        assertEquals(listOf("Show g"), titles())
    }

    @Test fun `every switch fits on a small phone`() {
        compose.setContent { NuvioTheme { PhoneAlertsDialog(hasTv = false, twitchSignedIn = false) {} } }
        listOf("Shows", "Matches", "Twitch", "Connect Your TV").forEach { compose.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
        compose.assertNothingCutOff { compose.waitForIdle() }
    }
}
