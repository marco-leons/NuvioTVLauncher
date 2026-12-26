package com.nuvio.tv.youtube.twitch

import java.io.IOException
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/** Twitch's lists: who you follow that is live, the most watched streams, and the categories. Needs no page open. */
class TwitchRepository internal constructor(private val http: TwitchHttp, private val auth: TwitchAuth) {

    /**
     * The channels [profileId] follows that are live now, most watched first. A failure means Twitch couldn't be asked,
     * not that nobody is live; it is a [TwitchSignedOutException] when the profile isn't signed in.
     */
    suspend fun followedLive(profileId: Int): Result<List<TwitchStream>> = asking {
        val found = mutableListOf<StreamReply>()
        var after: String? = null
        for (page in 0 until MAX_FOLLOWED_PAGES) {
            val reply = page<StreamReply>(profileId, "streams/followed") { account ->
                listOfNotNull("user_id" to account.userId, after?.let { "after" to it })
            }
            found += reply.data
            after = reply.pagination.cursor?.takeIf { it.isNotEmpty() && reply.data.isNotEmpty() } ?: break
        }
        found.distinctBy { it.id }.map(::stream)
    }

    /** The most watched streams, in one category when [categoryId] is given. */
    suspend fun popular(profileId: Int, categoryId: String? = null): Result<List<TwitchStream>> = asking {
        page<StreamReply>(profileId, "streams") { listOfNotNull(categoryId?.let { "game_id" to it }) }
            .data.distinctBy { it.id }.map(::stream)
    }

    /** The live channels that match [query], by name or by what they stream. */
    suspend fun search(profileId: Int, query: String): Result<List<TwitchStream>> = asking {
        // The search gives no picture of the stream and no viewers, so the streams themselves are asked for next.
        val found = page<FoundChannelReply>(profileId, "search/channels") { listOf("query" to query, "live_only" to "true") }
            .data.map { it.id }.distinct()
        if (found.isEmpty()) return@asking emptyList()
        val streams = page<StreamReply>(profileId, "streams") { found.map { "user_id" to it } }.data.associateBy { it.userId }
        found.mapNotNull(streams::get).map(::stream) // in the search's own order: the best match first
    }

    /** The most watched categories. */
    suspend fun categories(profileId: Int): Result<List<TwitchCategory>> = asking {
        page<CategoryReply>(profileId, "games/top") { emptyList() }
            .data.distinctBy { it.id }.map { TwitchCategory(it.id, it.name, sized(it.picture, 285, 380)) }
    }

    private suspend inline fun <reified T> page(
        profileId: Int,
        path: String,
        query: (TwitchAccount) -> List<Pair<String, String>>
    ): PageReply<T> {
        val account = auth.account(profileId) ?: throw TwitchSignedOutException()
        var reply = get(path, account, query(account))
        if (reply.code == 401) {
            val again = auth.account(profileId, rejected = account.accessToken) ?: throw TwitchSignedOutException()
            reply = get(path, again, query(again))
        }
        if (!reply.ok) throw IOException("Twitch didn't answer $path (${reply.code})")
        return TwitchJson.decodeFromString(reply.body)
    }

    private suspend fun get(path: String, account: TwitchAccount, query: List<Pair<String, String>>): TwitchReply {
        val url = "$API_URL/$path".toHttpUrl().newBuilder().addQueryParameter("first", "100")
        query.forEach { (name, value) -> url.addQueryParameter(name, value) }
        return http.send(
            Request.Builder().url(url.build())
                .header("Authorization", "Bearer ${account.accessToken}")
                .header("Client-Id", TwitchAuth.CLIENT_ID)
                .build()
        )
    }

    private fun stream(from: StreamReply) = TwitchStream(
        id = from.id,
        login = from.login,
        displayName = from.name.ifBlank { from.login },
        title = from.title,
        category = from.category,
        thumbnail = sized(from.thumbnail, 640, 360),
        viewers = from.viewers,
        startedAt = from.startedAt
    )

    private inline fun <T> asking(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private companion object {
        const val API_URL = "https://api.twitch.tv/helix"
        /** 100 channels a page. */
        const val MAX_FOLLOWED_PAGES = 5
        fun sized(url: String, width: Int, height: Int) = url.replace("{width}", "$width").replace("{height}", "$height")
    }
}
