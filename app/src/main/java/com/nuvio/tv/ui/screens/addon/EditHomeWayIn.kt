package com.nuvio.tv.ui.screens.addon

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.legacyKey
import com.nuvio.tv.domain.model.stableKey
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.home.HomeViewModel
import com.nuvio.tv.ui.screens.home.snapshotCatalogState
import com.nuvio.tv.ui.screens.settings.ProfileSettingsViewModel

/** Opens Edit Home on the row that has the highlight; set on Home only. */
val LocalEditHome = staticCompositionLocalOf<(() -> Unit)?> { null }

/** "Edit Home", the last line of every menu that holding OK opens on Home. */
@Composable
fun EditHomeMenuRow(onDismiss: () -> Unit) {
    val open = LocalEditHome.current ?: return
    NuvioMenuRow(stringResource(R.string.edit_home_title), onClick = { onDismiss(); open() })
}

/** Around Home: its hold menus get "Edit Home", unless this profile may not change its rows. */
@Composable
internal fun EditHomeOnHome(
    onOpen: () -> Unit, home: HomeViewModel = hiltViewModel(), profile: ProfileSettingsViewModel = hiltViewModel(), content: @Composable () -> Unit
) {
    val readOnly by profile.isAddonManagementReadOnly.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (EditHomeStart.openFirst) onOpen()
        EditHomeStart.openFirst = false
    }
    CompositionLocalProvider(
        LocalEditHome provides if (readOnly) null else ({ EditHomeStart.at(home.focusedRowKey()); onOpen() }),
        content = content
    )
}

/** The highlighted row, by its key in Home's order. */
private fun HomeViewModel.focusedRowKey(): String? {
    val key = liveFocusedRowKey ?: return null
    return snapshotCatalogState().second.values.firstOrNull { it.stableKey() == key }?.legacyKey() ?: key
}

/** The row Edit Home opens on, handed over by Home and read once. */
internal object EditHomeStart {
    private var row: String? = null

    /** A new profile asked for Edit Home before it sees its Home. */
    var openFirst = false
    fun at(key: String?) { row = key }
    fun take(): String? = row.also { row = null }
}
