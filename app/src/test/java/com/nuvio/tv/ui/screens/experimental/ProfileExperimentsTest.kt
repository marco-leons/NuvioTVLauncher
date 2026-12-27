package com.nuvio.tv.ui.screens.experimental

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.core.apps.AppPin
import com.nuvio.tv.core.badges.BADGES
import com.nuvio.tv.core.badges.Badge
import com.nuvio.tv.core.badges.BadgeFinder
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyBallot
import com.nuvio.tv.core.party.PartyMedia
import com.nuvio.tv.core.party.PartyMember
import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.ratinglimit.RatingLimit
import com.nuvio.tv.core.ratinglimit.RatingLimitGate
import com.nuvio.tv.core.ratinglimit.ratingLimitGate
import com.nuvio.tv.core.ratinglimit.ratingLimitGateOrNull
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.screens.party.PartyVoteDialog
import com.nuvio.tv.ui.screens.party.PartyVoteViewModel
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.savePicture
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.SettingsTheme
import dagger.hilt.android.EntryPointAccessors
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfileExperimentsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @After
    fun tearDown() {
        BADGES.set(context, false)
        unmockkAll()
    }

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(10) { Thread.sleep(5); Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun show(content: @Composable () -> Unit) {
        asTelevision()
        compose.setContent { NuvioTheme { SettingsTheme { content() } } }
        settle()
    }

    /** Draws the page or menu that shows, with everything on it highlighted in turn. */
    private fun look(name: String) {
        compose.savePicture(name)
        compose.assertNothingCutOff { settle() }
    }

    private fun press(text: String) {
        compose.onNode(hasClickAction() and hasText(text, substring = true)).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun showSettings(gate: RatingLimitGate, badges: List<Badge> = emptyList()) {
        val names = listOf("Sam", "The Children of the House")
        val entry = mockk<ProfilesExperimentsEntryPoint> {
            every { profileManager() } returns mockk<ProfileManager> {
                every { profiles } returns MutableStateFlow(names.mapIndexed { i, name -> UserProfile(i + 1, name, "#FFFFFF") })
            }
            every { badgeFinder() } returns mockk<BadgeFinder> { coEvery { find() } returns badges }
        }
        mockkStatic(EntryPointAccessors::class)
        every { EntryPointAccessors.fromApplication(any(), ProfilesExperimentsEntryPoint::class.java) } returns entry
        mockkStatic(::ratingLimitGateOrNull, ::ratingLimitGate)
        every { ratingLimitGateOrNull(any()) } returns gate
        every { ratingLimitGate(any()) } returns gate
        show { ExperimentalSettingsScreen(listOf(PROFILE_EXPERIMENTS)) }
    }

    @Test
    fun `a profile gets its age limit after the PIN`() {
        mockkObject(AppPin)
        coEvery { AppPin.awaitSet(any()) } returns true
        coEvery { AppPin.matches(any(), any()) } answers { secondArg<String>() == "1234" }
        val gate = RatingLimitGate(context, mockk(), mockk(), mockk { every { activeProfileId } returns MutableStateFlow(1) })
        showSettings(gate)
        look("profile-experiments")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Age Limits"))
        press("Age Limits")
        compose.onNode(hasSetTextAction()).performTextInput("1234")
        press("Unlock")
        look("age-limits-profiles")
        press("The Children of the House")
        look("age-limits-choices")
        press(RatingLimit.PG.label)
        assertEquals(RatingLimit.PG, gate.limitFor(2))
        assertEquals(null, gate.limitFor(1))
        look("age-limits-set")
        gate.forgetAll()
    }

    @Test
    fun `My Badges lists what was finished`() {
        BADGES.set(context, true)
        showSettings(mockk(relaxed = true) { every { limits } returns MutableStateFlow(emptyMap()) }, listOf(Badge("films:1", "The Films", 3), Badge("tv:1", "The Show")))
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("My Badges"))
        press("My Badges")
        look("my-badges")
        compose.onNode(hasText("All 3 films watched", substring = true)).assertExists()
    }

    @Test
    fun `picks are voted on, and the host plays the winner`() {
        fun film(id: String, title: String) = PartyMedia(type = "movie", metaId = id, metaType = "movie", videoId = id, title = title)
        val long = film("tt2", "A Film with a Name That Goes On for Quite a While Longer")
        val ballots = MutableStateFlow(mapOf("a" to PartyBallot("a", film("tt1", "One")), "b" to PartyBallot("b", long)))
        val repository = mockk<PartyRepository>(relaxed = true) { every { this@mockk.ballots } returns ballots }
        every { repository.vote(any()) } answers { ballots.value += "a" to ballots.value.getValue("a").copy(vote = firstArg()) }
        val titles = (1..12).map { i ->
            mockk<LibraryEntry>(relaxed = true) { every { id } returns "tt$i"; every { type } returns "movie"; every { name } returns "Saved title $i"; every { listedAt } returns i.toLong() }
        }
        val viewModel = PartyVoteViewModel(mockk { every { libraryItems } returns flowOf(titles) }, mockk(), mockk())
        val party = ActiveParty(
            id = "p", code = "ABC123", memberId = "a", hostMemberId = "a", members = listOf(PartyMember("a", "Sam"), PartyMember("b", "Robin")),
            presence = emptyMap(), media = film("tt0", "Now"), maxMembers = 8, connected = true
        )
        val played = mutableListOf<PartyMedia>()
        show { PartyVoteDialog(repository, party, onWatch = { played += it }, onDismiss = {}, viewModel = viewModel) }
        look("party-vote")
        press("Change My Pick")
        look("party-vote-pick")
        press("Saved title 12")
        verify { repository.pick(match { it.metaId == "tt12" }) }
        press("A Film with")
        press("Play the Winner")
        assertEquals(listOf(long), played)
        verify { repository.publishMedia(long, 0L) }
    }
}
