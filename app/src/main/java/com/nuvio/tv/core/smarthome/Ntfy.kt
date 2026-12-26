package com.nuvio.tv.core.smarthome

import com.nuvio.tv.core.network.IPv4FirstDns
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** A line ntfy sends: that it is connected ("open"), still there ("keepalive"), or an alert ("message"). */
@Serializable
internal data class NtfyLine(
    val id: String = "", val time: Long = 0, val event: String = "", val topic: String = "", val title: String = "", val message: String = "", val priority: Int = 3
)

/**
 * ntfy (https://ntfy.sh, free and without an account), or a server that runs it. Not the app's shared client: that one
 * logs addresses, and a topic's name is its key.
 */
internal object Ntfy {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    private val client by lazy {
        OkHttpClient.Builder()
            .dns(IPv4FirstDns())
            .connectTimeout(15, TimeUnit.SECONDS)
            // ntfy says something every 45 seconds. Longer than this without a word and the connection is gone.
            .readTimeout(100, TimeUnit.SECONDS)
            .build()
    }

    fun address(server: String, topics: Collection<String>, since: String) = "$server/${topics.sorted().joinToString(",")}/json?since=$since"

    fun read(line: String): NtfyLine? = runCatching { json.decodeFromString<NtfyLine>(line) }.getOrNull()

    /** Every line for [topics], from [since] (an alert's id or a time in seconds) on. Fails when the connection ends. */
    fun lines(server: String, topics: Collection<String>, since: String): Flow<NtfyLine> = callbackFlow {
        val call = client.newCall(Request.Builder().url(address(server, topics, since)).build())
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { close(e) }

            override fun onResponse(call: Call, response: Response) = response.use {
                try {
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val source = response.body?.source()
                    while (source != null) {
                        val line = source.readUtf8Line() ?: break
                        read(line)?.let { trySendBlocking(it) }
                    }
                    throw IOException("The connection ended")
                } catch (e: IOException) {
                    close(e)
                    Unit
                }
            }
        })
        awaitClose { call.cancel() }
    }

    /** Sends [text] to [topic]; false when that didn't work. */
    suspend fun send(topic: AlertTopic, text: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { client.newCall(Request.Builder().url(topic.link).post(text.toRequestBody()).build()).execute().use { it.isSuccessful } }.getOrDefault(false)
    }
}
