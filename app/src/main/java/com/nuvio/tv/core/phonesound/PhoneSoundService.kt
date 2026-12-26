package com.nuvio.tv.core.phonesound

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nuvio.tv.MainActivity
import com.nuvio.tv.R
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Keeps [PhoneSoundPlayer] going with the app in the background or the screen off, with a notification to stop it. */
@AndroidEntryPoint
class PhoneSoundService : Service() {
    @Inject lateinit var player: PhoneSoundPlayer
    private val scope = MainScope()
    private var watching: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.listen_on_phone), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, PhoneSoundService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        try {
            startForeground(
                NOTIFICATION,
                NotificationCompat.Builder(this, CHANNEL)
                    .setContentTitle(getString(R.string.listen_notification))
                    .setSmallIcon(R.drawable.ic_splash_logo)
                    .setContentIntent(open)
                    .addAction(0, getString(R.string.listen_stop), stop)
                    .setOngoing(true)
                    .setSilent(true)
                    .build()
            )
        } catch (e: Exception) {
            Log.w("PhoneSound", "Not allowed in the background: ${e.javaClass.simpleName}")
        }
        if (intent?.action == STOP) player.stop()
        // Only from here: a service that is stopped before it could show its notification takes the app down with it.
        if (watching == null) watching = scope.launch {
            player.state.first { !it.listening }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "phone_sound"
        private const val NOTIFICATION = 9531
        private const val STOP = "stop"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, PhoneSoundService::class.java)) }
        }
    }
}
