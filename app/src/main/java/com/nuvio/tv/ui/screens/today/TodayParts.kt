package com.nuvio.tv.ui.screens.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioGroupHeading
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.screens.home.LauncherClockFormat
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.components.skinCard
import com.nuvio.tv.ui.components.skinShape
import com.nuvio.tv.ui.util.datePattern
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A card of the page that only shows something, with its [title] over it. */
@Composable
internal fun TodayPanel(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.skinCard(skinShape(NuvioTheme.skin.parts.rowCorner), NuvioTheme.colors.BackgroundCard).padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
    ) {
        NuvioGroupHeading(title)
        content()
    }
}

/** A line of text on the page, cut off with dots when it is too long. */
@Composable
internal fun Line(
    text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium, color: Color = NuvioTheme.colors.TextPrimary, lines: Int = 1
) = Text(text, modifier, style = style, color = color, maxLines = lines, overflow = TextOverflow.Ellipsis)

/** A quieter, smaller [Line]. */
@Composable
internal fun SmallLine(text: String, modifier: Modifier = Modifier, lines: Int = 1) =
    Line(text, modifier, MaterialTheme.typography.bodySmall, NuvioTheme.colors.TextSecondary, lines)

/** Who the information on a tab is from. */
@Composable
internal fun Credit(text: String, modifier: Modifier = Modifier) = Line(text, modifier, MaterialTheme.typography.labelSmall, NuvioTheme.colors.TextTertiary, lines = 3)

/** Draws [looked], or that it is still looking or couldn't load, in all the room of a tab. */
@Composable
internal fun <T> LookedPage(looked: Looked<T>, onAgain: () -> Unit, content: @Composable (T) -> Unit) {
    val value = looked.value
    when {
        value != null -> Column(Modifier.fillMaxSize()) {
            if (looked.failed) SmallLine(stringResource(R.string.today_old), Modifier.fillMaxWidth().padding(NuvioTheme.spacing.sm), lines = 2)
            content(value)
        }
        looked.failed -> NuvioMessage(
            stringResource(R.string.today_failed), stringResource(R.string.today_failed_sub), Modifier.fillMaxSize(), action = stringResource(R.string.action_retry), onAction = onAgain
        )
        else -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
    }
}

/** "14:30" or "2:30 PM", as the launcher's clock is set. */
@Composable
internal fun clock(at: LocalDateTime): String =
    at.format(DateTimeFormatter.ofPattern(datePattern(if (LauncherClockFormat.is24(LocalContext.current)) "Hm" else "hmm")))

@Composable
internal fun clock(at: Instant): String = clock(LocalDateTime.ofInstant(at, ZoneId.systemDefault()))

/** "14:00" or "2 PM", for a whole hour. */
@Composable
internal fun hourName(at: LocalDateTime): String = at.format(DateTimeFormatter.ofPattern(datePattern(if (LauncherClockFormat.is24(LocalContext.current)) "Hm" else "ha")))

/** "Today", "Tomorrow", or "Fri, Dec 26". */
@Composable
internal fun dayName(day: LocalDate, today: LocalDate): String = when (day) {
    today -> stringResource(R.string.iptv_calendar_day_today)
    today.plusDays(1) -> stringResource(R.string.iptv_calendar_day_tomorrow)
    else -> day.format(DateTimeFormatter.ofPattern(datePattern("EEEdMMM")))
}
