@file:OptIn(ExperimentalMaterial3Api::class)

package pt.minhabiblioteca.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import pt.minhabiblioteca.LibraryViewModel
import pt.minhabiblioteca.data.Book

@Composable
fun BookEditScreen(vm: LibraryViewModel, id: Long, onDone: () -> Unit) {
    var loaded by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf(Book()) }
    var duplicate by remember { mutableStateOf<Book?>(null) }
    var coverBusy by remember { mutableStateOf(false) }
    var coverMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val isNew = id == 0L

    LaunchedEffect(id) {
        form = if (isNew) vm.draft ?: Book() else vm.get(id) ?: Book()
        if (isNew) duplicate = vm.findByIsbn(form.isbn)
        loaded = true
    }

    fun save() {
        vm.save(form)
        onDone()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "Novo livro" else "Editar livro") },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                },
                actions = {
                    TextButton(onClick = { save() }, enabled = form.title.isNotBlank()) { Text("Guardar") }
                }
            )
        }
    ) { p ->
        if (!loaded) return@Scaffold
        Column(
            Modifier
                .padding(p)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            duplicate?.let {
                Notice("Este livro já está na sua biblioteca: «${it.title}». Se guardar, fica duplicado.", error = true)
            }
            if (isNew && form.title.isBlank() && form.isbn.isNotBlank()) {
                Notice("Este ISBN não foi encontrado na PORBASE, Wook, Google Books nem Open Library (ou não houve ligação à internet). Preencha os campos ou volte atrás e use o separador Capa.")
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(form.coverUrl, Modifier.size(80.dp, 120.dp))
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(form.title.ifBlank { "Sem título" }, style = MaterialTheme.typography.titleMedium)
                    Text(form.authors, style = MaterialTheme.typography.bodyMedium)
                    if (coverBusy) {
                        CircularProgressIndicator(Modifier.padding(top = 8.dp).size(24.dp))
                    } else {
                        TextButton(
                            enabled = form.title.isNotBlank() || form.isbn.isNotBlank(),
                            onClick = {
                                coverBusy = true
                                coverMsg = null
                                scope.launch {
                                    val url = vm.findCoverFor(form)
                                    coverBusy = false
                                    if (url != null) form = form.copy(coverUrl = url) else coverMsg = "Capa não encontrada"
                                }
                            }
                        ) { Text(if (form.coverUrl.isBlank()) "Procurar capa online" else "Procurar outra capa") }
                    }
                    coverMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (form.coverUrl.isBlank() && !coverBusy && coverMsg == null) {
                        Text("Se ficar sem capa, é procurada automaticamente ao guardar.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            Field("Título *", form.title) { form = form.copy(title = it) }
            Field("Subtítulo", form.subtitle) { form = form.copy(subtitle = it) }
            Field("Autores (separados por ;)", form.authors) { form = form.copy(authors = it) }
            Field("Colecção / série", form.series) { form = form.copy(series = it) }
            Field("Temas (separados por ;)", form.subjects, singleLine = false) { form = form.copy(subjects = it) }
            Field("Editora", form.publisher) { form = form.copy(publisher = it) }
            Field("Ano", form.year, keyboardType = KeyboardType.Number) { form = form.copy(year = it) }
            Field("ISBN", form.isbn, keyboardType = KeyboardType.Ascii) { form = form.copy(isbn = it.trim()) }
            Field("Páginas", form.pageCount?.toString() ?: "", keyboardType = KeyboardType.Number) {
                form = form.copy(pageCount = it.filter(Char::isDigit).toIntOrNull())
            }
            Field("Idioma", form.language) { form = form.copy(language = it) }
            Field("Localização (estante, divisão…)", form.location) { form = form.copy(location = it) }
            Field("Emprestado a (vazio = está consigo)", form.loanedTo) {
                form = form.copy(
                    loanedTo = it,
                    loanedAt = if (it.isBlank()) null else form.loanedAt ?: System.currentTimeMillis()
                )
            }
            Field("Notas pessoais", form.notes, singleLine = false) { form = form.copy(notes = it) }
            Field("Descrição", form.description, singleLine = false) { form = form.copy(description = it) }
            Field("Endereço da capa (URL)", form.coverUrl, keyboardType = KeyboardType.Uri) { form = form.copy(coverUrl = it.trim()) }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                Switch(checked = form.read, onCheckedChange = { form = form.copy(read = it) })
                Spacer(Modifier.width(8.dp))
                Text("Já li")
            }
            Button(
                onClick = { save() },
                enabled = form.title.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Guardar na biblioteca") }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun Notice(text: String, error: Boolean = false) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Text(text, modifier = Modifier.padding(12.dp))
    }
}
