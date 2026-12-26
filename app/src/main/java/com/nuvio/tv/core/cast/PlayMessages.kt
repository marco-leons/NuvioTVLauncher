package com.nuvio.tv.core.cast

import com.nuvio.tv.core.phonelink.text
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** The bodies of the `play.` messages between a phone and a TV. */
internal object PlayMessages {
    private val json = Json { ignoreUnknownKeys = true }

    fun start(target: PlayTarget): JsonObject = buildJsonObject { put("target", json.encodeToJsonElement(PlayTarget.serializer(), target)) }

    /** Null when there is none, or a kind this version doesn't know. */
    fun target(body: JsonObject): PlayTarget? = body["target"]?.let {
        try { json.decodeFromJsonElement(PlayTarget.serializer(), it) } catch (_: SerializationException) { null }
    }

    fun now(request: CastRequest): JsonObject = buildJsonObject {
        put("target", json.encodeToJsonElement(PlayTarget.serializer(), request.target.at(0L)))
        put("title", request.title)
        put("subtitle", request.subtitle)
        put("art", request.art)
        put("live", request.live)
    }

    /** What the TV plays now, to show and to take back. */
    fun request(body: JsonObject): CastRequest? = target(body)?.let {
        CastRequest(
            target = it, title = body.text("title").orEmpty(), subtitle = body.text("subtitle"), art = body.text("art"),
            live = body["live"]?.jsonPrimitive?.booleanOrNull == true, media = { error("Plays on the TV itself") }
        )
    }

    fun state(playback: CastPlayback): JsonObject = buildJsonObject {
        put("phase", playback.phase.name)
        put("position", playback.positionMs)
        put("duration", playback.durationMs)
        put("volume", playback.volume)
    }

    fun playback(body: JsonObject): CastPlayback = CastPlayback(
        phase = CastPlayback.Phase.entries.firstOrNull { it.name == body.text("phase") } ?: CastPlayback.Phase.LOADING,
        positionMs = body["position"]?.jsonPrimitive?.longOrNull ?: 0L,
        durationMs = body["duration"]?.jsonPrimitive?.longOrNull ?: 0L,
        volume = body["volume"]?.jsonPrimitive?.floatOrNull,
    )
}
