package com.nuvio.tv.ui.screens.gaming

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.People
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.gaming.GamingChoices
import com.nuvio.tv.core.gaming.PuzzleLevel
import com.nuvio.tv.core.gaming.chess.ChessMove
import com.nuvio.tv.core.gaming.chess.LichessGame
import com.nuvio.tv.core.gaming.chess.LichessPerson
import com.nuvio.tv.core.gaming.chess.LichessReturn
import com.nuvio.tv.core.gaming.chess.LichessTvPlayer
import com.nuvio.tv.core.gaming.chess.LichessTvScene
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioSubTab
import com.nuvio.tv.ui.components.OpenLinkButton
import com.nuvio.tv.ui.components.TabLine
import com.nuvio.tv.ui.components.skinShape
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.screens.settings.SettingsLockGate
import com.nuvio.tv.ui.screens.settings.SettingsPickerOption
import com.nuvio.tv.ui.screens.settings.SettingsSingleChoiceDialog
import com.nuvio.tv.ui.screens.today.Credit
import com.nuvio.tv.ui.screens.today.Line
import com.nuvio.tv.ui.screens.today.SmallLine
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class ChessPart(@param:StringRes val title: Int) { PUZZLES(R.string.gaming_chess_tab_puzzles), WATCH(R.string.gaming_chess_tab_watch), PLAY(R.string.gaming_chess_tab_play) }

private enum class ChessPopup { LEVEL, COMPUTER, PERSON, SIGN_IN, SIGN_OUT, RESIGN }

@Composable
internal fun ChessTab(focus: FocusRequester, viewModel: ChessViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    var part by rememberSaveable { mutableStateOf(ChessPart.PUZZLES) }
    var popup by remember { mutableStateOf<ChessPopup?>(null) }
    val level = GamingChoices.puzzles.of(remember { GamingChoices.puzzles.saved(context) }.collectAsState().value)
    LaunchedEffect(part, level) { if (part == ChessPart.PUZZLES) viewModel.keepPuzzle(level) }
    if (part == ChessPart.WATCH) WhileOnPage(part) { viewModel.watch() }
    if (part == ChessPart.PLAY) state.opened?.let { id -> WhileOnPage(id) { viewModel.follow(id) } }

    Column(Modifier.fillMaxSize()) {
        TabLine {
            Row(Modifier.padding(horizontal = NUVIO_TAB_LIFT_ROOM, vertical = NuvioTheme.spacing.sm), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                ChessPart.entries.forEach { NuvioSubTab(stringResource(it.title), it == part, { part = it }) }
            }
        }
        when (part) {
            ChessPart.PUZZLES -> PuzzlePage(state, level, focus, viewModel::tryMove, { viewModel.nextPuzzle(level) }, viewModel::showSolution) { popup = ChessPopup.LEVEL }
            ChessPart.WATCH -> WatchPage(state.scene, state.sceneFailed)
            ChessPart.PLAY -> if (state.opened == null) PlayPage(state, focus, { popup = it.popup }, viewModel::show, viewModel::refresh)
            else {
                BackHandler { viewModel.closeGame() }
                OwnGamePage(state.own, state.problem, viewModel::move, viewModel::draw, { popup = ChessPopup.RESIGN }, viewModel::closeGame)
            }
        }
    }
    if (state.seeking) SeekingDialog(viewModel::stopSeeking)
    val close = { popup = null }
    when (popup) {
        null -> Unit
        ChessPopup.LEVEL -> SettingsSingleChoiceDialog(
            stringResource(R.string.gaming_chess_puzzles), PuzzleLevel.entries.map { SettingsPickerOption(it, stringResource(it.label)) }, level, { GamingChoices.puzzles.set(context, it); close() }, close
        )
        ChessPopup.COMPUTER -> PickMenu(R.string.gaming_chess_computer, (1..8).toList(), { stringResource(R.string.gaming_chess_computer_level, it) }, { viewModel.playComputer(it); close() }, close)
        ChessPopup.PERSON -> PickMenu(
            R.string.gaming_chess_person, CLOCKS, { (minutes, increment) -> stringResource(R.string.gaming_chess_clock, minutes, increment) }, { viewModel.findPerson(it.first, it.second); close() }, close
        )
        ChessPopup.SIGN_IN -> SettingsLockGate(close) { LichessSignInDialog(viewModel, close) }
        ChessPopup.SIGN_OUT -> SettingsLockGate(close) { ConfirmMenu(R.string.gaming_chess_sign_out, R.string.gaming_chess_sign_out_sub, { viewModel.signOut(); close() }, close) }
        ChessPopup.RESIGN -> {
            val early = (state.own?.count ?: 0) < 2
            ConfirmMenu(if (early) R.string.gaming_chess_abort else R.string.gaming_chess_resign, if (early) R.string.gaming_chess_abort_sub else R.string.gaming_chess_resign_sub, { viewModel.resign(); close() }, close)
        }
    }
}

/** What can be started on the Play page. */
internal enum class ChessStart { COMPUTER, PERSON, SIGN_IN, SIGN_OUT }

private val ChessStart.popup: ChessPopup get() = when (this) {
    ChessStart.COMPUTER -> ChessPopup.COMPUTER
    ChessStart.PERSON -> ChessPopup.PERSON
    ChessStart.SIGN_IN -> ChessPopup.SIGN_IN
    ChessStart.SIGN_OUT -> ChessPopup.SIGN_OUT
}

/** The clocks that Lichess lets a TV play with other people on: minutes each, and seconds added with every move. */
private val CLOCKS = listOf(10 to 0, 10 to 5, 15 to 10, 30 to 0, 30 to 20)

/** The board, with what belongs to it beside it, or under it on a phone held upright. */
@Composable
private fun BoardPage(board: @Composable (Modifier) -> Unit, about: @Composable ColumnScope.() -> Unit) {
    val room = PaddingValues(start = NUVIO_TAB_LIFT_ROOM, end = NUVIO_TAB_LIFT_ROOM, top = NuvioTheme.spacing.sm, bottom = NuvioTheme.spacing.lg)
    if (rememberIsMobileView()) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(room), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        board(Modifier.fillMaxWidth())
        about()
    } else Row(Modifier.fillMaxSize().padding(room), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl)) {
        board(Modifier.fillMaxHeight())
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(NUVIO_TAB_LIFT_ROOM), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), content = about)
    }
}

@Composable
internal fun PuzzlePage(
    state: ChessState, level: PuzzleLevel, focus: FocusRequester, onMove: (ChessMove) -> Unit, onNext: () -> Unit, onSolution: () -> Unit, onLevel: () -> Unit
) {
    val play = state.puzzle ?: return Box(Modifier.fillMaxSize(), Alignment.Center) {
        if (state.puzzleFailed) Unreachable(focus, onNext) else LoadingIndicator()
    }
    val board = remember { FocusRequester() }
    // A next puzzle puts the highlight on the board. The first one leaves it on the tabs.
    var seen by rememberSaveable { mutableStateOf(play.puzzle.id) }
    LaunchedEffect(play.puzzle.id) { if (seen != play.puzzle.id) { seen = play.puzzle.id; requestFocusWhenReady(board) } }
    val over = play.stage == PuzzleStage.SOLVED || play.stage == PuzzleStage.SHOWN
    BoardPage({ PlayableBoard(play.board, play.white, play.last, canMove = play.stage == PuzzleStage.YOUR_TURN || play.stage == PuzzleStage.WRONG, board, onMove, it) }) {
        Line(
            stringResource(
                when (play.stage) {
                    PuzzleStage.YOUR_TURN -> if (play.done > 0) R.string.gaming_chess_right else if (play.white) R.string.gaming_chess_find_white else R.string.gaming_chess_find_black
                    PuzzleStage.WRONG -> R.string.gaming_chess_wrong
                    PuzzleStage.REPLYING -> R.string.gaming_chess_right
                    PuzzleStage.SOLVED -> R.string.gaming_chess_solved
                    PuzzleStage.SHOWN -> R.string.gaming_chess_shown
                }
            ), style = MaterialTheme.typography.titleLarge, lines = 3
        )
        SmallLine(stringResource(R.string.gaming_chess_rating, play.puzzle.rating))
        if (state.solved > 0) SmallLine(stringResource(R.string.gaming_chess_count, state.solved))
        if (state.puzzleFailed) SmallLine(stringResource(R.string.gaming_chess_unreachable), lines = 3)
        NuvioActionButton(stringResource(R.string.gaming_chess_next), onNext, Modifier.focusRequester(focus), icon = Icons.Filled.Extension, primary = over, enabled = !state.puzzleLoading)
        if (!over) NuvioActionButton(stringResource(R.string.gaming_chess_solution), onSolution)
        NuvioActionButton(stringResource(R.string.gaming_chess_level, stringResource(level.label)), onLevel)
        Credit(stringResource(R.string.gaming_chess_credit))
    }
}

@Composable
internal fun WatchPage(scene: LichessTvScene?, failed: Boolean) {
    if (scene == null) return Box(Modifier.fillMaxSize(), Alignment.Center) {
        if (failed) NuvioMessage(null, stringResource(R.string.gaming_chess_unreachable)) else LoadingIndicator()
    }
    // The side to move loses time between two moves too.
    val now = ticking()
    val since = remember(scene) { SystemClock.elapsedRealtime() }
    @Composable fun Side(player: LichessTvPlayer?, white: Boolean) {
        val seconds = if (white) scene.whiteSeconds else scene.blackSeconds
        val gone = if (scene.board.whiteToMove == white) now - since else 0
        PlayerLine(player?.user ?: LichessPerson(), white, player?.rating, seconds?.let { it * 1000L - gone }, scene.board.whiteToMove == white)
    }
    BoardPage({ ChessBoardView(scene.board, scene.whiteBelow, scene.last, it) }) {
        Line(stringResource(R.string.gaming_chess_tv), style = MaterialTheme.typography.titleLarge)
        Side(if (scene.whiteBelow) scene.black else scene.white, !scene.whiteBelow)
        Side(if (scene.whiteBelow) scene.white else scene.black, scene.whiteBelow)
        if (failed) SmallLine(stringResource(R.string.gaming_chess_unreachable), lines = 3)
        SmallLine(stringResource(R.string.gaming_chess_tv_sub), lines = 4)
        Credit(stringResource(R.string.gaming_chess_credit))
    }
}

/** The time, twice a second. */
@Composable
private fun ticking(): Long = produceState(SystemClock.elapsedRealtime()) { while (true) { delay(500); value = SystemClock.elapsedRealtime() } }.value

@Composable
private fun PlayerLine(who: LichessPerson, white: Boolean, rating: Int?, left: Long?, toMove: Boolean) = Column {
    val name = who.aiLevel?.let { stringResource(R.string.gaming_chess_computer_level, it) } ?: who.shown.ifEmpty { stringResource(R.string.gaming_chess_nobody) }
    Line(if (rating == null) name else stringResource(R.string.gaming_chess_player, name, rating), style = MaterialTheme.typography.titleMedium)
    val side = stringResource(if (white) R.string.gaming_chess_white else R.string.gaming_chess_black)
    Line(
        if (left == null) side else stringResource(R.string.gaming_chess_side_clock, side, clock(left)),
        color = if (toMove) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary
    )
}

/** "4:07". */
internal fun clock(millis: Long): String {
    val seconds = (millis / 1000).coerceAtLeast(0)
    val rest = "%02d".format(seconds % 60)
    return if (seconds >= 3600) "${seconds / 3600}:${"%02d".format(seconds / 60 % 60)}:$rest" else "${seconds / 60}:$rest"
}

@Composable
internal fun PlayPage(state: ChessState, focus: FocusRequester, onStart: (ChessStart) -> Unit, onGame: (String) -> Unit, onAgain: () -> Unit) = LazyColumn(
    Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
    contentPadding = PaddingValues(start = NUVIO_TAB_LIFT_ROOM, end = NUVIO_TAB_LIFT_ROOM, top = NuvioTheme.spacing.md, bottom = NuvioTheme.spacing.xxxl)
) {
    val whole = Modifier.fillMaxWidth()
    if (!state.signedIn) return@LazyColumn item {
        GamingEntry(Icons.AutoMirrored.Filled.Login, stringResource(R.string.gaming_chess_sign_in), stringResource(R.string.gaming_chess_sign_in_sub), { onStart(ChessStart.SIGN_IN) }, whole.focusRequester(focus))
    }
    state.problem?.let { item { NuvioMessage(null, stringResource(it), whole, action = stringResource(R.string.action_retry), onAction = onAgain) } }
    item { GamingEntry(Icons.Filled.Computer, stringResource(R.string.gaming_chess_computer), stringResource(R.string.gaming_chess_computer_sub), { onStart(ChessStart.COMPUTER) }, whole.focusRequester(focus)) }
    item { GamingEntry(Icons.Filled.People, stringResource(R.string.gaming_chess_person), stringResource(R.string.gaming_chess_person_sub), { onStart(ChessStart.PERSON) }, whole) }
    items(state.games.orEmpty(), key = { it.gameId }) { OngoingGame(it, whole) { onGame(it.gameId) } }
    item {
        state.me?.let { SmallLine(stringResource(R.string.gaming_chess_signed_in, it.username), Modifier.padding(vertical = NuvioTheme.spacing.sm)) }
        NuvioActionButton(stringResource(R.string.gaming_chess_sign_out), { onStart(ChessStart.SIGN_OUT) })
    }
}

@Composable
private fun OngoingGame(game: LichessGame, modifier: Modifier, onClick: () -> Unit) = GamingEntry(
    Icons.Filled.Extension, stringResource(R.string.gaming_chess_against, game.opponent.shown),
    stringResource(if (game.isMyTurn) R.string.gaming_chess_your_turn else R.string.gaming_chess_their_turn), onClick, modifier
)

@Composable
internal fun OwnGamePage(
    own: OwnGame?, @StringRes problem: Int?, onMove: (ChessMove) -> Unit, onDraw: () -> Unit, onResign: () -> Unit, onClose: () -> Unit
) {
    val board = remember { FocusRequester() }
    val back = remember { FocusRequester() }
    LaunchedEffect(own == null) { requestFocusWhenReady(if (own == null) back else board) }
    if (own == null) return Column(Modifier.fillMaxSize(), Arrangement.spacedBy(NuvioTheme.spacing.lg, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        if (problem == null) LoadingIndicator() else Line(stringResource(problem), lines = 3)
        NuvioActionButton(stringResource(R.string.gaming_chess_back), onClose, Modifier.focusRequester(back))
    }
    val now = ticking()
    val over = own.game.state.isOver
    LaunchedEffect(over) { if (over) requestFocusWhenReady(back) }
    @Composable fun Side(white: Boolean) = (if (white) own.game.white else own.game.black).let { PlayerLine(it, white, it.rating, own.left(white, now), !over && own.board.whiteToMove == white) }
    BoardPage({ PlayableBoard(own.board, own.white, own.last, own.myTurn, board, onMove, it) }) {
        Side(!own.white)
        Line(stringResource(status(own)), style = MaterialTheme.typography.titleLarge, lines = 3)
        if (problem != null) SmallLine(stringResource(problem), lines = 3)
        Side(own.white)
        if (!over) {
            if (own.opponent.aiLevel == null && own.count >= 2) NuvioActionButton(stringResource(if (own.drawOffered) R.string.gaming_chess_draw_take else R.string.gaming_chess_draw_offer), onDraw, primary = own.drawOffered)
            NuvioActionButton(stringResource(if (own.count < 2) R.string.gaming_chess_abort else R.string.gaming_chess_resign), onResign)
        }
        NuvioActionButton(stringResource(R.string.gaming_chess_back), onClose, Modifier.focusRequester(back), primary = over)
    }
}

@StringRes
internal fun status(own: OwnGame): Int = when {
    own.game.state.status == "aborted" -> R.string.gaming_chess_aborted
    own.game.state.isOver -> when (own.game.state.winner) {
        null -> R.string.gaming_chess_drawn
        if (own.white) "white" else "black" -> R.string.gaming_chess_won
        else -> R.string.gaming_chess_lost
    }
    own.drawOffered -> R.string.gaming_chess_draw_offered
    own.myTurn -> if (own.board.inCheck) R.string.gaming_chess_check else R.string.gaming_chess_your_turn
    else -> R.string.gaming_chess_their_turn
}

@Composable
private fun Unreachable(focus: FocusRequester, onAgain: () -> Unit) =
    NuvioMessage(null, stringResource(R.string.gaming_chess_unreachable), action = stringResource(R.string.action_retry), actionFocus = focus, onAction = onAgain)

@Composable
private fun SeekingDialog(onStop: () -> Unit) = NuvioDialog(onStop, stringResource(R.string.gaming_chess_seeking), stringResource(R.string.gaming_chess_seeking_sub), suppressFirstKeyUp = false) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(first) }
    LoadingIndicator()
    NuvioActionButton(stringResource(R.string.action_cancel), onStop, Modifier.focusRequester(first))
}

@Composable
private fun <T> PickMenu(@StringRes title: Int, options: List<T>, label: @Composable (T) -> String, onPick: (T) -> Unit, onDismiss: () -> Unit) = GamingMenu(stringResource(title), null, onDismiss) { first ->
    options.forEachIndexed { i, one -> NuvioMenuRow(label(one), { onPick(one) }, if (i == 0) Modifier.focusRequester(first) else Modifier) }
}

@Composable
private fun ConfirmMenu(@StringRes title: Int, @StringRes about: Int, onYes: () -> Unit, onDismiss: () -> Unit) = GamingMenu(stringResource(title), stringResource(about), onDismiss) { first ->
    NuvioMenuRow(stringResource(R.string.action_cancel), onDismiss, Modifier.focusRequester(first))
    NuvioMenuRow(stringResource(title), onYes)
}

/** Shows the code that a phone signs in with, and waits for the phone to come back. */
@Composable
private fun LichessSignInDialog(viewModel: ChessViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val thanks = stringResource(R.string.gaming_chess_thanks)
    var problem by remember { mutableStateOf<Int?>(null) }
    var page by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        var waiting: LichessReturn? = null
        waiting = DeviceIpAddress.get(context)?.let { address ->
            LichessReturn.open(address, thanks) { code ->
                scope.launch {
                    val signIn = waiting?.signIn ?: return@launch
                    if (code.isEmpty()) problem = R.string.gaming_chess_sign_in_refused
                    else if (viewModel.finishSignIn(signIn, code)) onDismiss()
                    else problem = R.string.gaming_chess_sign_in_failed
                }
            }
        }
        page = waiting?.signIn?.page
        if (waiting == null) problem = R.string.gaming_chess_sign_in_no_network
        onDispose { waiting?.stop() }
    }
    val code by produceState<Bitmap?>(null, page) { value = page?.let { withContext(Dispatchers.Default) { QrCodeGenerator.generate(it, 512) } } }
    SignInContent(page, code, problem, onDismiss)
}

@Composable
internal fun SignInContent(page: String?, code: Bitmap?, @StringRes problem: Int?, onDismiss: () -> Unit) = NuvioDialog(
    onDismiss, stringResource(R.string.gaming_chess_sign_in), stringResource(problem ?: R.string.gaming_chess_sign_in_scan), suppressFirstKeyUp = false
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(first) }
    if (problem == null) Box(Modifier.fillMaxWidth(), Alignment.Center) {
        if (code == null) LoadingIndicator()
        else Image(code.asImageBitmap(), stringResource(R.string.cd_qr_code), Modifier.size(CODE).clip(skinShape(NuvioTheme.skin.parts.rowCorner)))
    }
    if (page != null && problem == null && rememberIsMobileView()) OpenLinkButton(page, page = "lichess.org")
    NuvioActionButton(stringResource(R.string.action_cancel), onDismiss, Modifier.focusRequester(first))
}

private val CODE = 220.dp
