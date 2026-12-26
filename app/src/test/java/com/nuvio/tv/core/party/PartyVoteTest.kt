package com.nuvio.tv.core.party

import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.model.WatchedItem
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PartyVoteTest {
    private fun film(id: String) = PartyMedia(type = "movie", metaId = id, metaType = "movie", videoId = id, title = id)
    private val everyone = setOf("a", "b", "c")

    @Test
    fun `most votes first, and picking a title is a vote for it`() {
        val found = partyCandidates(
            listOf(PartyBallot("a", film("one")), PartyBallot("b", film("two")), PartyBallot("c", vote = film("two").key)), everyone
        )
        assertEquals(listOf("two" to listOf("b", "c"), "one" to listOf("a")), found.map { it.media.metaId to it.votes })
        assertEquals("two", partyWinner(found)?.media?.metaId)
    }

    @Test
    fun `the same title picked twice is one title`() {
        val found = partyCandidates(listOf(PartyBallot("a", film("one")), PartyBallot("b", film("one"))), everyone)
        assertEquals(listOf("a", "b"), found.single().pickedBy)
        assertEquals(2, found.single().votes.size)
    }

    @Test
    fun `someone who left no longer counts, and a vote for their pick goes to your own`() {
        val found = partyCandidates(listOf(PartyBallot("a", film("one"), vote = film("two").key), PartyBallot("gone", film("two"))), everyone)
        assertEquals(listOf("one" to listOf("a")), found.map { it.media.metaId to it.votes })
    }

    @Test
    fun `a tie is drawn from the ones with the most votes`() {
        val found = partyCandidates(
            listOf(PartyBallot("a", film("one")), PartyBallot("b", film("two")), PartyBallot("c", film("three"), vote = film("one").key), PartyBallot("d", vote = film("two").key)),
            everyone + "d"
        )
        assertEquals(setOf("one", "two"), (0..50).map { partyWinner(found, Random(it))!!.media.metaId }.toSet())
        assertNull(partyWinner(emptyList()))
    }

    private fun video(season: Int, episode: Int) =
        Video(id = "s:$season:$episode", title = "", released = null, thumbnail = null, season = season, episode = episode, overview = null)

    private fun progress(season: Int, episode: Int, position: Long, at: Long = 1) = WatchProgress(
        contentId = "s", contentType = "series", name = "", poster = null, backdrop = null, logo = null, videoId = "s:$season:$episode",
        season = season, episode = episode, episodeTitle = null, position = position, duration = 1000, lastWatched = at
    )

    private val show = listOf(video(0, 1), video(2, 1), video(1, 1), video(1, 2))

    @Test
    fun `a show starts at the episode you are at`() {
        assertEquals("s:1:1", partyEpisode(show, emptyList(), emptyList())?.id)
        assertEquals("s:1:2", partyEpisode(show, listOf(progress(1, 2, 500)), emptyList())?.id)
        assertEquals("s:2:1", partyEpisode(show, emptyList(), listOf(WatchedItem("s", "series", "", 1, 2, 1L)))?.id)
        assertEquals("s:1:1", partyEpisode(show, listOf(progress(2, 1, 1000)), emptyList())?.id)
        assertNull(partyEpisode(listOf(video(0, 1)), emptyList(), emptyList()))
    }
}
