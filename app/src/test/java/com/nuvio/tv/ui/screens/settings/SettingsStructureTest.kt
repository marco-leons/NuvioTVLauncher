package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.data.local.PlayerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsStructureTest {

    private val exo = PlayerSettings(internalPlayerEngine = InternalPlayerEngine.EXOPLAYER)

    @Test
    fun `playback pages follow the documented order`() {
        fun sections(page: PlaybackPage) = visiblePlaybackSections(page, exo)
        assertEquals(
            listOf(PlaybackSection.TV_SETUP, PlaybackSection.PLAYER, PlaybackSection.PLAYER_INTERFACE, PlaybackSection.SEEK_THUMBNAILS),
            sections(PlaybackPage.PLAYER)
        )
        assertEquals(listOf(PlaybackSection.STREAM_SELECTION), sections(PlaybackPage.STREAM_SELECTION))
        assertEquals(listOf(PlaybackSection.SKIP_SEGMENTS, PlaybackSection.ANIME_SKIP, PlaybackSection.UP_NEXT), sections(PlaybackPage.SKIP_UP_NEXT))
        assertEquals(
            listOf(PlaybackSection.ENGINE, PlaybackSection.AUDIO_OUTPUT, PlaybackSection.SUBTITLE_RENDERING, PlaybackSection.BUFFER_NETWORK),
            sections(PlaybackPage.ADVANCED)
        )
    }

    @Test
    fun `buffer and audio output only show when ExoPlayer can play`() {
        val exoOnly = listOf(PlaybackSection.BUFFER_NETWORK, PlaybackSection.AUDIO_OUTPUT)
        fun advanced(engine: InternalPlayerEngine) =
            visiblePlaybackSections(PlaybackPage.ADVANCED, PlayerSettings(internalPlayerEngine = engine))
        assertTrue(advanced(InternalPlayerEngine.EXOPLAYER).containsAll(exoOnly))
        assertTrue(advanced(InternalPlayerEngine.AUTO).containsAll(exoOnly))
        assertTrue(advanced(InternalPlayerEngine.MVP_PLAYER).none { it in exoOnly })
    }

    @Test
    fun `every playback section is on a page`() {
        assertEquals(PlaybackSection.entries.toSet(), PlaybackPage.entries.flatMap { visiblePlaybackSections(it, exo) }.toSet())
    }

    @Test
    fun `each page's sections follow the documented order`() {
        fun sections(page: LayoutPage) = visibleLayoutSections(page, focusedPosterHasOptions = true)
        assertEquals(listOf(LayoutSection.HOME_LAYOUT, LayoutSection.HOME_SIZE, LayoutSection.CLOCK_WEATHER, LayoutSection.NOW_PLAYING), sections(LayoutPage.HEADER))
        assertEquals(
            listOf(
                LayoutSection.POSTER_CARD, LayoutSection.POSTER_INFO, LayoutSection.FOCUSED_POSTER,
                LayoutSection.CARD_DEPTH, LayoutSection.CUSTOM_POSTERS
            ),
            sections(LayoutPage.POSTERS)
        )
        assertEquals(listOf(LayoutSection.CONTINUE_WATCHING), sections(LayoutPage.CONTINUE_WATCHING))
        assertEquals(listOf(LayoutSection.DETAIL_PAGE), sections(LayoutPage.DETAIL))
        assertEquals(listOf(LayoutSection.STREAMS), sections(LayoutPage.STREAMS))
    }

    @Test
    fun `a phone's header page has only the home style`() {
        assertEquals(
            listOf(LayoutSection.HOME_LAYOUT),
            visibleLayoutSections(LayoutPage.HEADER, focusedPosterHasOptions = true, isMobileView = true)
        )
    }

    @Test
    fun `focused poster section is hidden when it has nothing to show`() {
        assertFalse(LayoutSection.FOCUSED_POSTER in visibleLayoutSections(LayoutPage.POSTERS, focusedPosterHasOptions = false))
    }

    @Test
    fun `focused poster has no options on the grid layout`() {
        assertFalse(LayoutSettingsUiState(selectedLayout = com.nuvio.tv.domain.model.HomeLayout.GRID).focusedPosterHasOptions())
        assertTrue(LayoutSettingsUiState(selectedLayout = com.nuvio.tv.domain.model.HomeLayout.CLASSIC).focusedPosterHasOptions())
    }
}
