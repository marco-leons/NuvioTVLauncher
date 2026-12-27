package com.nuvio.tv.core.gaming.chess

import kotlin.math.abs

/** A move, from square to square (0 is a1, 7 is h1, 63 is h8). [promote] is the piece a pawn becomes: q, r, b or n. */
data class ChessMove(val from: Int, val to: Int, val promote: Char? = null) {
    /** "e2e4", or "e7e8q": how Lichess writes a move. */
    val uci: String get() = square(from) + square(to) + (promote?.toString() ?: "")

    companion object {
        fun square(at: Int): String = "${'a' + at % 8}${'1' + at / 8}"
        fun square(name: String): Int? = if (name.length == 2 && name[0] in 'a'..'h' && name[1] in '1'..'8') (name[1] - '1') * 8 + (name[0] - 'a') else null
        fun of(uci: String): ChessMove? {
            if (uci.length !in 4..5) return null
            return ChessMove(square(uci.substring(0, 2)) ?: return null, square(uci.substring(2, 4)) ?: return null, uci.getOrNull(4))
        }
    }
}

/** A position on the board. [pieces] has a letter for each square, white's in capitals, and a dot for an empty one. */
class ChessBoard private constructor(private val pieces: CharArray, val whiteToMove: Boolean, private val castling: String, private val passing: Int?) {
    operator fun get(square: Int): Char = pieces[square]

    fun isWhite(square: Int) = pieces[square].isUpperCase()
    private fun isOwn(square: Int, white: Boolean) = pieces[square] != EMPTY && isWhite(square) == white

    val inCheck: Boolean get() = isAttacked(king(whiteToMove), byWhite = !whiteToMove)
    val isMate: Boolean get() = inCheck && moves().isEmpty()

    /** The king's square, or -1 on a board without one (a variant of chess). */
    fun king(white: Boolean): Int = pieces.indexOf(if (white) 'K' else 'k')

    /** Every move that is allowed. */
    fun moves(): List<ChessMove> = pieces.indices.filter { isOwn(it, whiteToMove) }.flatMap { from -> reach(from) }.filter { move ->
        val next = after(move)
        !next.isAttacked(next.king(whiteToMove), byWhite = !whiteToMove)
    }

    fun moves(from: Int): List<ChessMove> = moves().filter { it.from == from }

    /** The position after [move], which isn't checked: Lichess has the last word on that. */
    fun after(move: ChessMove): ChessBoard {
        val next = pieces.copyOf()
        val piece = next[move.from]
        val white = piece.isUpperCase()
        next[move.from] = EMPTY
        if (piece.lowercaseChar() == 'p' && move.to == passing) next[move.to + if (white) -8 else 8] = EMPTY
        var to = move.to
        if (piece.lowercaseChar() == 'k') {
            // Lichess can write castling as the king going onto its own rook.
            val ontoRook = pieces[move.to] == (if (white) 'R' else 'r')
            if (ontoRook) to = move.from / 8 * 8 + if (move.to > move.from) 6 else 2
            if (ontoRook || abs(move.to - move.from) == 2) {
                val short = to > move.from
                next[move.from / 8 * 8 + if (short) 7 else 0] = EMPTY
                next[to + if (short) -1 else 1] = if (white) 'R' else 'r'
            }
        }
        next[to] = move.promote?.let { if (white) it.uppercaseChar() else it.lowercaseChar() } ?: piece
        val touched = setOf(move.from, move.to)
        val rights = castling.filterNot { right -> touched.any { it in RIGHTS.getValue(right) } }
        val skipped = if (piece.lowercaseChar() == 'p' && abs(move.to - move.from) == 16) (move.to + move.from) / 2 else null
        return ChessBoard(next, !whiteToMove, rights, skipped)
    }

    /** Where the piece on [from] can go, before looking whether its king is safe then. */
    private fun reach(from: Int): List<ChessMove> {
        val piece = pieces[from]
        val white = piece.isUpperCase()
        fun slide(steps: List<Pair<Int, Int>>, far: Boolean): List<ChessMove> = steps.flatMap { (dx, dy) ->
            buildList {
                var at = step(from, dx, dy)
                while (at != null && !isOwn(at, white)) {
                    add(ChessMove(from, at))
                    if (!far || pieces[at] != EMPTY) break
                    at = step(at, dx, dy)
                }
            }
        }
        return when (piece.lowercaseChar()) {
            'p' -> pawn(from, white)
            'n' -> slide(KNIGHT, far = false)
            'b' -> slide(DIAGONAL, far = true)
            'r' -> slide(STRAIGHT, far = true)
            'q' -> slide(DIAGONAL + STRAIGHT, far = true)
            'k' -> slide(DIAGONAL + STRAIGHT, far = false) + castle(from, white)
            else -> emptyList()
        }
    }

    private fun pawn(from: Int, white: Boolean): List<ChessMove> {
        val up = if (white) 1 else -1
        val to = buildList {
            val one = step(from, 0, up)
            if (one != null && pieces[one] == EMPTY) {
                add(one)
                val two = step(one, 0, up)
                if (from / 8 == (if (white) 1 else 6) && two != null && pieces[two] == EMPTY) add(two)
            }
            for (side in listOf(-1, 1)) step(from, side, up)?.let { if (it == passing || pieces[it] != EMPTY && !isOwn(it, white)) add(it) }
        }
        return to.flatMap { target -> if (target / 8 == 0 || target / 8 == 7) PROMOTIONS.map { ChessMove(from, target, it) } else listOf(ChessMove(from, target)) }
    }

    private fun castle(from: Int, white: Boolean): List<ChessMove> {
        if (from != (if (white) 4 else 60) || isAttacked(from, !white)) return emptyList()
        val rook = if (white) 'R' else 'r'
        return buildList {
            if ((if (white) 'K' else 'k') in castling && pieces[from + 3] == rook && (1..2).all { pieces[from + it] == EMPTY } && !isAttacked(from + 1, !white)) add(ChessMove(from, from + 2))
            if ((if (white) 'Q' else 'q') in castling && pieces[from - 4] == rook && (1..3).all { pieces[from - it] == EMPTY } && !isAttacked(from - 1, !white)) add(ChessMove(from, from - 2))
        }
    }

    fun isAttacked(square: Int, byWhite: Boolean): Boolean {
        if (square < 0) return false
        fun has(at: Int?, letters: String) = at != null && isOwn(at, byWhite) && pieces[at].lowercaseChar() in letters
        fun seen(steps: List<Pair<Int, Int>>, letters: String) = steps.any { (dx, dy) ->
            var at = step(square, dx, dy)
            while (at != null && pieces[at] == EMPTY) at = step(at, dx, dy)
            has(at, letters)
        }
        val down = if (byWhite) -1 else 1
        return KNIGHT.any { (dx, dy) -> has(step(square, dx, dy), "n") } || (DIAGONAL + STRAIGHT).any { (dx, dy) -> has(step(square, dx, dy), "k") } ||
            listOf(-1, 1).any { has(step(square, it, down), "p") } || seen(DIAGONAL, "bq") || seen(STRAIGHT, "rq")
    }

    /** The move that a game's score writes as "Nf3", "exd5", "O-O" or "e8=Q+". Null when it isn't allowed here. */
    fun read(san: String): ChessMove? {
        val text = san.trimEnd('+', '#', '!', '?')
        val castles = when (text.replace('0', 'O')) { "O-O" -> 2; "O-O-O" -> -2; else -> null }
        if (castles != null) return moves().firstOrNull { pieces[it.from].lowercaseChar() == 'k' && it.to - it.from == castles }
        val match = SAN.matchEntire(text) ?: return null
        val (letter, file, rank, target, promotion) = match.destructured
        val piece = letter.ifEmpty { "P" }[0].lowercaseChar()
        val to = ChessMove.square(target) ?: return null
        return moves().firstOrNull {
            it.to == to && pieces[it.from].lowercaseChar() == piece && it.promote?.uppercase().orEmpty() == promotion &&
                (file.isEmpty() || it.from % 8 == file[0] - 'a') && (rank.isEmpty() || it.from / 8 == rank[0] - '1')
        }
    }

    companion object {
        const val EMPTY = '.'
        const val START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        private const val PROMOTIONS = "qrbn"
        private val DIAGONAL = listOf(1 to 1, 1 to -1, -1 to 1, -1 to -1)
        private val STRAIGHT = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        private val KNIGHT = listOf(1 to 2, 2 to 1, 2 to -1, 1 to -2, -1 to -2, -2 to -1, -2 to 1, -1 to 2)
        /** The squares that end each right to castle once a piece leaves them or is taken there. */
        private val RIGHTS = mapOf('K' to listOf(4, 7), 'Q' to listOf(4, 0), 'k' to listOf(60, 63), 'q' to listOf(60, 56))
        private val SAN = Regex("([KQRBN]?)([a-h]?)([1-8]?)x?([a-h][1-8])(?:=?([QRBN]))?")

        private fun step(from: Int, dx: Int, dy: Int): Int? {
            val x = from % 8 + dx
            val y = from / 8 + dy
            return if (x in 0..7 && y in 0..7) y * 8 + x else null
        }

        val start: ChessBoard = checkNotNull(of(START))

        /** Reads a position the way chess programs write it (FEN). Null when it isn't one. Only the board may be there, as in Lichess TV. */
        fun of(fen: String): ChessBoard? {
            val parts = fen.trim().split(' ')
            val rows = parts[0].split('/')
            if (rows.size != 8) return null
            val pieces = CharArray(64) { EMPTY }
            rows.forEachIndexed { row, text ->
                var x = 0
                for (letter in text) {
                    if (letter in '1'..'8') { x += letter - '0'; continue }
                    if (letter.lowercaseChar() !in "pnbrqk" || x > 7) return null
                    pieces[(7 - row) * 8 + x++] = letter
                }
                if (x != 8) return null
            }
            return ChessBoard(pieces, parts.getOrNull(1) != "b", parts.getOrNull(2).orEmpty().filter { it in "KQkq" }, parts.getOrNull(3)?.let(ChessMove::square))
        }

        /** The position after the first [count] moves of a game's score ("e4 e5 Nf3"), and the last of them. */
        fun replay(score: String, count: Int): Pair<ChessBoard, ChessMove?>? {
            var board = start
            var last: ChessMove? = null
            for (san in score.split(' ').filter { it.isNotBlank() }.take(count)) {
                val move = board.read(san) ?: return null
                board = board.after(move)
                last = move
            }
            return board to last
        }
    }
}
