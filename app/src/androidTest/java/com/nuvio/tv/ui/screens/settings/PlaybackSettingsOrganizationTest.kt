package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nuvio.tv.R
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.data.local.PlayerPreference
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackSettingsOrganizationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun sectionsAreListedInOrder() {
        setSections(PlaybackPage.PLAYER)

        val tops = visiblePlaybackSections(PlaybackPage.PLAYER, PlayerSettings()).map { section ->
            composeRule.onNodeWithTag(PlaybackSettingsTestTags.section(section))
                .fetchSemanticsNode()
                .boundsInRoot
                .top
        }
        assertEquals(tops.sorted(), tops)
    }

    @Test
    fun aPageWithOneSectionShowsItsRowsRightAway() {
        setSections(PlaybackPage.PICTURE)

        assertRowCount(R.string.playback_afr_mode, PlaybackSection.VIDEO, 1)
        assertRowCount(R.string.dv7_handling_title, PlaybackSection.VIDEO, 1)
    }

    @Test
    fun decoderPriorityLivesUnderEngine() {
        setSections(PlaybackPage.ADVANCED)
        expand(PlaybackSection.ENGINE)
        assertRowCount(R.string.audio_decoder_priority, PlaybackSection.ENGINE, 1)
    }

    @Test
    fun nextEpisodeRowsLiveUnderUpNext() {
        setSections(PlaybackPage.SKIP_UP_NEXT, PlayerSettings(streamAutoPlayNextEpisodeEnabled = true))

        expand(PlaybackSection.UP_NEXT)

        assertRowCount(R.string.autoplay_next_episode, PlaybackSection.UP_NEXT, 1)
        assertRowCount(R.string.still_watching_setting_title, PlaybackSection.UP_NEXT, 1)
    }

    @Test
    fun externalPlayerOptionsOnlyAppearForExternalPlayers() {
        setSections(PlaybackPage.PLAYER, PlayerSettings(playerPreference = PlayerPreference.INTERNAL))
        expand(PlaybackSection.PLAYER)
        assertRowCount(R.string.playback_external_forward_subtitles, PlaybackSection.PLAYER, 0)
    }

    @Test
    fun skipSegmentsGroupsAutomaticSkipping() {
        setSections(PlaybackPage.SKIP_UP_NEXT)

        expand(PlaybackSection.SKIP_SEGMENTS)

        assertRowCount(R.string.playback_skip_intro, PlaybackSection.SKIP_SEGMENTS, 1)
        assertRowCount(R.string.auto_skip_recap, PlaybackSection.SKIP_SEGMENTS, 1)
        assertRowCount(R.string.auto_skip_movie_credits, PlaybackSection.SKIP_SEGMENTS, 1)
    }

    @Test
    fun onlySectionHeadersShowIcons() {
        val settings = PlayerSettings(
            playerPreference = PlayerPreference.ASK_EVERY_TIME,
            streamAutoPlayNextEpisodeEnabled = true
        )
        setSections(PlaybackPage.SKIP_UP_NEXT, settings)

        visiblePlaybackSections(PlaybackPage.SKIP_UP_NEXT, settings).forEach { section ->
            expand(section)
            composeRule.onAllNodes(
                hasTestTag(SettingsTestTags.ROW_ICON) and
                    hasAnyAncestor(hasTestTag(PlaybackSettingsTestTags.section(section))),
                useUnmergedTree = true
            ).assertCountEquals(1)
            collapse(section)
        }
    }

    @Test
    fun bufferSectionIsHiddenForLibmpvOnly() {
        setSections(PlaybackPage.ADVANCED, PlayerSettings(internalPlayerEngine = InternalPlayerEngine.MVP_PLAYER))

        composeRule.onAllNodes(hasTestTag(PlaybackSettingsTestTags.section(PlaybackSection.BUFFER_NETWORK)))
            .assertCountEquals(0)
        assertTrue(
            composeRule.onAllNodes(hasTestTag(PlaybackSettingsTestTags.section(PlaybackSection.ENGINE)))
                .fetchSemanticsNodes().size == 1
        )
    }

    private fun setSections(page: PlaybackPage, settings: PlayerSettings = PlayerSettings()) {
        composeRule.setContent {
            NuvioTheme {
                Box(modifier = Modifier.requiredHeight(6000.dp)) {
                    PlaybackSettingsSections(
                        page = page,
                        playerSettings = settings,
                        p2p = P2pSettingsUi(),
                        transparentLetterbox = false,
                        zeroDoviLevel5 = false,
                        releaseDecoderOnBackground = false,
                        onUpdate = {},
                        onOpenDialog = {},
                        onMemorySettingChanged = {},
                        onClearTorrentCache = {}
                    )
                }
            }
        }
    }

    private fun expand(section: PlaybackSection) = toggle(section, R.string.layout_closed)

    private fun collapse(section: PlaybackSection) = toggle(section, R.string.layout_open)

    private fun toggle(section: PlaybackSection, currentState: Int) {
        composeRule.onNode(
            hasClickAction() and
                hasText(context.getString(section.title)) and
                hasText(context.getString(currentState)) and
                hasAnyAncestor(hasTestTag(PlaybackSettingsTestTags.section(section)))
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun assertRowCount(titleRes: Int, section: PlaybackSection, expected: Int) {
        composeRule.onAllNodes(
            hasText(context.getString(titleRes)) and
                hasAnyAncestor(hasTestTag(PlaybackSettingsTestTags.section(section)))
        ).assertCountEquals(expected)
    }
}
