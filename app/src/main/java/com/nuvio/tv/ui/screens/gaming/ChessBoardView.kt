package com.nuvio.tv.ui.screens.gaming

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.nuvio.tv.R
import com.nuvio.tv.core.gaming.chess.ChessBoard
import com.nuvio.tv.core.gaming.chess.ChessMove
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.components.skinShape
import com.nuvio.tv.ui.theme.NuvioTheme

/** What of each piece there is to draw. */
private val PIECES: Map<Char, Int> = mapOf(
    'K' to R.drawable.chess_white_king, 'Q' to R.drawable.chess_white_queen, 'R' to R.drawable.chess_white_rook, 'B' to R.drawable.chess_white_bishop, 'N' to R.drawable.chess_white_knight, 'P' to R.drawable.chess_white_pawn,
    'k' to R.drawable.chess_black_king, 'q' to R.drawable.chess_black_queen, 'r' to R.drawable.chess_black_rook, 'b' to R.drawable.chess_black_bishop, 'n' to R.drawable.chess_black_knight, 'p' to R.drawable.chess_black_pawn
)

/** A board to move on: a piece first, then where it goes. A pawn that reaches the end asks what it becomes. */
@Composable
internal fun PlayableBoard(board: ChessBoard, whiteBelow: Boolean, last: ChessMove?, canMove: Boolean, focus: FocusRequester, onMove: (ChessMove) -> Unit, modifier: Modifier = Modifier) {
    var from by remember(board, canMove) { mutableStateOf<Int?>(null) }
    var promoting by remember(board) { mutableStateOf<List<ChessMove>>(emptyList()) }
    val moves = remember(board, canMove) { if (canMove) board.moves() else emptyList() }
    val targets = moves.filter { it.from == from }
    BackHandler(enabled = from != null) { from = null }
    ChessBoardView(board, whiteBelow, last, modifier.focusRequester(focus), from, targets.map { it.to }.toSet()) { square ->
        val to = targets.filter { it.to == square }
        when {
            to.size > 1 -> promoting = to
            to.size == 1 -> { from = null; onMove(to.single()) }
            else -> from = square.takeIf { square != from && moves.any { it.from == square } }
        }
    }
    if (promoting.isNotEmpty()) GamingMenu(stringResource(R.string.gaming_chess_promote), null, { promoting = emptyList() }) { first ->
        promoting.forEachIndexed { i, move ->
            NuvioMenuRow(stringResource(pieceName(move.promote)), { promoting = emptyList(); from = null; onMove(move) }, if (i == 0) Modifier.focusRequester(first) else Modifier)
        }
    }
}

private fun pieceName(piece: Char?) = when (piece) {
    'r' -> R.string.gaming_chess_rook
    'b' -> R.string.gaming_chess_bishop
    'n' -> R.string.gaming_chess_knight
    else -> R.string.gaming_chess_queen
}

/** Draws [board]. With [onSquare] the arrows walk over the squares and OK picks one; past the edge the highlight leaves the board. */
@Composable
internal fun ChessBoardView(
    board: ChessBoard, whiteBelow: Boolean, last: ChessMove?, modifier: Modifier = Modifier, picked: Int? = null, targets: Set<Int> = emptySet(), onSquare: ((Int) -> Unit)? = null
) {
    val painters = PIECES.mapValues { (_, id) -> rememberVectorPainter(piece(id)) }
    var cursor by rememberSaveable { mutableStateOf(HOME) }
    var focused by remember { mutableStateOf(false) }
    val press by rememberUpdatedState(onSquare)
    fun square(x: Int, y: Int) = if (whiteBelow) (7 - y) * 8 + x else y * 8 + (7 - x)
    fun walk(dx: Int, dy: Int): Boolean {
        val x = cursor % 8 + dx
        val y = cursor / 8 + dy
        if (x !in 0..7 || y !in 0..7) return false
        cursor = y * 8 + x
        return true
    }
    val name = stringResource(R.string.gaming_chess_board, ChessMove.square(square(cursor % 8, cursor / 8)))
    val ring = NuvioTheme.colors.FocusRing
    val alarm = NuvioTheme.colors.Error
    val inCheck = remember(board) { if (board.inCheck) board.king(board.whiteToMove) else null }
    val play = if (onSquare == null) Modifier else Modifier.onFocusChanged { focused = it.isFocused }.onKeyEvent { event ->
        val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
        if (event.type != KeyEventType.KeyDown) return@onKeyEvent ok
        when (event.key) {
            Key.DirectionLeft -> walk(-1, 0)
            Key.DirectionRight -> walk(1, 0)
            Key.DirectionUp -> walk(0, -1)
            Key.DirectionDown -> walk(0, 1)
            else -> { if (ok && event.nativeKeyEvent.repeatCount == 0) press?.invoke(square(cursor % 8, cursor / 8)); ok }
        }
    }.focusable().pointerInput(whiteBelow) {
        detectTapGestures { at ->
            cursor = (at.y / size.height * 8).toInt().coerceIn(0, 7) * 8 + (at.x / size.width * 8).toInt().coerceIn(0, 7)
            press?.invoke(square(cursor % 8, cursor / 8))
        }
    }
    Box(modifier.aspectRatio(1f).then(play).semantics { contentDescription = name }.clip(skinShape(NuvioTheme.skin.parts.rowCorner))) {
        Canvas(Modifier.fillMaxSize()) {
            val side = size.width / 8
            val whole = Size(side, side)
            for (y in 0..7) for (x in 0..7) {
                val at = square(x, y)
                val corner = Offset(x * side, y * side)
                drawRect(if ((x + y) % 2 == 0) LIGHT else DARK, corner, whole)
                if (last != null && (at == last.from || at == last.to)) drawRect(MARK.copy(alpha = MARKED), corner, whole)
                if (at == picked) drawRect(MARK.copy(alpha = PICKED), corner, whole)
                if (at == inCheck) drawRect(alarm.copy(alpha = PICKED), corner, whole)
                painters[board[at]]?.let { piece -> translate(corner.x, corner.y) { with(piece) { draw(whole) } } }
                if (at in targets) {
                    val middle = corner + Offset(side / 2, side / 2)
                    if (board[at] == ChessBoard.EMPTY) drawCircle(MARK, side * DOT, middle) else drawCircle(MARK, side * RING, middle, style = Stroke(side * LINE))
                }
            }
            if (focused) {
                val line = side * LINE
                // Dark around it: the squares can be as light as the highlight.
                drawRect(EDGE, Offset(cursor % 8 * side + line, cursor / 8 * side + line), Size(side - line * 2, side - line * 2), style = Stroke(line * 2))
                drawRect(ring, Offset(cursor % 8 * side + line / 2, cursor / 8 * side + line / 2), Size(side - line, side - line), style = Stroke(line))
            }
        }
    }
}

@Composable
private fun piece(@DrawableRes id: Int) = ImageVector.vectorResource(id)

// The wood of a chess board: the pieces are black and white, so its squares can't follow the theme.
private val LIGHT = Color(0xFFF0D9B5) // theme-check: ok, a chess board
private val DARK = Color(0xFFB58863) // theme-check: ok, a chess board
private val MARK = Color(0xFF4F7F2A) // theme-check: ok, a chess board
private val EDGE = Color(0xFF202020) // theme-check: ok, a chess board
private const val MARKED = 0.35f
private const val PICKED = 0.6f
private const val DOT = 0.15f
private const val RING = 0.43f
private const val LINE = 0.09f

/** The square the highlight starts on: in the middle of the player's own side. */
private const val HOME = 6 * 8 + 4
