package com.nuvio.tv.core.discover.ask

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the player asks the AI: recaps and translated subtitle lines. */
class AskWatchingTest {
    private fun chat(answer: String, finish: String = "stop") =
        """{"choices":[{"finish_reason":"$finish","message":{"content":${JsonPrimitive(answer)}}}]}"""

    private class Transport(val body: String) : AskTransport {
        val requests = mutableListOf<AskHttpRequest>()
        override suspend fun send(request: AskHttpRequest): AskHttpResponse {
            requests += request
            return AskHttpResponse(200, body)
        }
    }

    private object NoLookup : AskTitleLookup { override suspend fun lookup(pick: AskPick) = null }

    private val config = AskConfig(AskProvider.CHATGPT, "sk-test")
    private val material = RecapMaterial("A Show", "S1E2", listOf("S1E1 Pilot: They meet."), "Hello.\nGoodbye.")

    @Test
    fun `a recap is asked for with its own shape and only what was given`() = runTest {
        val transport = Transport(chat("""{"recap":"They met."}"""))
        val outcome = AskEngine(transport, NoLookup).recap(config, material, "Dutch")
        assertEquals(AskSummaryOutcome.Written("They met."), outcome)
        val body = transport.requests.last().body!!
        assertTrue("recap" in schemaFields(body))
        assertTrue("They meet." in body && "Goodbye." in body && "Dutch" in body)
    }

    @Test
    fun `an empty recap is a failure`() = runTest {
        val outcome = AskEngine(Transport(chat("""{"recap":""}""")), NoLookup).recap(config, material, "English")
        assertEquals(AskSummaryOutcome.Failed(AskFailure.BAD_ANSWER), outcome)
        assertNull(parseRecap("no json"))
    }

    @Test
    fun `lines are matched by number and a cut off answer keeps the ones before it`() = runTest {
        val answer = """{"lines":[{"n":2,"t":"Zeg \"hoi\" {nu}\\nen ga"},{"n":1,"t":"Hallo."},{"n":9,"t":"Niets"},{"n":3,"t":"Half"""
        val transport = Transport(chat(answer, "length"))
        val outcome = AskEngine(transport, NoLookup).translate(config, listOf("Hello.", "Say \"hi\" {now}\nand go", "Bye."), "Dutch", "A Show")
        assertEquals(AskTranslation.Lines(mapOf(0 to "Hallo.", 1 to "Zeg \"hoi\" {nu}\nen ga")), outcome)
        assertTrue("lines" in schemaFields(transport.requests.last().body!!))
    }

    @Test
    fun `an answer without lines is a failure`() = runTest {
        val outcome = AskEngine(Transport(chat("""{"lines":[]}""")), NoLookup).translate(config, listOf("Hello."), "Dutch", "A Show")
        assertEquals(AskTranslation.Failed(AskFailure.BAD_ANSWER), outcome)
    }

    @Test
    fun `asking for titles keeps the titles' shape`() {
        val body = AskConnectors.answerRequest(config, buildAskPrompt("q", AskTaste(), "English")).body!!
        assertEquals(setOf("rowName", "includeSeen", "titles"), schemaFields(body))
        assertFalse("recap" in body)
    }

    private fun schemaFields(body: String): Set<String> =
        Json.parseToJsonElement(body).jsonObject["response_format"]!!.jsonObject["json_schema"]!!.jsonObject["schema"]!!.jsonObject["properties"]!!.jsonObject.keys
}
