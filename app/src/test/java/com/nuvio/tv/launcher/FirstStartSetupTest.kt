package com.nuvio.tv.launcher

import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.sync.ProfileSettingsSyncService
import com.nuvio.tv.data.local.ExperienceModeDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.domain.model.ExperienceMode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstStartSetupTest {
    private val mode = MutableStateFlow<ExperienceMode?>(null)
    private val chosen = MutableStateFlow(false)
    private val state = MutableStateFlow<AuthState>(AuthState.SignedOut)
    private val sync = mockk<ProfileSettingsSyncService>()
    private val recommended = mockk<RecommendedSetup>(relaxed = true)
    private val homeStart = mockk<com.nuvio.tv.core.homerows.HomeStartAsk>(relaxed = true)
    private val setup = FirstStartSetup(
        mockk<AuthManager> { every { authState } returns state },
        sync,
        mockk<ExperienceModeDataStore> { every { this@mockk.mode } returns this@FirstStartSetupTest.mode },
        mockk<LayoutPreferenceDataStore> { every { hasChosenLayout } returns chosen },
        recommended,
        homeStart,
        mockk { every { activeProfileId } returns MutableStateFlow(2) }
    )

    @Test fun `without an account the recommended setup is applied`() = runTest {
        assertTrue(setup.run())
        coVerifyOrder { homeStart.set(2, ask = true); recommended.apply() }
        coVerify(exactly = 0) { sync.pullCurrentProfileFromRemote() }
    }

    @Test fun `with an account its saved settings win`() = runTest {
        state.value = AuthState.FullAccount("user", "user@example.com")
        coEvery { sync.pullCurrentProfileFromRemote() } answers { mode.value = ExperienceMode.ADVANCED; Result.success(true) }
        assertFalse(setup.run())
        coVerify(exactly = 0) { recommended.apply() }
    }

    @Test fun `an account with nothing saved gets the recommended setup, after asking`() = runTest {
        state.value = AuthState.FullAccount("user", "user@example.com")
        coEvery { sync.pullCurrentProfileFromRemote() } returns Result.success(false)
        assertTrue(setup.run())
        coVerifyOrder { sync.pullCurrentProfileFromRemote(); recommended.apply() }
    }

    @Test fun `a server that doesn't answer doesn't hold the app up for good`() = runTest {
        state.value = AuthState.FullAccount("user", "user@example.com")
        coEvery { sync.pullCurrentProfileFromRemote() } returns Result.failure(java.io.IOException())
        assertTrue(setup.run())
    }

    @Test fun `someone who used the app before Essential existed keeps their setup`() = runTest {
        chosen.value = true
        assertFalse(setup.run())
        coVerify(exactly = 0) { recommended.apply() }
    }
}
