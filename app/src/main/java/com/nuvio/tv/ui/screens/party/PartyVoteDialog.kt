package com.nuvio.tv.ui.screens.party

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.HowToVote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.Icon
import com.nuvio.tv.R
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.party.ActiveParty
import com.nuvio.tv.core.party.PARTY_VOTE
import com.nuvio.tv.core.party.PartyCandidate
import com.nuvio.tv.core.party.PartyMedia
import com.nuvio.tv.core.party.PartyRepository
import com.nuvio.tv.core.party.partyCandidates
import com.nuvio.tv.core.party.partyEpisode
import com.nuvio.tv.core.party.partyWinner
import com.nuvio.tv.core.ratinglimit.RatedTitle
import com.nuvio.tv.core.ratinglimit.withinAgeLimit
import com.nuvio.tv.data.mediaserver.ServerItemRef
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.repository.LibraryRepository
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.livetv.ondemand.VodHomeIds
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.util.tryRequestFocus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val MAX_TITLES = 60
private const val META_WAIT_MS = 10_000L

/** The titles a member can pick from: the ones in their Library. */
@HiltViewModel
class PartyVoteViewModel @Inject constructor(
    library: LibraryRepository,
    private val metas: MetaRepository,
    private val progress: WatchProgressRepository
) : ViewModel() {
    /** Newest first. A title of this home's own server or provider can't be opened by the others, so it isn't listed. */
    val titles = library.libraryItems.map { items ->
        items.filter { !ServerItemRef.isServerId(it.id) && VodHomeIds.uidOf(it.id) == null }.sortedByDescending { it.listedAt }.take(MAX_TITLES)
    }

    fun pick(entry: LibraryEntry, party: PartyRepository) {
        viewModelScope.launch { mediaOf(entry)?.let(party::pick) }
    }

    /** What the party would open for [entry]: a film, or a show at the episode this profile is at. Pictures stay out: their links can hold a key. */
    private suspend fun mediaOf(entry: LibraryEntry): PartyMedia? {
        val media = PartyMedia(type = entry.type, metaId = entry.id, metaType = entry.type, videoId = entry.id, title = entry.name)
        if (entry.type.equals("movie", true)) return media
        val meta = metas.getCachedMeta(entry.type, entry.id) ?: withTimeoutOrNull(META_WAIT_MS) {
            (metas.getMetaFromAllAddons(entry.type, entry.id).first { it !is NetworkResult.Loading } as? NetworkResult.Success)?.data
        } ?: return null
        val episode = partyEpisode(
            meta.videos,
            progress.allProgress.first().filter { it.contentId == entry.id },
            progress.watchedItems.first().filter { it.contentId == entry.id }
        ) ?: return null
        return media.copy(videoId = episode.id, season = episode.season, episode = episode.episode, episodeTitle = episode.title)
    }
}

/** The party's row for voting on what to watch next, while that is switched on. */
@Composable
internal fun PartyVoteRow(repository: PartyRepository, party: ActiveParty, onWatch: (PartyMedia) -> Unit) {
    val context = LocalContext.current
    if (!remember { PARTY_VOTE.on(context) }.collectAsState().value) return
    var open by remember { mutableStateOf(false) }
    SettingsActionRow(
        title = stringResource(R.string.party_vote),
        subtitle = stringResource(R.string.party_vote_sub),
        onClick = { open = true },
        leadingIcon = Icons.Rounded.HowToVote
    )
    if (open) PartyVoteDialog(repository, party, onWatch = { open = false; onWatch(it) }, onDismiss = { open = false })
}

/** Every pick with its votes, your own pick, and the winner for the host to play. */
@Composable
internal fun PartyVoteDialog(
    repository: PartyRepository, party: ActiveParty, onWatch: (PartyMedia) -> Unit, onDismiss: () -> Unit, viewModel: PartyVoteViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val ballots by repository.ballots.collectAsStateWithLifecycle()
    val members = party.members.mapTo(HashSet()) { it.id }
    val candidates by produceState(emptyList<PartyCandidate>(), ballots, members) {
        value = partyCandidates(ballots.values, members).withinAgeLimit(context) { RatedTitle(it.media.metaId, it.media.metaType) }
    }
    var picking by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(picking) { focus.tryRequestFocus() }
    if (picking) {
        val titles by viewModel.titles.collectAsStateWithLifecycle(null)
        LaunchedEffect(titles.isNullOrEmpty()) { focus.tryRequestFocus() }
        NuvioMenuDialog(
            stringResource(R.string.party_vote_pick), onDismiss = { picking = false },
            subtitle = stringResource(if (titles?.isEmpty() == true) R.string.party_vote_no_titles else R.string.party_vote_pick_sub), suppressFirstKeyUp = false
        ) {
            titles.orEmpty().forEachIndexed { i, entry ->
                NuvioMenuRow(entry.name, onClick = { viewModel.pick(entry, repository); picking = false }, modifier = if (i == 0) Modifier.focusRequester(focus) else Modifier)
            }
            if (titles.isNullOrEmpty()) NuvioMenuRow(stringResource(R.string.player_go_back), onClick = { picking = false }, modifier = Modifier.focusRequester(focus))
        }
        return
    }
    val mine = ballots[party.memberId]
    NuvioMenuDialog(
        stringResource(R.string.party_vote), onDismiss = onDismiss,
        subtitle = stringResource(if (candidates.isEmpty()) R.string.party_vote_empty else R.string.party_vote_how), suppressFirstKeyUp = false
    ) {
        NuvioMenuRow(
            stringResource(if (mine?.pick == null) R.string.party_vote_add else R.string.party_vote_change), onClick = { picking = true },
            modifier = Modifier.focusRequester(focus)
        )
        candidates.forEach { candidate ->
            val names = candidate.pickedBy.mapNotNull { party.member(it)?.displayName }.joinToString()
            NuvioMenuRow(
                candidate.media.displayTitle(), onClick = { repository.vote(candidate.media.key) },
                value = pluralStringResource(R.plurals.party_vote_count, candidate.votes.size, candidate.votes.size),
                description = stringResource(R.string.party_vote_by, names),
                leading = if (party.memberId in candidate.votes) {
                    { Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.party_vote_yours)) }
                } else null
            )
        }
        if (party.isHost && candidates.isNotEmpty()) NuvioMenuRow(
            stringResource(R.string.party_vote_play), description = stringResource(R.string.party_vote_play_sub),
            onClick = {
                partyWinner(candidates)?.media?.let { winner ->
                    repository.publishMedia(winner, positionMs = 0L)
                    onWatch(winner)
                }
            }
        )
    }
}
