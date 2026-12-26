package com.nuvio.tv.ui.screens.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.ratinglimit.RatingLimit
import com.nuvio.tv.core.ratinglimit.ratingLimitGate
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.components.AppPinDialog
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.util.tryRequestFocus

/** The age limit of each of [profiles]: the PIN first (chosen here if there is none), then a profile, then its limit. */
@Composable
fun AgeLimitsDialog(profiles: List<UserProfile>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var unlocked by remember { mutableStateOf(false) }
    if (!unlocked) {
        AppPinDialog(stringResource(R.string.age_limits_title), stringResource(R.string.age_limits_pin_sub), onUnlocked = { unlocked = true }, onDismiss = onDismiss)
        return
    }
    val gate = remember { ratingLimitGate(context) }
    val limits by gate.limits.collectAsState()
    var picked by remember { mutableStateOf<UserProfile?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(picked) { focus.tryRequestFocus() }
    val none = stringResource(R.string.age_limits_none)
    val profile = picked
    if (profile == null) {
        NuvioMenuDialog(stringResource(R.string.age_limits_title), onDismiss = onDismiss, subtitle = stringResource(R.string.age_limits_pick), suppressFirstKeyUp = false) {
            profiles.forEachIndexed { i, each ->
                NuvioMenuRow(
                    each.name, onClick = { picked = each }, value = limits[each.id]?.label ?: none,
                    modifier = if (i == 0) Modifier.focusRequester(focus) else Modifier
                )
            }
        }
        return
    }
    val current = limits[profile.id]
    NuvioMenuDialog(stringResource(R.string.age_limits_for, profile.name), onDismiss = { picked = null }, suppressFirstKeyUp = false) {
        (listOf(null) + RatingLimit.entries).forEach { limit ->
            NuvioMenuRow(
                limit?.label ?: none, onClick = { gate.setLimit(profile.id, limit); picked = null },
                modifier = if (limit == current) Modifier.focusRequester(focus) else Modifier
            )
        }
    }
}
