package com.nuvio.tv.core.today

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.profile.ProfileScopedCredentialStore
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** The parts of the Today page. Their names are saved. */
enum class TodayPart { WEATHER, AGENDA, LISTS, TRAVEL, SHOWS, TRENDING, NEWS }

/** What a profile chose: the parts it took off the page, and its news sites. */
@Serializable
data class TodayChoices(val hidden: Set<String> = emptySet(), val sites: List<NewsSite> = emptyList()) {
    fun shows(part: TodayPart) = part.name !in hidden
}

/** For everyone at this TV: [home] and the places to go from there, each with its [drives] by [driveKey], and the stops nearby. */
@Serializable
data class TravelChoices(val home: Spot? = null, val places: List<Spot> = emptyList(), val stops: List<Spot> = emptyList(), val drives: Map<String, Drive> = emptyMap()) {
    fun drive(to: Spot): Drive? = drives[driveKey(to)]
    fun driveKey(to: Spot): String = "${home?.lat},${home?.lon}>${to.lat},${to.lon}"
}

/** A profile's private calendar address and Todoist key. */
@Serializable
data class TodayKeys(val calendar: String? = null, val todoist: String? = null)

/**
 * What was set up for the Today page. It all stays on this TV: no sync service and no shared setup reads these files, and
 * the calendar's address and the Todoist key are encrypted.
 */
@Singleton
class TodaySettings @Inject constructor(@ApplicationContext context: Context, private val profiles: dagger.Lazy<ProfileManager>) : ProfileScopedCredentialStore {
    private val prefs = context.getSharedPreferences("launcher_today", Context.MODE_PRIVATE)
    private val protected = ProtectedProfilePreferences(context, "launcher_today_keys", "launcher_today_keys_v1")
    private val json = Json { ignoreUnknownKeys = true }
    private val changes = MutableStateFlow(0)
    private val id get() = profiles.get().activeProfileId.value

    val choices: Flow<TodayChoices> get() = saved { readChoices(it) }
    val travel: Flow<TravelChoices> get() = saved { readTravel() }
    val keys: Flow<TodayKeys> get() = saved { readKeys(it) }

    private fun <T> saved(read: (Int) -> T): Flow<T> =
        combine(profiles.get().activeProfileId, changes) { id, _ -> read(id) }.flowOn(Dispatchers.IO).distinctUntilChanged()

    @Synchronized
    fun update(change: (TodayChoices) -> TodayChoices) = write(choicesOf(id), TodayChoices.serializer(), change(readChoices(id)))

    @Synchronized
    fun updateTravel(change: (TravelChoices) -> TravelChoices) {
        val new = change(readTravel())
        // Drives of places that are gone, or from another home, go too.
        write(TRAVEL, TravelChoices.serializer(), new.copy(drives = new.drives.filterKeys { key -> new.places.any { new.driveKey(it) == key } }))
    }

    /** Off the main thread: it encrypts. */
    @Synchronized
    fun updateKeys(change: (TodayKeys) -> TodayKeys) {
        val profile = id
        val new = change(readKeys(profile))
        protected.write(profile, if (new == TodayKeys()) null else json.encodeToString(TodayKeys.serializer(), new))
        changes.value++
    }

    private fun readChoices(profile: Int) = read(choicesOf(profile), TodayChoices.serializer()) ?: TodayChoices()
    private fun readTravel() = read(TRAVEL, TravelChoices.serializer()) ?: TravelChoices()
    private fun readKeys(profile: Int) = protected.read(profile)?.let { runCatching { json.decodeFromString(TodayKeys.serializer(), it) }.getOrNull() } ?: TodayKeys()

    private fun choicesOf(profile: Int) = "choices_$profile"

    private fun <T> read(key: String, kind: kotlinx.serialization.KSerializer<T>): T? =
        prefs.getString(key, null)?.let { runCatching { json.decodeFromString(kind, it) }.getOrNull() }

    private fun <T> write(key: String, kind: kotlinx.serialization.KSerializer<T>, value: T) {
        prefs.edit().putString(key, json.encodeToString(kind, value)).apply()
        changes.value++
    }

    override fun removeProfile(profileId: Int) {
        protected.write(profileId, null)
        prefs.edit().remove(choicesOf(profileId)).apply()
        changes.value++
    }

    override fun clearAllProfiles() {
        protected.clear()
        prefs.edit().clear().apply()
        changes.value++
    }

    private companion object {
        const val TRAVEL = "travel"
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface TodayModule {
    @Binds
    @IntoSet
    fun keys(settings: TodaySettings): ProfileScopedCredentialStore
}
