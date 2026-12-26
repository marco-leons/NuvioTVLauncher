package com.nuvio.tv.core.phonesound

import android.content.Context
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.PhoneLinkFeature
import com.nuvio.tv.core.phonelink.PhoneLinkHost
import com.nuvio.tv.core.phonelink.PhoneLinkPeer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The TV's side of listening on a phone. `sound.state` says whether [LISTEN_ON_PHONE] is on here. `sound.start` sends
 * that phone the sound (`sound.pcm`, [SoundPiece]) and where the picture is (`sound.clock`, [SoundClock]) until
 * `sound.stop`. `sound.time` answers with the TV's clock; a phone that listens asks every few seconds, and when it stops
 * asking the TV has its sound back.
 */
@Singleton
internal class PhoneSoundFeature @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val host: Provider<PhoneLinkHost>,
) : PhoneLinkFeature {
    override val prefix = PREFIX

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var listener: String? = null
    private var sending: Job? = null
    @Volatile private var lastAsked = 0L

    override suspend fun onMessage(type: String, body: JsonObject, from: PhoneLinkPeer): JsonObject? {
        when (type) {
            // What the TV itself sends also comes by here, on the phone.
            SoundPiece.TYPE, SoundClock.TYPE -> return null
            "sound.time" -> {
                val now = PhoneSound.nowUs()
                if (from.id == listener) lastAsked = now
                return buildJsonObject {
                    put("now", now)
                    put("listening", from.id == listener)
                    put("outOfReach", PhoneSound.outOfReach)
                }
            }
            "sound.state" -> return buildJsonObject { put("on", LISTEN_ON_PHONE.on(context).value) }
            "sound.start" -> {
                if (!LISTEN_ON_PHONE.on(context).value) throw PhoneLinkException(SWITCHED_OFF)
                start(from.id)
                return null
            }
            "sound.stop" -> {
                if (from.id == listener) stop()
                return null
            }
            else -> throw PhoneLinkException(PhoneLinkException.UNKNOWN_TYPE)
        }
    }

    @Synchronized
    private fun start(phone: String) {
        sending?.cancel()
        listener = phone
        lastAsked = PhoneSound.nowUs()
        // The player's thread only leaves it here; writing it down and sending it happens on this side.
        val pieces = Channel<Pair<String, () -> JsonObject>>(WAITING, BufferOverflow.DROP_OLDEST)
        PhoneSound.start { type, body -> pieces.trySend(type to body) }
        sending = scope.launch {
            launch { for ((type, body) in pieces) host.get().send(type, body(), to = phone) }
            while (LISTEN_ON_PHONE.on(context).value && PhoneSound.nowUs() - lastAsked < GONE_US) delay(1_000)
            stop(phone)
        }
    }

    @Synchronized
    private fun stop(phone: String? = listener) {
        if (listener != phone) return
        listener = null
        PhoneSound.stop()
        sending?.cancel()
        sending = null
    }

    companion object {
        const val PREFIX = "sound"
        const val SWITCHED_OFF = "switched_off"
        private const val WAITING = 64
        private const val GONE_US = 12_000_000L
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface PhoneSoundModule {
    @Binds
    @IntoSet
    fun phoneSound(feature: PhoneSoundFeature): PhoneLinkFeature
}
