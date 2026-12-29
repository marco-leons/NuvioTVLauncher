@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.media.NowPlaying
import com.nuvio.tv.core.media.NowPlayingInfo
import com.nuvio.tv.core.media.rememberNowPlayingHeart
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * What the gear panel's Now Playing card shows, or null: what Home's card has, or whatever else is playing now (the
 * app the panel is open over). Something paused from the panel stays, so it can be played again.
 */
@Composable
internal fun rememberGearNowPlaying(): NowPlayingInfo? {
    // Home does this too, but may not have been opened yet when the panel opens over another app.
    val context = LocalContext.current
    LaunchedEffect(Unit) { NowPlaying.attachInApp(context) }
    val card by NowPlaying.card.collectAsStateWithLifecycle()
    val current by NowPlaying.current.collectAsStateWithLifecycle()
    val heard = remember { mutableSetOf<String>() }
    current?.let { if (it.isPlaying) heard += it.packageName }
    return card ?: current?.takeIf { it.packageName in heard }
}

private val WIDE_TILE_SHAPE = RoundedCornerShape(18.dp)

/** The frosted card around a tile that takes a whole line, ringed while it's being moved. */
@Composable
internal fun Modifier.wideTileFrame(moving: Boolean): Modifier = fillMaxWidth()
    .background(NuvioTheme.colors.TextPrimary.copy(alpha = 0.10f), WIDE_TILE_SHAPE)
    .then(if (moving) Modifier.border(BorderStroke(4.dp, NuvioTheme.colors.Secondary), WIDE_TILE_SHAPE) else Modifier)

/** The gear panel's Now Playing: the song (OK opens its player), previous, play/pause, next and the heart. Two tiles wide. */
@Composable
internal fun GearNowPlayingTile(
    now: NowPlayingInfo,
    songModifier: Modifier,
    onOpen: () -> Unit,
    onLongClick: () -> Unit,
    moving: Boolean
) {
    Row(
        Modifier
            .wideTileFrame(moving)
            .height(64.dp)
            .padding(end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Card(
            onClick = onOpen,
            onLongClick = onLongClick,
            modifier = songModifier.gearStop().weight(1f).fillMaxHeight(),
            shape = CardDefaults.shape(WIDE_TILE_SHAPE),
            colors = quickTileColors(filled = false),
            border = CardDefaults.border(focusedBorder = Border.None),
            scale = CardDefaults.scale(focusedScale = 1f)
        ) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NowPlayingArt(now, 40.dp)
                Column {
                    Text(
                        now.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = LocalContentColor.current,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        now.subtitle.ifBlank { now.appLabel },
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalContentColor.current.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (now.canSkipPrevious) ControlButton(Icons.Default.SkipPrevious, R.string.now_playing_previous, NowPlaying::skipPrevious, onLongClick)
        ControlButton(
            if (now.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            if (now.isPlaying) R.string.now_playing_pause else R.string.now_playing_play,
            NowPlaying::playPause,
            onLongClick
        )
        if (now.canSkipNext) ControlButton(Icons.Default.SkipNext, R.string.now_playing_next, NowPlaying::skipNext, onLongClick)
        rememberNowPlayingHeart(now)?.let { heart ->
            ControlButton(
                if (heart.liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                if (heart.liked) R.string.music_menu_unlike else R.string.music_menu_like,
                heart.toggle,
                onLongClick
            )
        }
    }
}

@Composable
private fun ControlButton(icon: ImageVector, label: Int, onClick: () -> Unit, onLongClick: () -> Unit) {
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = Modifier.gearStop(),
        shape = CardDefaults.shape(CircleShape),
        colors = quickTileColors(),
        border = CardDefaults.border(focusedBorder = Border.None),
        scale = CardDefaults.scale(focusedScale = 1.05f)
    ) {
        Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = stringResource(label), tint = LocalContentColor.current, modifier = Modifier.size(20.dp))
        }
    }
}
