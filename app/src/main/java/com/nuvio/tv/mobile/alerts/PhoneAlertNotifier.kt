package com.nuvio.tv.mobile.alerts

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import dagger.hilt.android.EntryPointAccessors
import java.util.Date

/** Draws the phone's notifications. A tap opens it on the TV when the phone has one, and Watch Here on the phone. */
internal object PhoneAlertNotifier {
    private const val CHANNEL = "phone_alerts"

    fun show(context: Context, alert: PhoneAlert) {
        val text = context.withAppLocale()
        val time = DateFormat.getTimeFormat(context).format(Date(alert.startMs))
        show(
            context, alert.id, alert.title,
            if (alert.channelName == null) text.getString(R.string.phone_alerts_starts, time)
            else text.getString(R.string.phone_alerts_starts_on, time, alert.channelName),
            alert.link
        )
    }

    fun show(context: Context, id: String, title: String, body: String, link: String) {
        if (!PhoneAlerts.allowed(context)) return
        val text = context.withAppLocale()
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, text.getString(R.string.phone_alerts_title), NotificationManager.IMPORTANCE_HIGH))
        }
        fun open(onTv: Boolean) = PendingIntent.getActivity(
            context, 0, PhoneAlertOpenActivity.intent(context, id, link, onTv), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val hasTv = hasTv(context)
        val built = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_splash_logo)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open(onTv = hasTv))
            .setAutoCancel(true)
        if (hasTv) {
            built.addAction(0, text.getString(R.string.phone_alerts_open_tv), open(onTv = true))
            built.addAction(0, text.getString(R.string.phone_alerts_watch_here), open(onTv = false))
        }
        manager.notify(id, 0, built.build())
    }

    /** Also takes away the notification whose button was pressed: Android only does that for a tap on the text. */
    fun remove(context: Context, id: String) = context.getSystemService(NotificationManager::class.java).cancel(id, 0)

    private fun hasTv(context: Context): Boolean = runCatching {
        EntryPointAccessors.fromApplication(context.applicationContext, PhoneAlertsEntryPoint::class.java).tvLink().selectedId.value != null
    }.getOrDefault(false)
}
