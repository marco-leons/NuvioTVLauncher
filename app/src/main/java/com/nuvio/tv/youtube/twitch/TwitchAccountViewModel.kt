package com.nuvio.tv.youtube.twitch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.profile.ProfileManager
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TwitchAccountState(
    val profileId: Int = 0,
    /** False until the saved sign-in has been read. */
    val checked: Boolean = false,
    /** The Twitch name the profile is signed in with; null when signed out. */
    val login: String? = null,
    /** The code to show while a sign-in is waiting. */
    val code: TwitchCode? = null,
    /** The last try to sign in went wrong. */
    val failed: Boolean = false
)

/** The active profile's Twitch sign-in, for the Twitch tab and Settings. */
@HiltViewModel
class TwitchAccountViewModel @Inject constructor(
    private val auth: TwitchAuth,
    private val profiles: ProfileManager
) : ViewModel() {
    private val _state = MutableStateFlow(TwitchAccountState())
    val state: StateFlow<TwitchAccountState> = _state.asStateFlow()
    private var signIn: Job? = null

    init {
        @OptIn(ExperimentalCoroutinesApi::class)
        viewModelScope.launch {
            profiles.activeProfileId.flatMapLatest { id -> auth.login(id).map { id to it } }.collect { (id, login) ->
                if (id != _state.value.profileId) cancelSignIn()
                _state.update { it.copy(profileId = id, checked = true, login = login) }
            }
        }
    }

    fun startSignIn() {
        signIn?.cancel()
        val profile = profiles.activeProfileId.value
        _state.update { it.copy(code = null, failed = false) }
        signIn = viewModelScope.launch {
            val approved = try {
                val code = auth.requestCode()
                _state.update { it.copy(code = code) }
                auth.awaitApproval(profile, code)
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                false
            } catch (_: IllegalArgumentException) {
                false // an answer that can't be read
            }
            _state.update { it.copy(code = null, failed = !approved) }
        }
    }

    fun cancelSignIn() {
        signIn?.cancel()
        _state.update { it.copy(code = null, failed = false) }
    }

    fun signOut() {
        val profile = profiles.activeProfileId.value
        viewModelScope.launch { auth.signOut(profile) }
    }
}
