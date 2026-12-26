package com.nuvio.tv.youtube

import android.content.Context
import com.nuvio.tv.core.cast.CastMedia
import com.nuvio.tv.core.cast.CastProbe
import com.nuvio.tv.core.cast.CastRequest
import com.nuvio.tv.core.cast.PlayTarget
import com.nuvio.tv.livetv.record.RecordingResume

/** nuTube on another screen: the video that is cast, and the queue after it. */
internal object NuTubeCast {
    fun request(context: Context, video: PlayTarget.NuTube, live: Boolean, media: suspend () -> CastMedia): CastRequest {
        val app = context.applicationContext
        return CastRequest(
            target = video,
            title = video.title,
            subtitle = null,
            art = video.poster?.takeIf { it.isNotBlank() } ?: "https://i.ytimg.com/vi/${video.videoId}/hqdefault.jpg",
            live = live,
            positionMs = if (live) 0L else video.positionMs,
            media = media,
            onProgress = { position, duration -> save(app, video, position, duration) },
            next = { next(app, video.videoId) },
        )
    }

    /** Keeps nuTube's own place for [video], which its player starts from. */
    fun save(context: Context, video: PlayTarget.NuTube, positionMs: Long, durationMs: Long) {
        val id = YouTubeProgress.ID_PREFIX + video.videoId
        RecordingResume.save(context, id, positionMs, durationMs)
        YouTubeProgress.record(context, id, positionMs, durationMs, title = video.title, poster = video.poster)
    }

    private suspend fun next(context: Context, finished: String): CastRequest? {
        NuTubeQueue.remove(finished)
        val following = NuTubeQueue.after(finished)?.videoId ?: return null
        val found = NuTubeStreamRefresh.lookup(following)?.getOrNull() ?: return null
        return request(context, PlayTarget.NuTube(found.videoId, found.title, found.poster), found.isLive) {
            CastProbe.media(found.url, found.headers, live = found.isLive, ownServer = true)
        }
    }
}
