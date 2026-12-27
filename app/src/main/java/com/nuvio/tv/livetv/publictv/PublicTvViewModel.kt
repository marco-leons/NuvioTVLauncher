package com.nuvio.tv.livetv.publictv

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.today.TodayHttp
import com.nuvio.tv.launcher.ExperimentalSwitch
import com.nuvio.tv.ui.screens.today.Looked
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

val PUBLIC_TV = ExperimentalSwitch("video_public_tv", R.string.video_public_tv, R.string.video_public_tv_sub)
val FREE_CHANNELS = ExperimentalSwitch("video_free_channels", R.string.video_free_channels, R.string.video_free_channels_sub)

/** Either part of the Public TV page is on, so On Demand offers it. */
internal fun publicTvOn(context: Context): Boolean = PUBLIC_TV.on(context).value || FREE_CHANNELS.on(context).value

/** The page's tabs: this TV's own country first, then the others, the news and the free channels. */
internal fun publicTvTabs(public: Boolean, free: Boolean, country: String): List<String> =
    PUBLIC_CHANNELS.keys.filter { if (it == FREE_TAB) free else public }.sortedByDescending { it == country }

data class PublicTvState(
    val tabs: List<String> = emptyList(),
    val tab: String = "",
    val query: String = "",
    val live: Looked<List<PublicChannel>> = Looked(),
    /** Null where there are no programs to pick from, only live channels. */
    val programs: Looked<List<PublicProgram>>? = null
)

@HiltViewModel
class PublicTvViewModel @Inject constructor(@ApplicationContext context: Context, http: TodayHttp) : ViewModel() {
    private val check = PublicTvCheck.over(http)
    private val mediathek = MediathekView(http)
    private val tabs = publicTvTabs(PUBLIC_TV.on(context).value, FREE_CHANNELS.on(context).value, Locale.getDefault().country)
    private val _state = MutableStateFlow(PublicTvState(tabs = tabs))
    val state = _state.asStateFlow()
    private var liveJob: Job? = null
    private var programsJob: Job? = null

    init { tabs.firstOrNull()?.let(::pick) }

    fun pick(tab: String) {
        if (tab == _state.value.tab) return
        _state.update { it.copy(tab = tab, query = "") }
        again()
    }

    /** Looks again at everything on the tab that is open. */
    fun again() {
        val tab = _state.value.tab
        liveJob?.cancel()
        _state.update { it.copy(live = Looked()) }
        liveJob = viewModelScope.launch {
            val playing = check.playing(PUBLIC_CHANNELS[tab].orEmpty())
            _state.update { it.copy(live = Looked(playing)) }
        }
        lookUpPrograms(wait = 0)
    }

    fun search(query: String) {
        _state.update { it.copy(query = query) }
        lookUpPrograms(TYPING_MS)
    }

    private fun lookUpPrograms(wait: Long) {
        val (tab, query) = _state.value.let { it.tab to it.query }
        programsJob?.cancel()
        if (tab !in MediathekView.CHANNELS) {
            _state.update { it.copy(programs = null) }
            return
        }
        _state.update { it.copy(programs = Looked()) }
        programsJob = viewModelScope.launch {
            delay(wait)
            val found = runCatching { mediathek.programs(tab, query) }
            ensureActive() // Something else was asked for meanwhile.
            _state.update { it.copy(programs = Looked(found.getOrNull(), found.isFailure)) }
        }
    }

    private companion object {
        const val TYPING_MS = 600L
    }
}
