package com.nuvio.tv.ui.screens.home

import android.text.format.Formatter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.core.launcher.DATA_USED_TODAY
import com.nuvio.tv.core.launcher.DataUsed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The gear panel's tile with today's data; null while it is off, or on a TV that doesn't count. */
@Composable
internal fun dataUsedTile(onClick: () -> Unit): QuickTile? {
    val context = LocalContext.current
    val on by remember { DATA_USED_TODAY.on(context) }.collectAsState()
    val today by DataUsed.today.collectAsState()
    LaunchedEffect(on) { if (on) withContext(Dispatchers.IO) { DataUsed.look(context) } }
    val bytes = today?.takeIf { on } ?: return null
    return QuickTile(HomeQuickTile.DATA_USED, Icons.Default.DataUsage, Formatter.formatShortFileSize(context, bytes), onClick = onClick)
}
