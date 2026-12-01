package pt.minhabiblioteca

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import pt.minhabiblioteca.net.BookApi
import pt.minhabiblioteca.net.SearchMode

/** Diagnóstico das fontes online, a correr num Android real/emulado. */
@RunWith(AndroidJUnit4::class)
class SourcesTest {
    private val sb = StringBuilder()
    private fun out(m: String) {
        Log.i("FONTES", m)
        synchronized(sb) { sb.append(m).append(" ¶ ") }
    }

    @Test
    fun palacioDasLagrimas(): Unit = runBlocking {
        BookApi.debugLog = { out(it) }
        out("=== lookupIsbn")
        val info = BookApi.lookupIsbn("9789895874125")
        out("RESULTADO lookup: titulo='${info?.title}' autores=${info?.authors} capa='${info?.coverUrl}' fontes='${info?.source}'")
        out("=== findCover")
        val cover = BookApi.findCover("9789895874125", "O palácio das lágrimas", "José Rodrigues dos Santos")
        out("RESULTADO capa='$cover'")
        out("=== search")
        val s = BookApi.search("palácio das lágrimas", SearchMode.ALL)
        out("RESULTADO pesquisa: ${s.size} resultados; primeiros=${s.take(3).map { it.title + " [" + it.source + "] " + it.coverUrl }}")
        // Falha de propósito para o registo aparecer no relatório do teste
        throw AssertionError("DIAGNOSTICO ¶ $sb")
    }
}
