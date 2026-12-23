package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.theme.NuvioTheme

/** One tab: a page of the settings group. */
internal class SettingsTab(val category: SettingsCategory, val title: String)

/** A page's title and line under it, handed to the screen when the group's tabs are shown (see [SettingsGroupHeader]). */
internal class SettingsPageHeader {
    private var pageTitle = ""
    private var title by mutableStateOf("")
    var subtitle by mutableStateOf("")
        private set

    /** A step opened inside the page (Copy Profiles, one server) shows its own title. */
    fun titleIn(group: String): String = if (title == pageTitle) group else title

    fun report(title: String, subtitle: String) {
        if (pageTitle.isEmpty()) pageTitle = title
        this.title = title
        this.subtitle = subtitle
    }
}

/** Set around a page shown under its group's tabs: [SettingsDetailHeader] then reports to it instead of drawing. */
internal val LocalSettingsPageHeader = staticCompositionLocalOf<SettingsPageHeader?> { null }

/** The top of a settings group: its name, the open page's description, and a tab for each page. */
@Composable
internal fun SettingsGroupHeader(
    group: String,
    header: SettingsPageHeader,
    tabs: List<SettingsTab>,
    selected: SettingsCategory,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onTabFocused: (SettingsCategory) -> Unit,
    /** OK on a tab, or Down before its page is showing: goes into the page. */
    onOpen: (SettingsCategory) -> Unit,
    isShowing: (SettingsCategory) -> Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        SettingsDetailHeader(title = header.titleIn(group), subtitle = header.subtitle)
        SettingsTabRow(tabs, selected, focusRequester, onFocusChanged, onTabFocused, onOpen, isShowing)
    }
}

/** The row of tabs in a settings group; resting on one shows its page. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SettingsTabRow(
    tabs: List<SettingsTab>,
    selected: SettingsCategory,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onTabFocused: (SettingsCategory) -> Unit,
    onOpen: (SettingsCategory) -> Unit,
    isShowing: (SettingsCategory) -> Boolean,
) {
    // Coming up from the page below lands on the tab you're on, not whichever one is nearest: only that tab can
    // take focus from outside the row. Once focus is in the row, all can.
    var rowHasFocus by remember { mutableStateOf(false) }
    val selectedInView = remember { BringIntoViewRequester() }
    // A shortcut can open a page whose tab is past the edge.
    LaunchedEffect(selected) { selectedInView.bringIntoView() }
    Row(
        Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .onFocusChanged {
                rowHasFocus = it.hasFocus
                onFocusChanged(it.hasFocus)
            }
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        tabs.forEach { tab ->
            key(tab.category) {
                var focused by remember { mutableStateOf(false) }
                val on = tab.category == selected
                Text(
                    tab.title,
                    color = if (focused) NuvioTheme.colors.OnSecondary else if (on) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    modifier = Modifier
                        .then(if (on) Modifier.focusRequester(focusRequester).bringIntoViewRequester(selectedInView) else Modifier)
                        .focusProperties { canFocus = on || rowHasFocus }
                        .semantics { role = Role.Tab; this.selected = on }
                        .clip(RoundedCornerShape(50))
                        .background(
                            when {
                                focused -> NuvioTheme.colors.Secondary
                                on -> NuvioTheme.colors.TextPrimary.copy(alpha = 0.14f)
                                else -> NuvioTheme.colors.TextPrimary.copy(alpha = 0.06f)
                            }
                        )
                        .onFocusChanged { focused = it.isFocused; if (it.isFocused) onTabFocused(tab.category) }
                        .onPreviewKeyEvent { event ->
                            val early = event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && !isShowing(tab.category)
                            if (early) onOpen(tab.category)
                            early
                        }
                        .clickable { onOpen(tab.category) }
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                )
            }
        }
    }
}
