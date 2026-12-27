package com.nuvio.tv.core.homerows

import com.nuvio.tv.R
import com.nuvio.tv.core.discover.interleavedOnce
import com.nuvio.tv.launcher.ExperimentalSwitch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.ConcurrentHashMap

/** Rows from lists and filters can be shuffled in Arrange Home. A row that is stays so when this is off. */
val SHUFFLED_ROWS = ExperimentalSwitch("home_rows_shuffled", R.string.home_rows_shuffled, R.string.home_rows_shuffled_sub)

/** Rows from lists and filters can be put together in Arrange Home. A row that is stays so when this is off. */
val COMBINED_ROWS = ExperimentalSwitch("home_rows_combined", R.string.home_rows_combined, R.string.home_rows_combined_sub)

/** How many of a list's pages are shuffled together. The pages after them are the next lot. */
private const val SHUFFLED_PAGES = 5
private const val DAY_CHECK_MS = 10 * 60_000L

/** How often a shuffled row gets a new order. */
@Serializable
enum class HomeRowShuffle {
    DAILY, WEEKLY;

    /** The first day of the order [today] has. */
    fun since(today: LocalDate): LocalDate = if (this == DAILY) today else today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** The same all day, or all week, also after the app starts again; different for each row. */
    fun seed(row: String, today: LocalDate = LocalDate.now()): Long = since(today).toEpochDay() * 31 + row.hashCode()
}

/** Today, and again on a new day while there are [shuffles] to keep up with. */
internal fun homeRowDays(shuffles: Set<HomeRowShuffle>): Flow<LocalDate> = if (shuffles.isEmpty()) flowOf(LocalDate.now()) else flow {
    while (true) {
        emit(LocalDate.now())
        delay(DAY_CHECK_MS)
    }
}.distinctUntilChanged()

/** Where a title goes, by chance but always the same: a title that joins or leaves the list doesn't move the others. */
private fun chance(seed: Long, title: String): Long {
    var mixed = seed * -7046029254386353131L + title.fold(1125899906842597L) { sum, char -> 31 * sum + char.code }
    mixed = (mixed xor (mixed ushr 30)) * -4658895280553007687L
    mixed = (mixed xor (mixed ushr 27)) * -7723592293110705685L
    return mixed xor (mixed ushr 31)
}

/** Lists in an order by chance: their first pages are read at once and mixed, then handed out as pages again. */
internal class ShuffledRows {
    private class Lot(val seed: Long, val items: List<HomeListPage>)
    private val lots = ConcurrentHashMap<String, Lot>()

    suspend fun page(row: String, seed: Long, page: Int, load: suspend (Int) -> HomeListPage): HomeListPage {
        val lot = (page - 1) / SHUFFLED_PAGES
        val key = "$row|$lot"
        // The first page is read anew each time a row loads, so a list that changed shows what is new.
        val known = lots[key]?.takeIf { it.seed == seed && (page - 1) % SHUFFLED_PAGES != 0 }
        val pages = known?.items ?: read(lot, seed, load).also { lots[key] = Lot(seed, it) }
        return pages.getOrNull((page - 1) % SHUFFLED_PAGES) ?: HomeListPage(emptyList(), hasMore = false)
    }

    private suspend fun read(lot: Int, seed: Long, load: suspend (Int) -> HomeListPage): List<HomeListPage> {
        val first = load(lot * SHUFFLED_PAGES + 1)
        val rest = if (!first.hasMore) emptyList() else inTurn((2..SHUFFLED_PAGES).toList()) { load(lot * SHUFFLED_PAGES + it) }
        val read = listOf(first) + rest.map { it.getOrNull() ?: HomeListPage(emptyList(), hasMore = true) }
        val items = read.flatMap { it.items }.distinctBy { it.id to it.apiType }.sortedBy { chance(seed, it.apiType + it.id) }
        val more = read.last().hasMore
        val chunks = items.chunked(HOME_LIST_PAGE)
        // A page has to be there for each one read, or scrolling on would skip the lot after this one.
        val count = if (more) SHUFFLED_PAGES else chunks.size.coerceAtLeast(1)
        return List(count) { HomeListPage(chunks.getOrElse(it) { emptyList() }, hasMore = more || it < count - 1) }
    }
}

/** Several lists in one row: they take turns, and a title that is in two of them shows once. */
internal class CombinedRows {
    private val shown = ConcurrentHashMap<String, Map<Int, Set<Any>>>()

    /** [load] gives the same page of one of the lists. One that fails is left out; all of them failing is a failure. */
    suspend fun page(row: HomeListRow, page: Int, load: suspend (HomeListRow) -> HomeListPage): HomeListPage {
        val answers = inTurn(row.parts, load)
        if (answers.all { it.isFailure }) answers.first().getOrThrow()
        val found = answers.mapNotNull { it.getOrNull() }
        val before = shown[row.sourceKey].orEmpty().filterKeys { it < page }
        val seen = before.values.flatMapTo(HashSet()) { it }
        val items = interleavedOnce(found.map { it.items }) { it.id to it.apiType }.filterNot { (it.id to it.apiType) in seen }
        shown[row.sourceKey] = before + (page to items.mapTo(HashSet<Any>()) { it.id to it.apiType })
        return HomeListPage(items, hasMore = found.any { it.hasMore })
    }
}

/** All of [wanted] at once, each with its own answer or failure. */
private suspend fun <T> inTurn(wanted: List<T>, load: suspend (T) -> HomeListPage): List<Result<HomeListPage>> = coroutineScope {
    wanted.map { one ->
        async {
            try {
                Result.success(load(one))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }.awaitAll()
}

/** This row with the lists of [other] in it too, each once; null when that is too much. */
internal fun HomeListRow.combinedWith(other: HomeListRow): HomeListRow? {
    fun lists(row: HomeListRow) = if (row.kind == HomeListKind.COMBINED) row.parts else listOf(row.copy(id = "", addedAt = 0L, shuffle = null))
    val parts = (lists(this) + lists(other)).distinctBy { it.sourceKey }
    return HomeListRow(id = id, name = name, kind = HomeListKind.COMBINED, addedAt = addedAt, shuffle = shuffle, parts = parts).takeIf { it.usable() && it.fits() }
}
