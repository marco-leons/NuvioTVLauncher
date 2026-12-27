package com.nuvio.tv.core.gaming.retro

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.lifecycleScope
import com.nuvio.tv.R
import com.nuvio.tv.core.gaming.GameActivity
import com.nuvio.tv.core.gaming.GamingChoices
import com.nuvio.tv.core.gaming.GamingParts
import com.nuvio.tv.core.gaming.RetroPicture
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.screens.gaming.GameProblemDialog
import com.nuvio.tv.ui.screens.gaming.RetroMenu
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.ShaderConfig
import com.swordfish.libretrodroid.Variable
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Plays one old game. Back opens its menu, and leaving keeps the place it was at. */
@AndroidEntryPoint
class RetroActivity : GameActivity() {
    /** The engine runs while this is resumed: not behind the menu. */
    private class Running : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
        fun to(state: Lifecycle.State) { if (lifecycle.currentState != Lifecycle.State.DESTROYED && lifecycle.currentState != state) lifecycle.currentState = state }
    }

    private lateinit var game: RetroGame
    private lateinit var saves: RetroSaves
    private val running = Running()
    private val players = RetroPlayers()
    private val held = HashSet<Pair<Int, Int>>()

    private var view by mutableStateOf<GLRetroView?>(null)
    private var started by mutableStateOf(false)
    private var menu by mutableStateOf(false)
    private var failed by mutableStateOf(false)
    private var kept by mutableStateOf(false)
    /** The place the game is at while its menu is open. */
    private var place: ByteArray? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val file = intent.getStringExtra(FILE)?.let(::File)
        val system = intent.getStringExtra(SYSTEM)?.let { name -> RetroSystem.entries.firstOrNull { it.name == name } }
        if (file == null || system == null) return finish()
        game = RetroGame(file, system, intent.getStringExtra(INSIDE))
        saves = RetroSaves(saveFolder(this), game)
        kept = saves.kept.exists
        lifecycleScope.launch { start(goOn = savedInstanceState != null || intent.getBooleanExtra(GO_ON, true)) }
        show {
            Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) { // theme-check: ok, black around a picture
                view?.let { retro -> AndroidView({ retro }, Modifier.fillMaxSize()) }
                if (!started && !failed) LoadingIndicator()
            }
            if (failed) GameProblemDialog(game.name, R.string.gaming_retro_failed) { finish() }
            else if (menu) {
                LaunchedEffect(Unit) { pauseGame() }
                RetroMenu(
                    game.name, kept, onResume = ::closeMenu,
                    onKeep = { place?.let { keep(saves.kept, it) }; kept = place != null || kept; closeMenu() },
                    onReturn = { closeMenu(); saves.kept.read()?.let(::goBackTo) },
                    onRestart = { closeMenu(); view?.reset() },
                    onLeave = ::finish
                )
            }
        }
    }

    private suspend fun start(goOn: Boolean) {
        val system = File(filesDir, "gaming/system")
        val rom = withContext(Dispatchers.IO) {
            runCatching {
                writes.withLock { } // The game that was just left is still saving
                system.mkdirs()
                if (game.system == RetroSystem.PLAYSTATION) game.file.parentFile?.let { RetroLibrary.copyStartupFiles(it, system) }
                RetroLibrary.ready(game, File(cacheDir, "gaming_game")).takeIf { it.canRead() }
            }.getOrNull()
        }
        val left = if (goOn) withContext(Dispatchers.IO) { saves.left.read() } else null
        val own = withContext(Dispatchers.IO) { saves.own.read() }
        val core = GamingParts.key(game.system.core)
        if (rom == null || !GamingParts.has(this, GamingParts.RETRO) || !GamingParts.has(this, core)) { failed = true; return }
        val retro = runCatching {
            GamingParts.readyRetro(this)
            GLRetroView(this, GLRetroViewData(this).apply {
                coreFilePath = GamingParts.path(this@RetroActivity, core)
                gameFilePath = rom.absolutePath
                systemDirectory = system.absolutePath
                savesDirectory = system.absolutePath
                variables = game.system.variables.map { (key, value) -> Variable(key, value) }.toTypedArray()
                saveRAMState = own
                shader = shader(GamingChoices.retro.get(this@RetroActivity))
                rumbleEventsEnabled = false
            }).also { running.lifecycle.addObserver(it) }
        }.onFailure { Log.w(TAG, "Not started", it) }.getOrNull()
        if (retro == null) { failed = true; return }
        lifecycleScope.launch { retro.getGLRetroErrors().first(); failed = true }
        running.to(if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && !menu) Lifecycle.State.RESUMED else Lifecycle.State.CREATED)
        view = retro
        retro.getGLRetroEvents().first { it is GLRetroView.GLRetroEvents.FrameRendered }
        left?.let(::goTo)
        started = true
    }

    /** Once the game moves again after its menu: a stopped one has no picture to put the place in. */
    private fun goBackTo(state: ByteArray) {
        val retro = view ?: return
        lifecycleScope.launch {
            retro.getGLRetroEvents().drop(1).first { it is GLRetroView.GLRetroEvents.FrameRendered }
            goTo(state)
        }
    }

    private fun goTo(state: ByteArray) {
        if (runCatching { view?.unserializeState(state) }.getOrNull() != true) Toast.makeText(this, R.string.gaming_retro_place_lost, Toast.LENGTH_LONG).show()
    }

    /** Stops the game where it is. Its place is read first: a stopped game can't tell it any more. */
    private fun pauseGame() {
        val retro = view
        if (retro != null && started && !failed && running.lifecycle.currentState == Lifecycle.State.RESUMED) {
            releaseAll()
            place = runCatching { retro.serializeState() }.getOrNull()?.takeIf { it.isNotEmpty() }
            val own = runCatching { retro.serializeSRAM() }.getOrNull()
            place?.let { keep(saves.left, it) }
            own?.let { keep(saves.own, it) }
        }
        running.to(Lifecycle.State.CREATED)
    }

    private fun closeMenu() {
        menu = false
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) running.to(Lifecycle.State.RESUMED)
    }

    /** Saving outlives this screen: leaving must not cut it off. */
    private fun keep(save: RetroSaves.Save, bytes: ByteArray) {
        saver.launch { writes.withLock { if (!save.write(bytes)) Log.w(TAG, "Not saved") } }
    }

    override fun onResume() {
        super.onResume()
        if (view != null && !menu && !isFinishing) running.to(Lifecycle.State.RESUMED)
    }

    override fun onPause() {
        pauseGame()
        super.onPause()
    }

    override fun onDestroy() {
        if (view != null) running.to(Lifecycle.State.DESTROYED)
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val gamepad = isGamepad(event.device)
        if (isForTv(event.keyCode)) return super.dispatchKeyEvent(event)
        if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_MENU || event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (event.action == KeyEvent.ACTION_UP) if (started) menu = true else finish()
            return true
        }
        val button = RetroControls.button(event.keyCode, gamepad) ?: return super.dispatchKeyEvent(event)
        if (event.repeatCount == 0) press(players.of(event.deviceId, gamepad), button, event.action == KeyEvent.ACTION_DOWN)
        return true
    }

    private fun press(player: Int, button: Int, down: Boolean) {
        if (down == (player to button in held)) return
        if (down) held.add(player to button) else held.remove(player to button)
        view?.sendKeyEvent(if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, button, player)
        // Select and Start together is the menu, for a controller without a button for it.
        if (down && started && (player to KeyEvent.KEYCODE_BUTTON_START) in held && (player to KeyEvent.KEYCODE_BUTTON_SELECT) in held) menu = true
    }

    private fun releaseAll() {
        held.toList().forEach { (player, button) -> press(player, button, down = false) }
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!isGamepad(event.device) || event.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(event)
        val retro = view ?: return true
        val player = players.of(event.deviceId, isGamepad = true)
        val x = event.getAxisValue(MotionEvent.AXIS_X)
        val y = event.getAxisValue(MotionEvent.AXIS_Y)
        val (left, up) = RetroControls.arrows(event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y), x, y, game.system.stick)
        retro.sendMotionEvent(GLRetroView.MOTION_SOURCE_DPAD, left, up, player)
        retro.sendMotionEvent(GLRetroView.MOTION_SOURCE_ANALOG_LEFT, x, y, player)
        retro.sendMotionEvent(GLRetroView.MOTION_SOURCE_ANALOG_RIGHT, event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ), player)
        trigger(event, player, KeyEvent.KEYCODE_BUTTON_L2, MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE)
        trigger(event, player, KeyEvent.KEYCODE_BUTTON_R2, MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS)
        return true
    }

    /** Only for a controller whose triggers are axes; the others send a button. */
    private fun trigger(event: MotionEvent, player: Int, button: Int, vararg axes: Int) {
        val device = event.device ?: return
        val own = axes.filter { device.getMotionRange(it) != null }
        if (own.isNotEmpty()) press(player, button, own.maxOf { event.getAxisValue(it) } >= RetroControls.TRIGGER)
    }

    companion object {
        private const val TAG = "RetroActivity"
        private const val FILE = "file"
        private const val SYSTEM = "system"
        private const val INSIDE = "inside"
        private const val GO_ON = "goOn"
        private val saver = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val writes = Mutex()

        fun saveFolder(context: Context) = File(context.filesDir, "gaming/saves")

        /** Starts [game]; [goOn] where it was left, else from its beginning. */
        fun open(context: Context, game: RetroGame, goOn: Boolean = true) = context.startActivity(
            Intent(context, RetroActivity::class.java).putExtra(FILE, game.file.absolutePath).putExtra(SYSTEM, game.system.name)
                .putExtra(INSIDE, game.inside).putExtra(GO_ON, goOn)
        )

        private fun shader(picture: RetroPicture): ShaderConfig = when (picture) {
            RetroPicture.SHARP -> ShaderConfig.Sharp
            RetroPicture.SMOOTH -> ShaderConfig.Default
            RetroPicture.OLD_TV -> ShaderConfig.CRT
            RetroPicture.HANDHELD -> ShaderConfig.LCD
        }
    }
}
