package com.nuvio.tv.core.apps

import android.content.Context
import com.nuvio.tv.livetv.data.LiveTvPreferences
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface AppPinEntryPoint {
    fun liveTvPreferences(): LiveTvPreferences
}

/** The one PIN for everything locked on this TV: Live TV's Parental Controls PIN, the same in every profile. */
object AppPin {
    const val MIN_DIGITS = 4
    const val MAX_DIGITS = 8

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    @Volatile private var pin: StateFlow<String?>? = null

    private fun prefs(context: Context): LiveTvPreferences =
        EntryPointAccessors.fromApplication(context.applicationContext, AppPinEntryPoint::class.java).liveTvPreferences()

    @Synchronized
    private fun load(context: Context): StateFlow<String?> = pin
        ?: prefs(context).settings.map { it.parentalPin }.distinctUntilChanged().stateIn(scope, SharingStarted.Eagerly, null).also { pin = it }

    /** Whether there is a PIN; null until that is known (right after the app starts). */
    fun isSet(context: Context): Boolean? = load(context).value?.let(::valid)

    /** [isSet], as it changes. */
    fun flow(context: Context) = load(context).map { it?.let(::valid) }.distinctUntilChanged()

    suspend fun awaitSet(context: Context): Boolean = valid(load(context).filterNotNull().first())

    suspend fun matches(context: Context, typed: String): Boolean =
        load(context).filterNotNull().first().let { valid(it) && it == typed.trim() }

    /** Makes [typed] the PIN; false when it isn't 4 to 8 digits or there is one already. */
    suspend fun choose(context: Context, typed: String): Boolean {
        if (!valid(typed) || awaitSet(context)) return false
        prefs(context).updateSettings { if (valid(it.parentalPin)) it else it.copy(parentalPin = typed) }
        load(context).first { it != null && valid(it) }
        return true
    }

    fun valid(typed: String): Boolean = typed.length in MIN_DIGITS..MAX_DIGITS && typed.all { it.isDigit() }
}
