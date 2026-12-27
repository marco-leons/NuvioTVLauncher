package com.nuvio.tv.ui.screens.today

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.nuvio.tv.R
import com.nuvio.tv.core.performance.PerformanceMode
import com.nuvio.tv.core.today.Comment
import com.nuvio.tv.core.today.Headline
import com.nuvio.tv.core.today.ListChange
import com.nuvio.tv.core.today.TodayPart
import com.nuvio.tv.core.today.TodoistTask
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.livetv.calendar.CalendarEntry
import com.nuvio.tv.livetv.ui.rememberHomeWideCardSize
import com.nuvio.tv.mobile.MobileTopLine
import com.nuvio.tv.mobile.besideMenuPill
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioRoundButton
import com.nuvio.tv.ui.components.NuvioTab
import com.nuvio.tv.ui.components.TabLine
import com.nuvio.tv.ui.components.menuReturn
import com.nuvio.tv.ui.components.rememberSettingsButton
import com.nuvio.tv.ui.screens.ambient.LocalAmbientIdleController
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.screens.settings.PageSettingsPanel
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDate

/** The page's tabs, each shown while its [part] is on. */
internal enum class TodayTab(@param:StringRes val title: Int, val part: TodayPart?) {
    TODAY(R.string.calendar_today, null),
    WEATHER(R.string.home_top_bar_weather, TodayPart.WEATHER),
    AGENDA(R.string.calendar_view_agenda, TodayPart.AGENDA),
    LISTS(R.string.detail_lists_fallback, TodayPart.LISTS),
    TRAVEL(R.string.today_travel, TodayPart.TRAVEL),
    NEWS(R.string.genre_news, TodayPart.NEWS)
}

/** The calendar is only there once one is connected. */
internal fun TodayState.has(tab: TodayTab): Boolean = tab.part == null || choices.shows(tab.part) && (tab != TodayTab.AGENDA || hasCalendar)

/** What the page's buttons do. */
internal class TodayActions(
    val onAgain: () -> Unit = {},
    val onSettings: () -> Unit = {},
    val onSetup: (TodaySetup) -> Unit = {},
    val onChange: (ListChange) -> Unit = {},
    val onFinish: (TodoistTask) -> Unit = {},
    val onShow: (CalendarEntry) -> Unit = {},
    val onTitle: (MetaPreview) -> Unit = {},
    val comments: suspend (Headline.Comments) -> Result<List<Comment>> = { Result.success(emptyList()) }
)

/** One page for the day: the weather, your agenda, the family's lists, travel, what is on, and the news. */
@Composable
internal fun TodayScreen(onShow: (CalendarEntry) -> Unit, onTitle: (MetaPreview) -> Unit, onAllSettings: () -> Unit, viewModel: TodayViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(TodayTab.TODAY) }
    var setup by remember { mutableStateOf<TodaySetup?>(null) }
    var panel by remember { mutableStateOf(false) }
    val settingsButton = rememberSettingsButton { panel = true }
    val light by PerformanceMode.active.collectAsStateWithLifecycle()
    // Behind the screensaver or another app the page asks nobody anything.
    val idle = LocalAmbientIdleController.current
    val saver by remember(idle) { idle?.isShowing ?: MutableStateFlow(false) }.collectAsState()
    WhileSeen(!saver) { viewModel.whileOpen() }
    val stops = when (tab) { TodayTab.TODAY -> 1; TodayTab.TRAVEL -> Int.MAX_VALUE; else -> 0 }
    WhileSeen(!saver && stops > 0 && state.ready && state.choices.shows(TodayPart.TRAVEL), stops) { viewModel.followDepartures(stops) }
    WhileSeen(!saver && stops > 0 && state.ready && state.choices.shows(TodayPart.TRAVEL)) { viewModel.lookUpDrives() }

    TodayContent(
        state, tab, { tab = it }, rememberHomeWideCardSize().width,
        TodayActions(
            onAgain = { viewModel.look(again = true) }, onSettings = settingsButton.onClick, onSetup = { setup = it }, onChange = viewModel::change, onFinish = viewModel::finish,
            onShow = onShow, onTitle = onTitle, comments = viewModel::comments
        ),
        settingsButton.modifier
    ) { modifier ->
        val place by produceState<Pair<Double, Double>?>(null) { value = viewModel.place() }
        val frames = state.radar.value
        place?.let { if (frames != null) RadarMap(frames, it, viewModel::mapPicture, moving = !light, modifier) }
    }
    if (tab == TodayTab.WEATHER) WhileSeen(!saver) { viewModel.followRadar() }

    if (panel) {
        val values = todaySetupValues(rememberTodaySetup().settings())
        PageSettingsPanel(stringResource(R.string.calendar_today), { panel = false }, { panel = false; onAllSettings() }) { first ->
            TodaySetup.entries.forEachIndexed { i, one ->
                NuvioMenuRow(stringResource(one.title), { panel = false; setup = one }, if (i == 0) Modifier.focusRequester(first) else Modifier, value = values[one])
            }
        }
    }
    setup?.let { TodaySetupDialog(it) { setup = null } }
}

/** Runs [work] while the page is on screen and [on]. */
@Composable
internal fun WhileSeen(on: Boolean, key: Any = Unit, work: suspend () -> Unit) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(on, key, owner) { if (on) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { work() } }
}

/** [map] draws the rain radar in the room it is given. */
@Composable
internal fun TodayContent(
    state: TodayState, picked: TodayTab, onTab: (TodayTab) -> Unit, cardWidth: Dp, actions: TodayActions, settingsButton: Modifier = Modifier, today: LocalDate = LocalDate.now(),
    map: @Composable (Modifier) -> Unit = {}
) {
    val upright = rememberIsMobileView()
    val edge = if (upright) NuvioTheme.spacing.lg else NuvioTheme.spacing.xl
    val tab = picked.takeIf { state.has(it) } ?: TodayTab.TODAY
    val tabFocus = remember { FocusRequester() }
    val back = remember { FocusRequester() }
    // Back from a title's page: on the title it was opened from.
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var story by remember { mutableStateOf<Headline?>(null) }
    LaunchedEffect(Unit) { if (opened == null || !requestFocusWhenReady(back)) requestFocusWhenReady(tabFocus) }
    Column(Modifier.fillMaxSize().menuReturn().padding(start = edge, end = edge, top = edge)) {
        val tabs: @Composable () -> Unit = {
            TodayTab.entries.filter { state.has(it) }.forEach { NuvioTab(stringResource(it.title), it == tab, { opened = null; onTab(it) }) }
        }
        val buttons: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                if (state.refreshing) LoadingIndicator(size = NuvioTheme.spacing.xl)
                else NuvioRoundButton(Icons.Filled.Refresh, stringResource(R.string.cd_refresh), actions.onAgain)
                NuvioRoundButton(Icons.Filled.Settings, stringResource(R.string.top_bar_settings), actions.onSettings, settingsButton)
            }
        }
        if (upright) MobileTopLine(buttons = buttons, tabs = tabs)
        else TabLine(selectedTab = tabFocus) {
            Row(
                Modifier.fillMaxWidth().besideMenuPill(edge).padding(horizontal = NUVIO_TAB_LIFT_ROOM), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
            ) {
                tabs()
                Box(Modifier.weight(1f))
                buttons()
            }
        }
        when {
            !state.ready -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
            tab == TodayTab.TODAY -> DayTab(
                state, today, onTab, onStory = { story = it }, onShow = { opened = it.key; actions.onShow(it) }, onTitle = { opened = it.id; actions.onTitle(it) }, opened, back, cardWidth
            )
            tab == TodayTab.WEATHER -> WeatherTab(state, actions.onAgain, map)
            tab == TodayTab.AGENDA -> AgendaTab(state.agenda, today, actions.onAgain)
            tab == TodayTab.LISTS -> ListsTab(state, today, actions.onChange, actions.onFinish, actions.onAgain)
            tab == TodayTab.TRAVEL -> TravelTab(state) { actions.onSetup(TodaySetup.STOPS) }
            tab == TodayTab.NEWS -> NewsTab(state, { actions.onSetup(TodaySetup.NEWS) }, { story = it }, actions.onAgain)
        }
    }
    story?.let { HeadlineDialog(it, actions.comments) { story = null } }
}
