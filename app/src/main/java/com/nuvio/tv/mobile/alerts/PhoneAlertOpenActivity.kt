package com.nuvio.tv.mobile.alerts

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.lifecycle.lifecycleScope
import com.nuvio.tv.MainActivity
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch

/**
 * What a tap on a notification starts: nothing to see but a short message. It opens the link on the TV and closes, or
 * opens it in the phone's own app when that was asked or the TV doesn't answer.
 */
class PhoneAlertOpenActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = intent.getStringExtra(LINK) ?: return finish()
        intent.getStringExtra(ID)?.let { PhoneAlertNotifier.remove(this, it) }
        if (!intent.getBooleanExtra(ON_TV, false)) return openHere(link)
        if (savedInstanceState == null) say(R.string.phone_alerts_opening)
        val alerts = EntryPointAccessors.fromApplication(applicationContext, PhoneAlertsEntryPoint::class.java).phoneAlertsLink()
        lifecycleScope.launch {
            if (alerts.openOnTv(link)) return@launch finish()
            say(R.string.phone_alerts_no_tv)
            openHere(link)
        }
    }

    private fun openHere(link: String) {
        startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(link), this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }

    private fun say(@StringRes message: Int) = Toast.makeText(applicationContext, withAppLocale().getString(message), Toast.LENGTH_LONG).show()

    companion object {
        private const val LINK = "link"
        private const val ID = "id"
        private const val ON_TV = "on_tv"

        fun intent(context: Context, id: String, link: String, onTv: Boolean): Intent =
            Intent(context, PhoneAlertOpenActivity::class.java)
                .setData(Uri.fromParts("alert", "$id|$onTv", null)) // Sets the pending intents apart; extras don't
                .putExtra(ID, id).putExtra(LINK, link).putExtra(ON_TV, onTv)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
