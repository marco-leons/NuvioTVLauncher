package com.nuvio.tv.ui.screens.gaming

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.gaming.PuzzleLevel
import com.nuvio.tv.core.gaming.chess.ChessBoard
import com.nuvio.tv.core.gaming.chess.ChessMove
import com.nuvio.tv.core.gaming.chess.ChessPuzzle
import com.nuvio.tv.core.gaming.chess.Lichess
import com.nuvio.tv.core.gaming.chess.LichessAccount
import com.nuvio.tv.core.gaming.chess.LichessGame
import com.nuvio.tv.core.gaming.chess.LichessPerson
import com.nuvio.tv.core.gaming.chess.LichessPlayedGame
import com.nuvio.tv.core.gaming.chess.LichessSignIn
import com.nuvio.tv.core.gaming.chess.LichessTvScene
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PuzzleStage { YOUR_TURN, WRONG, REPLYING, SOLVED, SHOWN }

/** A puzzle on the board. [done] counts the moves of its solution that were played. */
data class PuzzlePlay(val puzzle: ChessPuzzle, val board: ChessBoard = puzzle.board, val last: ChessMove? = puzzle.last, val done: Int = 0, val stage: PuzzleStage = PuzzleStage.YOUR_TURN) {
    val white: Boolean get() = puzzle.board.whiteToMove
    val next: ChessMove? get() = puzzle.solution.getOrNull(done)

    /** The player's try. Another mate than the solution's is as good. */
    fun tried(move: ChessMove): PuzzlePlay {
        val after = board.after(move)
        return if (move == next || done == puzzle.solution.lastIndex && after.isMate) played(move) else copy(stage = PuzzleStage.WRONG)
    }

    fun played(move: ChessMove): PuzzlePlay {
        val count = done + 1
        val stage = if (count >= puzzle.solution.size) PuzzleStage.SOLVED else if (count % 2 == 1) PuzzleStage.REPLYING else PuzzleStage.YOUR_TURN
        return copy(board = board.after(move), last = move, done = count, stage = stage)
    }
}

/** A game of the player's own. [pending] is a move Lichess hasn't confirmed yet. */
data class OwnGame(val game: LichessPlayedGame, val white: Boolean, val heard: Long, val pending: ChessMove? = null) {
    private val moves = game.state.list() + listOfNotNull(pending)
    val board: ChessBoard = moves.fold(if (game.initialFen == "startpos") ChessBoard.start else ChessBoard.of(game.initialFen) ?: ChessBoard.start) { board, move -> board.after(move) }
    val last: ChessMove? = moves.lastOrNull()
    val count: Int = moves.size
    val myTurn: Boolean = !game.state.isOver && board.whiteToMove == white && pending == null
    val opponent: LichessPerson = if (white) game.black else game.white
    val drawOffered: Boolean = if (white) game.state.blackOffersDraw else game.state.whiteOffersDraw

    /** Milliseconds left for one side at [now]. Null in a game without a clock. */
    fun left(ofWhite: Boolean, now: Long): Long? {
        val at = if (ofWhite) game.state.wtime else game.state.btime
        if (at <= 0 && !game.state.isOver || at >= NO_CLOCK) return null
        val ticks = count >= 2 && !game.state.isOver && board.whiteToMove == ofWhite
        return (if (ticks) at - (now - heard) else at).coerceAtLeast(0)
    }

    private companion object { const val NO_CLOCK = 2_147_000_000L }
}

data class ChessState(
    val puzzle: PuzzlePlay? = null, val puzzleLoading: Boolean = false, val puzzleFailed: Boolean = false, val solved: Int = 0,
    val scene: LichessTvScene? = null, val sceneFailed: Boolean = false,
    val signedIn: Boolean = false, val me: LichessPerson? = null, val games: List<LichessGame>? = null, val seeking: Boolean = false, val opened: String? = null, val own: OwnGame? = null,
    @param:StringRes val problem: Int? = null
)

@HiltViewModel
class ChessViewModel @Inject constructor(private val account: LichessAccount) : ViewModel() {
    private val lichess: Lichess get() = account.lichess
    private val shown = MutableStateFlow(ChessState())
    val state: StateFlow<ChessState> = shown
    private var puzzleWork: Job? = null
    private var puzzleLevel: PuzzleLevel? = null
    private var seek: Job? = null

    init {
        viewModelScope.launch {
            account.signedIn.collect { on ->
                if (!on) seek?.cancel()
                shown.update { it.copy(signedIn = on, me = null, games = null, opened = null, own = null, seeking = false, problem = null) }
                if (on) refresh()
            }
        }
    }

    // ---- Puzzles ----

    fun nextPuzzle(level: PuzzleLevel) {
        puzzleWork?.cancel()
        puzzleLevel = level
        shown.update { it.copy(puzzleLoading = true, puzzleFailed = false) }
        puzzleWork = viewModelScope.launch {
            val next = attempt { lichess.puzzle(level.key) }
            shown.update { it.copy(puzzle = next?.let { puzzle -> PuzzlePlay(puzzle) } ?: it.puzzle, puzzleLoading = false, puzzleFailed = next == null) }
        }
    }

    /** The puzzle on the page stays until [level] is another one. */
    fun keepPuzzle(level: PuzzleLevel) { if (level != puzzleLevel) nextPuzzle(level) }

    fun tryMove(move: ChessMove) {
        val play = shown.value.puzzle?.takeIf { it.stage == PuzzleStage.YOUR_TURN || it.stage == PuzzleStage.WRONG } ?: return
        val now = play.tried(move)
        shown.update { it.copy(puzzle = now, solved = it.solved + if (now.stage == PuzzleStage.SOLVED) 1 else 0) }
        if (now.stage == PuzzleStage.REPLYING) puzzleWork = viewModelScope.launch {
            delay(REPLY_MS)
            now.next?.let { reply -> shown.update { it.copy(puzzle = now.played(reply)) } }
        }
    }

    /** Plays the rest of the solution on the board. */
    fun showSolution() {
        val play = shown.value.puzzle ?: return
        puzzleWork?.cancel()
        puzzleWork = viewModelScope.launch {
            var now = play
            while (true) {
                now = now.played(now.next ?: break)
                shown.update { it.copy(puzzle = now.copy(stage = PuzzleStage.SHOWN)) }
                delay(REPLY_MS)
            }
        }
    }

    // ---- Lichess TV ----

    /** Follows the game on Lichess TV, only while it is on the screen. */
    suspend fun watch() {
        while (true) {
            keep { lichess.tv().collect { scene -> shown.update { it.copy(scene = scene, sceneFailed = false) } } }
            shown.update { it.copy(sceneFailed = true) }
            delay(AGAIN_MS)
        }
    }

    // ---- The player's own games ----

    suspend fun finishSignIn(signIn: LichessSignIn, code: String): Boolean = attempt { account.finish(signIn, code) } != null

    fun signOut() { viewModelScope.launch { account.signOut() } }

    fun refresh() { viewModelScope.launch { load() } }

    private suspend fun load() {
        try {
            val me = shown.value.me ?: lichess.account()
            val games = lichess.games()
            shown.update { it.copy(me = me, games = games, problem = null) }
        } catch (e: CancellationException) { throw e } catch (refused: Lichess.Refused) {
            if (refused.code == 401) account.signOut() // The player took the TV's access away on lichess.org
            else shown.update { it.copy(problem = R.string.gaming_chess_unreachable) }
        } catch (_: Exception) { shown.update { it.copy(problem = R.string.gaming_chess_unreachable) } }
    }

    fun playComputer(level: Int) {
        viewModelScope.launch {
            val id = attempt { lichess.playComputer(level) }
            if (id != null) show(id) else shown.update { it.copy(problem = R.string.gaming_chess_not_started) }
        }
    }

    /** Waits for someone to play with until [stopSeeking], and opens the game when it starts. */
    fun findPerson(minutes: Int, increment: Int) {
        seek?.cancel()
        shown.update { it.copy(seeking = true, problem = null) }
        seek = viewModelScope.launch {
            try {
                val before = lichess.games().map { it.gameId }.toSet()
                val asking = launch { lichess.findPerson(minutes, increment) }
                show(lichess.started().first { it !in before })
                asking.cancel()
            } catch (e: CancellationException) { throw e } catch (_: Exception) {
                shown.update { it.copy(problem = R.string.gaming_chess_not_started) }
            } finally { shown.update { it.copy(seeking = false) } }
        }
    }

    fun stopSeeking() { seek?.cancel(); seek = null }

    fun show(id: String) { shown.update { it.copy(opened = id, own = null, problem = null) } }

    fun closeGame() { shown.update { it.copy(opened = null, own = null, problem = null) }; refresh() }

    /** Follows game [id] while it is on the screen, also through a lost connection. */
    suspend fun follow(id: String) {
        while (true) {
            keep {
                val me = shown.value.me ?: lichess.account().also { me -> shown.update { it.copy(me = me) } }
                lichess.game(id).collect { game ->
                    shown.update { if (it.opened == id) it.copy(own = OwnGame(game, game.white.id == me.id, SystemClock.elapsedRealtime()), problem = null) else it }
                }
            }
            if (shown.value.own?.game?.state?.isOver == true) return
            shown.update { it.copy(problem = R.string.gaming_chess_unreachable) }
            delay(AGAIN_MS)
        }
    }

    fun move(move: ChessMove) {
        val own = shown.value.own?.takeIf { it.myTurn } ?: return
        shown.update { it.copy(own = own.copy(pending = move)) }
        viewModelScope.launch {
            if (attempt { lichess.move(own.game.id, move) } == null) shown.update {
                // Back to how it was, unless Lichess told of the move after all.
                if (it.own?.pending == move) it.copy(own = it.own.copy(pending = null), problem = R.string.gaming_chess_not_moved) else it
            }
        }
    }

    fun resign() = act { if (it.count < 2) lichess.abort(it.game.id) else lichess.resign(it.game.id) }
    fun draw() = act { lichess.draw(it.game.id) }

    private fun act(work: suspend (OwnGame) -> Unit) {
        val own = shown.value.own ?: return
        viewModelScope.launch { if (attempt { work(own) } == null) shown.update { it.copy(problem = R.string.gaming_chess_unreachable) } }
    }

    private suspend fun <T : Any> attempt(work: suspend () -> T): T? = try { work() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    private suspend fun keep(work: suspend () -> Unit) { attempt { work() } }

    private companion object {
        const val REPLY_MS = 700L
        const val AGAIN_MS = 4_000L
    }
}
