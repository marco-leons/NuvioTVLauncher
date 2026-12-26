package com.nuvio.tv.data.repository

import com.nuvio.tv.data.repository.SimklIdResolver.EpisodeMapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnimeFillerTest {
    @Test
    fun `filler is read from the list, recaps are not filler`() {
        val json = """{"data":[{"mal_id":25,"title":"A","filler":false,"recap":false},{"mal_id":26,"title":"B","filler":true,"recap":false},
            {"mal_id":27,"title":"C","filler":false,"recap":true}],"pagination":{"has_next_page":true}}"""
        assertEquals(setOf(26), AnimeFiller.readFiller(json))
        assertEquals(emptySet<Int>(), AnimeFiller.readFiller("""{"status":404}"""))
    }

    @Test
    fun `only the pages with the season's episodes are needed`() {
        assertEquals(listOf(1, 1, 2, 10), listOf(1, 100, 101, 1000).map(AnimeFiller::pageOf))
    }

    @Test
    fun `an episode of a season keeps the number it has on the list`() {
        val mapping = listOf(EpisodeMapping(27, 2, 1), EpisodeMapping(28, 2, 2))
        assertEquals(mapOf(1 to 27, 2 to 28), AnimeFiller.animeNumbers(mapping, 2, listOf(1, 2, 3), ownSeason = 1))
        // Nothing known about the season: the numbers only fit the season the list is about.
        assertEquals(mapOf(1 to 1), AnimeFiller.animeNumbers(emptyList(), 1, listOf(1), ownSeason = 1))
        assertEquals(emptyMap<Int, Int>(), AnimeFiller.animeNumbers(mapping, 3, listOf(1), ownSeason = 1))
    }

    @Test
    fun `the show comes from the episode's id`() {
        assertEquals("tt0988824", AnimeFiller.showIdOf("tt0988824:1:26"))
        assertEquals("kitsu:1555", AnimeFiller.showIdOf("kitsu:1555:26"))
        assertNull(AnimeFiller.showIdOf("tmdb:1:2"))
    }
}
