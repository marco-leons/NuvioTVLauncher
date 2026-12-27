package com.nuvio.tv.ui.screens.discover

import com.nuvio.tv.data.trailer.TrailerPlaybackSource
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrailerFeedTest {
    private val looked = mutableListOf<Int>()

    /** Two pages of three titles; 1 and 5 have no trailer, and looking for 4 fails. */
    private fun feed() = TrailerFeed(
        page = { page -> if (page > 2) emptyList() else (0..2).map { TrailerTitle((page - 1) * 3 + it, false, "T", "", "") } },
        look = {
            looked += it.tmdbId
            when (it.tmdbId) { 1, 5 -> null; 4 -> throw IOException(); else -> TrailerPlaybackSource("https://t/${it.tmdbId}") }
        }
    )

    @Test
    fun titlesWithoutATrailerArePassedBothWays() = runBlocking {
        val feed = feed()
        assertEquals(listOf(0, 2, 3), List(3) { feed.go(1)?.first?.tmdbId })
        assertNull(feed.go(1))
        assertEquals(listOf(2, 0), List(2) { feed.go(-1)?.first?.tmdbId })
        assertEquals("stays on the first one", 0, feed.go(-1)?.first?.tmdbId)
        assertEquals("each looked up once", looked.distinct(), looked)
    }

    @Test
    fun theNextOneIsReadyBeforehand() = runBlocking {
        val feed = feed()
        feed.go(1)
        feed.lookAhead()
        assertEquals(listOf(0, 1, 2), looked)
        assertEquals(2, feed.go(1)?.first?.tmdbId)
        assertEquals(listOf(0, 1, 2), looked)
    }
}
