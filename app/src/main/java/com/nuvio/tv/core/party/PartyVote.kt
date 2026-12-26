package com.nuvio.tv.core.party

import com.nuvio.tv.R
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.domain.model.WatchedItem
import com.nuvio.tv.launcher.ExperimentalSwitch
import kotlin.random.Random
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Everyone in a Watch Party picks a title and votes, and the host plays the winner. */
val PARTY_VOTE = ExperimentalSwitch("party_vote", R.string.party_vote_switch, R.string.party_vote_switch_sub)

/**
 * What one member picked and voted for. Everyone only ever sends their own, so two people voting at once can't undo
 * each other. [vote] is a pick's [PartyMedia.key]; without one, a member's vote is for their own pick.
 */
@Serializable
data class PartyBallot(
    @SerialName("member_id") val memberId: String,
    val pick: PartyMedia? = null,
    val vote: String? = null,
)

/** A title to vote for, who picked it, and who voted for it. */
data class PartyCandidate(val media: PartyMedia, val pickedBy: List<String>, val votes: List<String>)

/** Every pick of the [members] still in the party, most votes first. A vote for a pick that is gone goes to the voter's own. */
fun partyCandidates(ballots: Collection<PartyBallot>, members: Set<String>): List<PartyCandidate> {
    val here = ballots.filter { it.memberId in members }.sortedBy { it.memberId }
    val picks = here.filter { it.pick != null }.groupBy { it.pick!!.key }
    val votes = here.groupBy { ballot -> ballot.vote?.takeIf { it in picks } ?: ballot.pick?.key }
    return picks.map { (key, by) -> PartyCandidate(by.first().pick!!, by.map { it.memberId }, votes[key].orEmpty().map { it.memberId }) }
        .sortedByDescending { it.votes.size }
}

/** The pick with the most votes; a tie is drawn by lot. */
fun partyWinner(candidates: List<PartyCandidate>, random: Random = Random): PartyCandidate? {
    val most = candidates.maxOfOrNull { it.votes.size } ?: return null
    return candidates.filter { it.votes.size == most }.random(random)
}

/** The episode a picked show starts at: the one being watched, else the one after the last one seen, else the first. */
fun partyEpisode(videos: List<Video>, progress: List<WatchProgress>, watched: List<WatchedItem>): Video? {
    val episodes = videos.filter { (it.season ?: 0) > 0 && it.episode != null }.sortedWith(compareBy({ it.season }, { it.episode }))
    progress.filter { it.isInProgress() }.maxByOrNull { it.lastWatched }?.let { at ->
        episodes.firstOrNull { it.season == at.season && it.episode == at.episode }?.let { return it }
    }
    val seen = watched.mapTo(HashSet()) { it.season to it.episode } + progress.filter { it.isCompleted() }.map { it.season to it.episode }
    return episodes.getOrNull(episodes.indexOfLast { (it.season to it.episode) in seen } + 1) ?: episodes.firstOrNull()
}
