package com.nuvio.tv.music

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem
import com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem
import com.music.bitchord.data.model.Song
import com.nuvio.tv.MainActivity
import com.nuvio.tv.data.trailer.youTubeVideoId
import com.nuvio.tv.youtube.AccountScope
import com.nuvio.tv.youtube.NuTubeQueue
import com.nuvio.tv.youtube.NuTubeSearch
import com.nuvio.tv.youtube.YouTubeAccountScopes
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.toVideoItem
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** The nuTube half of Guest Mode: finding videos for a guest, without your account, and playing them. */
internal object GuestVideos {
    private const val MAX_FOUND = 24
    private val http by lazy { OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build() }

    /** What [query] finds: the video itself for a pasted YouTube link. Blocking. */
    fun find(context: Context, query: String): List<YtItem> {
        linkedId(query)?.let { return listOfNotNull(byId(it)) }
        YouTubeAccountScopes.engine(context, AccountScope.NUTUBE) // Sets the engine up; the search itself is signed out
        return NuTubeSearch.videosSignedOut(query)
            .flatMap { it.mediaItems.orEmpty() }
            .filter { it.type == MediaItem.TYPE_VIDEO }
            .mapNotNull { it.toVideoItem() }
            .filter(NuTubeQueue::canHold)
            .distinctBy { it.videoId }
            .take(MAX_FOUND)
    }

    /** The video id when [query] holds a YouTube link; phones often share it with the title in front. */
    fun linkedId(query: String): String? = query.split(Regex("\\s+"))
        .firstOrNull { "youtube.com/" in it || "youtu.be/" in it }
        ?.let(::youTubeVideoId)

    /** A video known by its id alone, with its title and channel from YouTube's public oEmbed page. */
    private fun byId(id: String): YtItem? {
        val url = "https://www.youtube.com/oembed".toHttpUrl().newBuilder()
            .addQueryParameter("url", "https://www.youtube.com/watch?v=$id")
            .addQueryParameter("format", "json").build()
        val about = http.newCall(Request.Builder().url(url).build()).execute().use { answer ->
            if (!answer.isSuccessful) return null
            JSONObject(answer.body?.string().orEmpty())
        }
        val item = YouTubeMediaItem.fromIds(id, null)
        item.title = about.optString("title")
        item.author = about.optString("author_name")
        item.cardImageUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
        return item.toVideoItem()
    }

    /** Opens [item] in nuTube's player; the rest of the queue plays on after it. */
    fun play(context: Context, item: YtItem) {
        val id = item.videoId ?: return
        NuTubeQueue.remove(id)
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("nuvio://nutube/video/$id"), context, MainActivity::class.java))
    }

    /** Whether something on the TV has sound now: a guest's first song must not talk over it. */
    fun somethingIsOn(context: Context): Boolean =
        context.getSystemService(AudioManager::class.java)?.isMusicActive == true
}

/** [this] video as Guest Mode's lists show it, beside the songs. */
internal fun YtItem.asSong() = Song(
    videoId = videoId.orEmpty(), title = title, artist = author.orEmpty(), thumbnailUrl = thumbnail, durationText = badge, isVideo = true
)
