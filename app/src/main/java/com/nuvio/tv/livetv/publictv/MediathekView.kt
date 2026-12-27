package com.nuvio.tv.livetv.publictv

import com.nuvio.tv.core.today.TodayHttp
import java.time.Instant
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** A program of a German, Austrian or Swiss public broadcaster, to watch when you like. */
data class PublicProgram(val id: String, val channel: String, val topic: String, val title: String, val at: Instant, val seconds: Int, val address: String)

/**
 * MediathekViewWeb's list of what the public broadcasters have online. It keeps only the list: the videos themselves
 * come from the broadcasters.
 */
internal class MediathekView(private val http: TodayHttp) {
    /** The newest programs of [country]'s broadcasters, or the ones about [words]. */
    suspend fun programs(country: String, words: String = ""): List<PublicProgram> =
        programs(http.send("https://mediathekviewweb.de/api/query", question(CHANNELS[country].orEmpty(), words.trim()), "text/plain"))

    companion object {
        private const val SIZE = 60

        /** Shorter ones are mostly trailers and clips. */
        private const val SHORTEST_SECONDS = 240

        /** What MediathekView calls the broadcasters of the countries it has. */
        internal val CHANNELS = mapOf(
            "DE" to listOf("ARD", "ZDF", "ARTE.DE", "3Sat", "KiKA", "PHOENIX", "BR", "HR", "MDR", "NDR", "RBB", "SR", "SWR", "WDR"),
            "AT" to listOf("ORF"),
            "CH" to listOf("SRF")
        )

        internal fun question(channels: List<String>, words: String): String {
            val queries = JSONArray()
            channels.forEach { queries.put(JSONObject().put("fields", JSONArray(listOf("channel"))).put("query", it)) }
            if (words.isNotEmpty()) queries.put(JSONObject().put("fields", JSONArray(listOf("title", "topic"))).put("query", words))
            return JSONObject().put("queries", queries).put("sortBy", "timestamp").put("sortOrder", "desc").put("future", false)
                .put("offset", 0).put("size", SIZE).put("duration_min", SHORTEST_SECONDS).toString()
        }

        /** The broadcasters write in the address where a video may be seen. */
        private val ONLY_IN = mapOf("/cms-austria" to setOf("AT"), "/de/" to setOf("DE"), "/dach/" to setOf("DE", "AT", "CH"))

        /** The same program again, for people who are blind or deaf. */
        private val VARIANTS = listOf("Audiodeskription", "Gebärdensprache", "(ÖGS)", "Hörfassung")

        internal fun programs(answer: String, here: String = Locale.getDefault().country): List<PublicProgram> {
            val results = JSONObject(answer).optJSONObject("result")?.optJSONArray("results") ?: return emptyList()
            return (0 until results.length()).mapNotNull { i ->
                val one = results.getJSONObject(i)
                val address = listOf("url_video_hd", "url_video", "url_video_low").map { one.optString(it) }.firstOrNull { it.startsWith("https://") } ?: return@mapNotNull null
                if (ONLY_IN.any { (part, countries) -> part in address && here !in countries }) return@mapNotNull null
                if (VARIANTS.any { it in one.optString("title") }) return@mapNotNull null
                PublicProgram(
                    id = one.optString("id").ifBlank { address },
                    channel = one.optString("channel"),
                    topic = one.optString("topic"),
                    title = one.optString("title"),
                    at = Instant.ofEpochSecond(one.optLong("timestamp")),
                    seconds = one.optInt("duration"),
                    address = address
                )
            }.distinctBy { it.channel to it.title }
        }
    }
}
