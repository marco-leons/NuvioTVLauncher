package com.nuvio.tv.youtube.twitch

import android.content.Context
import android.icu.text.CompactDecimalFormat
import androidx.lifecycle.viewModelScope
import com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.youtube.YouTubeViewModel.Feed
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.YtKind
import com.nuvio.tv.youtube.YtRow
import com.nuvio.tv.youtube.YtTab
import com.nuvio.tv.youtube.load
import com.nuvio.tv.youtube.pushPage
import com.nuvio.tv.youtube.search
import com.nuvio.tv.youtube.selectTab
import com.nuvio.tv.youtube.text
import com.nuvio.tv.youtube.uniqueKey
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/*
 * nuTube's Twitch tab: the feed's own rows and cards, filled from Twitch. A live channel opens Twitch's player
 * (TwitchPlayerScreen), a category opens a page of its streams.
 */

/** Who is live changes by the minute, so this tab's page is kept for a much shorter time than YouTube's. */
internal const val TWITCH_MAX_AGE_MS = 2 * 60 * 1000L

/** How often a stream's picture is fetched again: Twitch keeps one address for it and draws a new picture there. */
private const val PICTURE_AGE_MS = 5 * 60 * 1000L

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface TwitchEntryPoint {
    fun twitchRepository(): TwitchRepository
    fun twitchAuth(): TwitchAuth
    fun profileManager(): ProfileManager
}

private val YouTubeViewModel.twitch: TwitchEntryPoint
    get() = EntryPointAccessors.fromApplication(context.applicationContext, TwitchEntryPoint::class.java)

/** The tab's page. Signed out it is empty, and the page offers to sign in ([TwitchSignIn]). Off the main thread. */
internal fun YouTubeViewModel.twitchFeed(): Feed = runBlocking {
    val profile = twitch.profileManager().activeProfileId.value
    val login = twitch.twitchAuth().login(profile).first()
    twitchLoadedFor = profile to login
    if (login == null) Feed.Nothing else Feed.Rows(twitchRows(profile))
}

/** Your live channels, the most watched streams and the categories. One that fails is left out; all three failing throws. */
private suspend fun YouTubeViewModel.twitchRows(profile: Int): List<YtRow> = coroutineScope {
    val repository = twitch.twitchRepository()
    val followed = async { repository.followedLive(profile).map { it.map(::card) } }
    val popular = async { repository.popular(profile).map { it.map(::card) } }
    val categories = async { repository.categories(profile).map { it.map(::card) } }
    val answers = listOf(
        R.string.nutube_twitch_followed to followed.await(),
        R.string.nutube_twitch_popular to popular.await(),
        R.string.nutube_twitch_categories to categories.await()
    )
    if (answers.all { it.second.isFailure }) answers.first().second.getOrThrow()
    answers.mapNotNull { (title, items) ->
        items.getOrNull()?.takeIf { it.isNotEmpty() }?.let { YtRow(text(title), it) }
    }
}

/** Brings the tab on screen up to date without the spinner, when it is a few minutes old. */
internal fun YouTubeViewModel.refreshTwitch() {
    val profile = twitchLoadedFor?.first ?: return
    if (android.os.SystemClock.elapsedRealtime() - lastFeedLoadedAt < TWITCH_MAX_AGE_MS) return
    if (_state.value.rows.isEmpty()) {
        selectTab(YtTab.TWITCH)
        return
    }
    viewModelScope.launch {
        val rows = withContext(Dispatchers.IO) { runCatching { twitchRows(profile) }.getOrNull() } ?: return@launch
        // Moved on meanwhile: leave the new page alone.
        val now = _state.value
        if (now.tab != YtTab.TWITCH || now.subTitle != null || now.loading || twitchLoadedFor?.first != profile) return@launch
        _state.update { it.copy(rows = rows) }
        lastFeedLoadedAt = android.os.SystemClock.elapsedRealtime()
    }
}

/** The profile now signed in to Twitch as [login] (null: signed out): what was loaded for another account goes. */
internal fun YouTubeViewModel.twitchAccountIs(profile: Int, login: String?) {
    val loadedFor = twitchLoadedFor ?: return
    if (loadedFor == profile to login) return
    twitchLoadedFor = null
    tabCache.remove(YtTab.TWITCH)
    if (_state.value.tab == YtTab.TWITCH) selectTab(YtTab.TWITCH)
}

/** A Twitch card was picked: a stream plays ([onOpen]), a category opens its streams. */
internal fun YouTubeViewModel.openTwitch(item: YtItem, onOpen: (YtItem) -> Unit) {
    val id = item.twitchId ?: return
    if (item.kind == YtKind.TWITCH_CATEGORY) {
        openTwitchPage(item.title, item.uniqueKey()) { popular(it, categoryId = id) }
        return
    }
    refocusKey.value = item.uniqueKey() // back onto the card after the player
    onOpen(item)
}

/** The search box: Twitch's live channels from the Twitch tab, YouTube from everywhere else. */
internal fun YouTubeViewModel.searchHere(query: String) {
    val page = _state.value
    val words = query.trim()
    if (page.tab != YtTab.TWITCH || page.search != null || words.isEmpty()) search(query)
    else openTwitchPage(text(R.string.nutube_results_for, words), returnKey = null) { search(it, words) }
}

/** A page of streams on top of the one being shown; Back returns to [returnKey]'s card. */
private fun YouTubeViewModel.openTwitchPage(
    title: String,
    returnKey: String?,
    find: suspend TwitchRepository.(profile: Int) -> Result<List<TwitchStream>>
) {
    _error.value = null
    pendingReturnKey = returnKey
    pushPage()
    _state.update {
        it.copy(loading = true, error = null, rows = emptyList(), grid = emptyList(), canLoadMore = false, subTitle = title)
    }
    load(title) {
        Feed.Cards(runBlocking {
            twitch.twitchRepository().find(twitch.profileManager().activeProfileId.value).getOrThrow().map(::card)
        })
    }
}

/** A live channel known only by its login (a link). */
internal fun twitchCard(login: String, name: String = login) = YtItem(
    kind = YtKind.TWITCH_LIVE,
    videoId = null,
    title = name,
    author = name,
    thumbnail = null,
    badge = null,
    isLive = true,
    channelId = null,
    percentWatched = 0,
    twitchId = login,
    source = YouTubeMediaItem.fromIds(null, null)
)

private fun YouTubeViewModel.card(stream: TwitchStream): YtItem = twitchCard(stream.login, stream.displayName).copy(
    title = stream.title.trim().ifBlank { stream.displayName },
    meta = listOf(stream.category, viewersText(context, stream.viewers)).filter { it.isNotBlank() }.joinToString(" · "),
    thumbnail = "${stream.thumbnail}?t=${System.currentTimeMillis() / PICTURE_AGE_MS}"
)

private fun card(category: TwitchCategory): YtItem = twitchCard(category.id, category.name).copy(
    kind = YtKind.TWITCH_CATEGORY,
    author = null,
    thumbnail = category.picture,
    isLive = false
)

/** "12K viewers", in the app's language. */
private fun YouTubeViewModel.viewersText(context: Context, viewers: Int): String {
    val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
    val count = CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT).format(viewers.toLong())
    return text(R.string.nutube_twitch_viewers, count)
}
