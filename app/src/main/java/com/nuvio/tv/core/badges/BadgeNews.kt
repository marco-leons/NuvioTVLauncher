package com.nuvio.tv.core.badges

import android.content.Context
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.nuvio.tv.R
import com.nuvio.tv.core.player.PlayerSessionTracker
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.domain.repository.WatchProgressRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SETTLE_MS = 8_000L
private const val PREFS = "badges_earned"

/** Says it when the profile in use earns a badge. The badges it had before Badges was switched on are only noted. */
@Singleton
class BadgeNews @Inject constructor(
    @ApplicationContext private val context: Context,
    private val finder: BadgeFinder,
    private val profiles: ProfileManager,
    private val progress: WatchProgressRepository
) {
    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    /** Looks once what was watched has settled and the player is closed. */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private suspend fun watch() {
        profiles.activeProfileId.flatMapLatest { profile -> progress.watchedItems.map { profile to it } }.debounce(SETTLE_MS).collectLatest { (profile, watched) ->
            if (watched.isEmpty()) return@collectLatest
            PlayerSessionTracker.isSessionOpen.first { !it }
            val found = finder.find(watched)
            if (profiles.activeProfileId.value != profile) return@collectLatest
            val key = "p$profile"
            val known = withContext(Dispatchers.IO) { prefs.getStringSet(key, null) }
            val new = found.filter { known != null && it.id !in known }
            prefs.edit().putStringSet(key, known.orEmpty() + found.map { it.id }).apply()
            if (new.isNotEmpty()) withContext(Dispatchers.Main) { Toast.makeText(context, textOf(new), Toast.LENGTH_LONG).show() }
        }
    }

    private fun textOf(new: List<Badge>): String = context.withAppLocale().run {
        new.singleOrNull()?.let { getString(R.string.badges_earned, it.name) } ?: resources.getQuantityString(R.plurals.badges_earned_many, new.size, new.size)
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    internal interface NewsEntryPoint { fun badgeNews(): BadgeNews }

    companion object {
        /** Called when the launcher starts. Nothing is read or looked up while Badges is off. */
        fun start(activity: ComponentActivity) {
            activity.lifecycleScope.launch(Dispatchers.Default) {
                BADGES.on(activity).collectLatest { on ->
                    if (on) EntryPointAccessors.fromApplication(activity.applicationContext, NewsEntryPoint::class.java).badgeNews().watch()
                }
            }
        }

        /** The profile was removed: the next one with its number starts without its badges. */
        fun forget(context: Context, profileId: Int) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("p$profileId").apply()
    }
}
