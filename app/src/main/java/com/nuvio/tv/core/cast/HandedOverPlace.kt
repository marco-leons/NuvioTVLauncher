package com.nuvio.tv.core.cast

/** Where a video that comes from another screen goes on. The player asks once as it opens, by the video's party key. */
object HandedOverPlace {
    private var pending: Pair<String, Long>? = null

    @Synchronized
    fun leave(mediaKey: String, positionMs: Long) { pending = mediaKey to positionMs }

    @Synchronized
    fun take(mediaKey: String): Long? {
        val (key, positionMs) = pending ?: return null
        pending = null // Also for another video: the one it was for never opened
        return positionMs.takeIf { key == mediaKey }
    }
}
