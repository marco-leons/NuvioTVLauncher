package com.nuvio.tv.mobile.alerts

import android.app.Application
import com.nuvio.tv.core.launcher.HomeForegroundDelivery
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.PhoneLinkPeer
import com.nuvio.tv.core.phonelink.TvLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the phone and the TV tell each other about notifications. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PhoneAlertsLinkTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val link = PhoneAlertsLink(app, { error("No host") }, { TvLink(app) { emptySet() } })
    private val peer = PhoneLinkPeer("id", "Other")
    private val alert = PhoneAlert("show|a|5", AlertSource.REMINDER, "News", Long.MAX_VALUE, Long.MAX_VALUE, "nuvio://livetv/channel/a", "One")

    @Before fun begin() { Dispatchers.setMain(UnconfinedTestDispatcher()) }

    @After fun leave() {
        HomeForegroundDelivery.detach(this)
        Dispatchers.resetMain()
    }

    private fun send(type: String, vararg body: Pair<String, String>) =
        runBlocking { link.onMessage(type, buildJsonObject { body.forEach { (key, value) -> put(key, value) } }, peer) }

    private fun refused(type: String, vararg body: Pair<String, String>): String =
        try { send(type, *body); "" } catch (e: PhoneLinkException) { e.code }

    @Test fun `the phone keeps what the TV sends, and leaves out what it doesn't mention`() {
        send("alerts.changed", "REMINDER" to PhoneAlert.encode(listOf(alert)))
        send("alerts.changed", "GAME" to PhoneAlert.encode(emptyList()))
        assertEquals(listOf(alert), PhoneAlerts.plan(app, PhoneAlerts.Plan.TV))
        assertEquals(emptyList<PhoneAlert>(), PhoneAlerts.plan(app, PhoneAlerts.Plan.HERE))
        assertEquals(PhoneLinkException.UNKNOWN_TYPE, refused("alerts.open", "link" to alert.link))
    }

    @Test fun `a phone without a TV opens it itself`() {
        assertFalse(runBlocking { link.openOnTv(alert.link) })
        assertFalse(runBlocking { link.sync() })
    }

    @Test @Config(qualifiers = "television") fun `the TV opens a notification's link and nothing else`() {
        HomeForegroundDelivery.attach(this) {}
        assertEquals(PhoneLinkException.FAILED, refused("alerts.open", "link" to "https://example.com"))
        assertEquals(PhoneLinkException.FAILED, refused("alerts.open", "link" to "nuvio://music/play"))
        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals("", refused("alerts.open", "link" to alert.link))
        assertEquals(alert.link, shadowOf(app).nextStartedActivity.dataString)
    }

    @Test @Config(qualifiers = "television") fun `a TV that can't come to the front says so`() {
        assertEquals(PhoneLinkException.NOT_ON_SCREEN, refused("alerts.open", "link" to alert.link))
    }
}
