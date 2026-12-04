package pt.minhabiblioteca.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import org.json.JSONObject
import java.text.Normalizer

/**
 * Um livro da biblioteca pessoal.
 * Listas (autores, temas) são guardadas como texto separado por "; ".
 * Os campos search* guardam versões normalizadas (minúsculas, sem acentos) para pesquisa.
 */
@Entity(tableName = "books", indices = [Index("isbn")])
data class Book(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val isbn: String = "",
    val title: String = "",
    val subtitle: String = "",
    val authors: String = "",
    val publisher: String = "",
    val year: String = "",
    val series: String = "",
    val subjects: String = "",
    val description: String = "",
    val pageCount: Int? = null,
    val language: String = "",
    val coverUrl: String = "",
    val location: String = "",
    val notes: String = "",
    val read: Boolean = false,
    val addedAt: Long = System.currentTimeMillis(),
    val searchTitle: String = "",
    val searchAuthors: String = "",
    val searchSubjects: String = "",
    val searchSeries: String = "",
    /** A quem está emprestado (vazio = está em casa). */
    @ColumnInfo(defaultValue = "") val loanedTo: String = "",
    /** Data do empréstimo (millis). */
    val loanedAt: Long? = null,
    /** Localização + quem tem o livro, normalizados, para pesquisa. */
    @ColumnInfo(defaultValue = "") val searchExtra: String = "",
    /** Posição na estante (ordem manual). */
    @ColumnInfo(defaultValue = "0") val shelfOrder: Double = 0.0,
)

/** Minúsculas e sem acentos: "José Saramago" -> "jose saramago". */
fun norm(s: String): String =
    Normalizer.normalize(s.lowercase().trim(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")

fun String.splitList(): List<String> =
    split(";").map { it.trim() }.filter { it.isNotEmpty() }

fun Book.withSearchFields(): Book = copy(
    searchTitle = norm("$title $subtitle"),
    searchAuthors = norm(authors),
    searchSubjects = norm(subjects),
    searchSeries = norm(series),
    searchExtra = norm("$location $loanedTo"),
)

fun Book.toJson(): JSONObject = JSONObject()
    .put("isbn", isbn)
    .put("title", title)
    .put("subtitle", subtitle)
    .put("authors", authors)
    .put("publisher", publisher)
    .put("year", year)
    .put("series", series)
    .put("subjects", subjects)
    .put("description", description)
    .put("pageCount", pageCount ?: JSONObject.NULL)
    .put("language", language)
    .put("coverUrl", coverUrl)
    .put("location", location)
    .put("notes", notes)
    .put("read", read)
    .put("addedAt", addedAt)
    .put("loanedTo", loanedTo)
    .put("loanedAt", loanedAt ?: JSONObject.NULL)
    .put("shelfOrder", shelfOrder)

fun bookFromJson(o: JSONObject): Book {
    fun s(k: String) = if (o.isNull(k)) "" else o.optString(k, "")
    return Book(
        isbn = s("isbn"),
        title = s("title"),
        subtitle = s("subtitle"),
        authors = s("authors"),
        publisher = s("publisher"),
        year = s("year"),
        series = s("series"),
        subjects = s("subjects"),
        description = s("description"),
        pageCount = if (o.isNull("pageCount")) null else o.optInt("pageCount"),
        language = s("language"),
        coverUrl = s("coverUrl"),
        location = s("location"),
        notes = s("notes"),
        read = o.optBoolean("read", false),
        addedAt = o.optLong("addedAt", System.currentTimeMillis()),
        loanedTo = s("loanedTo"),
        loanedAt = if (o.isNull("loanedAt")) null else o.optLong("loanedAt"),
        shelfOrder = o.optDouble("shelfOrder", 0.0).let { if (it.isNaN()) 0.0 else it },
    ).withSearchFields()
}
