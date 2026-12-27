package com.nuvio.tv.youtube.sites

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.youtube.YtTab

/** Another video site with a tab of its own in nuTube, there while its [switch] in Experimental › Settings is on. */
enum class VideoSite(val key: String, val label: String, internal val switch: ExperimentalSwitch) {
    DAILYMOTION("dailymotion", "Dailymotion", ExperimentalSwitch("video_dailymotion", R.string.video_dailymotion, R.string.video_dailymotion_sub)),
    KICK("kick", "Kick", ExperimentalSwitch("video_kick", R.string.video_kick, R.string.video_kick_sub)),
    ARCHIVE("archive", "Internet Archive", ExperimentalSwitch("video_archive", R.string.video_archive, R.string.video_archive_sub));

    internal val tab: YtTab
        get() = when (this) {
            DAILYMOTION -> YtTab.DAILYMOTION
            KICK -> YtTab.KICK
            ARCHIVE -> YtTab.ARCHIVE
        }

    companion object {
        fun of(key: String?): VideoSite? = entries.firstOrNull { it.key == key }
    }
}

/** The site a tab shows, or null for one of nuTube's own. */
internal val YtTab.site: VideoSite? get() = VideoSite.entries.firstOrNull { it.tab == this }

/** False for a site's tab while its switch is off. */
internal fun YtTab.isOffered(context: Context): Boolean = site?.switch?.on(context)?.value != false

/** What a card on a site's tab stands for: a video or channel ([id]), or one [file] of an Internet Archive item. */
data class SiteRef(val site: VideoSite, val id: String, val file: String? = null) {
    internal val key: String get() = listOfNotNull(site.key, id, file).joinToString("/")
}

/** A length as on YouTube's cards: 4:05, 1:02:03. */
internal fun clockLength(seconds: Int): String? {
    if (seconds <= 0) return null
    val hours = seconds / 3600
    val minutes = seconds / 60 % 60
    val rest = (seconds % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$rest" else "$minutes:$rest"
}
