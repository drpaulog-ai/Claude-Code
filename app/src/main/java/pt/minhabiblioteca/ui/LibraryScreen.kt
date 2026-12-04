@file:OptIn(ExperimentalMaterial3Api::class)

package pt.minhabiblioteca.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pt.minhabiblioteca.LibraryViewModel
import pt.minhabiblioteca.SortMode
import pt.minhabiblioteca.SpineColorMode
import pt.minhabiblioteca.data.Book
import pt.minhabiblioteca.ViewMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryScreen(vm: LibraryViewModel, onOpen: (Long) -> Unit, onAdd: () -> Unit) {
    val books by vm.books.collectAsStateWithLifecycle()
    val total by vm.total.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val mode by vm.mode.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val loanedOnly by vm.loanedOnly.collectAsStateWithLifecycle()

    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var menu by remember { mutableStateOf(false) }
    var keyDialog by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Book?>(null) }

    val coverResult = vm.coverResult
    LaunchedEffect(coverResult) {
        if (coverResult != null) {
            snackbar.showSnackbar(coverResult)
            vm.coverResult = null
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = vm.exportTo(ctx.contentResolver, uri)
            snackbar.showSnackbar(if (ok) "Cópia de segurança exportada" else "Erro ao exportar")
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val n = vm.importFrom(ctx.contentResolver, uri)
            snackbar.showSnackbar(if (n >= 0) "$n livros importados" else "Ficheiro inválido")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Biblioteca Pessoal") },
                actions = {
                    IconButton(onClick = { vm.toggleView() }) {
                        if (vm.viewMode == ViewMode.SHELF) Icon(Icons.Filled.ViewList, "Ver em lista")
                        else Icon(Icons.Filled.GridView, "Ver estante")
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Menu") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            SortMode.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text("Ordenar: ${s.label}") },
                                    onClick = { vm.updateSort(s); menu = false },
                                    leadingIcon = if (s == sort) {
                                        { Icon(Icons.Filled.Check, null) }
                                    } else null
                                )
                            }
                            HorizontalDivider()
                            SpineColorMode.entries.forEach { c ->
                                DropdownMenuItem(
                                    text = { Text("Cor das lombadas: ${c.label}") },
                                    onClick = { vm.updateSpineColorMode(c); menu = false },
                                    leadingIcon = if (c == vm.spineColorMode) {
                                        { Icon(Icons.Filled.Check, null) }
                                    } else null
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Estante agrupada por localização") },
                                onClick = { vm.toggleGroupByLocation(); menu = false },
                                leadingIcon = if (vm.groupByLocation) {
                                    { Icon(Icons.Filled.Check, null) }
                                } else null
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Exportar cópia de segurança") },
                                onClick = {
                                    menu = false
                                    val d = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
                                    exportLauncher.launch("biblioteca-$d.json")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Procurar capas em falta") },
                                onClick = { menu = false; vm.fillMissingCovers() }
                            )
                            DropdownMenuItem(
                                text = { Text("Chave Google Books (opcional)") },
                                onClick = { menu = false; keyDialog = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Importar cópia de segurança") },
                                onClick = {
                                    menu = false
                                    importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                                }
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) { Icon(Icons.Filled.Add, "Adicionar livro") }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { p ->
        Column(
            Modifier
                .padding(p)
                .fillMaxSize()
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { vm.query.value = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                placeholder = { Text("Pesquisar autor, título, tema, colecção…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = if (query.isNotEmpty()) {
                    { IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Filled.Clear, "Limpar") } }
                } else null,
                singleLine = true
            )
            ModeChips(
                mode,
                extra = {
                    FilterChip(
                        selected = loanedOnly,
                        onClick = { vm.loanedOnly.value = !loanedOnly },
                        label = { Text("Emprestados") }
                    )
                }
            ) { vm.mode.value = it }
            vm.coverStatus?.let { status ->
                LinearProgressIndicator(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
                Text(status, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp))
            }
            Text(
                if (query.isBlank()) "$total livros" else "${books.size} de $total livros",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            if (total == 0) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("A sua biblioteca está vazia", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Toque em + para adicionar livros com a câmara, pelo ISBN ou pesquisando o autor ou título.",
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            } else if (vm.viewMode == ViewMode.SHELF) {
                Bookshelf(
                    books = books,
                    groupByLocation = vm.groupByLocation,
                    colorMode = vm.spineColorMode,
                    moving = moving,
                    onOpen = onOpen,
                    onStartMove = { b ->
                        if (sort != SortMode.MANUAL) {
                            vm.updateSort(SortMode.MANUAL)
                            scope.launch { snackbar.showSnackbar("A estante passou a usar a sua arrumação") }
                        }
                        moving = b
                    },
                    onMoveBefore = { target, location ->
                        moving?.let { vm.moveBook(it, target, location) }
                        moving = null
                    },
                    onMoveToEnd = { location ->
                        moving?.let { vm.moveBook(it, null, location) }
                        moving = null
                    },
                    onCancelMove = { moving = null },
                )
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                    items(books, key = { it.id }) { b ->
                        BookRow(b) { onOpen(b.id) }
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (keyDialog) {
        var key by remember { mutableStateOf(vm.googleKey) }
        AlertDialog(
            onDismissRequest = { keyDialog = false },
            title = { Text("Chave Google Books") },
            text = {
                Column {
                    Text(
                        "Opcional. Sem chave, a Google Books usa uma quota partilhada que esgota com frequência. " +
                            "As fontes portuguesas (PORBASE, Wook, Bertrand) funcionam sem chave.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it },
                        label = { Text("Chave da API") },
                        singleLine = true,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = { TextButton(onClick = { vm.updateGoogleKey(key); keyDialog = false }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { keyDialog = false }) { Text("Cancelar") } }
        )
    }
}
