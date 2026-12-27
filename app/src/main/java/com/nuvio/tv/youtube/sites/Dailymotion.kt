package com.nuvio.tv.youtube.sites

import com.nuvio.tv.core.today.TodayHttp
import com.nuvio.tv.core.today.forUrl
import java.util.Locale
import org.json.JSONObject

internal data class DailymotionVideo(val id: String, val title: String, val owner: String, val picture: String?, val seconds: Int, val views: Int, val live: Boolean)

/** Dailymotion's public list of videos, which needs no account. Its own family filter stays on. */
internal class Dailymotion(private val http: TodayHttp) {
    /** The videos people watch most now, in [channel] (Dailymotion's name for a subject) or in all of them. */
    suspend fun trending(channel: String? = null): List<DailymotionVideo> =
        ask("sort=trending" + channel?.let { "&channel=${it.forUrl()}" }.orEmpty())

    suspend fun search(words: String): List<DailymotionVideo> = ask("sort=relevance&search=${words.forUrl()}")

    private suspend fun ask(what: String): List<DailymotionVideo> {
        val here = Locale.getDefault()
        val place = if (here.country.isBlank()) "" else "&localization=${here.language}_${here.country}"
        return videos(http.text("https://api.dailymotion.com/videos?$what&family_filter=true&limit=$LIMIT&fields=$FIELDS$place"))
    }

    companion object {
        private const val LIMIT = 40
        private const val FIELDS = "id,title,owner.screenname,thumbnail_360_url,duration,views_total,onair,allow_embed"

        fun videos(answer: String): List<DailymotionVideo> {
            val list = JSONObject(answer).optJSONArray("list") ?: return emptyList()
            return (0 until list.length()).mapNotNull { i ->
                val video = list.getJSONObject(i)
                // Its maker doesn't let it play outside Dailymotion's own site.
                if (!video.optBoolean("allow_embed", true)) return@mapNotNull null
                DailymotionVideo(
                    id = video.optString("id").ifBlank { return@mapNotNull null },
                    title = video.optString("title"),
                    owner = video.optString("owner.screenname"),
                    picture = video.optString("thumbnail_360_url").takeIf { it.startsWith("https://") },
                    seconds = video.optInt("duration"),
                    views = video.optInt("views_total"),
                    live = video.optBoolean("onair")
                )
            }
        }

        fun player(id: String): String = "https://geo.dailymotion.com/player.html?video=${id.forUrl()}&mute=false"
    }
}
