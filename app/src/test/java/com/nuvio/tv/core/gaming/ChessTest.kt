package com.nuvio.tv.core.gaming

import com.nuvio.tv.core.gaming.chess.ChessBoard
import com.nuvio.tv.core.gaming.chess.ChessMove
import com.nuvio.tv.core.gaming.chess.Lichess
import com.nuvio.tv.core.gaming.chess.LichessGameState
import com.nuvio.tv.core.gaming.chess.LichessPerson
import com.nuvio.tv.core.gaming.chess.LichessPlayedGame
import com.nuvio.tv.ui.screens.gaming.OwnGame
import com.nuvio.tv.ui.screens.gaming.PuzzlePlay
import com.nuvio.tv.ui.screens.gaming.PuzzleStage
import com.nuvio.tv.ui.screens.gaming.clock
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The chess rules against the known counts of positions, and what Lichess sends. */
class ChessTest {
    private fun count(board: ChessBoard, depth: Int): Long = if (depth == 0) 1 else board.moves().sumOf { count(board.after(it), depth - 1) }
    private fun counts(fen: String, vararg wanted: Long) = ChessBoard.of(fen)!!.let { board -> wanted.forEachIndexed { i, count -> assertEquals("$fen at ${i + 1}", count, count(board, i + 1)) } }

    @Test fun `every legal move and no other`() {
        counts("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", 20, 400, 8902)
        counts("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", 48, 2039, 97862)
        counts("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1", 14, 191, 2812, 43238)
        counts("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1", 6, 264, 9467)
        counts("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8", 44, 1486, 62379)
    }

    @Test fun `a score is played back`() {
        val (board, last) = ChessBoard.replay("e4 e5 Nf3 Nc6 Bb5 a6 Bxc6 dxc6 O-O f6 d4 exd4 Nxd4 c5 Ne2 Qxd1 Rxd1", 17)!!
        assertEquals(ChessMove.of("f1d1"), last)
        assertFalse(board.whiteToMove)
        assertEquals('N', board[ChessMove.square("e2")!!])
        assertEquals('K', board[ChessMove.square("g1")!!])
        assertTrue(ChessBoard.replay("f3 e5 g4 Qh4#", 4)!!.first.isMate)
        assertNull(ChessBoard.replay("e4 e5 Ke4", 3))
    }

    @Test fun `castling written as king onto rook`() {
        val board = ChessBoard.of("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1")!!
        for ((written, usual) in listOf("e1h1" to "e1g1", "e1a1" to "e1c1")) {
            val one = board.after(ChessMove.of(written)!!)
            val other = board.after(ChessMove.of(usual)!!)
            (0..63).forEach { assertEquals(other[it], one[it]) }
        }
    }

    private val puzzle = Lichess.readPuzzle(
        """{"game":{"id":"x","pgn":"e4 e5 Bc4 Nc6 Qh5 Nf6"},"puzzle":{"id":"abc","rating":600,"initialPly":5,"solution":["h5f7"],"themes":[]}}"""
    )!!

    @Test fun `a puzzle`() {
        assertEquals(ChessMove.of("g8f6"), puzzle.last)
        val play = PuzzlePlay(puzzle)
        assertTrue(play.white)
        assertEquals(PuzzleStage.WRONG, play.tried(ChessMove.of("h5e5")!!).stage)
        assertEquals(PuzzleStage.SOLVED, play.tried(ChessMove.of("h5f7")!!).stage)
        val longer = PuzzlePlay(puzzle.copy(board = ChessBoard.start, solution = listOf("e2e4", "e7e5", "g1f3").map { ChessMove.of(it)!! }))
        val replying = longer.tried(ChessMove.of("e2e4")!!)
        assertEquals(PuzzleStage.REPLYING, replying.stage)
        assertEquals(PuzzleStage.YOUR_TURN, replying.played(replying.next!!).stage)
    }

    @Test fun `a puzzle as Lichess sent it`() {
        val real = Lichess.readPuzzle(
            """{"game":{"id":"H3SvuRjE","rated":true,"pgn":"e4 g6 d4 d6 c4 Bg7 Nc3 Nc6 Be3 Nf6 f3 O-O Qd2 e5 Nge2 exd4 Nxd4 Nxd4 Bxd4 Re8 O-O-O Be6 Kb1 c6 Be3 Qa5 Bh6 Bxh6 Qxh6 b5 Rxd6 bxc4 Bxc4 Bxc4 Rxf6 Rab8 Rc1 Bd3+ Ka1 Rxb2 Kxb2 Rb8+ Ka1","clock":"3+0"},
            "puzzle":{"id":"f593X","rating":1536,"plays":1627,"solution":["a5c3","c1c3","b8b1"],"themes":["mateIn2"],"initialPly":42}}"""
        )!!
        val position = ChessBoard.of("1r4k1/p4p1p/2p2RpQ/q7/4P3/2Nb1P2/P5PP/K1R5 b - - 1 1")!!
        (0..63).forEach { assertEquals(position[it], real.board[it]) }
        assertEquals(ChessMove.of("b2a1"), real.last)
        assertTrue(real.solution.fold(real.board) { board, move -> board.after(move) }.isMate)
    }

    @Test fun `another mate solves a puzzle too`() {
        val board = ChessBoard.of("6k1/5ppp/8/8/8/8/8/RR4K1 w - - 0 1")!!
        val play = PuzzlePlay(puzzle.copy(board = board, solution = listOf(ChessMove.of("a1a8")!!)))
        assertEquals(PuzzleStage.SOLVED, play.tried(ChessMove.of("b1b8")!!).stage)
    }

    @Test fun `Lichess TV`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody(
                """{"t":"featured","d":{"id":"q","orientation":"black","players":[{"color":"white","user":{"name":"Ann","title":"GM","id":"ann"},"rating":2700,"seconds":60},{"color":"black","user":{"name":"Bob","id":"bob"},"rating":2650,"seconds":60}],"fen":"rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR"}}""" +
                    "\n\n" + """{"t":"fen","d":{"fen":"rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b","lm":"e2e4","wc":59,"bc":60}}""" + "\n"
            )
        )
        server.start()
        val scenes = Lichess(server.url("/").toString().trimEnd('/')) { null }.tv().toList()
        val last = scenes.last()
        assertEquals("GM Ann", last.white?.user?.shown)
        assertFalse(last.whiteBelow)
        assertEquals(59, last.whiteSeconds)
        assertEquals(ChessMove.of("e2e4"), last.last)
        assertFalse(last.board.whiteToMove)
        assertNull(server.takeRequest().getHeader("Authorization"))
        server.shutdown()
    }

    @Test fun `waiting for someone stops at once`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setHeadersDelay(20, TimeUnit.SECONDS).setSocketPolicy(SocketPolicy.NO_RESPONSE))
        server.start()
        val begin = System.nanoTime()
        assertNull(withTimeoutOrNull(500) { Lichess(server.url("/").toString().trimEnd('/')) { "secret" }.findPerson(10, 5) })
        assertTrue(System.nanoTime() - begin < 5_000_000_000)
        val asked = server.takeRequest()
        assertEquals("Bearer secret", asked.getHeader("Authorization"))
        assertEquals("time=10&increment=5&rated=false", asked.body.readUtf8())
        runCatching { server.shutdown() }
        Unit
    }

    @Test fun `a game of your own`() = runBlocking {
        val full = """{"type":"gameFull","id":"g1","speed":"rapid","white":{"id":"me","name":"Me","rating":1500},"black":{"aiLevel":3},"initialFen":"startpos","state":{"type":"gameState","moves":"e2e4","wtime":600000,"btime":600000,"status":"started"}}"""
        val game = Lichess.readGame(full, null)!!
        val own = OwnGame(game, white = true, heard = 0)
        assertFalse(own.myTurn)
        assertEquals(3, own.opponent.aiLevel)
        val next = Lichess.readGame("""{"type":"gameState","moves":"e2e4 e7e5","wtime":600000,"btime":590000,"status":"started","wdraw":false,"bdraw":true}""", game)!!
        val mine = OwnGame(next, white = true, heard = 1000)
        assertTrue(mine.myTurn && mine.drawOffered)
        assertEquals(598_000L, mine.left(true, 3000))
        assertEquals(590_000L, mine.left(false, 3000))
        assertFalse(mine.copy(pending = ChessMove.of("g1f3")).myTurn)
        val over = OwnGame(LichessPlayedGame("x", LichessPerson("me"), LichessPerson("you"), state = LichessGameState("f2f3", status = "resign", winner = "black")), true, 0)
        assertFalse(over.myTurn)
        assertEquals("g2", Lichess.readStarted("""{"type":"gameStart","game":{"gameId":"g2","id":"g2"}}"""))
        assertNull(Lichess.readStarted("""{"type":"gameFinish","game":{"gameId":"g2"}}"""))
    }

    @Test fun `a clock`() {
        assertEquals("4:07", clock(247_900))
        assertEquals("1:00:00", clock(3_600_000))
        assertEquals("0:00", clock(-5))
    }
}
