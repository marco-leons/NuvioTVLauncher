package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class PageResetViewModel @Inject constructor(private val defaults: PageDefaults) : ViewModel() {
    fun reset(entry: String, onDone: () -> Unit) {
        viewModelScope.launch {
            defaults.reset(entry)
            onDone()
        }
    }
}

/**
 * The settings of one page of the side menu's settings, [entry], with the way to put them all back as they came
 * ([PageDefaults]), which asks first. [content] gets null where there is nothing to put back, and how often that was done:
 * some rows only read their setting once, so they have to be made again.
 */
@Composable
internal fun PageResetScope(entry: String, content: @Composable (reset: (() -> Unit)?, times: Int) -> Unit) {
    var asking by remember(entry) { mutableStateOf(false) }
    var times by remember(entry) { mutableIntStateOf(0) }
    content(if (PageDefaults.has(entry)) ({ asking = true }) else null, times)
    if (!asking) return
    val viewModel: PageResetViewModel = hiltViewModel()
    PageResetDialog(
        onConfirm = {
            asking = false
            viewModel.reset(entry) { times++ }
        },
        onDismiss = { asking = false }
    )
}

@Composable
internal fun PageResetDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val cancel = remember { FocusRequester() }
    LaunchedEffect(Unit) { cancel.requestFocus() }
    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.popout_reset_ask), subtitle = stringResource(R.string.popout_reset_ask_about), suppressFirstKeyUp = false) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            NuvioActionButton(stringResource(R.string.action_cancel), onDismiss, Modifier.weight(1f).focusRequester(cancel))
            NuvioActionButton(stringResource(R.string.popout_reset_do), onConfirm, Modifier.weight(1f), danger = true)
        }
    }
}
