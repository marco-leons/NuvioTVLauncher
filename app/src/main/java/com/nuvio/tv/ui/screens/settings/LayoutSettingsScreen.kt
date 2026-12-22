package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.theme.NuvioTheme

import android.widget.Toast
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.addon.QrCodeOverlay

@Composable
internal fun LayoutSettingsContent(
    page: LayoutPage,
    viewModel: LayoutSettingsViewModel = hiltViewModel(),
    initialFocusRequester: FocusRequester? = null,
    essentialMode: Boolean = false
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val streamBadgeUiState by viewModel.streamBadgeUiState.collectAsStateWithLifecycle()
    val customPosterQrState by viewModel.customPosterQrState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val sections = visibleLayoutSections(
        page = page,
        focusedPosterHasOptions = uiState.focusedPosterHasOptions(),
        isMobileView = com.nuvio.tv.mobile.rememberIsMobileView()
    )
    val jump = LocalSettingsSearchJump.current
    var expandedSections by rememberSaveable(page, jump?.destination?.section) {
        mutableStateOf(listOfNotNull(jump?.destination?.section ?: LayoutSection.HOME_LAYOUT.name))
    }
    val customPosterQrFocusRequester = remember { FocusRequester() }
    val streamBadgeQrFocusRequester = remember { FocusRequester() }

    LaunchedEffect(streamBadgeUiState.serverError) {
        val error = streamBadgeUiState.serverError ?: return@LaunchedEffect
        Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SettingsDetailHeader(
            title = stringResource(page.title),
            subtitle = stringResource(page.description)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            SettingsGroupCard(modifier = Modifier.fillMaxSize()) {
                val listState = rememberSettingsSearchListState()
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
                    ) {
                        items(items = sections, key = { it.name }) { section ->
                            val content = @Composable {
                                LayoutSectionContent(
                                    section = section,
                                    uiState = uiState,
                                    streamBadgeUiState = streamBadgeUiState,
                                    viewModel = viewModel,
                                    essentialMode = essentialMode,
                                    customPosterQrFocusRequester = customPosterQrFocusRequester,
                                    streamBadgeQrFocusRequester = streamBadgeQrFocusRequester
                                )
                            }
                            if (sections.size == 1) {
                                // The page's only section: nothing to fold away.
                                Column(
                                    modifier = Modifier
                                        .then(if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester) else Modifier)
                                        .focusGroup()
                                        .testTag(LayoutSettingsTestTags.section(section)),
                                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                                ) { content() }
                                return@items
                            }
                            val expanded = section.name in expandedSections
                            SettingsCollapsibleSection(
                                title = stringResource(section.title),
                                description = stringResource(section.description),
                                icon = section.icon,
                                expanded = expanded,
                                onToggle = {
                                    expandedSections = if (expanded) {
                                        expandedSections - section.name
                                    } else {
                                        expandedSections + section.name
                                    }
                                },
                                focusRequester = if (section == sections.first()) initialFocusRequester else null,
                                modifier = Modifier.testTag(LayoutSettingsTestTags.section(section))
                            ) { content() }
                        }
                    }
                    SettingsVerticalScrollIndicators(state = listState)
                }
            }

        if (streamBadgeUiState.isQrModeActive) {
            QrCodeOverlay(
                qrBitmap = streamBadgeUiState.qrCodeBitmap,
                serverUrl = streamBadgeUiState.serverUrl,
                instruction = stringResource(R.string.stream_badge_qr_instruction),
                onClose = {
                    streamBadgeQrFocusRequester.requestFocus()
                    viewModel.stopStreamBadgeQrMode()
                },
                qrSize = 168.dp,
                modifier = Modifier.clip(settingsGroupShape())
            )
        }

        if (customPosterQrState.isActive) {
            QrCodeOverlay(
                qrBitmap = customPosterQrState.qrCodeBitmap,
                serverUrl = customPosterQrState.serverUrl,
                instruction = stringResource(R.string.custom_poster_qr_instruction),
                onClose = {
                    customPosterQrFocusRequester.requestFocus()
                    viewModel.stopCustomPosterQrMode()
                },
                qrSize = 168.dp,
                modifier = Modifier.clip(settingsGroupShape())
            )
        }
        }
    }
}

@Composable
private fun LayoutSectionContent(
    section: LayoutSection,
    uiState: LayoutSettingsUiState,
    streamBadgeUiState: StreamBadgeSettingsUiState,
    viewModel: LayoutSettingsViewModel,
    essentialMode: Boolean,
    customPosterQrFocusRequester: FocusRequester,
    streamBadgeQrFocusRequester: FocusRequester
) {
    val onEvent: (LayoutSettingsEvent) -> Unit = viewModel::onEvent
    when (section) {
        LayoutSection.HOME_LAYOUT -> LayoutHomeLayoutSection(uiState, onEvent)
        LayoutSection.HOME_SIZE -> HomeSizeSection()
        LayoutSection.CLOCK_WEATHER -> HomeClockWeatherSection()
        LayoutSection.NOW_PLAYING -> HomeNowPlayingSection()
        LayoutSection.CONTINUE_WATCHING -> LayoutContinueWatchingSection(uiState, onEvent, essentialMode)
        LayoutSection.POSTER_INFO -> LayoutPosterInfoSection(uiState, onEvent)
        LayoutSection.FOCUSED_POSTER -> LayoutFocusedPosterSection(uiState, onEvent)
        LayoutSection.POSTER_CARD -> LayoutPosterCardSection(uiState, onEvent)
        LayoutSection.CARD_DEPTH -> LayoutCardDepthSection(uiState, onEvent)
        LayoutSection.CUSTOM_POSTERS -> LayoutCustomPosterSection(
            uiState = uiState,
            onEvent = onEvent,
            onConfigureViaPhone = viewModel::startCustomPosterQrMode,
            focusRequester = customPosterQrFocusRequester
        )
        LayoutSection.DETAIL_PAGE -> LayoutDetailPageSection(uiState, onEvent)
        LayoutSection.STREAMS -> LayoutStreamsSection(
            streamBadgeUiState = streamBadgeUiState,
            onShowFileSizeBadgesChange = viewModel::setShowFileSizeBadges,
            onShowAddonLogoChange = viewModel::setShowAddonLogo,
            onBadgePlacementSelected = viewModel::setStreamBadgePlacement,
            onConfigureBadges = viewModel::startStreamBadgeQrMode,
            onShowInPlayerChange = viewModel::setShowBadgesInPlayer,
            onPlayerBadgeSourceSelected = viewModel::setPlayerBadgeSource,
            configureBadgesFocusRequester = streamBadgeQrFocusRequester
        )
    }
}
