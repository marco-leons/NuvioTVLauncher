package com.nuvio.tv.core.homerows

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val MDBLIST = "https://mdblist.com/"
private const val MOST_LISTS = 60
private const val PAGE_LIMIT_BYTES = 4L * 1024 * 1024

/** A public list as MDBList's own pages show it. */
data class MdbListCard(
    val owner: String,
    val slug: String,
    val name: String,
    val ownerName: String,
    val count: Int?,
    val posters: List<String>
)

/** A title of a public list: TMDB's number and whether it is a series. */
data class MdbListTitle(val tmdbId: Int, val series: Boolean)

/** MDBList's public lists, which open without an account or a key. */
@Singleton
class MdbListPublic @Inject constructor(private val http: OkHttpClient) {

    suspend fun popular(): List<MdbListCard> = parseMdbListCards(page(MDBLIST.toHttpUrl().newBuilder().addPathSegments("toplists/").build()))

    suspend fun search(query: String): List<MdbListCard> = parseMdbListCards(
        page(MDBLIST.toHttpUrl().newBuilder().addPathSegments("toplists/").addQueryParameter("public_list_name", query.trim()).build())
    )

    suspend fun titles(owner: String, slug: String, offset: Int, limit: Int): List<MdbListTitle> = parseMdbListTitles(
        page(
            MDBLIST.toHttpUrl().newBuilder().addPathSegment("lists").addPathSegment(owner).addPathSegment(slug).addPathSegment("json")
                .addQueryParameter("limit", limit.toString()).addQueryParameter("offset", offset.toString()).build()
        )
    )

    private suspend fun page(url: HttpUrl): String = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("MDBList answered ${response.code}")
            val source = response.body?.source() ?: throw IOException("MDBList sent nothing")
            if (source.request(PAGE_LIMIT_BYTES + 1)) throw IOException("MDBList's answer is too long")
            source.buffer.readUtf8()
        }
    }
}

private val CARD_START = Regex("""<article[^>]*related-list-card""")
private val CARD_LINK = Regex("""related-list-meta__title">\s*<a href="/lists/([^/"]+)/([^/"]+)/?">([^<]*)</a>""")
private val CARD_USER = Regex("""related-list-meta__user"[^>]*>([^<]*)<""")
private val CARD_ITEMS = Regex("""related-list-meta__items">\s*([\d,.]+)""")
private val CARD_POSTER = Regex("""src="(https://image\.tmdb\.org/t/p/[^"]+)"""")
private val ENTITY = Regex("&(#x?[0-9a-fA-F]+|[a-z]+);")

/** The lists on one of MDBList's pages; empty when the page looks different one day. */
internal fun parseMdbListCards(html: String): List<MdbListCard> {
    val starts = CARD_START.findAll(html).map { it.range.first }.toList()
    return starts.mapIndexedNotNull { index, from ->
        val card = html.substring(from, starts.getOrNull(index + 1) ?: html.length)
        val (owner, slug, name) = CARD_LINK.find(card)?.destructured ?: return@mapIndexedNotNull null
        MdbListCard(
            owner = owner,
            slug = slug,
            name = name.plain(),
            ownerName = CARD_USER.find(card)?.groupValues?.get(1)?.plain()?.ifBlank { null } ?: owner,
            count = CARD_ITEMS.find(card)?.groupValues?.get(1)?.filter(Char::isDigit)?.toIntOrNull(),
            posters = CARD_POSTER.findAll(card).map { it.groupValues[1] }.toList()
        )
    }.filter { it.name.isNotBlank() }.distinctBy { "${it.owner}/${it.slug}" }.take(MOST_LISTS)
}

internal fun parseMdbListTitles(json: String): List<MdbListTitle> {
    val list = JSONArray(json)
    return (0 until list.length()).mapNotNull { index ->
        val item = list.optJSONObject(index) ?: return@mapNotNull null
        val id = item.optInt("id").takeIf { it > 0 } ?: return@mapNotNull null
        MdbListTitle(id, series = item.optString("mediatype") == "show")
    }
}

private fun String.plain(): String = ENTITY.replace(this) { found ->
    val code = found.groupValues[1]
    when {
        code.startsWith("#x") -> code.drop(2).toIntOrNull(16)?.let(::charOf)
        code.startsWith("#") -> code.drop(1).toIntOrNull()?.let(::charOf)
        else -> mapOf("amp" to "&", "quot" to "\"", "apos" to "'", "lt" to "<", "gt" to ">", "nbsp" to " ")[code]
    } ?: found.value
}.trim()

private fun charOf(code: Int): String? = runCatching { String(Character.toChars(code)) }.getOrNull()
