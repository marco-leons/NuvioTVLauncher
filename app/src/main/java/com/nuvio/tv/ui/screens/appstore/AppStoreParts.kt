package com.nuvio.tv.ui.screens.appstore

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.appstore.InstalledPackage
import com.nuvio.tv.core.appstore.StoreApp
import com.nuvio.tv.core.appstore.StoreFile
import com.nuvio.tv.core.appstore.StoreProblem
import com.nuvio.tv.core.appstore.StoreSource
import com.nuvio.tv.core.appstore.StoreWork
import com.nuvio.tv.ui.components.NUVIO_TAB_ROUND
import com.nuvio.tv.ui.components.NuvioRowCard
import com.nuvio.tv.ui.components.NuvioTile
import com.nuvio.tv.ui.components.nuvioFieldLook
import com.nuvio.tv.ui.components.skinShape
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.textBoxKeys

/** An app's square picture: ours or the maker's, over its colour and first letter, which stay when it doesn't load. */
@Composable
internal fun StoreIcon(app: StoreApp, modifier: Modifier = Modifier) {
    val fill = app.color?.let { Color(it or OPAQUE) } ?: NuvioTheme.colors.BackgroundElevated
    var drawn by remember(app.icon) { mutableStateOf(false) }
    Box(modifier.aspectRatio(1f).background(if (drawn) NuvioTheme.colors.BackgroundElevated else fill.copy(alpha = LETTER_FILL)), contentAlignment = Alignment.Center) {
        if (!drawn) Text(app.name.take(1).uppercase(), style = MaterialTheme.typography.headlineMedium, color = NuvioTheme.colors.TextPrimary)
        if (app.icon != null) AsyncImage(
            app.icon, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onSuccess = { drawn = true }
        )
    }
}

/** One app in the grid: its picture, name, and where it comes from or what is happening with it. */
@Composable
internal fun StoreCard(app: StoreApp, width: Dp, installed: Boolean, update: Boolean, work: StoreWork?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val line = when {
        work != null -> workText(work)
        update -> stringResource(R.string.app_store_update)
        installed -> stringResource(R.string.app_store_installed)
        else -> stringResource(sourceName(app.source()))
    }
    NuvioTile(onClick, modifier.width(width)) {
        StoreIcon(app, Modifier.fillMaxWidth())
        Column(Modifier.fillMaxWidth().padding(NuvioTheme.spacing.sm)) {
            Text(app.name, style = MaterialTheme.typography.labelLarge, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                line, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (update || work != null) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary
            )
        }
    }
}

/** A line of the Updates page: OK does what [action] says. */
@Composable
internal fun StoreRow(app: StoreApp, about: String, action: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    NuvioRowCard(onClick, modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(NuvioTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            StoreIcon(app, Modifier.size(NuvioTheme.spacing.xxxl).clip(skinShape(NuvioTheme.skin.parts.rowCorner)))
            Column(Modifier.weight(1f)) {
                Text(app.name, style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(about, style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(action, style = MaterialTheme.typography.labelLarge, color = NuvioTheme.colors.TextPrimary, maxLines = 1)
        }
    }
}

/** The page's search box, as tall as the tabs beside it. */
@Composable
internal fun StoreSearch(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier, hint: String = stringResource(R.string.app_store_search_hint)) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    BasicTextField(
        query, onQuery,
        // All of the box is the field, so a finger can tap it anywhere.
        modifier.height(NUVIO_TAB_ROUND).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = hint }.textBoxKeys(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, showKeyboardOnFocus = false),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = NuvioTheme.colors.TextPrimary),
        cursorBrush = SolidColor(NuvioTheme.colors.Secondary),
        decorationBox = { field ->
            Row(
                Modifier.fillMaxSize().nuvioFieldLook(focused).padding(horizontal = NuvioTheme.spacing.md),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = NuvioTheme.colors.TextSecondary, modifier = Modifier.size(NuvioTheme.spacing.lg))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
            }
        }
    )
}

/** Where [this] would be installed from; null for Google Play. */
internal fun StoreApp.source(): StoreSource? = if (repo != null) StoreSource.GITHUB else files.minOfOrNull { it.source }

@StringRes
internal fun sourceName(source: StoreSource?): Int = when (source) {
    StoreSource.GITHUB -> R.string.app_store_github
    StoreSource.IZZY -> R.string.app_store_izzy
    StoreSource.FDROID -> R.string.app_store_fdroid
    null -> R.string.app_store_google_play
}

/** "2.4.1 · GitHub · 31 MB", or "2.3 → 2.4.1 · GitHub · 31 MB" as an update of [installed]. */
@Composable
internal fun fileText(file: StoreFile, installed: InstalledPackage? = null): String {
    val version = if (installed == null) file.versionName else stringResource(R.string.app_store_version_change, installed.versionName, file.versionName)
    val size = file.size.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(LocalContext.current, it) }
    return listOfNotNull(version, stringResource(sourceName(file.source)), size).joinToString(" · ")
}

@Composable
internal fun workText(work: StoreWork): String = when (work) {
    StoreWork.Waiting -> stringResource(R.string.app_store_waiting)
    StoreWork.Installing -> stringResource(R.string.app_store_installing)
    is StoreWork.Downloading -> work.percent?.let { stringResource(R.string.app_store_downloading_percent, it) } ?: stringResource(R.string.app_store_downloading)
    is StoreWork.Failed -> stringResource(
        when (work.why) {
            StoreProblem.DOWNLOAD -> R.string.app_store_failed_download
            StoreProblem.DAMAGED -> R.string.app_store_failed_damaged
            StoreProblem.OTHER_MAKER -> R.string.app_store_failed_other_maker
            StoreProblem.WRONG_APP -> R.string.app_store_failed_wrong_app
            StoreProblem.NOT_ALLOWED -> R.string.app_store_failed_not_allowed
            StoreProblem.INSTALL -> R.string.app_store_failed_install
        }
    )
}

private const val OPAQUE = 0xFF000000.toInt()
/** A colour behind a letter is toned down, so the white letter can be read on a yellow or white one. */
private const val LETTER_FILL = 0.45f
