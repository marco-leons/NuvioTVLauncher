package com.nuvio.tv.core.phonelink

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.MainActivity
import com.nuvio.tv.core.launcher.HomeForegroundDelivery
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.mobile.MobileMode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A phone this TV was paired with. */
data class PairedPhone(val id: String, val name: String, val connected: Boolean)

/** The TV's end of the connection to phones: runs from start-up as long as the app does, unless switched off in Settings. */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class PhoneLinkHost @Inject constructor(
    @ApplicationContext private val context: Context,
    private val features: Provider<Set<@JvmSuppressWildcards PhoneLinkFeature>>,
    private val profiles: Provider<ProfileManager>,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("phone_link_tv", Context.MODE_PRIVATE)
    private val paired by lazy { PairedDevices(context) }
    private val byPrefix by lazy { features.get().associateBy { it.prefix } }
    private val running = MutableStateFlow<PhoneLinkServer?>(null)
    private var announcement: TvAnnouncement? = null
    private var profileNews: Job? = null

    private val switchedOn = MutableStateFlow(prefs.getBoolean(ON, true))
    val enabled: StateFlow<Boolean> = switchedOn

    /** The code to show while a phone pairs. */
    val prompt: StateFlow<PhonePairingPrompt?> =
        running.flatMapLatest { it?.prompt ?: flowOf(null) }.stateIn(scope, SharingStarted.Eagerly, null)

    val phones: StateFlow<List<PairedPhone>> by lazy {
        combine(paired.all, running.flatMapLatest { it?.connected ?: flowOf(emptySet()) }) { all, connected ->
            all.map { PairedPhone(it.id, it.name, it.id in connected) }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())
    }

    /** Starts it on a TV; a phone is the other end. */
    fun start() {
        if (MobileMode.isPhoneDevice(context) || !switchedOn.value) return
        scope.launch { runCatching { listen() }.onFailure { Log.w(TAG, "Not started", it) } }
    }

    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean(ON, on).apply()
        switchedOn.value = on
        if (on) start() else scope.launch { shut() }
    }

    /** To every connected phone, or only the one with the id [to]; false when there is none. */
    fun send(type: String, body: JsonObject, to: String? = null): Boolean = running.value?.send(type, body, to) == true

    /** Takes a phone off the list: it has to pair again. */
    fun forget(id: String) {
        paired.remove(id)
        running.value?.disconnect(id)
    }

    /** Closes the code without letting the phone in. */
    fun refusePairing() { running.value?.refusePairing() }

    @Synchronized
    private fun listen() {
        if (running.value != null) return
        val identity = PhoneLinkIdentity.load(context.noBackupFilesDir)
        val name = deviceName(context)
        val server = PhoneLinkServer(identity, paired, name, ::welcome, ::showApp, { type, body, from ->
            val feature = byPrefix[type.substringBefore('.')] ?: throw PhoneLinkException(PhoneLinkException.UNKNOWN_TYPE)
            feature.onMessage(type, body, from)
        })
        val port = server.start()
        running.value = server
        announcement = TvAnnouncement(context, name, identity.id, port)
        profileNews = scope.launch {
            val manager = profiles.get()
            combine(manager.activeProfileId, manager.profiles) { _, _ -> profile() }.distinctUntilChanged().drop(1).collect { server.send("link.profile", it) }
        }
    }

    @Synchronized
    private fun shut() {
        profileNews?.cancel()
        announcement?.close()
        announcement = null
        running.value?.stop()
        running.value = null
    }

    private fun welcome(): JsonObject = buildJsonObject {
        put("version", BuildConfig.VERSION_NAME)
        put("features", JsonArray(byPrefix.keys.map(::JsonPrimitive)))
        profile().forEach { (key, value) -> put(key, value) }
    }

    private fun profile(): JsonObject = buildJsonObject {
        val manager = profiles.get()
        put("profileId", manager.activeProfileId.value)
        put("profile", manager.activeProfile?.name.orEmpty())
    }

    /** Brings Nuvio to the front. Android can refuse that to an app that isn't the TV's launcher. */
    internal suspend fun showApp(): Boolean {
        if (HomeForegroundDelivery.isResumed) return true
        withContext(Dispatchers.Main) {
            runCatching {
                context.startActivity(
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                )
            }
        }
        return withTimeoutOrNull(4_000) { while (!HomeForegroundDelivery.isResumed) delay(100); true } == true
    }

    private companion object {
        const val TAG = "PhoneLink"
        const val ON = "enabled"
    }
}

/** What this device is called in its own settings, or its model. */
internal fun deviceName(context: Context): String =
    runCatching { Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()?.cleanName() ?: Build.MODEL.cleanName() ?: "Android"
