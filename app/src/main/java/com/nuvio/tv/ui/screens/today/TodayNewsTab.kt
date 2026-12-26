package com.nuvio.tv.ui.screens.today

import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.today.Comment
import com.nuvio.tv.core.today.Headline
import com.nuvio.tv.mobile.keyHintsShown
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioRowCard
import com.nuvio.tv.ui.components.NuvioSubTab
import com.nuvio.tv.ui.components.OpenLinkButton
import com.nuvio.tv.ui.components.TabLine
import com.nuvio.tv.ui.components.TrailerPlayer
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.components.skinShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The newest stories of the picked sites, all together or one site at a time. */
@Composable
internal fun NewsTab(state: TodayState, onPick: () -> Unit, onOpen: (Headline) -> Unit, onAgain: () -> Unit) {
    val sites = state.choices.sites
    if (sites.isEmpty()) return NuvioMessage(
        stringResource(R.string.today_news_empty), stringResource(R.string.today_news_empty_sub), Modifier.fillMaxSize(),
        action = stringResource(R.string.today_news_pick), onAction = onPick
    )
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val site = picked?.takeIf { name -> sites.any { it.name == name } }
    Column(Modifier.fillMaxSize()) {
        if (sites.size > 1) TabLine {
            LazyRow(
                Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = NUVIO_TAB_LIFT_ROOM, vertical = NuvioTheme.spacing.md),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
            ) {
                item { NuvioSubTab(stringResource(R.string.today_news_all), site == null, { picked = null }) }
                items(sites) { NuvioSubTab(it.name, it.name == site, { picked = it.name }) }
            }
        }
        LookedPage(state.news, onAgain) { news ->
            val list = rememberLazyListState()
            var last by rememberSaveable { mutableStateOf(site) }
            LaunchedEffect(site) { if (last != site) { last = site; list.scrollToItem(0) } }
            val shown = remember(news, site) { if (site == null) news else news.filter { it.site == site } }
            LazyColumn(
                Modifier.fillMaxSize(), list, verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                contentPadding = PaddingValues(start = NUVIO_TAB_LIFT_ROOM, end = NUVIO_TAB_LIFT_ROOM, top = NuvioTheme.spacing.sm, bottom = NuvioTheme.spacing.xxxl)
            ) { items(shown) { HeadlineRow(it, { onOpen(it) }) } }
        }
    }
}

@Composable
internal fun HeadlineRow(headline: Headline, onClick: () -> Unit, modifier: Modifier = Modifier) = NuvioRowCard(onClick, modifier.fillMaxWidth()) {
    Row(
        Modifier.fillMaxWidth().padding(NuvioTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        if (headline.picture != null) AsyncImage(
            headline.picture, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.width(PICTURE).aspectRatio(16f / 9f).clip(skinShape(NuvioTheme.skin.parts.rowCorner))
        )
        Column(Modifier.weight(1f).padding(horizontal = NuvioTheme.spacing.xs), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)) {
            Line(headline.title, style = MaterialTheme.typography.titleMedium, lines = 2)
            SmallLine(about(headline))
        }
    }
}

/** "NOS · 2 hr. ago", and what Hacker News thinks of it. */
@Composable
private fun about(headline: Headline, site: Boolean = true): String = listOfNotNull(
    headline.site.takeIf { site && it.isNotBlank() },
    headline.at?.let { DateUtils.getRelativeTimeSpanString(it.toEpochMilli(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString() },
    headline.comments?.let { stringResource(R.string.today_news_points, it.points) },
    headline.comments?.let { stringResource(R.string.today_news_comments, it.count) }
).joinToString(" · ")

/** One story: its picture or video, how it starts, the page to open here or scan, and what people wrote about it. */
@Composable
internal fun HeadlineDialog(headline: Headline, comments: suspend (Headline.Comments) -> Result<List<Comment>>, onDismiss: () -> Unit) {
    var playing by remember { mutableStateOf(false) }
    var broken by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(playing, reading) { requestFocusWhenReady(first) }
    val thread = headline.comments
    if (reading && thread != null) return CommentsDialog(headline, thread, comments) { reading = false }
    NuvioDialog(onDismiss, headline.site, about(headline, site = false), width = WIDTH, contentSpacing = NuvioTheme.spacing.md) {
        if (playing) TrailerPlayer(
            headline.video, isPlaying = true, onEnded = { playing = false }, onError = { playing = false; broken = true }, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
        ) else {
            val picture: @Composable (Modifier) -> Unit = { modifier ->
                AsyncImage(headline.picture, contentDescription = null, modifier.aspectRatio(16f / 9f).clip(skinShape(NuvioTheme.skin.parts.rowCorner)), contentScale = ContentScale.Crop)
            }
            val title: @Composable (Modifier) -> Unit = { Line(headline.title, it, MaterialTheme.typography.titleLarge, lines = 5) }
            if (headline.picture == null) title(Modifier)
            else if (rememberIsMobileView()) {
                picture(Modifier.fillMaxWidth())
                title(Modifier)
            } else Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg), verticalAlignment = Alignment.CenterVertically) {
                picture(Modifier.weight(1f))
                title(Modifier.weight(TITLE_WIDE))
            }
            if (broken) SmallLine(stringResource(R.string.today_news_video_failed), lines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg), verticalAlignment = Alignment.CenterVertically) {
                Line(headline.text.ifBlank { stringResource(R.string.today_news_scan) }, Modifier.weight(1f), lines = TEXT_LINES)
                if (keyHintsShown && headline.link.isNotBlank()) ScanCode(headline.link)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            when {
                playing -> NuvioActionButton(stringResource(R.string.action_close), { playing = false }, Modifier.focusRequester(first))
                else -> {
                    if (headline.video != null && !broken) NuvioActionButton(stringResource(R.string.today_news_play), { playing = true }, Modifier.focusRequester(first), primary = true)
                    if (thread != null) NuvioActionButton(stringResource(R.string.today_news_comments, thread.count), { reading = true }, Modifier.focusRequester(first), primary = true)
                    if (headline.link.isNotBlank()) OpenLinkButton(headline.link)
                    NuvioActionButton(stringResource(R.string.action_close), onDismiss, if (thread == null && (headline.video == null || broken)) Modifier.focusRequester(first) else Modifier)
                }
            }
        }
    }
}

@Composable
private fun ScanCode(link: String) {
    val code by produceState<ImageBitmap?>(null, link) { value = withContext(Dispatchers.Default) { QrCodeGenerator.generate(link, QR_PIXELS, margin = 1).asImageBitmap() } }
    Box(Modifier.size(QR_SIZE)) { code?.let { Image(it, contentDescription = stringResource(R.string.today_news_scan), Modifier.fillMaxSize()) } }
}

@Composable
private fun CommentsDialog(headline: Headline, thread: Headline.Comments, load: suspend (Headline.Comments) -> Result<List<Comment>>, onDismiss: () -> Unit) {
    val looked by produceState(Looked<List<Comment>>(), thread) { value = load(thread).let { Looked(it.getOrNull(), it.isFailure) } }
    val first = remember { FocusRequester() }
    LaunchedEffect(looked) { requestFocusWhenReady(first) }
    NuvioDialog(onDismiss, headline.title, about(headline), width = WIDTH, suppressFirstKeyUp = false) {
        val comments = looked.value
        when {
            comments == null && !looked.failed -> LoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
            comments.isNullOrEmpty() -> {
                Line(stringResource(if (looked.failed) R.string.today_failed else R.string.today_news_comments_none))
                NuvioActionButton(stringResource(R.string.action_close), onDismiss, Modifier.focusRequester(first))
            }
            // The highlight carries the list along; OK goes back to the story.
            else -> LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = COMMENTS_HIGH), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                items(comments.size) { i ->
                    val comment = comments[i]
                    NuvioRowCard(onDismiss, Modifier.fillMaxWidth().padding(start = if (comment.deep) NuvioTheme.spacing.xl else NuvioTheme.spacing.none).then(if (i == 0) Modifier.focusRequester(first) else Modifier)) {
                        Column(Modifier.padding(NuvioTheme.spacing.md), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xxs)) {
                            SmallLine(comment.by)
                            Line(comment.text, lines = COMMENT_LINES)
                        }
                    }
                }
            }
        }
    }
}

private val PICTURE = 112.dp
private val WIDTH = 640.dp
private val QR_SIZE = 96.dp
private val COMMENTS_HIGH = 360.dp
private const val QR_PIXELS = 256
private const val TEXT_LINES = 6
private const val TITLE_WIDE = 1.4f
private const val COMMENT_LINES = 9
