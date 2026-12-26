package com.nuvio.tv.core.cast

import android.content.Context
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions
import com.google.android.gms.cast.framework.media.NotificationOptions

/** How Google's Cast library runs here; the manifest names this class. Its notification also keeps [CastRelay] alive with the app in the background. */
class NuvioCastOptions : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions {
        val open = "com.nuvio.tv.MainActivity"
        return CastOptions.Builder()
            .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            .setCastMediaOptions(
                CastMediaOptions.Builder()
                    .setNotificationOptions(NotificationOptions.Builder().setTargetActivityClassName(open).build())
                    .build()
            )
            // The stream comes through this phone, so a session can't go on after the app was closed.
            .setResumeSavedSession(false)
            .setEnableReconnectionService(false)
            .setStopReceiverApplicationWhenEndingSession(true)
            .build()
    }

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}
