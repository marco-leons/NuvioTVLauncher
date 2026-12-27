package com.nuvio.tv.ui.screens.gaming

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.appstore.AppStore
import com.nuvio.tv.core.gaming.GamingParts
import com.nuvio.tv.core.gaming.moonlight.GamingPc
import com.nuvio.tv.core.gaming.moonlight.MoonlightBook
import com.nuvio.tv.core.gaming.moonlight.MoonlightPcs
import com.nuvio.tv.core.gaming.moonlight.PairResult
import com.nuvio.tv.core.gaming.moonlight.PcGame
import com.nuvio.tv.core.gaming.moonlight.PcState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One PC on the page. [state] is null until it has been asked; then [answers] says whether it is on. */
data class ShownPc(val pc: GamingPc, val asked: Boolean = false, val state: PcState? = null, val games: List<PcGame> = emptyList()) {
    val answers: Boolean get() = state != null
    val paired: Boolean get() = pc.paired && (state?.paired ?: true)
    val running: PcGame? get() = games.firstOrNull { it.id == state?.running }
}

@HiltViewModel
class PcGamesViewModel @Inject constructor(@ApplicationContext private val context: Context, private val store: AppStore) : ViewModel() {
    private val network by lazy { MoonlightPcs(context) }
    private val asked = MutableStateFlow<Map<String, ShownPc>>(emptyMap())
    val saved: StateFlow<List<GamingPc>> = MoonlightBook.pcs(context)
    val answers: StateFlow<Map<String, ShownPc>> = asked
    private val seen = MutableStateFlow<List<GamingPc>>(emptyList())
    /** PCs on the network that aren't on the page yet. */
    val nearby: StateFlow<List<GamingPc>> = seen

    /** Keeps looking at the PCs, only while the page is on the screen. */
    suspend fun whileOpen() = coroutineScope {
        if (!GamingParts.has(context, GamingParts.MOONLIGHT)) return@coroutineScope
        launch { network.nearby().collect { launch { meet(it) } } }
        while (true) {
            saved.value.map { launch { look(it) } }.forEach { it.join() }
            delay(LOOK_AGAIN_MS)
        }
    }

    /** One that announces itself: a new one, or a known one that has another address since. */
    private suspend fun meet(found: GamingPc) {
        val pc = try { network.at("${found.host}:${found.port}") } catch (e: CancellationException) { throw e } catch (_: Exception) { return }
        val known = saved.value.firstOrNull { it.id == pc.id }
        if (known == null) seen.update { list -> list.filter { it.id != pc.id } + pc }
        else if (known.host != pc.host || known.port != pc.port) {
            val moved = known.copy(host = pc.host, port = pc.port)
            MoonlightBook.save(context, moved)
            look(moved)
        }
    }

    private suspend fun look(pc: GamingPc) {
        val state = network.look(pc)
        val before = asked.value[pc.id]
        val games = when {
            state?.paired != true || !pc.paired -> before?.games.orEmpty()
            before != null && before.games.isNotEmpty() && before.answers -> before.games
            else -> try { network.games(state.pc) } catch (e: CancellationException) { throw e } catch (_: Exception) { before?.games.orEmpty() }
        }
        val current = saved.value.firstOrNull { it.id == pc.id } ?: return // Removed meanwhile
        if (state != null && state.pc != current && current == pc) MoonlightBook.save(context, state.pc)
        asked.update { it + (pc.id to ShownPc(state?.pc ?: pc, asked = true, state, games)) }
    }

    fun lookAgain(pc: GamingPc) { viewModelScope.launch { look(pc) } }

    suspend fun cover(pc: GamingPc, game: PcGame): File? = network.cover(pc, game)

    /** Adds the PC at a typed address. False when nothing answers there. */
    suspend fun find(host: String): GamingPc? = try { network.at(host) } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

    /** Pairs, and puts the PC on the page when that worked. */
    suspend fun pair(pc: GamingPc, pin: String): PairResult {
        val (result, paired) = try { network.pair(pc, pin) } catch (e: CancellationException) { throw e } catch (_: Exception) { PairResult.FAILED to pc }
        if (result == PairResult.PAIRED) {
            MoonlightBook.save(context, paired)
            seen.update { list -> list.filter { it.id != pc.id } }
            lookAgain(paired)
        }
        return result
    }

    fun remove(pc: GamingPc) {
        MoonlightBook.remove(context, pc)
        asked.update { it - pc.id }
    }

    fun wake(pc: GamingPc) { viewModelScope.launch { network.wake(pc) } }

    /** Closes the game that is on. */
    suspend fun quit(pc: GamingPc): Boolean = network.quit(pc).also { look(pc) }

    /** False when the TV has no Play Store. */
    fun openStore(packageName: String): Boolean = store.openInPlay(packageName)

    private companion object { const val LOOK_AGAIN_MS = 8_000L }
}
