package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AdvancedArea
import com.nuvio.tv.ui.util.textBoxKeys
import com.nuvio.tv.youtube.YouTubeSettings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Login
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.youtube.YouTubeAccountViewModel

/** Settings → YouTube: sign in with a code from youtube.com/activate, or sign out. */
@Composable
internal fun YouTubeSettingsContent(
    viewModel: YouTubeAccountViewModel = hiltViewModel(),
    initialFocusRequester: FocusRequester? = null
) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(Unit) { viewModel.refresh() }

    val context = LocalContext.current
    val advanced = LocalSettingsDepth.current.shows(AdvancedArea.NUTUBE)
    var hiddenWords by remember { mutableStateOf(YouTubeSettings.hiddenKeywords(context)) }
    var hiddenChannels by remember { mutableStateOf(YouTubeSettings.hiddenChannels(context)) }
    var newWord by remember { mutableStateOf("") }
    var addingWord by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val scrollScope = androidx.compose.runtime.rememberCoroutineScope()
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.nutube_settings_nutube),
            subtitle = stringResource(R.string.nutube_settings_sign_in_to_see_your_subscriptions_and_watch)
        )
        PagePanelLinks()

        // The header and the signed-in account row can't take focus, so a move onto any row of the first card scrolls
        // back to the top to show them (the card fits the screen).
        SettingsGroupCard(
            title = stringResource(R.string.nutube_settings_account),
            modifier = Modifier
                .onFocusEvent { if (it.hasFocus) scrollScope.launch { scrollState.animateScrollTo(0) } }
                .onPreviewKeyEvent { event ->
                    if (event.type == androidx.compose.ui.input.key.KeyEventType.KeyUp &&
                        event.key == androidx.compose.ui.input.key.Key.DirectionUp
                    ) scrollScope.launch { scrollState.animateScrollTo(0) }
                    false
                }
        ) {
            val first = if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier
            when {
                state.code != null -> {
                    Text(
                        text = stringResource(R.string.iptv_gp_nutube_go_to, state.url.orEmpty()),
                        style = MaterialTheme.typography.bodyLarge,
                        color = NuvioTheme.colors.TextSecondary,
                        modifier = Modifier.padding(vertical = NuvioTheme.spacing.sm)
                    )
                    Text(
                        text = state.code.orEmpty(),
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                        color = NuvioTheme.colors.TextPrimary,
                        modifier = Modifier.fillMaxWidth().padding(vertical = NuvioTheme.spacing.sm)
                    )
                    SettingsActionRow(
                        title = stringResource(R.string.nutube_settings_cancel),
                        subtitle = stringResource(R.string.nutube_settings_waiting_for_you_to_approve_on_your_other),
                        onClick = viewModel::cancelSignIn,
                        modifier = first
                    )
                }
                state.signedIn -> {
                    // One row that opens the accounts box, as nuTube's did: switch account, add one, or sign out.
                    var showAccounts by remember { mutableStateOf(false) }
                    SettingsActionRow(
                        title = stringResource(R.string.nutube_settings_signed_in),
                        subtitle = state.accountName ?: stringResource(R.string.iptv_gp_nutube_connected),
                        onClick = { showAccounts = true },
                        modifier = first
                    )
                    if (showAccounts) {
                        NuTubeAccountMenu(state, viewModel, onAdd = viewModel::startSignIn) { showAccounts = false }
                    }
                }
                else -> {
                    SettingsActionRow(
                        title = stringResource(R.string.nutube_settings_sign_in),
                        subtitle = state.error ?: stringResource(R.string.iptv_gp_nutube_get_code),
                        onClick = viewModel::startSignIn,
                        leadingIcon = Icons.Default.Login,
                        modifier = first
                    )
                }
            }
        }

        if (!movedToPage()) NuTubeSettingsGroups(advanced)

        if (advanced) {
            SettingsGroupCard(
                title = stringResource(R.string.nutube_settings_hidden_words_and_channels),
                subtitle = stringResource(R.string.nutube_settings_videos_with_these_words_in_the_title_or)
            ) {
                // The keyboard only opens once you choose to type, not when you scroll past the field.
                if (!addingWord) {
                    SettingsActionRow(
                        title = stringResource(R.string.nutube_settings_add_a_word_or_phrase),
                        subtitle = stringResource(R.string.nutube_settings_press_ok_to_type_one),
                        onClick = { addingWord = true }
                    )
                } else {
                    val wordFocus = remember { FocusRequester() }
                    val keyboard = LocalSoftwareKeyboardController.current
                    LaunchedEffect(Unit) {
                        runCatching { wordFocus.requestFocus() }
                        keyboard?.show()
                    }
                    // Back puts the box away without adding anything.
                    BackHandler {
                        newWord = ""
                        addingWord = false
                    }
                    OutlinedTextField(
                        value = newWord,
                        onValueChange = { newWord = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.nutube_settings_type_a_word_or_phrase_then_press_done)) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            YouTubeSettings.addHiddenKeyword(context, newWord)
                            hiddenWords = YouTubeSettings.hiddenKeywords(context)
                            newWord = ""
                            addingWord = false
                            keyboard?.hide()
                        }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = NuvioTheme.colors.TextPrimary,
                            unfocusedTextColor = NuvioTheme.colors.TextPrimary,
                            cursorColor = Color.White,
                            focusedBorderColor = Color.White,
                            unfocusedBorderColor = Color.Gray,
                            focusedLabelColor = Color.White,
                            unfocusedLabelColor = Color.Gray
                        ),
                        modifier = Modifier.fillMaxWidth().padding(vertical = NuvioTheme.spacing.xs).focusRequester(wordFocus).textBoxKeys()
                    )
                }
                hiddenWords.forEach { word ->
                    SettingsActionRow(
                        title = word,
                        subtitle = stringResource(R.string.nutube_settings_press_ok_to_stop_hiding_this_word),
                        onClick = {
                            YouTubeSettings.removeHiddenKeyword(context, word)
                            hiddenWords = YouTubeSettings.hiddenKeywords(context)
                        }
                    )
                }
                hiddenChannels.forEach { (id, name) ->
                    SettingsActionRow(
                        title = name,
                        subtitle = stringResource(R.string.nutube_settings_hidden_channel_press_ok_to_show_it_again),
                        onClick = {
                            YouTubeSettings.unhideChannel(context, id)
                            hiddenChannels = YouTubeSettings.hiddenChannels(context)
                        }
                    )
                }
                if (hiddenWords.isEmpty() && hiddenChannels.isEmpty()) {
                    Text(
                        text = stringResource(R.string.nutube_settings_nothing_hidden_yet_hide_a_channel_from_the),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NuvioTheme.colors.TextSecondary,
                        modifier = Modifier.padding(vertical = NuvioTheme.spacing.sm)
                    )
                }
            }
        }
        AdvancedAreaRows(AdvancedArea.NUTUBE)
    }
}

/** Your nuTube accounts: pick one, add one, or sign out. */
@Composable
internal fun NuTubeAccountMenu(state: com.nuvio.tv.youtube.YouTubeAccountState, viewModel: YouTubeAccountViewModel, onAdd: () -> Unit, onDismiss: () -> Unit) {
    NuvioMenuDialog(title = stringResource(R.string.nutube_settings_account), onDismiss = onDismiss, suppressFirstKeyUp = false) {
        state.accounts.forEach { a ->
            NuvioMenuRow(
                label = a.name,
                description = a.detail,
                value = if (a.selected) stringResource(R.string.nutube_settings_in_use) else null,
                onClick = { onDismiss(); viewModel.selectAccount(a.id) }
            )
        }
        NuvioMenuRow(label = stringResource(R.string.nutube_add_account), onClick = { onDismiss(); onAdd() })
        NuvioMenuRow(
            label = stringResource(R.string.nutube_settings_sign_out),
            description = stringResource(R.string.nutube_settings_removes_the_account_from_this_device),
            onClick = { onDismiss(); viewModel.signOut() }
        )
    }
}
