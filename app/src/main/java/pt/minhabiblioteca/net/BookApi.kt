package pt.minhabiblioteca.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import pt.minhabiblioteca.data.Book
import pt.minhabiblioteca.data.Isbn
import pt.minhabiblioteca.data.norm
import pt.minhabiblioteca.data.withSearchFields
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Modo de pesquisa, usado tanto na biblioteca local como nas pesquisas online. */
enum class SearchMode(val label: String) {
    ALL("Tudo"), AUTHOR("Autor"), TITLE("Título"), SUBJECT("Tema"), SERIES("Colecção")
}

data class BookInfo(
    val isbn: String = "",
    val title: String = "",
    val subtitle: String = "",
    val authors: List<String> = emptyList(),
    val publisher: String = "",
    val year: String = "",
    val subjects: List<String> = emptyList(),
    val series: String = "",
    val description: String = "",
    val pageCount: Int? = null,
    val language: String = "",
    val coverUrl: String = "",
)

fun BookInfo.toBook(): Book = Book(
    isbn = isbn,
    title = title,
    subtitle = subtitle,
    authors = authors.joinToString("; "),
    publisher = publisher,
    year = year,
    series = series,
    subjects = subjects.joinToString("; "),
    description = description,
    pageCount = pageCount,
    language = language,
    coverUrl = coverUrl,
).withSearchFields()

/**
 * Consulta duas bases de dados gratuitas, sem necessidade de conta:
 *  - Google Books API (boa cobertura de livros portugueses)
 *  - Open Library (Internet Archive) — temas, colecções e capas
 */
object BookApi {

    /** Opcional: chave da Google Books API para limites de utilização mais altos. */
    private const val GOOGLE_API_KEY = ""

    private fun googleKey() = if (GOOGLE_API_KEY.isBlank()) "" else "&key=$GOOGLE_API_KEY"
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun httpGet(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "MinhaBiblioteca/1.0 (Android; uso pessoal)")
        c.setRequestProperty("Accept", "application/json")
        try {
            if (c.responseCode in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        null
    }

    private fun JSONObject.str(k: String): String = if (isNull(k)) "" else optString(k, "")
    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).map { optString(it) }.filter { it.isNotBlank() }

    // ---------------------------------------------------------------- ISBN

    suspend fun lookupIsbn(isbn: String): BookInfo? = coroutineScope {
        val g = async(Dispatchers.IO) { runCatching { googleByIsbn(isbn) }.getOrNull() }
        val o = async(Dispatchers.IO) { runCatching { openLibraryByIsbn(isbn) }.getOrNull() }
        val s = async(Dispatchers.IO) { openLibrarySeries(isbn) }
        val merged = merge(g.await(), o.await()) ?: return@coroutineScope null
        val series = s.await()
        if (merged.series.isBlank() && !series.isNullOrBlank()) merged.copy(series = series) else merged
    }

    private fun googleByIsbn(isbn: String): BookInfo? {
        val body = httpGet("https://www.googleapis.com/books/v1/volumes?q=isbn:$isbn${googleKey()}") ?: return null
        val items = JSONObject(body).optJSONArray("items") ?: return null
        if (items.length() == 0) return null
        return parseGoogle(items.getJSONObject(0))?.let { if (it.isbn.isBlank()) it.copy(isbn = isbn) else it }
    }

    private fun parseGoogle(item: JSONObject): BookInfo? {
        val v = item.optJSONObject("volumeInfo") ?: return null
        var isbn = ""
        v.optJSONArray("industryIdentifiers")?.let { ids ->
            val list = (0 until ids.length()).map { ids.getJSONObject(it) }
            isbn = list.firstOrNull { it.str("type") == "ISBN_13" }?.str("identifier")
                ?: list.firstOrNull { it.str("type") == "ISBN_10" }?.str("identifier")?.let { Isbn.to13(it) }
                ?: ""
        }
        val cover = v.optJSONObject("imageLinks")?.let { it.str("thumbnail").ifBlank { it.str("smallThumbnail") } }
            ?.replace("http://", "https://")?.replace("&edge=curl", "") ?: ""
        return BookInfo(
            isbn = isbn,
            title = v.str("title"),
            subtitle = v.str("subtitle"),
            authors = v.optJSONArray("authors").strings(),
            publisher = v.str("publisher"),
            year = v.str("publishedDate").take(4),
            subjects = v.optJSONArray("categories").strings(),
            description = v.str("description"),
            pageCount = v.optInt("pageCount", 0).takeIf { it > 0 },
            language = v.str("language"),
            coverUrl = cover,
        )
    }

    private fun openLibraryByIsbn(isbn: String): BookInfo? {
        val body = httpGet("https://openlibrary.org/api/books?bibkeys=ISBN:$isbn&format=json&jscmd=data") ?: return null
        val o = JSONObject(body).optJSONObject("ISBN:$isbn") ?: return null
        fun names(k: String): List<String> = o.optJSONArray(k)?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it)?.str("name")?.takeIf { n -> n.isNotBlank() } }
        } ?: emptyList()
        val year = Regex("\\d{4}").find(o.str("publish_date"))?.value ?: ""
        val cover = o.optJSONObject("cover")?.let { it.str("medium").ifBlank { it.str("large") } } ?: ""
        return BookInfo(
            isbn = isbn,
            title = o.str("title"),
            subtitle = o.str("subtitle"),
            authors = names("authors"),
            publisher = names("publishers").firstOrNull() ?: "",
            year = year,
            subjects = names("subjects"),
            pageCount = o.optInt("number_of_pages", 0).takeIf { it > 0 },
            coverUrl = cover,
        )
    }

    /** A colecção/série só vem no registo da edição da Open Library. */
    private fun openLibrarySeries(isbn: String): String? {
        val body = httpGet("https://openlibrary.org/isbn/$isbn.json") ?: return null
        return try {
            JSONObject(body).optJSONArray("series").strings().firstOrNull()
        } catch (e: Exception) {
            null
        }
    }

    private fun merge(a: BookInfo?, b: BookInfo?): BookInfo? {
        if (a == null) return b
        if (b == null) return a
        fun pick(x: String, y: String) = x.ifBlank { y }
        return BookInfo(
            isbn = pick(a.isbn, b.isbn),
            title = pick(a.title, b.title),
            subtitle = pick(a.subtitle, b.subtitle),
            authors = a.authors.ifEmpty { b.authors },
            publisher = pick(a.publisher, b.publisher),
            year = pick(a.year, b.year),
            subjects = (a.subjects + b.subjects).distinctBy { norm(it) }.take(15),
            series = pick(a.series, b.series),
            description = pick(a.description, b.description),
            pageCount = a.pageCount ?: b.pageCount,
            language = pick(a.language, b.language),
            coverUrl = pick(a.coverUrl, b.coverUrl),
        )
    }

    /** Completa um resultado de pesquisa com os dados detalhados do ISBN. */
    suspend fun enrich(r: BookInfo): BookInfo =
        if (r.isbn.isBlank()) r else merge(lookupIsbn(r.isbn), r) ?: r

    // ---------------------------------------------------------- Pesquisa

    suspend fun search(query: String, mode: SearchMode): List<BookInfo> = coroutineScope {
        val g = async(Dispatchers.IO) { runCatching { googleSearch(query, mode) }.getOrDefault(emptyList()) }
        val o = async(Dispatchers.IO) { runCatching { openLibrarySearch(query, mode) }.getOrDefault(emptyList()) }
        val out = LinkedHashMap<String, BookInfo>()
        (g.await() + o.await()).forEach { b ->
            if (b.title.isBlank()) return@forEach
            val key = b.isbn.ifBlank { norm(b.title) + "|" + norm(b.authors.firstOrNull() ?: "") }
            if (key !in out) out[key] = b
        }
        out.values.toList()
    }

    private fun googleSearch(query: String, mode: SearchMode): List<BookInfo> {
        val q = when (mode) {
            SearchMode.AUTHOR -> "inauthor:\"$query\""
            SearchMode.TITLE -> "intitle:\"$query\""
            SearchMode.SUBJECT -> "subject:\"$query\""
            else -> query
        }
        val body = httpGet("https://www.googleapis.com/books/v1/volumes?q=${enc(q)}&maxResults=30&printType=books${googleKey()}")
            ?: return emptyList()
        val items = JSONObject(body).optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { parseGoogle(items.getJSONObject(it)) }
    }

    private fun openLibrarySearch(query: String, mode: SearchMode): List<BookInfo> {
        val param = when (mode) {
            SearchMode.AUTHOR -> "author"
            SearchMode.TITLE -> "title"
            SearchMode.SUBJECT -> "subject"
            else -> "q"
        }
        val fields = "title,subtitle,author_name,isbn,subject,first_publish_year,publisher,cover_i,number_of_pages_median"
        val body = httpGet("https://openlibrary.org/search.json?$param=${enc(query)}&limit=30&fields=$fields")
            ?: return emptyList()
        val docs = JSONObject(body).optJSONArray("docs") ?: return emptyList()
        return (0 until docs.length()).map { i ->
            val d = docs.getJSONObject(i)
            val isbns = d.optJSONArray("isbn").strings()
            val isbn = isbns.firstOrNull { it.length == 13 && (it.startsWith("978") || it.startsWith("979")) }
                ?: isbns.firstNotNullOfOrNull { Isbn.to13(it) } ?: ""
            val coverId = d.optInt("cover_i", 0)
            BookInfo(
                isbn = isbn,
                title = d.str("title"),
                subtitle = d.str("subtitle"),
                authors = d.optJSONArray("author_name").strings(),
                publisher = d.optJSONArray("publisher").strings().firstOrNull() ?: "",
                year = d.optInt("first_publish_year", 0).takeIf { it > 0 }?.toString() ?: "",
                subjects = d.optJSONArray("subject").strings().take(10),
                pageCount = d.optInt("number_of_pages_median", 0).takeIf { it > 0 },
                coverUrl = if (coverId > 0) "https://covers.openlibrary.org/b/id/$coverId-M.jpg" else "",
            )
        }
    }
}
