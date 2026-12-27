package com.nuvio.tv.ui.screens.gaming

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.nuvio.tv.core.gaming.PuzzleLevel
import com.nuvio.tv.core.gaming.chess.ChessBoard
import com.nuvio.tv.core.gaming.chess.ChessMove
import com.nuvio.tv.core.gaming.chess.ChessPuzzle
import com.nuvio.tv.core.gaming.chess.LichessGame
import com.nuvio.tv.core.gaming.chess.LichessGameState
import com.nuvio.tv.core.gaming.chess.LichessPerson
import com.nuvio.tv.core.gaming.chess.LichessPlayedGame
import com.nuvio.tv.core.gaming.chess.LichessTvPlayer
import com.nuvio.tv.core.gaming.chess.LichessTvScene
import com.nuvio.tv.core.gaming.moonlight.GamingPc
import com.nuvio.tv.core.gaming.moonlight.PairResult
import com.nuvio.tv.core.gaming.moonlight.PcGame
import com.nuvio.tv.core.gaming.moonlight.PcState
import com.nuvio.tv.core.gaming.retro.RetroGame
import com.nuvio.tv.core.gaming.retro.RetroSystem
import com.nuvio.tv.R
import com.nuvio.tv.ui.components.picture
import com.nuvio.tv.ui.testing.asTelevision
import com.nuvio.tv.ui.testing.assertNothingCutOff
import com.nuvio.tv.ui.testing.assertTapsFit
import com.nuvio.tv.ui.theme.NuvioTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

private const val PHONE = "w390dp-h844dp-port-xhdpi"

/** The Gaming page's tabs, menus and pop-ups on a TV and a phone: nothing cut off, and the buttons do what they say. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GamingPageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()
    private val den = GamingPc("1", "The Gaming PC in the Den With a Long Name", "192.168.1.20", 47989, certificate = "x")
    private val games = List(9) { PcGame(it + 1, if (it == 2) "A Game With a Very Long Name: The Definitive Anniversary Edition" else "Game $it", false) }
    private val pcs = listOf(
        ShownPc(den, true, PcState(den, true, 3), games), ShownPc(GamingPc("2", "Attic", "192.168.1.21", 47989, mac = "a", certificate = "x"), true), ShownPc(GamingPc("3", "Laptop", "192.168.1.22", 47989))
    )

    private fun settle() {
        compose.mainClock.autoAdvance = false
        repeat(10) { Thread.sleep(5); Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(100); ShadowLooper.idleMainLooper() }
    }

    private fun draw(tv: Boolean = true, content: @Composable () -> Unit) {
        if (tv) asTelevision()
        compose.mainClock.autoAdvance = false
        compose.setContent { NuvioTheme { content() } }
        settle()
    }

    private fun page(tab: GamingTab, tv: Boolean = true, content: @Composable (FocusRequester) -> Unit) = draw(tv) {
        val focus = remember { FocusRequester() }
        GamingPage(tab, { done += "tab $it" }, { done += "settings" }) { content(focus) }
    }

    private fun press(text: String, part: Boolean = false) {
        compose.onAllNodes(hasText(text, substring = part) and hasClickAction()).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun fits(tv: Boolean = true) { if (tv) compose.assertNothingCutOff { settle() } else compose.assertTapsFit() }

    private fun pcPage(has: Boolean, tv: Boolean = true, list: List<ShownPc> = pcs) = page(GamingTab.PC, tv) { focus ->
        PcGamesContent(
            true, has, list, listOf(GamingPc("4", "Kitchen", "192.168.1.23", 47989)), 126.dp, focus,
            PcActions(
                onSetUp = { done += "set up" }, onAdd = { done += "add" }, onNearby = { done += "nearby ${it.name}" }, onPc = { done += "pc ${it.pc.id}" },
                onGame = { pc, game -> done += "play ${pc.pc.id} ${game.id}" }, onApp = { done += "$it" }, cover = { _, _ -> null }
            )
        )
    }

    @Test fun `PC games`() {
        pcPage(true)
        compose.picture("gaming-pc")
        press("Running now", part = true)
        press("Attic", part = true)
        assertEquals(listOf("play 1 3", "pc 2"), done)
        fits()
    }

    @Test fun `PC games before setting up`() {
        pcPage(false, list = emptyList())
        compose.picture("gaming-pc-new")
        press("Set Up Moonlight", part = true)
        press("Steam Link", part = true)
        press("GeForce NOW", part = true)
        press("Chess")
        assertEquals(listOf("set up", "STEAM_LINK", "GEFORCE_NOW", "tab CHESS"), done)
        fits()
    }

    @Test @Config(qualifiers = PHONE) fun `PC games on a phone`() {
        pcPage(true, tv = false)
        compose.picture("gaming-pc-phone")
        fits(tv = false)
    }

    private var popup by mutableStateOf<@Composable () -> Unit>({})

    /** Each pop-up drawn in turn, in one page. */
    private fun popups(vararg all: Pair<String, @Composable () -> Unit>) {
        draw { popup() }
        all.forEach { (name, content) ->
            popup = content
            settle()
            compose.picture("gaming-$name")
            if (name != "stream-waiting") fits() // Nothing to select on it
            popup = {}
            settle()
        }
    }

    @Test fun `the pop-ups for PC games`() = popups(
        "pc-menu" to { PcMenu(pcs[0], {}, {}, {}, {}, {}) },
        "pair" to { PairContent(den.name, "1234", null, {}, {}) },
        "pair-failed" to { PairContent(den.name, "1234", PairResult.FAILED, {}, {}) },
        "download" to { DownloadContent("Set Up Moonlight", 0.4f, false, {}, {}) },
        "download-failed" to { DownloadContent("Set Up Moonlight", 0f, true, {}, {}) },
        "stream-menu" to { StreamMenu(games[2].name, true, {}, {}, {}, {}) },
        "stream-lost" to { GameProblemDialog(games[2].name, R.string.gaming_stream_no_picture, "The PC said something about it") {} },
        "stream-waiting" to { StreamWaiting(games[2].name, den.name) }
    )

    @Test fun `the pop-ups for old games and chess`() = popups(
        "retro-menu" to { RetroMenu("Quest", true, {}, {}, {}, {}, {}) },
        "game-menu" to { GameMenu(retro[0], true, {}, {}, {}) },
        "sign-in" to { SignInContent("https://lichess.org/oauth", Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888), null, {}) },
        "sign-in-failed" to { SignInContent(null, null, R.string.gaming_chess_sign_in_no_network, {}) }
    )

    private val retro = List(14) { RetroGame(File("/games/${if (it == 1) "The Very Long Name of an Old Game That Goes On for Two Lines and More" else "Game $it"}.x"), RetroSystem.entries[it % 14]) }
    private fun retroPage(ready: Boolean, shelf: RetroShelf, tv: Boolean = true) = page(GamingTab.RETRO, tv) { focus ->
        RetroContent(ready, shelf, focus, RetroActions({ done += "set up" }, { done += "folder" }, { done += "look" }, { done += it.name }, { done += "menu ${it.name}" }))
    }

    @Test fun `old games`() {
        retroPage(true, RetroShelf("d", games = retro, recent = listOf(retro[3], retro[1])))
        compose.picture("gaming-retro")
        press("Game 3", part = true)
        press("NES")
        press("Game 0", part = true)
        assertEquals(listOf("Game 3", "Game 0"), done)
        fits()
    }

    @Test fun `old games before setting up`() {
        retroPage(false, RetroShelf())
        compose.picture("gaming-retro-new")
        press("Set Up Old Games", part = true)
        assertEquals(listOf("set up"), done)
        fits()
    }

    @Test fun `a games folder that isn't there`() {
        retroPage(true, RetroShelf("d", missing = true))
        compose.picture("gaming-retro-missing")
        press("Retry")
        press("Change Folder")
        assertEquals(listOf("look", "folder"), done)
        fits()
    }

    @Test @Config(qualifiers = PHONE) fun `old games on a phone`() {
        retroPage(true, RetroShelf("d", games = retro), tv = false)
        compose.picture("gaming-retro-phone")
        fits(tv = false)
    }

    private val board = ChessBoard.of("r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4")!!
    private val puzzle = PuzzlePlay(ChessPuzzle("a", 1450, board, ChessMove.of("g8f6"), listOf(ChessMove.of("h5f7")!!)))
    private var chess by mutableStateOf(ChessState(puzzle = puzzle, solved = 3))
    private fun puzzlePage(tv: Boolean = true) = page(GamingTab.CHESS, tv) { focus ->
        PuzzlePage(chess, PuzzleLevel.NORMAL, focus, { chess = chess.copy(puzzle = chess.puzzle?.tried(it)) }, { done += "next" }, { done += "solution" }, { done += "level" })
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun `a chess puzzle with the remote`() {
        puzzlePage()
        fun keys(keys: List<Key>) = keys.forEach { key -> compose.onNode(hasContentDescription("Chess board", substring = true)).performKeyInput { pressKey(key) }; settle() }
        press("Next Puzzle")
        compose.onNode(hasContentDescription("Chess board", substring = true)).performSemanticsAction(SemanticsActions.RequestFocus)
        settle()
        // From e2 to the queen on h5, then to f7
        keys(listOf(Key.DirectionRight, Key.DirectionRight, Key.DirectionRight, Key.DirectionUp, Key.DirectionUp, Key.DirectionUp, Key.DirectionCenter))
        compose.picture("gaming-chess")
        keys(listOf(Key.DirectionLeft, Key.DirectionLeft, Key.DirectionUp, Key.DirectionUp, Key.DirectionCenter))
        assertEquals(PuzzleStage.SOLVED, chess.puzzle?.stage)
        assertTrue(shows("Solved"))
        compose.picture("gaming-chess-solved")
        fits()
    }

    @Test @Config(qualifiers = PHONE) fun `a chess puzzle on a phone`() {
        puzzlePage(tv = false)
        compose.picture("gaming-chess-phone")
        fits(tv = false)
    }

    @Test fun `Lichess TV`() {
        fun player(color: String, name: String) = LichessTvPlayer(color, LichessPerson(name = name, title = "GM"), 2800, 60)
        page(GamingTab.CHESS) { WatchPage(LichessTvScene(player("white", "Somebody_With_a_Long_Name_Here"), player("black", "Bob"), false, board, ChessMove.of("g8f6"), 247, 3700), false) }
        compose.picture("gaming-chess-tv")
        assertTrue(shows("GM Bob (2800)"))
        fits()
    }

    @Test fun `playing on Lichess`() {
        page(GamingTab.CHESS) { focus -> PlayPage(chess, focus, { done += "$it" }, { done += it }, {}) }
        compose.picture("gaming-chess-play-new")
        press("Sign In to Lichess", part = true)
        chess = ChessState(signedIn = true, me = LichessPerson("me", username = "Me"), games = listOf(LichessGame("g7", "", "white", isMyTurn = true, opponent = LichessPerson(username = "Ann"))), problem = R.string.gaming_chess_unreachable)
        settle()
        compose.picture("gaming-chess-play")
        press("Play the Computer", part = true)
        press("Game With Ann", part = true)
        assertEquals(listOf("SIGN_IN", "COMPUTER", "g7"), done)
        fits()
    }

    @Test fun `a game on Lichess`() {
        var own by mutableStateOf<OwnGame?>(null)
        val state = LichessGameState("e2e4 e7e5", 600_000, 598_000, blackOffersDraw = true)
        page(GamingTab.CHESS) { OwnGamePage(own, null, {}, { done += "draw" }, { done += "resign" }, { done += "close" }) }
        press("Back to Your Games")
        own = OwnGame(LichessPlayedGame("g", LichessPerson("me", "Me", rating = 1500), LichessPerson("you", "Somebody_Else", rating = 1512), state = state), true, android.os.SystemClock.elapsedRealtime())
        settle()
        compose.picture("gaming-chess-game")
        press("Accept Draw")
        press("Resign")
        assertEquals(listOf("close", "draw", "resign"), done)
        fits()
        own = OwnGame(own!!.game.copy(state = state.copy(status = "mate", winner = "black")), true, 0)
        settle()
        assertTrue(shows("You lost") && !shows("Resign"))
        fits()
    }
}
