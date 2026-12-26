package com.nuvio.tv.mobile.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nuvio.tv.mobile.MobileMode

/** The alarm for the next [PhoneAlerts] notification, and what loses it: a restart, an update or a changed clock. */
class PhoneAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!MobileMode.isPhoneDevice(context)) return
        if (intent.action == PhoneAlerts.ACTION_FIRE) PhoneAlerts.fire(context) else PhoneAlerts.arm(context)
    }
}
