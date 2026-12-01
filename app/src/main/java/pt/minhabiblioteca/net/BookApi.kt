package pt.minhabiblioteca.net

import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
    /** Caminho do produto nas livrarias Wook/Bertrand (ex.: /livro/slug/33915120). */
    val storePath: String = "",
    val source: String = "",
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
 * Fontes consultadas, por ordem de prioridade:
 *  1. Wook (livraria portuguesa) — título, autor, descrição, capa, páginas; tem as novidades
 *  2. PORBASE (Biblioteca Nacional de Portugal) — catálogo oficial, colecção, temas (CDU)
 *  3. Google Books — opcionalmente com chave própria (a quota sem chave é partilhada e esgota)
 *  4. Open Library — livros estrangeiros, temas, capas
 * Para pesquisa por texto usa-se também a Bertrand.
 */
object BookApi {

    /** Chave opcional da Google Books API (definida nas definições da app). */
    @Volatile
    var googleApiKey: String = ""

    /** Registo de diagnóstico (pedidos e resultados). */
    @Volatile
    var debugLog: ((String) -> Unit)? = null
    private fun log(msg: String) = debugLog?.invoke(msg)

    private fun googleKey() = if (googleApiKey.isBlank()) "" else "&key=${googleApiKey.trim()}"
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun encPath(s: String) = enc(s).replace("+", "%20")

    private fun httpGet(url: String, browser: Boolean = false): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.instanceFollowRedirects = true
        if (!browser) {
            c.setRequestProperty("User-Agent", "MinhaBiblioteca/1.2 (Android; uso pessoal)")
        }
        // Wook/Bertrand (Cloudflare): fingir ser o Chrome dá erro 403 porque a ligação
        // não é de um Chrome real; com o identificador por omissão do Android são aceites.
        try {
            val code = c.responseCode
            val body = if (code in 200..299) c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } else null
            log("GET $url -> $code (${body?.length ?: 0} chars) final=${c.url}")
            body
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        log("GET $url -> ERRO ${e.javaClass.simpleName}: ${e.message}")
        null
    }

    private fun JSONObject.str(k: String): String = if (isNull(k)) "" else optString(k, "")
    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).map { optString(it) }.filter { it.isNotBlank() }

    /** Descodifica entidades HTML e remove etiquetas. */
    private fun decode(s: String): String =
        Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString().replace(' ', ' ').trim()

    /** Remove marcas de "não ordenação" da PORBASE: "<O >Anjo", "?O ?palácio". */
    private fun cleanTitle(raw: String): String {
        var t = raw.trim()
        t = Regex("^<([^>]*)>\\s*").replace(t) { it.groupValues[1].trim() + " " }
        t = Regex("^\\?([^?]{1,15})\\?").replace(t) { it.groupValues[1] }
        t = t.replace(Regex("[\\u0088\\u0089\\u0098\\u009C]"), "").replace(Regex("\\s+"), " ").trim()
        return t.replaceFirstChar { it.uppercase() }
    }

    /** "Santos, José Rodrigues dos, 1964-" -> "José Rodrigues dos Santos". */
    private fun invertName(raw: String): String {
        val parts = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() && !it.any(Char::isDigit) }
        return if (parts.size >= 2) "${parts[1]} ${parts[0]}" else parts.firstOrNull() ?: raw.trim()
    }

    private suspend fun <T> io(block: () -> T?): T? = kotlinx.coroutines.withContext(Dispatchers.IO) {
        runCatching { block() }.onFailure { log("ERRO interno: $it") }.getOrNull()
    }

    // ================================================================= ISBN

    suspend fun lookupIsbn(isbn: String): BookInfo? = coroutineScope {
        val wook = async { io { wookByIsbn(isbn) } }
        val porbase = async { io { porbaseByIsbn(isbn) } }
        val google = async { io { googleByIsbn(isbn) } }
        val ol = async { io { openLibraryByIsbn(isbn) } }
        val olSeries = async { io { openLibrarySeries(isbn) } }
        val parts = listOfNotNull(wook.await(), porbase.await(), google.await(), ol.await())
        parts.forEach { log("FONTE ${it.source}: titulo='${it.title}' capa='${it.coverUrl}'") }
        val merged = parts
            .reduceOrNull { a, b -> merge(a, b) } ?: return@coroutineScope null
        val series = olSeries.await()
        if (merged.series.isBlank() && !series.isNullOrBlank()) merged.copy(series = series) else merged
    }

    /** a tem prioridade sobre b; os temas são juntos. */
    private fun merge(a: BookInfo, b: BookInfo): BookInfo {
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
            storePath = pick(a.storePath, b.storePath),
            source = listOf(a.source, b.source).filter { it.isNotBlank() }.joinToString(", "),
        )
    }

    /** Completa um resultado de pesquisa com todos os dados (ISBN, PORBASE, etc.). */
    suspend fun enrich(r: BookInfo): BookInfo {
        var base = r
        if (base.isbn.isBlank() && base.storePath.isNotBlank()) {
            io { httpGet("https://www.wook.pt${base.storePath}", browser = true)?.let { parseWookProduct(it) } }
                ?.let { base = merge(it, base) }
        }
        if (base.isbn.isBlank()) return base
        val full = lookupIsbn(base.isbn) ?: return base
        return merge(full, base)
    }

    /**
     * Procura uma capa online: primeiro pelo ISBN; se não houver, pesquisa título + autor
     * nas livrarias (capa grande da Wook), Google Books e Open Library.
     */
    suspend fun findCover(isbn: String, title: String, author: String): String? {
        if (isbn.isNotBlank()) {
            lookupIsbn(isbn)?.coverUrl?.takeIf { it.isNotBlank() }?.let { return it }
        }
        if (title.isBlank()) return null
        val nt = norm(title)
        val query = listOf(title, author).filter { it.isNotBlank() }.joinToString(" ")
        val candidates = search(query, SearchMode.ALL).filter { r ->
            val rt = norm(r.title)
            rt.isNotBlank() && (rt.contains(nt) || nt.contains(rt))
        }
        for (c in candidates.take(3)) {
            if (c.storePath.isNotBlank()) {
                io { httpGet("https://www.wook.pt${c.storePath}", browser = true)?.let { parseWookProduct(it) } }
                    ?.coverUrl?.takeIf { it.isNotBlank() }?.let { return it }
            }
            if (c.coverUrl.isNotBlank()) return c.coverUrl
        }
        return null
    }

    // ---------------------------------------------------------------- Wook

    private fun wookByIsbn(isbn: String): BookInfo? {
        var html = httpGet("https://www.wook.pt/pesquisa?keyword=$isbn", browser = true) ?: return null
        var info = parseWookProduct(html)
        if (info == null) {
            // A pesquisa não redirecionou: abre o primeiro resultado e confirma o ISBN
            val path = Regex("href=\"(/livro/[^\"]+)\"").find(html)?.groupValues?.get(1) ?: return null
            html = httpGet("https://www.wook.pt$path", browser = true) ?: return null
            info = parseWookProduct(html)
        }
        return info?.takeIf { Isbn.clean(it.isbn) == isbn || Isbn.to13(it.isbn) == isbn }?.copy(isbn = isbn)
    }

    private fun parseWookProduct(html: String): BookInfo? {
        val ld = Regex("<script type=\"application/ld\\+json\">(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
            .findAll(html)
            .mapNotNull { runCatching { JSONObject(it.groupValues[1].trim()) }.getOrNull() }
            .firstOrNull { it.optString("@type") == "Book" } ?: return null

        val authors = when (val a = ld.opt("author")) {
            is JSONObject -> listOf(a.str("name"))
            is JSONArray -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.str("name") }
            else -> emptyList()
        }.filter { it.isNotBlank() }

        val og = Regex("<meta property=\"og:image\" content=\"([^\"]+)\"").find(html)?.groupValues?.get(1)
        val cover = og ?: ld.str("image").takeIf { it.isNotBlank() }?.let { "$it/500x" } ?: ""
        val lang = ld.str("inLanguage").let { if (it.startsWith("Portugu", ignoreCase = true)) "pt" else it }
        val path = Regex("https?://www\\.wook\\.pt(/livro/[^\"?#]+)").find(ld.str("url"))?.groupValues?.get(1) ?: ""

        return BookInfo(
            isbn = ld.str("isbn"),
            title = ld.str("name"),
            authors = authors,
            publisher = ld.optJSONObject("publisher")?.str("name") ?: "",
            year = ld.str("datePublished").take(4),
            description = ld.str("description").trim(),
            pageCount = ld.optInt("numberOfPages", 0).takeIf { it > 0 },
            language = lang,
            coverUrl = cover,
            storePath = path,
            source = "Wook",
        )
    }

    // ------------------------------------------------------------- PORBASE

    private fun porbaseByIsbn(isbn: String): BookInfo? {
        val xml = httpGet("https://urn.porbase.org/isbn/dc/xml?id=$isbn") ?: return null
        if (!xml.contains("<dc:title")) return null
        val fields = Regex("<dc:(\\w+)>(.*?)</dc:\\1>", RegexOption.DOT_MATCHES_ALL).findAll(xml)
            .map { it.groupValues[1] to decode(it.groupValues[2]) }.toList()

        fun all(k: String) = fields.filter { it.first == k }.map { it.second }.filter { it.isNotBlank() }

        val title = all("title").firstOrNull()?.let { cleanTitle(it) } ?: return null
        val extras = runCatching { porbaseUnimarc(isbn) }.getOrNull() ?: UnimarcExtras()
        return BookInfo(
            isbn = isbn,
            title = title,
            subtitle = extras.subtitle,
            authors = all("creator").map { invertName(it) },
            publisher = all("publisher").firstOrNull() ?: "",
            year = Regex("\\d{4}").find(all("date").firstOrNull() ?: "")?.value ?: "",
            subjects = (extras.subjects + all("subject").flatMap { cduToThemes(it) }).distinct(),
            series = extras.series,
            pageCount = all("format").firstNotNullOfOrNull {
                Regex("(\\d+)\\s*p\\.").find(it)?.groupValues?.get(1)?.toIntOrNull()
            },
            language = all("language").firstOrNull()?.let { if (it == "por") "pt" else it } ?: "",
            source = "PORBASE",
        )
    }

    private data class UnimarcExtras(
        val subtitle: String = "",
        val series: String = "",
        val subjects: List<String> = emptyList(),
    )

    /** O registo UNIMARC tem a colecção (225) e os assuntos (606/607). */
    private fun porbaseUnimarc(isbn: String): UnimarcExtras {
        val html = httpGet("https://urn.porbase.org/isbn/unimarc/txt?id=$isbn") ?: return UnimarcExtras()
        val fieldRe = Regex("^(\\d{3})\\s+\\S{2}\\s+(.*)$")
        val subRe = Regex("\\$([a-z0-9])([^$]*)")
        var subtitle = ""
        var series = ""
        val subjects = mutableListOf<String>()
        html.split(Regex("(?i)<br\\s*/?>")).forEach { rawLine ->
            val m = fieldRe.find(decode(rawLine)) ?: return@forEach
            val subs = subRe.findAll(m.groupValues[2]).map { it.groupValues[1] to it.groupValues[2].trim() }.toList()
            fun sub(c: String) = subs.firstOrNull { it.first == c }?.second
            when (m.groupValues[1]) {
                "200" -> sub("e")?.let { if (subtitle.isBlank()) subtitle = it.replaceFirstChar { c -> c.uppercase() } }
                "225" -> if (series.isBlank()) {
                    val a = sub("a")?.let { cleanTitle(it) } ?: ""
                    val v = sub("v")
                    series = if (a.isNotBlank() && !v.isNullOrBlank()) "$a ; $v" else a
                }
                "606", "607", "608" -> sub("a")?.let { subjects += it.replaceFirstChar { c -> c.uppercase() } }
            }
        }
        return UnimarcExtras(subtitle, series, subjects)
    }

    /** Converte a classificação CDU da Biblioteca Nacional em temas legíveis. */
    private fun cduToThemes(raw: String): List<String> {
        val code = raw.substringBefore(",").trim()
        if (code.isEmpty() || !code.first().isDigit()) return emptyList()
        val out = mutableListOf<String>()
        val literatures = listOf(
            "821.134.3(81)" to "Literatura brasileira",
            "821.134.3(6" to "Literatura africana de língua portuguesa",
            "821.134.3" to "Literatura portuguesa",
            "821.111(73)" to "Literatura norte-americana",
            "821.111" to "Literatura inglesa",
            "821.133.1" to "Literatura francesa",
            "821.134.2" to "Literatura espanhola",
            "821.112.2" to "Literatura alemã",
            "821.131.1" to "Literatura italiana",
            "821.161.1" to "Literatura russa",
        )
        literatures.firstOrNull { code.startsWith(it.first) }?.let { out += it.second }
        if (code.startsWith("82")) {
            val form = Regex("-(\\d+)").find(code)?.groupValues?.get(1) ?: ""
            when {
                form.startsWith("31") -> out += "Romance"
                form.startsWith("32") || form.startsWith("34") -> out += "Contos"
                form.startsWith("3") -> out += "Ficção"
                form.startsWith("1") -> out += "Poesia"
                form.startsWith("2") -> out += "Teatro"
                form.startsWith("4") -> out += "Ensaio"
                form.startsWith("94") -> out += "Memórias"
            }
            if (out.isEmpty()) out += "Literatura"
            return out
        }
        val areas = listOf(
            "004" to "Informática", "159.9" to "Psicologia", "641.5" to "Culinária", "929" to "Biografias",
            "91" to "Geografia e viagens", "94" to "História", "34" to "Direito", "33" to "Economia",
            "37" to "Educação", "61" to "Medicina e saúde", "78" to "Música", "79" to "Desporto e lazer",
            "0" to "Generalidades", "1" to "Filosofia", "2" to "Religião", "3" to "Ciências sociais",
            "5" to "Ciências", "6" to "Ciências aplicadas", "7" to "Artes", "8" to "Línguas e literatura",
            "9" to "História e geografia",
        )
        areas.firstOrNull { code.startsWith(it.first) }?.let { out += it.second }
        return out
    }

    // -------------------------------------------------------- Google Books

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
            source = "Google Books",
        )
    }

    // -------------------------------------------------------- Open Library

    private fun openLibraryByIsbn(isbn: String): BookInfo? {
        val body = httpGet("https://openlibrary.org/api/books?bibkeys=ISBN:$isbn&format=json&jscmd=data") ?: return null
        val o = JSONObject(body).optJSONObject("ISBN:$isbn") ?: return null
        fun names(k: String): List<String> = o.optJSONArray(k)?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it)?.str("name")?.takeIf { n -> n.isNotBlank() } }
        } ?: emptyList()
        val cover = o.optJSONObject("cover")?.let { it.str("medium").ifBlank { it.str("large") } } ?: ""
        return BookInfo(
            isbn = isbn,
            title = o.str("title"),
            subtitle = o.str("subtitle"),
            authors = names("authors"),
            publisher = names("publishers").firstOrNull() ?: "",
            year = Regex("\\d{4}").find(o.str("publish_date"))?.value ?: "",
            subjects = names("subjects"),
            pageCount = o.optInt("number_of_pages", 0).takeIf { it > 0 },
            coverUrl = cover,
            source = "Open Library",
        )
    }

    private fun openLibrarySeries(isbn: String): String? {
        val body = httpGet("https://openlibrary.org/isbn/$isbn.json") ?: return null
        return JSONObject(body).optJSONArray("series").strings().firstOrNull()
    }

    // ============================================================ Pesquisa

    suspend fun search(query: String, mode: SearchMode): List<BookInfo> = coroutineScope {
        val w = async { io { wookSearch(query) } ?: emptyList() }
        val b = async { io { bertrandSearch(query) } ?: emptyList() }
        val g = async { io { googleSearch(query, mode) } ?: emptyList() }
        val o = async { io { openLibrarySearch(query, mode) } ?: emptyList() }
        val out = LinkedHashMap<String, BookInfo>()
        val seenTitles = HashSet<String>()
        (w.await() + b.await() + g.await() + o.await()).forEach { r ->
            if (r.title.isBlank()) return@forEach
            val titleKey = norm(r.title) + "|" + norm(r.authors.firstOrNull() ?: "")
            val key = r.isbn.ifBlank { titleKey }
            if (key in out || titleKey in seenTitles) return@forEach
            out[key] = r
            seenTitles += titleKey
        }
        out.values.toList()
    }

    private fun wookSearch(query: String): List<BookInfo> {
        val html = httpGet("https://www.wook.pt/pesquisa?keyword=${enc(query)}", browser = true) ?: return emptyList()
        // Se só houver um resultado, a Wook abre logo a página do livro
        parseWookProduct(html)?.let { return listOf(it) }
        return html.split(Regex("<li class=\"product[ \"]")).drop(1).take(20).mapNotNull { item ->
            val a = Regex("<a[^>]+class=\"cover\"[^>]*>").find(item)?.value ?: return@mapNotNull null
            val path = Regex("href=\"(/livro/[^\"]+)\"").find(a)?.groupValues?.get(1) ?: return@mapNotNull null
            val title = Regex("aria-label=\"([^\"]+)\"").find(a)?.groupValues?.get(1)?.let { decode(it) }
                ?: return@mapNotNull null
            val img = Regex("(?:data-src|src)=\"(https://img\\.wook\\.pt/[^\" ]+)").find(item)?.groupValues?.get(1) ?: ""
            val author = Regex("href=\"/autor/[^\"]+\"[^>]*>([^<]+)</a>").find(item)?.groupValues?.get(1)?.let { decode(it) }
            BookInfo(
                title = title,
                authors = listOfNotNull(author),
                coverUrl = decode(img),
                storePath = path,
                source = "Wook",
            )
        }
    }

    private fun bertrandSearch(query: String): List<BookInfo> {
        val html = httpGet("https://www.bertrand.pt/pesquisa/${encPath(query)}", browser = true) ?: return emptyList()
        return html.split("id=\"search-").drop(1).take(20).mapNotNull { tile ->
            val title = Regex("data-product-name=\"([^\"]*)\"").find(tile)?.groupValues?.get(1)?.let { decode(it) }
                ?: return@mapNotNull null
            val author = Regex("pch__author\">\\s*de\\s*<a[^>]*>([^<]+)</a>").find(tile)?.groupValues?.get(1)?.let { decode(it) }
            val cover = Regex("<img[^>]+src=\"(https://img\\.bertrand\\.pt/[^\"]+)\"").find(tile)?.groupValues?.get(1)
                ?.let { decode(it) } ?: ""
            val path = Regex("href=\"(/livro/[^\"]+)\"").find(tile)?.groupValues?.get(1) ?: ""
            BookInfo(
                title = title,
                authors = listOfNotNull(author),
                coverUrl = cover,
                storePath = path,
                source = "Bertrand",
            )
        }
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
                source = "Open Library",
            )
        }
    }
}
