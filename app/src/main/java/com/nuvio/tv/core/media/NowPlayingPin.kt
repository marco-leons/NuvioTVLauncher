package com.nuvio.tv.core.media

import android.content.Context
import com.nuvio.tv.launcher.LauncherNowPlayingSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The audio pinned on the Now Playing card (its [NowPlayingInfo.key]): the one that comes back after a video. The pin
 * lasts as long as Settings says, counted from when it was set. Kept on this TV only, over a restart too.
 */
object NowPlayingPin {
    /** How long a pin can last, in hours; [UNTIL_UNPINNED] for no end. */
    val HOURS = listOf(1, 2, 4, 8, 0)
    const val UNTIL_UNPINNED = 0

    private const val PREFS = "launcher_now_playing_pin"
    private const val KEY_AUDIO = "audio"
    private const val KEY_SINCE = "since"

    /** The real time, which goes on over a restart. Replaced in tests. */
    internal var clock: () -> Long = System::currentTimeMillis
    private var loaded = false
    private var since = 0L
    private val _key = MutableStateFlow<String?>(null)
    val key: StateFlow<String?> get() = _key

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun set(context: Context, key: String?) {
        loaded = true
        since = clock()
        prefs(context).edit().putString(KEY_AUDIO, key).putLong(KEY_SINCE, since).apply()
        _key.value = key
    }

    /** The pin now, after letting go of one whose time is up. */
    fun current(context: Context): String? {
        if (!loaded) {
            loaded = true
            since = prefs(context).getLong(KEY_SINCE, 0L)
            _key.value = prefs(context).getString(KEY_AUDIO, null)
        }
        if (_key.value != null && (remainingMs(context) ?: 1L) <= 0L) set(context, null)
        return _key.value
    }

    /** Time the pin has left, or null when it has no end. */
    fun remainingMs(context: Context): Long? {
        val hours = LauncherNowPlayingSettings.pinHours(context).value
        return if (hours == UNTIL_UNPINNED) null else since + hours * 3_600_000L - clock()
    }
}
