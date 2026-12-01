package pt.minhabiblioteca

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import pt.minhabiblioteca.data.AppDatabase
import pt.minhabiblioteca.data.Book
import pt.minhabiblioteca.data.bookFromJson
import pt.minhabiblioteca.data.norm
import pt.minhabiblioteca.data.splitList
import pt.minhabiblioteca.data.toJson
import pt.minhabiblioteca.data.withSearchFields
import pt.minhabiblioteca.net.BookApi
import pt.minhabiblioteca.net.BookInfo
import pt.minhabiblioteca.net.SearchMode
import pt.minhabiblioteca.net.toBook

enum class SortMode(val label: String) {
    RECENT("Mais recentes"), TITLE("Título"), AUTHOR("Autor"), SERIES("Colecção")
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(app: Application) : AndroidViewModel(app) {

    private val dao = AppDatabase.get(app).bookDao()
    private val prefs = app.getSharedPreferences("definicoes", android.content.Context.MODE_PRIVATE)

    var googleKey by mutableStateOf(prefs.getString("google_key", "") ?: "")
        private set

    init {
        BookApi.googleApiKey = googleKey
    }

    fun updateGoogleKey(key: String) {
        googleKey = key.trim()
        BookApi.googleApiKey = googleKey
        prefs.edit().putString("google_key", googleKey).apply()
    }

    val query = MutableStateFlow("")
    val mode = MutableStateFlow(SearchMode.ALL)
    val sort = MutableStateFlow(SortMode.RECENT)

    val books: StateFlow<List<Book>> = combine(query, mode, sort) { q, m, s -> Triple(q, m, s) }
        .flatMapLatest { (q, m, s) ->
            dao.search("%${norm(q)}%", m.ordinal).map { sortList(it, s) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allBooks: StateFlow<List<Book>> = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val total: StateFlow<Int> = dao.count()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Livro em preparação (vindo da câmara/ISBN/pesquisa) antes de ser guardado. */
    var draft by mutableStateOf<Book?>(null)

    private fun sortList(list: List<Book>, s: SortMode): List<Book> = when (s) {
        SortMode.RECENT -> list
        SortMode.TITLE -> list.sortedBy { it.searchTitle }
        SortMode.AUTHOR -> list.sortedWith(compareBy({ it.searchAuthors.ifBlank { "￿" } }, { it.searchTitle }))
        SortMode.SERIES -> list.sortedWith(
            compareBy({ it.searchSeries.ifBlank { "￿" } }, { it.year }, { it.searchTitle })
        )
    }

    fun setSearch(q: String, m: SearchMode) {
        query.value = q
        mode.value = m
    }

    fun observe(id: Long): Flow<Book?> = dao.observe(id)
    suspend fun get(id: Long): Book? = dao.get(id)
    suspend fun findByIsbn(isbn: String): Book? = if (isbn.isBlank()) null else dao.byIsbn(isbn)

    /** Procura o ISBN online e prepara o rascunho. Devolve true se encontrou dados. */
    suspend fun prepareFromIsbn(isbn: String): Boolean {
        val info = BookApi.lookupIsbn(isbn)
        draft = info?.toBook() ?: Book(isbn = isbn)
        return info != null
    }

    suspend fun prepareFromResult(r: BookInfo) {
        draft = BookApi.enrich(r).toBook()
    }

    suspend fun searchOnline(q: String, m: SearchMode): List<BookInfo> = BookApi.search(q, m)

    /** Modo rápido da câmara: procura e guarda logo. */
    suspend fun quickAdd(isbn: String): String {
        dao.byIsbn(isbn)?.let { return "Já existe: ${it.title}" }
        val info = BookApi.lookupIsbn(isbn)
            ?: return "Sem dados online para $isbn — use o separador Capa ou ISBN"
        val b = info.toBook()
        val id = dao.insert(b)
        if (b.coverUrl.isBlank()) runCatching { fetchCover(b.copy(id = id), replace = false) }
        return "✓ Adicionado: ${info.title}"
    }

    fun save(book: Book) = viewModelScope.launch {
        var b = book.withSearchFields()
        if (b.id == 0L) b = b.copy(id = dao.insert(b)) else dao.update(b)
        draft = null
        if (b.coverUrl.isBlank()) fetchCover(b, replace = false)
    }

    /** Procura a capa online e guarda-a. Devolve true se encontrou. */
    suspend fun fetchCover(b: Book, replace: Boolean): Boolean {
        val url = BookApi.findCover(b.isbn, b.title, b.authors.splitList().firstOrNull() ?: "") ?: return false
        val current = dao.get(b.id) ?: return false
        if (replace || current.coverUrl.isBlank()) dao.update(current.copy(coverUrl = url))
        return true
    }

    /** Só procura (para o ecrã de edição, antes de guardar). */
    suspend fun findCoverFor(b: Book): String? =
        BookApi.findCover(b.isbn, b.title, b.authors.splitList().firstOrNull() ?: "")

    /** Estado da procura de capas em falta (null = parada). */
    var coverStatus by mutableStateOf<String?>(null)
        private set

    fun fillMissingCovers() {
        if (coverStatus != null) return
        viewModelScope.launch {
            val missing = dao.getAll().filter { it.coverUrl.isBlank() }
            var found = 0
            missing.forEachIndexed { i, b ->
                coverStatus = "A procurar capas… ${i + 1} de ${missing.size}"
                if (runCatching { fetchCover(b, replace = false) }.getOrDefault(false)) found++
                delay(300)
            }
            coverStatus = null
            coverResult = if (missing.isEmpty()) "Todos os livros já têm capa" else "$found de ${missing.size} capas encontradas"
        }
    }

    /** Mensagem final da procura de capas, para mostrar uma vez. */
    var coverResult by mutableStateOf<String?>(null)

    fun delete(book: Book) = viewModelScope.launch { dao.delete(book) }

    // ------------------------------------------------ Cópia de segurança

    suspend fun exportTo(cr: ContentResolver, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray()
            dao.getAll().forEach { arr.put(it.toJson()) }
            val json = JSONObject().put("app", "MinhaBiblioteca").put("version", 1).put("books", arr)
            cr.openOutputStream(uri)!!.use { it.write(json.toString(2).toByteArray()) }
        }.isSuccess
    }

    /** Devolve o nº de livros importados (ignora duplicados) ou -1 em caso de erro. */
    suspend fun importFrom(cr: ContentResolver, uri: Uri): Int = withContext(Dispatchers.IO) {
        runCatching {
            val text = cr.openInputStream(uri)!!.bufferedReader().use { it.readText() }
            val arr = JSONObject(text).getJSONArray("books")
            var n = 0
            for (i in 0 until arr.length()) {
                val b = bookFromJson(arr.getJSONObject(i))
                val exists = if (b.isbn.isNotBlank()) dao.byIsbn(b.isbn) != null else dao.byTitle(b.title) != null
                if (!exists && b.title.isNotBlank()) {
                    dao.insert(b.copy(id = 0))
                    n++
                }
            }
            n
        }.getOrDefault(-1)
    }
}
