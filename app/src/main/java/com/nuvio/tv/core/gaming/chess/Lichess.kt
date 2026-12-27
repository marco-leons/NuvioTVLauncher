package com.nuvio.tv.core.gaming.chess

import com.nuvio.tv.core.network.IPv4FirstDns
import com.nuvio.tv.core.today.TodayHttp
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/** A puzzle: the player finds [solution], which is the moves of both sides in turn, the player's first. */
data class ChessPuzzle(val id: String, val rating: Int, val board: ChessBoard, val last: ChessMove?, val solution: List<ChessMove>)

@Serializable
data class LichessPerson(val id: String = "", val name: String = "", val username: String = "", val title: String? = null, val rating: Int? = null, val aiLevel: Int? = null, val user: LichessPerson? = null) {
    /** Lichess names people in three ways. */
    val shown: String get() = listOfNotNull(title ?: user?.title, name.ifEmpty { username }.ifEmpty { user?.name.orEmpty() }).filter { it.isNotEmpty() }.joinToString(" ")
}

/** One of the player's games that is still on. */
@Serializable
data class LichessGame(val gameId: String, val fen: String, val color: String, val lastMove: String = "", val isMyTurn: Boolean = false, val opponent: LichessPerson = LichessPerson(), val variant: Variant = Variant()) {
    @Serializable data class Variant(val key: String = "standard")
}

@Serializable
data class LichessGameState(
    val moves: String = "", val wtime: Long = 0, val btime: Long = 0, val status: String = "started", val winner: String? = null,
    @SerialName("wdraw") val whiteOffersDraw: Boolean = false, @SerialName("bdraw") val blackOffersDraw: Boolean = false
) {
    val isOver: Boolean get() = status != "started" && status != "created"
    fun list(): List<ChessMove> = moves.split(' ').mapNotNull(ChessMove::of)
}

@Serializable
data class LichessPlayedGame(
    val id: String, val white: LichessPerson = LichessPerson(), val black: LichessPerson = LichessPerson(), val initialFen: String = "startpos", val speed: String = "", val state: LichessGameState = LichessGameState()
)

/** What Lichess TV shows now. */
data class LichessTvScene(val white: LichessTvPlayer?, val black: LichessTvPlayer?, val whiteBelow: Boolean, val board: ChessBoard, val last: ChessMove?, val whiteSeconds: Int?, val blackSeconds: Int?)

@Serializable
data class LichessTvPlayer(val color: String, val user: LichessPerson = LichessPerson(), val rating: Int? = null, val seconds: Int? = null)

/** What lichess.org is asked. It is free, and needs no key; playing needs the player's own sign-in ([token]). */
class Lichess(private val site: String = SITE, private val token: () -> String?) {
    class Refused(val code: Int, val why: String?) : IOException("HTTP $code")

    private val client by lazy {
        OkHttpClient.Builder().dns(IPv4FirstDns()).connectTimeout(10, TimeUnit.SECONDS)
            // A game that is followed sends an empty line every few seconds.
            .readTimeout(45, TimeUnit.SECONDS).build()
    }

    /** The next puzzle, which is a new one each time for someone who is signed in. [difficulty]: easiest, easier, normal, harder or hardest. */
    suspend fun puzzle(difficulty: String = "normal"): ChessPuzzle = readPuzzle(get("/api/puzzle/next?difficulty=$difficulty")) ?: throw IOException("Not a puzzle")

    /** The game that Lichess shows as its best one now, move by move, going on with the next when it ends. */
    fun tv(): Flow<LichessTvScene> = channelFlow {
        var scene: LichessTvScene? = null
        lines("/api/tv/feed") { line -> readTv(line, scene)?.let { scene = it; trySend(it) } }
    }.flowOn(Dispatchers.IO)

    suspend fun account(): LichessPerson = json.decodeFromString(LichessPerson.serializer(), get("/api/account"))

    /** The player's games that are on, only those with the usual rules. */
    suspend fun games(): List<LichessGame> = json.decodeFromString(Playing.serializer(), get("/api/account/playing?nb=20")).nowPlaying.filter { it.variant.key == "standard" }

    /** Starts a game without a clock against Lichess' computer, from [level] 1 to 8. The game's id. */
    suspend fun playComputer(level: Int): String =
        json.parseToJsonElement(send("/api/challenge/ai", mapOf("level" to "$level", "color" to "random"))).jsonObject.text("id") ?: throw IOException("No game")

    /** Looks for someone to play a game that changes nobody's rating, until this is stopped or the game is found: that ends the wait by itself. */
    suspend fun findPerson(minutes: Int, increment: Int) =
        lines(request("/api/board/seek").post(form(mapOf("time" to "$minutes", "increment" to "$increment", "rated" to "false"))).build()) { }

    /** Each game of the player that starts, also right away for those that are on already. Their ids. */
    fun started(): Flow<String> = channelFlow {
        lines("/api/stream/event") { line -> readStarted(line)?.let { trySend(it) } }
    }.flowOn(Dispatchers.IO)

    /** Follows the player's game [id]: the whole game first, then what changes. */
    fun game(id: String): Flow<LichessPlayedGame> = channelFlow {
        var game: LichessPlayedGame? = null
        lines("/api/board/game/stream/$id") { line -> readGame(line, game)?.let { game = it; trySend(it) } }
    }.flowOn(Dispatchers.IO)

    suspend fun move(id: String, move: ChessMove) { send("/api/board/game/$id/move/${move.uci}") }
    suspend fun resign(id: String) { send("/api/board/game/$id/resign") }
    /** For a game that has hardly begun: it counts for nobody. */
    suspend fun abort(id: String) { send("/api/board/game/$id/abort") }
    /** Offers a draw, or takes the one that is offered. */
    suspend fun draw(id: String) { send("/api/board/game/$id/draw/yes") }

    /** Trades what a sign-in came back with for the player's token. */
    suspend fun signIn(code: String, verifier: String, back: String): String = json.parseToJsonElement(
        send("/api/token", mapOf("grant_type" to "authorization_code", "code" to code, "code_verifier" to verifier, "redirect_uri" to back, "client_id" to CLIENT))
    ).jsonObject.text("access_token") ?: throw IOException("No token")

    /** Makes the token worthless, also for whoever would have a copy. */
    suspend fun signOut() { ask(request("/api/token").delete().build()) }

    private fun request(path: String) = Request.Builder().url(site + path).header("User-Agent", TodayHttp.USER_AGENT).header("Accept", "application/json")
        .apply { token()?.let { header("Authorization", "Bearer $it") } }

    private fun form(fields: Map<String, String>) = FormBody.Builder().apply { fields.forEach { (name, value) -> add(name, value) } }.build()
    private suspend fun get(path: String) = ask(request(path).build())
    private suspend fun send(path: String, fields: Map<String, String> = emptyMap()) = ask(request(path).post(form(fields)).build())

    private suspend fun ask(request: Request): String = runInterruptible(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw Refused(response.code, runCatching { json.parseToJsonElement(text).jsonObject.text("error") }.getOrNull())
            text
        }
    }

    private suspend fun lines(path: String, onLine: (String) -> Unit) =
        lines(request(path).header("Accept", "application/x-ndjson").build(), onLine)

    /** Reads an answer that keeps coming, line by line, until it ends or the coroutine is stopped. */
    private suspend fun lines(request: Request, onLine: (String) -> Unit) = coroutineScope {
        val call: Call = client.newCall(request)
        // Being stopped breaks off the wait for the next line.
        val watch = launch(start = CoroutineStart.UNDISPATCHED) { try { awaitCancellation() } finally { call.cancel() } }
        try {
            runInterruptible(Dispatchers.IO) {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw Refused(response.code, null)
                    val source = response.body?.source() ?: return@use
                    while (true) {
                        val line = source.readUtf8Line() ?: break
                        if (line.isNotBlank()) onLine(line)
                    }
                }
            }
        } catch (e: IOException) {
            ensureActive() // Stopped on purpose, not broken
            throw e
        } finally {
            watch.cancel()
        }
    }

    @Serializable private class Playing(val nowPlaying: List<LichessGame> = emptyList())
    @Serializable private class PuzzleAnswer(val game: Game, val puzzle: Puzzle) {
        @Serializable class Game(val pgn: String = "")
        @Serializable class Puzzle(val id: String, val rating: Int = 0, val initialPly: Int = 0, val solution: List<String> = emptyList())
    }
    @Serializable private class Featured(val orientation: String = "white", val players: List<LichessTvPlayer> = emptyList(), val fen: String)
    @Serializable private class Moved(val fen: String, val lm: String = "", val wc: Int? = null, val bc: Int? = null)

    companion object {
        const val SITE = "https://lichess.org"
        /** Any name will do: Lichess keeps no list of apps. */
        const val CLIENT = "nuvio-tv-launcher"
        const val SCOPE = "board:play"
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

        private fun JsonObject.text(key: String): String? = runCatching { get(key)?.jsonPrimitive?.contentOrNull }.getOrNull()

        internal fun readPuzzle(text: String): ChessPuzzle? {
            val answer = json.decodeFromString(PuzzleAnswer.serializer(), text)
            val solution = answer.puzzle.solution.mapNotNull(ChessMove::of)
            // The score stops at the move the puzzle answers.
            val (board, last) = ChessBoard.replay(answer.game.pgn, answer.puzzle.initialPly + 1) ?: return null
            if (solution.isEmpty() || solution.first() !in board.moves()) return null
            return ChessPuzzle(answer.puzzle.id, answer.puzzle.rating, board, last, solution)
        }

        internal fun readTv(line: String, before: LichessTvScene?): LichessTvScene? = runCatching {
            val message = json.parseToJsonElement(line).jsonObject
            val data = message.getValue("d")
            when (message.text("t")) {
                "featured" -> json.decodeFromJsonElement(Featured.serializer(), data).let { new ->
                    val white = new.players.firstOrNull { it.color == "white" }
                    val black = new.players.firstOrNull { it.color == "black" }
                    LichessTvScene(white, black, new.orientation != "black", ChessBoard.of(new.fen) ?: return null, null, white?.seconds, black?.seconds)
                }
                "fen" -> json.decodeFromJsonElement(Moved.serializer(), data).let { new ->
                    before?.copy(board = ChessBoard.of(new.fen) ?: return null, last = ChessMove.of(new.lm), whiteSeconds = new.wc ?: before.whiteSeconds, blackSeconds = new.bc ?: before.blackSeconds)
                }
                else -> null
            }
        }.getOrNull()

        internal fun readStarted(line: String): String? = runCatching {
            val message = json.parseToJsonElement(line).jsonObject
            if (message.text("type") == "gameStart") message.getValue("game").jsonObject.let { it.text("gameId") ?: it.text("id") } else null
        }.getOrNull()

        internal fun readGame(line: String, before: LichessPlayedGame?): LichessPlayedGame? = runCatching {
            val message = json.parseToJsonElement(line)
            when (message.jsonObject.text("type")) {
                "gameFull" -> json.decodeFromJsonElement(LichessPlayedGame.serializer(), message)
                "gameState" -> before?.copy(state = json.decodeFromJsonElement(LichessGameState.serializer(), message))
                else -> null // Chat, and an opponent who is away
            }
        }.getOrNull()
    }
}
