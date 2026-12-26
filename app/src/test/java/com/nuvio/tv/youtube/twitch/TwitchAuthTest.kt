package com.nuvio.tv.youtube.twitch

import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.FormBody
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TwitchAuthTest {
    private class Saved : TwitchAccountStorage {
        val accounts = mutableMapOf<Int, String>()
        override fun read(profileId: Int) = accounts[profileId]
        override fun write(profileId: Int, value: String?) {
            if (value == null) accounts.remove(profileId) else accounts[profileId] = value
        }
        override fun clear() = accounts.clear()
    }

    /** Answers in order, and keeps what was asked. */
    private class Twitch(vararg answers: TwitchReply) : TwitchHttp {
        val waiting = ArrayDeque(answers.toList())
        val asked = mutableListOf<Request>()
        override suspend fun send(request: Request): TwitchReply {
            synchronized(asked) { asked += request }
            delay(5)
            return waiting.removeFirstOrNull() ?: throw IOException("no network")
        }
    }

    private var now = 1_000_000_000L
    private val saved = Saved()

    private fun tokens(n: Int) = TwitchReply(200, """{"access_token":"a$n","refresh_token":"r$n","expires_in":14400,"token_type":"bearer"}""")
    private val who = TwitchReply(200, """{"client_id":"x","login":"someone","user_id":"42","expires_in":14400}""")
    private fun auth(http: TwitchHttp) = TwitchAuth(http, saved) { now }
    private fun signIn(profile: Int = 1, age: Long = 0) = saved.write(
        profile,
        """{"accessToken":"a0","refreshToken":"r0","userId":"42","login":"someone","expiresAtMs":${now + 14_400_000 - age},"checkedAtMs":${now - age}}"""
    )
    private fun field(request: Request, name: String): String? {
        val form = request.body as FormBody
        return (0 until form.size).firstOrNull { form.name(it) == name }?.let(form::value)
    }

    @Test
    fun aCodeIsWaitedForUntilItIsApproved() = runTest {
        val twitch = Twitch(
            TwitchReply(200, """{"device_code":"d","expires_in":1800,"interval":1,"user_code":"ABCDEFGH","verification_uri":"https://www.twitch.tv/activate?device-code=ABCDEFGH"}"""),
            TwitchReply(400, """{"status":400,"message":"authorization_pending"}"""),
            tokens(1),
            who
        )
        val auth = auth(twitch)
        val code = auth.requestCode()
        assertEquals("ABCDEFGH", code.userCode)
        assertTrue(auth.awaitApproval(3, code))
        assertEquals("someone", auth.login(3).first())
        assertTrue(auth.signedIn(3).first())
        assertFalse(auth.signedIn(1).first()) // another profile has its own
        assertEquals("a1", auth(Twitch()).account(3)?.accessToken) // and it is still there after a restart
    }

    @Test
    fun aRefusedCodeSignsNobodyIn() = runTest {
        val auth = auth(Twitch(TwitchReply(400, """{"message":"invalid device code"}""")))
        assertFalse(auth.awaitApproval(1, TwitchCode("d", "U", "", 1, 1800)))
        assertNull(auth.login(1).first())
    }

    @Test
    fun aTokenThatHasRunOutIsRefreshedOnceForEveryoneAsking() = runBlocking {
        signIn(age = 14_400_000)
        val twitch = Twitch(tokens(1))
        val auth = auth(twitch)
        val got = List(8) { async { auth.account(1)?.accessToken } }.awaitAll()
        assertEquals(List(8) { "a1" }, got)
        assertEquals(1, twitch.asked.size)
        assertEquals("r0", field(twitch.asked.single(), "refresh_token"))
        assertTrue("r1" in saved.accounts.getValue(1))
    }

    @Test
    fun aRejectedTokenIsRefreshedButNotTwice() = runBlocking {
        signIn()
        val twitch = Twitch(tokens(1))
        val auth = auth(twitch)
        assertEquals("a1", auth.account(1, rejected = "a0")?.accessToken)
        // Someone else whose request with the old one also failed gets the new one, without another refresh.
        assertEquals("a1", auth.account(1, rejected = "a0")?.accessToken)
        assertEquals(1, twitch.asked.size)
    }

    @Test
    fun aRefusedRefreshSignsOut() = runBlocking {
        signIn(age = 14_400_000)
        val auth = auth(Twitch(TwitchReply(400, """{"status":400,"message":"Invalid refresh token"}""")))
        assertNull(auth.account(1))
        assertFalse(auth.signedIn(1).first())
        assertTrue(saved.accounts.isEmpty())
    }

    @Test
    fun noNetworkKeepsTheSignIn() = runBlocking {
        signIn(age = 14_400_000)
        val auth = auth(Twitch())
        try {
            auth.account(1)
            fail("should say Twitch couldn't be asked")
        } catch (_: IOException) {
        }
        assertTrue(auth.signedIn(1).first())
    }

    @Test
    fun theSignInIsCheckedOnceAnHour() = runBlocking {
        signIn(age = 3_600_000)
        val twitch = Twitch(who)
        val auth = auth(twitch)
        assertEquals("a0", auth.account(1)?.accessToken)
        assertEquals("a0", auth.account(1)?.accessToken)
        assertEquals("OAuth a0", twitch.asked.single().header("Authorization"))
    }

    @Test
    fun signingOutTellsTwitch() = runBlocking {
        signIn()
        val twitch = Twitch(TwitchReply(200, ""))
        val auth = auth(twitch)
        auth.signOut(1)
        assertFalse(auth.signedIn(1).first())
        assertEquals("a0", field(twitch.asked.single(), "token"))
    }
}
