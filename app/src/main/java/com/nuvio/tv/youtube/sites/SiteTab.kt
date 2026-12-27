package com.nuvio.tv.youtube.sites

import android.icu.text.CompactDecimalFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewModelScope
import com.liskovsoft.youtubeapi.service.data.YouTubeMediaItem
import com.nuvio.tv.R
import com.nuvio.tv.core.today.TodayHttp
import com.nuvio.tv.livetv.record.RecordingResume
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.youtube.YouTubeViewModel
import com.nuvio.tv.youtube.YouTubeViewModel.Feed
import com.nuvio.tv.youtube.YtItem
import com.nuvio.tv.youtube.YtKind
import com.nuvio.tv.youtube.YtRow
import com.nuvio.tv.youtube.load
import com.nuvio.tv.youtube.pushPage
import com.nuvio.tv.youtube.text
import com.nuvio.tv.youtube.uniqueKey
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/*
 * The tabs of the other video sites (VideoSite): the feed's own rows and cards, filled from the site. Dailymotion and
 * Kick play in their own web players (SitePlayerScreen), the Internet Archive's files in Nuvio's.
 */

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface SitesEntryPoint {
    fun http(): TodayHttp
}

private val YouTubeViewModel.http: TodayHttp
    get() = EntryPointAccessors.fromApplication(context.applicationContext, SitesEntryPoint::class.java).http()

private val DAILYMOTION_ROWS = listOf(
    R.string.video_trending to null,
    R.string.nutube_tab_news to "news",
    R.string.nutube_tab_sports to "sport",
    R.string.nutube_tab_music to "music",
    R.string.nutube_tab_gaming to "videogames",
    R.string.video_short_films to "shortfilms",
    R.string.video_tv to "tv",
    R.string.video_technology to "tech",
    R.string.video_travel to "travel"
)

private val ARCHIVE_ROWS = listOf(
    R.string.video_archive_films to "feature_films",
    R.string.video_archive_tv to "classic_tv",
    R.string.video_archive_cartoons to "classic_cartoons",
    R.string.video_archive_silent to "silent_films",
    R.string.video_short_films to "short_films",
    R.string.video_archive_prelinger to "prelinger"
)

/** The page of [site]'s tab. Off the main thread. */
internal fun YouTubeViewModel.siteFeed(site: VideoSite): Feed = runBlocking {
    when (site) {
        VideoSite.DAILYMOTION -> Dailymotion(http).let { from -> rows(DAILYMOTION_ROWS) { from.trending(it).map(::card) } }
        VideoSite.ARCHIVE -> InternetArchive(http).let { from -> rows(ARCHIVE_ROWS) { from.popular(it).map(::card) } }
        VideoSite.KICK -> KickChannels.all(context).map(::kickCard).let {
            if (it.isEmpty()) Feed.Nothing else Feed.Rows(listOf(YtRow(text(R.string.video_kick_channels), it)))
        }
    }
}

/** A row that fails or has nothing is left out; all of them failing throws. */
private suspend fun <T> YouTubeViewModel.rows(rows: List<Pair<Int, T>>, find: suspend (T) -> List<YtItem>): Feed = coroutineScope {
    val answers = rows.map { (title, what) -> async { title to runCatching { find(what) } } }.awaitAll()
    if (answers.all { it.second.isFailure }) answers.first().second.getOrThrow()
    Feed.Rows(answers.mapNotNull { (title, items) -> items.getOrNull()?.takeIf { it.isNotEmpty() }?.let { YtRow(text(title), it) } })
}

/** Searches [site] for [words], from its own tab. */
internal fun YouTubeViewModel.searchSite(site: VideoSite, words: String) = openCardsPage(text(R.string.nutube_results_for, words), returnKey = null) {
    when (site) {
        VideoSite.DAILYMOTION -> Dailymotion(http).search(words).map(::card)
        VideoSite.ARCHIVE -> InternetArchive(http).search(words).map(::card)
        VideoSite.KICK -> listOfNotNull(KickChannels.nameIn(words)?.let(::kickCard))
    }
}

/** A card of a site was picked: it plays ([onOpen]), or an Archive item with several videos opens as a page of them. */
internal fun YouTubeViewModel.openSite(item: YtItem, onOpen: (YtItem) -> Unit) {
    val ref = item.site ?: return
    if (item.kind == YtKind.SITE_VIDEO) {
        if (ref.site == VideoSite.KICK) KickChannels.opened(context, ref.id)
        refocusKey.value = item.uniqueKey() // back onto the card after the player
        onOpen(item)
        return
    }
    if (_resolving.value == ref.key) return
    _error.value = null
    _resolving.value = ref.key
    viewModelScope.launch {
        val found = withContext(Dispatchers.IO) { runCatching { InternetArchive(http).files(ref.id).map { fileCard(item, it) } } }
        if (_resolving.value != ref.key) return@launch // another card was picked meanwhile
        _resolving.value = null
        val videos = found.getOrNull()
        when {
            videos.isNullOrEmpty() -> _error.value = text(if (videos == null) R.string.today_failed else R.string.video_nothing_plays)
            videos.size == 1 -> openSite(videos.single().copy(title = item.title), onOpen).also { refocusKey.value = item.uniqueKey() }
            else -> openCardsPage(item.title, item.uniqueKey()) { videos }
        }
    }
}

/** A page of cards on top of the one being shown; Back returns to [returnKey]'s card. */
internal fun YouTubeViewModel.openCardsPage(title: String, returnKey: String?, find: suspend () -> List<YtItem>) {
    _error.value = null
    pendingReturnKey = returnKey
    pushPage()
    _state.update {
        it.copy(loading = true, error = null, rows = emptyList(), grid = emptyList(), canLoadMore = false, subTitle = title)
    }
    load(title) { Feed.Cards(runBlocking { find() }) }
}

private fun siteCard(ref: SiteRef, title: String, author: String? = null, thumbnail: String? = null, kind: YtKind = YtKind.SITE_VIDEO) = YtItem(
    kind = kind,
    videoId = null,
    title = title,
    author = author,
    thumbnail = thumbnail,
    badge = null,
    isLive = false,
    channelId = null,
    percentWatched = 0,
    site = ref,
    source = YouTubeMediaItem.fromIds(null, null)
)

/** A card for the Kick channel [name]; whether it is live now isn't known, so the card doesn't say. */
internal fun kickCard(name: String) = siteCard(SiteRef(VideoSite.KICK, name), name, author = VideoSite.KICK.label)

private fun YouTubeViewModel.card(video: DailymotionVideo): YtItem = siteCard(SiteRef(VideoSite.DAILYMOTION, video.id), video.title, video.owner, video.picture).copy(
    meta = if (video.views > 0) {
        val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
        text(R.string.video_views, CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT).format(video.views.toLong()))
    } else null,
    badge = clockLength(video.seconds),
    isLive = video.live
)

private fun card(item: ArchiveItem): YtItem =
    siteCard(SiteRef(VideoSite.ARCHIVE, item.id), item.title, item.maker, InternetArchive.picture(item.id), YtKind.SITE_PAGE).copy(meta = item.year)

private fun fileCard(item: YtItem, file: ArchiveFile): YtItem = item.copy(
    kind = YtKind.SITE_VIDEO, title = file.title, badge = clockLength(file.seconds), site = item.site?.copy(file = file.name)
)

/** The player for a site's video: the site's own web page, or Nuvio's player for a file of the Internet Archive. */
internal fun sitePlayerRoute(item: YtItem, ref: SiteRef): String {
    val file = ref.file ?: return Screen.SitePlayer.createRoute(ref.site.key, ref.id, item.title)
    return Screen.Player.createRoute(
        streamUrl = InternetArchive.address(ref.id, file),
        title = item.title,
        // As a recording: it keeps its place, and stays out of Continue Watching and what you track.
        contentId = RecordingResume.contentIdFor(ref.key),
        contentType = RecordingResume.CONTENT_TYPE,
        contentName = item.title,
        poster = item.thumbnail,
        addonName = ref.site.label
    )
}

/** Hold OK on a site's card. */
@Composable
internal fun SiteCardMenu(item: YtItem, ref: SiteRef, onOpen: () -> Unit, onForget: () -> Unit, onClose: () -> Unit) {
    NuvioMenuDialog(title = item.title, onDismiss = onClose) {
        NuvioMenuRow(stringResource(if (item.plays) R.string.mui_watch else R.string.app_action_open), onClick = { onClose(); onOpen() })
        if (ref.site == VideoSite.KICK) NuvioMenuRow(stringResource(R.string.video_kick_remove), onClick = { onClose(); onForget() })
    }
}
