package com.nuvio.tv.ui.screens.profile

import android.text.format.DateFormat
import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.KidsLimits
import com.nuvio.tv.core.profile.KidsTime
import com.nuvio.tv.core.profile.KidsTimeUp
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.livetv.startup.LiveTvStartupEntryPoint
import com.nuvio.tv.ui.components.AppPinDialog
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioMenuWidth
import com.nuvio.tv.ui.components.pageBackground
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.core.util.formatRuntimeMinutes
import com.nuvio.tv.ui.util.tryRequestFocus
import dagger.hilt.android.EntryPointAccessors
import java.util.Calendar

private val DAILY_CHOICES = listOf(30, 45, 60, 90, 120, 150, 180, 240, 300)
private val BED_FROM_CHOICES = (18 * 60..23 * 60 + 30 step 30).toList()
private val BED_UNTIL_CHOICES = (5 * 60..10 * 60 step 30).toList()
private val MORE_CHOICES = listOf(15, 30, 60)

private enum class KidsTimePick { DAILY, BED_FROM, BED_UNTIL }

/** A profile's Time Limits: the PIN first (chosen here if there is none), then the daily limit and the bedtime. */
@Composable
fun KidsTimeLimitsDialog(profile: UserProfile, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var unlocked by remember { mutableStateOf(false) }
    if (!unlocked) {
        AppPinDialog(stringResource(R.string.kids_time_title), stringResource(R.string.kids_time_pin_sub), onUnlocked = { unlocked = true }, onDismiss = onDismiss)
        return
    }
    var limits by remember { mutableStateOf(KidsTime.limits(context, profile.id)) }
    var pick by remember { mutableStateOf<KidsTimePick?>(null) }
    val off = stringResource(R.string.kids_time_off)
    val set: (KidsLimits) -> Unit = { limits = it; KidsTime.setLimits(context, profile.id, it); pick = null }

    when (pick) {
        null -> NuvioMenuDialog(
            title = stringResource(R.string.kids_time_for, profile.name),
            onDismiss = onDismiss,
            subtitle = formatRuntimeMinutes(KidsTime.usedTodayMinutes(context, profile.id))?.let { stringResource(R.string.kids_time_used, it) }
        ) {
            NuvioMenuRow(
                stringResource(R.string.kids_time_daily), onClick = { pick = KidsTimePick.DAILY },
                value = limits.dailyMinutes?.let { formatRuntimeMinutes(it) } ?: off,
                description = stringResource(R.string.kids_time_daily_sub)
            )
            NuvioMenuRow(
                stringResource(R.string.kids_time_bedtime), onClick = { pick = KidsTimePick.BED_FROM },
                value = limits.bedFrom?.let { clock(it) } ?: off,
                description = stringResource(R.string.kids_time_bedtime_sub)
            )
            if (limits.bedFrom != null) NuvioMenuRow(
                stringResource(R.string.kids_time_until), onClick = { pick = KidsTimePick.BED_UNTIL }, value = clock(limits.bedUntil)
            )
        }
        KidsTimePick.DAILY -> KidsTimeChoices(R.string.kids_time_daily, DAILY_CHOICES, limits.dailyMinutes, { formatRuntimeMinutes(it).orEmpty() }, off, { pick = null }) {
            set(limits.copy(dailyMinutes = it))
        }
        KidsTimePick.BED_FROM -> KidsTimeChoices(R.string.kids_time_bedtime, BED_FROM_CHOICES, limits.bedFrom, { clock(it) }, off, { pick = null }) {
            set(limits.copy(bedFrom = it))
        }
        KidsTimePick.BED_UNTIL -> KidsTimeChoices(R.string.kids_time_until, BED_UNTIL_CHOICES, limits.bedUntil, { clock(it) }, null, { pick = null }) {
            if (it != null) set(limits.copy(bedUntil = it))
        }
    }
}

/** One pick list, on the choice in use; [off] is its first row when it can be switched off. */
@Composable
private fun KidsTimeChoices(
    title: Int, choices: List<Int>, current: Int?, label: @Composable (Int) -> String, off: String?, onDismiss: () -> Unit, onPick: (Int?) -> Unit
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.tryRequestFocus() }
    NuvioMenuDialog(stringResource(title), onDismiss) {
        if (off != null) NuvioMenuRow(off, onClick = { onPick(null) }, modifier = if (current == null) Modifier.focusRequester(focus) else Modifier)
        choices.forEach { choice ->
            NuvioMenuRow(label(choice), onClick = { onPick(choice) }, modifier = if (choice == current) Modifier.focusRequester(focus) else Modifier)
        }
    }
}

/** [minuteOfDay] as the device writes times. */
@Composable
private fun clock(minuteOfDay: Int): String {
    val time = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, minuteOfDay / 60); set(Calendar.MINUTE, minuteOfDay % 60) }
    return DateFormat.getTimeFormat(LocalContext.current).format(time.time)
}

/**
 * Time's Up over all of Nuvio while the profile in use is closed. Back does nothing: it takes the PIN for more time, or
 * another profile ([onSwitchProfile]).
 */
@Composable
fun KidsTimeUpHost(onSwitchProfile: () -> Unit) {
    val context = LocalContext.current
    val profileManager = remember {
        EntryPointAccessors.fromApplication(context.applicationContext, LiveTvStartupEntryPoint::class.java).profileManager()
    }
    val profileId by profileManager.activeProfileId.collectAsState()
    val profiles by profileManager.profiles.collectAsState()
    LaunchedEffect(profileId) { KidsTime.refresh(context) }
    val reason = KidsTime.timeUp.collectAsState().value ?: return

    var asking by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false)
    ) {
        LaunchedEffect(Unit) { focus.tryRequestFocus() }
        Box(
            Modifier.fillMaxSize().pageBackground().onPreviewKeyEvent { KeyEvent.isMediaSessionKey(it.nativeKeyEvent.keyCode) },
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier.width(NuvioMenuWidth),
                verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(R.string.kids_time_up), style = MaterialTheme.typography.headlineLarge, color = NuvioTheme.colors.TextPrimary)
                Text(
                    stringResource(if (reason == KidsTimeUp.BEDTIME) R.string.kids_time_up_bedtime else R.string.kids_time_up_limit),
                    style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary, textAlign = TextAlign.Center
                )
                NuvioMenuRow(stringResource(R.string.kids_time_more), onClick = { asking = true }, modifier = Modifier.focusRequester(focus))
                if (profiles.size > 1) NuvioMenuRow(stringResource(R.string.kids_time_switch), onClick = onSwitchProfile)
            }
        }
        if (asking) AppPinDialog(
            stringResource(R.string.kids_time_more), stringResource(R.string.kids_time_more_sub),
            onUnlocked = { asking = false; choosing = true }, onDismiss = { asking = false }
        )
        if (choosing) NuvioMenuDialog(stringResource(R.string.kids_time_more), onDismiss = { choosing = false }) {
            MORE_CHOICES.forEach { minutes ->
                NuvioMenuRow(formatRuntimeMinutes(minutes).orEmpty(), onClick = { choosing = false; KidsTime.giveMore(context, minutes) })
            }
            NuvioMenuRow(stringResource(R.string.kids_time_rest_of_day), onClick = { choosing = false; KidsTime.giveMore(context, null) })
        }
    }
}
