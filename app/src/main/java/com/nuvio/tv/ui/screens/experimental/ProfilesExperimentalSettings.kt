package com.nuvio.tv.ui.screens.experimental

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.badges.BADGES
import com.nuvio.tv.core.badges.Badge
import com.nuvio.tv.core.badges.BadgeFinder
import com.nuvio.tv.core.party.PARTY_VOTE
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.ratinglimit.ratingLimitGateOrNull
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.profile.AgeLimitsDialog
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface ProfilesExperimentsEntryPoint {
    fun profileManager(): ProfileManager
    fun badgeFinder(): BadgeFinder
}

/** Experimental › Settings: what is new for profiles and Watch Party. */
val PROFILE_EXPERIMENTS = ExperimentalSection(R.string.experimental_section_profiles, listOf(PARTY_VOTE, BADGES)) {
    MyBadgesRow()
    AgeLimitsRow()
}

@Composable
private fun AgeLimitsRow() {
    val context = LocalContext.current
    val gate = remember { ratingLimitGateOrNull(context) } ?: return
    val profiles by remember { entryPoint(context).profileManager().profiles }.collectAsState()
    val limits by remember { gate.also { it.activeLimit() }.limits }.collectAsState()
    var open by remember { mutableStateOf(false) }
    val limited = profiles.filter { it.id in limits }
    SettingsActionRow(
        title = stringResource(R.string.age_limits_title),
        subtitle = stringResource(R.string.age_limits_sub),
        value = if (limited.isEmpty()) stringResource(R.string.age_limits_none) else limited.joinToString { it.name },
        onClick = { open = true }
    )
    if (open) AgeLimitsDialog(profiles, onDismiss = { open = false })
}

@Composable
private fun MyBadgesRow() {
    val context = LocalContext.current
    if (!remember { BADGES.on(context) }.collectAsState().value) return
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(title = stringResource(R.string.badges_mine), subtitle = stringResource(R.string.badges_mine_sub), onClick = { open = true })
    if (open) BadgesDialog(onDismiss = { open = false })
}

/** Every badge of the profile in use. */
@Composable
private fun BadgesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val badges by produceState<List<Badge>?>(null) { value = entryPoint(context).badgeFinder().find() }
    val found = badges
    NuvioMenuDialog(
        stringResource(R.string.badges_mine), onDismiss = onDismiss, suppressFirstKeyUp = false,
        subtitle = when {
            found == null -> stringResource(R.string.badges_loading)
            found.isEmpty() -> stringResource(R.string.badges_none)
            else -> pluralStringResource(R.plurals.badges_count, found.size, found.size)
        }
    ) {
        found.orEmpty().forEach { badge ->
            NuvioMenuRow(badge.name, onClick = onDismiss, description = badge.films?.let { stringResource(R.string.badges_films, it) } ?: stringResource(R.string.badges_show))
        }
        if (found.isNullOrEmpty()) NuvioMenuRow(stringResource(R.string.action_close), onClick = onDismiss)
    }
}

private fun entryPoint(context: android.content.Context): ProfilesExperimentsEntryPoint =
    EntryPointAccessors.fromApplication(context.applicationContext, ProfilesExperimentsEntryPoint::class.java)
