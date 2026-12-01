@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package pt.minhabiblioteca.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pt.minhabiblioteca.LibraryViewModel
import pt.minhabiblioteca.data.splitList
import pt.minhabiblioteca.net.SearchMode

@Composable
fun BookDetailScreen(
    vm: LibraryViewModel,
    id: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onFilter: (String, SearchMode) -> Unit,
) {
    val flow = remember(id) { vm.observe(id) }
    val book by flow.collectAsStateWithLifecycle(initialValue = null)
    var confirmDelete by remember { mutableStateOf(false) }
    var coverBusy by remember { mutableStateOf(false) }
    var coverMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Livro") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                },
                actions = {
                    IconButton(onClick = { onEdit(id) }) { Icon(Icons.Filled.Edit, "Editar") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Apagar") }
                }
            )
        }
    ) { p ->
        val b = book ?: return@Scaffold
        Column(
            Modifier
                .padding(p)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Cover(b.coverUrl, Modifier.size(110.dp, 165.dp))
                    if (coverBusy) {
                        CircularProgressIndicator(Modifier.padding(top = 8.dp).size(24.dp))
                    } else {
                        TextButton(onClick = {
                            coverBusy = true
                            coverMsg = null
                            scope.launch {
                                val ok = vm.fetchCover(b, replace = true)
                                coverBusy = false
                                if (!ok) coverMsg = "Capa não encontrada"
                            }
                        }) { Text(if (b.coverUrl.isBlank()) "Procurar capa" else "Atualizar capa") }
                    }
                    coverMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                Spacer(Modifier.width(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(b.title, style = MaterialTheme.typography.headlineSmall)
                    if (b.subtitle.isNotBlank()) Text(b.subtitle, style = MaterialTheme.typography.titleSmall)
                    b.authors.splitList().forEach { a ->
                        Text(
                            a,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { onFilter(a, SearchMode.AUTHOR) }
                        )
                    }
                    if (b.series.isNotBlank()) {
                        Text(
                            "Colecção: ${b.series}",
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { onFilter(b.series, SearchMode.SERIES) }
                        )
                    }
                    val pub = listOf(b.publisher, b.year).filter { it.isNotBlank() }.joinToString(", ")
                    if (pub.isNotBlank()) Text(pub, style = MaterialTheme.typography.bodySmall)
                    b.pageCount?.let { Text("$it páginas", style = MaterialTheme.typography.bodySmall) }
                    if (b.isbn.isNotBlank()) Text("ISBN ${b.isbn}", style = MaterialTheme.typography.bodySmall)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                Switch(checked = b.read, onCheckedChange = { vm.save(b.copy(read = it)) })
                Spacer(Modifier.width(8.dp))
                Text("Já li")
            }

            val subjects = b.subjects.splitList()
            if (subjects.isNotEmpty()) {
                Section("Temas")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    subjects.forEach { s ->
                        AssistChip(onClick = { onFilter(s, SearchMode.SUBJECT) }, label = { Text(s) })
                    }
                }
            }
            if (b.location.isNotBlank()) {
                Section("Localização")
                Text(b.location)
            }
            if (b.notes.isNotBlank()) {
                Section("Notas")
                Text(b.notes)
            }
            if (b.description.isNotBlank()) {
                Section("Descrição")
                Text(b.description, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Apagar livro?") },
            text = { Text("\"${book?.title ?: ""}\" será removido da biblioteca.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    book?.let { vm.delete(it) }
                    onBack()
                }) { Text("Apagar") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)
    )
}
