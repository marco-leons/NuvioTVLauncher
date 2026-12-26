package com.nuvio.tv.youtube.twitch

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** What Twitch answered. */
internal class TwitchReply(val code: Int, val body: String) {
    val ok: Boolean get() = code in 200..299

    /** Twitch's own words for what went wrong ("authorization_pending"). */
    val message: String get() = runCatching { TwitchJson.decodeFromString<ErrorReply>(body).message }.getOrDefault("")
}

/** Sends one request to Twitch. Throws an IOException when there is no answer. */
internal fun interface TwitchHttp {
    suspend fun send(request: Request): TwitchReply
}

internal val TwitchJson = Json { ignoreUnknownKeys = true }

internal class OkHttpTwitchHttp(private val client: OkHttpClient) : TwitchHttp {
    override suspend fun send(request: Request): TwitchReply = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { TwitchReply(it.code, checkNotNull(it.body).string()) }
    }
}
