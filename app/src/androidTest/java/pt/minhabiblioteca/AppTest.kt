package pt.minhabiblioteca

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pt.minhabiblioteca.data.AppDatabase
import pt.minhabiblioteca.data.Book
import pt.minhabiblioteca.data.withSearchFields

/** Testa a migração da base de dados e tira capturas da estante e do ecrã do livro. */
@RunWith(AndroidJUnit4::class)
class AppTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val sb = StringBuilder()
    private fun out(m: String) {
        Log.i("FONTES", m)
        synchronized(sb) { sb.append(m).append(" ¶ ") }
    }

    private fun shot(name: String) {
        out("PASSO a capturar $name")
        rule.waitForIdle()
        Thread.sleep(1200)
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("screencap -p /data/local/tmp/$name.png")
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
        out("CAPTURA $name")
    }

    private val samples = listOf(
        Book(title = "O Palácio das Lágrimas", authors = "José Rodrigues dos Santos", isbn = "9789895874125", pageCount = 896, location = "Sala", read = false),
        Book(title = "Memorial do Convento", authors = "José Saramago", pageCount = 432, location = "Sala", read = true),
        Book(title = "Os Maias", authors = "Eça de Queirós", pageCount = 720, location = "Escritório", read = true),
        Book(title = "Ensaio sobre a Cegueira", authors = "José Saramago", pageCount = 310, location = "Sala", loanedTo = "Ana", loanedAt = System.currentTimeMillis()),
        Book(title = "A Fórmula de Deus", authors = "José Rodrigues dos Santos", pageCount = 560, location = "Escritório"),
        Book(title = "Mensagem", authors = "Fernando Pessoa", pageCount = 112, location = "Quarto", read = true),
        Book(title = "O Codex 632", authors = "José Rodrigues dos Santos", pageCount = 544),
        Book(title = "Livro do Desassossego", authors = "Fernando Pessoa", pageCount = 520, location = "Quarto"),
        Book(title = "Para Sempre", authors = "Vergílio Ferreira", pageCount = 300, location = "Escritório"),
        Book(title = "A Cidade e as Serras", authors = "Eça de Queirós", pageCount = 280),
        Book(title = "Sinais de Fogo", authors = "Jorge de Sena", pageCount = 640, location = "Sala"),
        Book(title = "Aparição", authors = "Vergílio Ferreira", pageCount = 250, read = true),
        Book(title = "O Ano da Morte de Ricardo Reis", authors = "José Saramago", pageCount = 416),
        Book(title = "Os Lusíadas", authors = "Luís de Camões", pageCount = 480, location = "Sala"),
    )

    @Test
    fun estanteEEmprestimo() {
        pt.minhabiblioteca.ui.ShelfHaptics.enabled = false
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = AppDatabase.get(ctx).bookDao()
        runBlocking {
            val before = dao.getAll()
            out("MIGRACAO OK: ${before.size} livros vindos da versão anterior: ${before.map { it.title + " (loc='" + it.location + "', ordem=" + it.shelfOrder + ")" }}")
            if (before.none { it.title == "Os Maias" }) samples.forEachIndexed { i, b -> dao.insert(b.copy(shelfOrder = 100.0 + i).withSearchFields()) }
        }
        out("PASSO estante visivel")
        shot("1-estante")
        out("PASSO antes do longClick")

        // Mudar "Os Maias" para antes de "O Palácio das Lágrimas"
        rule.onNodeWithContentDescription("Lombada: Os Maias").performTouchInput { longClick() }
        out("PASSO depois do longClick")
        shot("2-a-mudar")
        rule.onNodeWithContentDescription("Lombada: O Palácio das Lágrimas").performClick()
        shot("3-depois-de-mudar")
        val ordem = runBlocking { dao.getAll().sortedWith(compareBy({ it.shelfOrder }, { it.id })).map { it.title } }
        out("ORDEM: $ordem")
        out("MAIAS ANTES DO PALACIO: ${ordem.indexOf("Os Maias") == ordem.indexOf("O Palácio das Lágrimas") - 1}")

        rule.onNodeWithContentDescription("Lombada: O Palácio das Lágrimas").performClick()
        shot("4-livro")

        // Capturas para a ficha da loja
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onNodeWithText("Explorar").performClick()
        shot("5-explorar")
        rule.onNodeWithText("Biblioteca").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Ver em lista").performClick()
        shot("6-lista")
        rule.onNodeWithContentDescription("Ver estante").performClick()
        rule.waitForIdle()

        throw AssertionError("DIAGNOSTICO ¶ $sb")
    }
}
