package com.nuvio.tv.ui.navigation

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.ratinglimit.RatedTitle
import com.nuvio.tv.core.ratinglimit.RatingLimitGate
import com.nuvio.tv.core.ratinglimit.ratingLimitGateOrNull
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.livetv.ondemand.OnDemandRepository
import com.nuvio.tv.livetv.ondemand.VodHomeIds
import com.nuvio.tv.livetv.ondemand.vodRating
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioMenuWidth
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.tryRequestFocus
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val META_WAIT_MS = 8_000L

/** nuTube's videos, which play on the same page as films, have no ratings. */
internal const val NUTUBE_TYPE = "youtube"

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface AgeLimitEntryPoint {
    fun metaRepository(): MetaRepository
    fun onDemandRepository(): OnDemandRepository
}

/**
 * Whether the profile in use may open the title [id], from wherever its page was opened. While that is looked up, and
 * when it may not, this draws what shows instead of the page. Always true without an age limit.
 */
@Composable
internal fun ageLimitAllows(id: String?, type: String?, onBack: () -> Unit): Boolean {
    val context = LocalContext.current
    val gate = remember(context) { ratingLimitGateOrNull(context) } ?: return true
    val limit = remember(gate) { gate.activeLimitFlow() }.collectAsState(remember(gate) { gate.activeLimit() }).value
    if (limit == null || type == NUTUBE_TYPE) return true
    return key(limit, id, type) {
        val allowed by produceState<Boolean?>(null) { value = !id.isNullOrBlank() && limit.allows(gate.rankOf(context, id, type.orEmpty())) }
        when (allowed) {
            true -> true
            false -> { AgeLimitPage(onBack); false }
            null -> { Box(Modifier.fillMaxSize().pageBackground()); false }
        }
    }
}

/** The rating of a title a page was opened with only the id of: what the lists found, else its own page is read for more. */
private suspend fun RatingLimitGate.rankOf(context: Context, id: String, type: String): Int? {
    rating(id, type).rank?.let { return it }
    val app = EntryPointAccessors.fromApplication(context.applicationContext, AgeLimitEntryPoint::class.java)
    if (VodHomeIds.uidOf(id) != null) return vodRating(id, app.onDemandRepository())
    val meta = app.metaRepository().getCachedMeta(type, id) ?: withTimeoutOrNull(META_WAIT_MS) {
        (app.metaRepository().getMetaFromAllAddons(type, id).first { it !is NetworkResult.Loading } as? NetworkResult.Success)?.data
    } ?: return null
    return rating(RatedTitle(id, type, meta.imdbId, meta.ageRating)).rank
}

@Composable
private fun AgeLimitPage(onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.tryRequestFocus() }
    Box(Modifier.fillMaxSize().pageBackground(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(NuvioMenuWidth),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(stringResource(R.string.age_limits_blocked), style = MaterialTheme.typography.headlineLarge, color = NuvioTheme.colors.TextPrimary, textAlign = TextAlign.Center)
            Text(stringResource(R.string.age_limits_blocked_sub), style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary, textAlign = TextAlign.Center)
            NuvioMenuRow(stringResource(R.string.player_go_back), onClick = onBack, modifier = Modifier.focusRequester(focus))
        }
    }
}
