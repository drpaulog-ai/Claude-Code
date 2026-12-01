package pt.minhabiblioteca

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import pt.minhabiblioteca.net.BookApi
import pt.minhabiblioteca.net.SearchMode

/** Diagnóstico das fontes online, a correr num Android emulado. */
@RunWith(AndroidJUnit4::class)
class SourcesTest {
    private val sb = StringBuilder()
    private fun out(m: String) {
        Log.i("FONTES", m)
        synchronized(sb) { sb.append(m).append(" ¶ ") }
    }

    @Test
    fun palacioDasLagrimas(): Unit = runBlocking {
        BookApi.debugLog = { if (!it.startsWith("GET https://openlibrary") && !it.contains("googleapis")) out(it) }
        val info = BookApi.lookupIsbn("9789895874125")
        out("RESULTADO lookup: titulo='${info?.title}' autores=${info?.authors} paginas=${info?.pageCount} temas=${info?.subjects} capa='${info?.coverUrl}' fontes='${info?.source}'")
        val cover = BookApi.findCover("", "O palácio das lágrimas", "José Rodrigues dos Santos")
        out("RESULTADO capa-por-titulo='$cover'")
        val s = BookApi.search("palácio das lágrimas", SearchMode.ALL)
        out("RESULTADO pesquisa: ${s.size}; primeiros=${s.take(3).map { it.title + " / " + it.authors + " [" + it.source + "] " + it.coverUrl }}")
        val e = s.firstOrNull { it.source == "Wook" || it.source == "Bertrand" }?.let { BookApi.enrich(it) }
        out("RESULTADO enrich loja: isbn=${e?.isbn} titulo='${e?.title}' capa='${e?.coverUrl}'")
        throw AssertionError("DIAGNOSTICO ¶ $sb")
    }
}
