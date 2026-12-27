package com.nuvio.tv.ui.screens.experimental

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ActiveProfile
import com.nuvio.tv.core.web.WebProfiles
import com.nuvio.tv.ui.screens.settings.SettingsActionRow

/** Experimental › Settings: the Web page. */
val WEB_EXPERIMENTS = ExperimentalSection(R.string.cloud_library_type_web, emptyList()) { SignOutRow() }

@Composable
private fun SignOutRow() {
    val context = LocalContext.current
    val done = stringResource(R.string.web_signed_out)
    SettingsActionRow(
        title = stringResource(R.string.web_sign_out), subtitle = stringResource(R.string.web_sign_out_sub), value = null,
        onClick = { WebProfiles.signOut(context, ActiveProfile.id) { Toast.makeText(context, done, Toast.LENGTH_SHORT).show() } }
    )
}
