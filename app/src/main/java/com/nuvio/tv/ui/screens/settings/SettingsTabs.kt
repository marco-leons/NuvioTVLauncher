package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.theme.NuvioTheme

/** The sections of one settings group, shown as tabs under the page's title. */
internal class SettingsTabs(
    val title: String,
    val tabs: List<Pair<SettingsCategory, String>>,
    val selected: SettingsCategory,
    val focusRequester: FocusRequester?,
    val onSelect: (SettingsCategory) -> Unit,
)

/** Set around a page whose group has more than one section: [SettingsDetailHeader] draws the tabs. */
internal val LocalSettingsTabs = staticCompositionLocalOf<SettingsTabs?> { null }

/** The row of section tabs in a settings group; moving onto one shows it. */
@Composable
internal fun SettingsTabRow(tabs: SettingsTabs) {
    // Coming up from the page below lands on the tab you're on, not whichever one is nearest: only that tab can
    // take focus from outside the row. Once focus is in the row, all can.
    var rowHasFocus by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .onFocusChanged { rowHasFocus = it.hasFocus }
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        tabs.tabs.forEach { (category, title) ->
            var focused by remember { mutableStateOf(false) }
            val on = category == tabs.selected
            Text(
                title,
                color = if (focused) NuvioTheme.colors.OnSecondary else if (on) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                modifier = Modifier
                    .then(if (on && tabs.focusRequester != null) Modifier.focusRequester(tabs.focusRequester) else Modifier)
                    .focusProperties { canFocus = on || rowHasFocus }
                    .semantics { role = Role.Tab; selected = on }
                    .clip(RoundedCornerShape(50))
                    .background(
                        when {
                            focused -> NuvioTheme.colors.Secondary
                            on -> NuvioTheme.colors.TextPrimary.copy(alpha = 0.14f)
                            else -> NuvioTheme.colors.TextPrimary.copy(alpha = 0.06f)
                        }
                    )
                    .onFocusChanged { focused = it.isFocused; if (it.isFocused) tabs.onSelect(category) }
                    .clickable { tabs.onSelect(category) }
                    .padding(horizontal = 18.dp, vertical = 9.dp)
            )
        }
    }
}
