package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.core.tmdb.EPISODE_CAST
import com.nuvio.tv.core.tmdb.episodeCast
import com.nuvio.tv.data.remote.api.TmdbCastMember
import com.nuvio.tv.data.remote.api.TmdbEpisodeCreditsResponse
import com.nuvio.tv.domain.model.MetaCastMember
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.domain.model.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules behind subtitles on a skip back, the recap, translated subtitles and the episode's cast. */
class WatchingAidsRulesTest {
    // Subtitles on a skip back

    @Test
    fun `a skip back shows subtitles until the place it left`() {
        assertEquals(100_000L, skipBackSubtitlesUntil(null, from = 100_000, to = 90_000))
    }

    @Test
    fun `more skips keep the first place, and moving past it ends them`() {
        assertEquals(100_000L, skipBackSubtitlesUntil(100_000, from = 92_000, to = 82_000))
        assertEquals(100_000L, skipBackSubtitlesUntil(100_000, from = 82_000, to = 92_000))
        assertNull(skipBackSubtitlesUntil(100_000, from = 95_000, to = 105_000))
    }

    @Test
    fun `a skip ahead or a long way back shows none`() {
        assertNull(skipBackSubtitlesUntil(null, from = 100_000, to = 110_000))
        assertNull(skipBackSubtitlesUntil(null, from = 100_000 + SKIP_BACK_REACH_MS, to = 90_000))
        assertNull(skipBackSubtitlesUntil(100_000, from = 45_000, to = 35_000))
    }

    // Recap

    private fun line(at: Long, text: String) = SubtitleSyncCue(at, at + 1_000, text)

    @Test
    fun `only what was said before the place counts`() {
        assertEquals("One\nTwo lines", spokenSoFar(listOf(line(0, "One"), line(2_000, "Two\nlines"), line(4_500, "Three")), 5_000))
    }

    @Test
    fun `a long film keeps its last part whole and stays inside the limit`() {
        val lines = List(1_000) { line(it * 2_000L, "Line number $it") }
        val text = spokenSoFar(lines, Long.MAX_VALUE, limit = 4_000)
        assertTrue(text.length <= 4_000)
        assertTrue(text.startsWith("Line number 0\n"))
        assertTrue(text.endsWith("Line number 998\nLine number 999"))
        assertTrue("Line number 950\nLine number 951\n" in text)
    }

    private fun video(season: Int, episode: Int, overview: String? = "About $season x $episode") =
        Video(id = "$season:$episode", title = "T$episode", released = null, thumbnail = null, season = season, episode = episode, overview = overview)

    @Test
    fun `earlier episodes never include the one playing or a later one`() {
        val videos = listOf(video(2, 1), video(1, 2), video(1, 1), video(2, 2), video(2, 3), video(3, 1), video(0, 1), video(1, 3, null))
        assertEquals(
            listOf("S1E1 T1: About 1 x 1", "S1E2 T2: About 1 x 2", "S2E1 T1: About 2 x 1"),
            earlierEpisodes(videos, season = 2, episode = 2)
        )
    }

    // Translated subtitles

    private val film = List(400) { line(it * 3_000L, "Line $it") }

    @Test
    fun `the lines being spoken come first in a small batch, then larger ones ahead`() {
        val first = nextLinesToTranslate(film, emptySet(), 0)
        assertEquals(List(TRANSLATE_LINES_NOW) { "Line $it" }, first)
        val then = nextLinesToTranslate(film, first.toSet(), 0)
        assertEquals(TRANSLATE_LINES, then.size)
        assertEquals("Line $TRANSLATE_LINES_NOW", then.first())
    }

    @Test
    fun `a stopped video isn't translated to its end, and nothing is asked twice`() {
        val done = HashSet<String>()
        while (true) done += nextLinesToTranslate(film, done, 0).ifEmpty { break }
        assertTrue(done.size in 80..125)
        assertEquals(emptyList<String>(), nextLinesToTranslate(film, done, 1_000))
        assertTrue(nextLinesToTranslate(film, done, 360_000).isNotEmpty())
    }

    @Test
    fun `a line said more than once is asked for once`() {
        assertEquals(listOf("Yes.", "No."), nextLinesToTranslate(listOf(line(0, "Yes."), line(2_000, "No."), line(4_000, "Yes.")), emptySet(), 0))
    }

    @Test
    fun `the language is named the way the app means it`() {
        assertEquals("PT", translationLocale("pt").country)
        assertEquals("BR", translationLocale("pt-br").country)
        assertEquals("nl", translationLocale("dut").language)
    }

    private fun subtitle(lang: String, url: String = "https://a.example/$lang.srt", id: String = lang) = Subtitle(id, url, lang, "Add-on", null)

    @Test
    fun `subtitles to read are text, in the spoken language first, never the translation itself`() {
        val picked = readableSubtitles(
            listOf(
                subtitle("fre"), subtitle("eng"), subtitle("ger", id = "forced"), subtitle("spa"),
                subtitle("kor", "https://a.example/k.sup"), subtitle("dut", "nuvio-translated://dut.srt")
            ),
            listOf("es", "en")
        )
        assertEquals(listOf("spa", "eng", "fre"), picked.map { it.lang })
    }

    // Cast

    private fun people(prefix: String, count: Int, from: Int) = List(count) { TmdbCastMember(id = from + it, name = "$prefix$it", character = "As $it", profilePath = "/$it.jpg") }

    @Test
    fun `half the cast are the episode's guests when it has them`() {
        val cast = episodeCast(TmdbEpisodeCreditsResponse(people("R", 10, 1), people("G", 10, 100)))
        assertEquals(listOf("R0", "R1", "R2", "G0", "G1", "G2"), cast.map { it.name })
        assertEquals("https://image.tmdb.org/t/p/w185/0.jpg", cast.first().photo)
        assertEquals(EPISODE_CAST, episodeCast(TmdbEpisodeCreditsResponse(people("R", 1, 1), people("G", 10, 100))).size)
        assertEquals(EPISODE_CAST, episodeCast(TmdbEpisodeCreditsResponse(people("R", 10, 1), null)).size)
    }

    @Test
    fun `the pause screen has the title's cast until the episode's is known`() {
        val title = listOf(MetaCastMember("Star"))
        val state = PlayerUiState(castMembers = title, currentSeason = 1, currentEpisode = 2)
        assertEquals(title, state.pauseCast)
        assertEquals(title, state.copy(episodeCast = EpisodeCast(1, 1, listOf(MetaCastMember("Guest")))).pauseCast)
        assertEquals(title, state.copy(episodeCast = EpisodeCast(1, 2, emptyList())).pauseCast)
        assertEquals("Guest", state.copy(episodeCast = EpisodeCast(1, 2, listOf(MetaCastMember("Guest")))).pauseCast.single().name)
    }

    @Test
    fun `the buttons split at the arrow, and a hidden one is in neither part`() {
        val layout = PlayerButtonLayout(
            listOf(PlayerButton.AUDIO, PlayerButton.SPEED, PlayerButton.MORE, PlayerButton.SUBTITLES, PlayerButton.ZOOM),
            setOf(PlayerButton.AUDIO, PlayerButton.ZOOM, PlayerButton.MORE)
        )
        assertEquals(listOf(PlayerButton.SPEED), layout.front)
        assertEquals(listOf(PlayerButton.SUBTITLES), layout.behind)
        assertFalse(PlayerButton.AUDIO in layout.front)
    }
}
