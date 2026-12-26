package com.nuvio.tv.core.tvremote

import android.content.Context
import com.nuvio.tv.core.launcher.ActionExecutionResult
import com.nuvio.tv.core.launcher.ButtonAction
import com.nuvio.tv.core.launcher.ButtonActionExecutor
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.core.phonelink.PhoneLinkFeature
import com.nuvio.tv.core.phonelink.PhoneLinkHost
import com.nuvio.tv.core.phonelink.PhoneLinkPeer
import com.nuvio.tv.core.phonelink.text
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The TV's side of the phone remote. `remote.key` presses a button (`code`, `press`: tap, down or up), `remote.open`
 * runs a Button Mapper action, `remote.text` fills the open text box and `remote.done` presses its keyboard's last key.
 * While a phone shows the remote it sends `remote.watch` every [WATCH_MS] and gets `remote.state` when something changes.
 */
@Singleton
internal class TvRemoteFeature @Inject constructor(
    @ApplicationContext context: Context,
    private val host: Provider<PhoneLinkHost>,
    private val actions: Provider<ButtonActionExecutor>,
) : PhoneLinkFeature {
    override val prefix = "remote"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val keys = TvKeys(context, scope, { actions.get() })
    private val textBox = TvTextBox()
    private var watching: Job? = null
    private var lastWatch = 0L
    private var told: JsonObject? = null

    override suspend fun onMessage(type: String, body: JsonObject, from: PhoneLinkPeer): JsonObject? = withContext(Dispatchers.Main) {
        when (type) {
            "remote.key" -> {
                val code = body.number("code")?.takeIf { it in TvKeys.ALLOWED } ?: throw PhoneLinkException(PhoneLinkException.FAILED)
                val worked = when (body.text("press")) {
                    "down" -> keys.down(code)
                    "up" -> { keys.up(code); true }
                    else -> keys.tap(code)
                }
                if (!worked) throw PhoneLinkException(OTHER_APP)
                null
            }
            "remote.open" -> {
                val action = body.text("action")?.let(ButtonAction::fromStorageKey) ?: throw PhoneLinkException(PhoneLinkException.FAILED)
                if (actions.get().execute(action) is ActionExecutionResult.Failed) throw PhoneLinkException(PhoneLinkException.FAILED)
                null
            }
            "remote.text" -> {
                if (!textBox.write(body.number("box") ?: 0, body.text("text").orEmpty())) throw PhoneLinkException(NO_TEXT_BOX)
                null
            }
            "remote.done" -> {
                if (!textBox.finish(body.number("box") ?: 0)) throw PhoneLinkException(NO_TEXT_BOX)
                null
            }
            "remote.watch" -> { watch(); state() }
            else -> throw PhoneLinkException(PhoneLinkException.UNKNOWN_TYPE)
        }
    }

    /** Looks at the screen for as long as a phone asks to know. */
    private fun watch() {
        lastWatch = System.nanoTime()
        if (watching?.isActive == true) return
        watching = scope.launch {
            while (System.nanoTime() - lastWatch < 2 * WATCH_MS * 1_000_000) {
                delay(LOOK_MS)
                val now = state()
                if (now != told && host.get().send("remote.state", now)) told = now
            }
            keys.release()
            textBox.forget()
            told = null
        }
    }

    private fun state(): JsonObject = buildJsonObject {
        val here = OwnWindows.focused() != null
        put("nuvio", here)
        put("overOthers", TvKeys.worksOverOtherApps())
        if (here) textBox.read()?.let { box ->
            put("text", buildJsonObject {
                put("box", box.box)
                box.text?.let { put("text", it) }
                put("secret", box.secret)
                put("numbers", box.numbers)
                put("action", box.action)
            })
        }
    }

    private fun JsonObject.number(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull

    companion object {
        /** Another app is in front and this TV doesn't let Nuvio press that button there. */
        const val OTHER_APP = "other_app"
        const val NO_TEXT_BOX = "no_text_box"
        const val WATCH_MS = 5_000L
        private const val LOOK_MS = 250L
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface TvRemoteModule {
    @Binds
    @IntoSet
    fun remote(feature: TvRemoteFeature): PhoneLinkFeature
}
