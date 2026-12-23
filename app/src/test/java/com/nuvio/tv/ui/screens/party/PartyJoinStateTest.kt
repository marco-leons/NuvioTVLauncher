package com.nuvio.tv.ui.screens.party

import androidx.compose.runtime.BroadcastFrameClock
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PartyError
import com.nuvio.tv.core.party.PartyMedia
import com.nuvio.tv.core.party.PartyMemberStatus
import com.nuvio.tv.core.party.PartyPresence
import com.nuvio.tv.core.party.PartyPreview
import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.core.party.PartyUiState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyJoinStateTest {
    private val media = PartyMedia(type = "movie", metaId = "tt1", metaType = "movie", title = "Film")
    private val party = ActiveParty(
        id = "p", code = CODE, memberId = "me", hostMemberId = "host", members = emptyList(),
        presence = emptyMap(), media = media, maxMembers = 3, connected = true,
    )
    private val state = MutableStateFlow(PartyUiState())
    private val repository = mockk<PartyRepository> {
        every { this@mockk.state } returns this@PartyJoinStateTest.state
        coEvery { preview(any()) } returns PartyPreview(media = media, members = 1, maxMembers = 3)
        coEvery { join(any()) } answers { this@PartyJoinStateTest.state.value = PartyUiState(party); null }
    }
    private val joined = mutableListOf<ActiveParty>()
    private val join = PartyJoinState(repository, CoroutineScope(Dispatchers.Unconfined + BroadcastFrameClock()), "") { joined += it }

    private fun type(code: String) = code.forEach { join.changeCode(join.code + it) }

    @Test
    fun `the party is looked up only once the code is complete, and OK joins it`() {
        type(CODE.dropLast(1))
        assertFalse(join.canSubmit)
        assertNull(join.preview)
        join.submit()
        coVerify(exactly = 0) { repository.join(any()) }
        type(CODE.takeLast(1))
        assertEquals(media, join.preview?.media)
        assertTrue(join.canSubmit)
        join.submit()
        assertEquals(listOf(party), joined)
    }

    @Test
    fun `changing the code drops the party that was found`() {
        type(CODE)
        join.changeCode(join.code.dropLast(1))
        assertNull(join.preview)
        assertFalse(join.canSubmit)
    }

    @Test
    fun `a full party says so and nothing is joined while this profile can't`() {
        coEvery { repository.preview(any()) } returns PartyPreview(media = media, members = 3, maxMembers = 3)
        type(CODE)
        assertEquals(PartyError.Full, join.error)
        join.blockedError = PartyError.SignInRequired
        join.submit()
        coVerify(exactly = 0) { repository.join(any()) }
    }

    @Test
    fun `a player with the party's title counts as watching here, one with another title doesn't`() {
        fun watching(key: String?) = party.copy(presence = mapOf("me" to PartyPresence("me", PartyMemberStatus.Browsing, key))).isWatchingHere
        assertFalse(party.isWatchingHere)
        assertTrue(watching(media.key))
        assertFalse(watching("movie|tt2||"))
        assertFalse(watching(null))
    }

    private companion object { const val CODE = "ABC234" }
}
