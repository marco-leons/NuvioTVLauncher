package com.nuvio.tv.core.player

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.debrid.DirectDebridStreamFilter
import com.nuvio.tv.core.ownfiles.isOwnFile
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.launcher.ExperimentalSwitch
import kotlinx.coroutines.flow.StateFlow

/** Sources the connection can't keep up with go to the end of every list, and are only played by themselves when there is nothing lighter. */
val LIGHTER_SOURCES = ExperimentalSwitch("lighter_sources", R.string.lighter_sources, R.string.lighter_sources_sub)

/**
 * Which links are too heavy for this connection: the file's size over its length, against what its source really
 * delivered on this TV ([StreamThroughputStore]), or the last speed test when nothing from it has been played.
 * A link that doesn't say how big it is counts as fine, and so does your own file: it doesn't come over the internet.
 */
object LighterSources {
    /** A video isn't equally heavy all the way through: its average has to stay this far under the speed. */
    private const val ROOM = 0.8
    private const val MOVIE_MINUTES = 110
    private const val EPISODE_MINUTES = 45
    private val EPISODE = Regex("\\bS\\d{1,2}[ ._-]?E\\d{1,3}\\b", RegexOption.IGNORE_CASE)

    @Volatile private var switch: StateFlow<Boolean>? = null
    val on: Boolean get() = switch?.value == true

    /** Call once at app start. */
    fun init(context: Context) {
        switch = LIGHTER_SOURCES.on(context)
    }

    /** [minutes] is how long the video is, when that is known. */
    fun isTooHeavy(stream: Stream, minutes: Int? = null): Boolean {
        if (stream.isOwnFile) return false
        val bytes = DirectDebridStreamFilter.streamSize(stream) ?: return false
        val speed = StreamThroughputStore.mbpsFor(stream.addonName) ?: StreamThroughputStore.baselineMbps() ?: return false
        return tooHeavy(bytes, minutes?.takeIf { it > 0 } ?: usualMinutes(stream), speed)
    }

    internal fun tooHeavy(bytes: Long, minutes: Int, speedMbps: Double): Boolean =
        bytes * 8.0 / (minutes * 60.0) / 1_000_000.0 > speedMbps * ROOM

    private fun usualMinutes(stream: Stream): Int {
        val names = listOfNotNull(stream.behaviorHints?.filename, stream.name, stream.title, stream.description)
        return if (names.any(EPISODE::containsMatchIn)) EPISODE_MINUTES else MOVIE_MINUTES
    }
}

/** The same links with the ones that are too heavy for this connection at the end, when [LIGHTER_SOURCES] is on. */
fun List<Stream>.lighterFirst(minutes: Int? = null): List<Stream> {
    if (!LighterSources.on || size < 2) return this
    val (heavy, fine) = partition { LighterSources.isTooHeavy(it, minutes) }
    return if (heavy.isEmpty()) this else fine + heavy
}
