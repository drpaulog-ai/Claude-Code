@file:OptIn(ExperimentalMaterial3Api::class)

package pt.minhabiblioteca.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pt.minhabiblioteca.LibraryViewModel
import pt.minhabiblioteca.data.Book
import pt.minhabiblioteca.data.Isbn
import pt.minhabiblioteca.net.BookInfo
import pt.minhabiblioteca.net.SearchMode

@Composable
fun AddScreen(vm: LibraryViewModel, onEdit: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var pendingQuery by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(topBar = { TopAppBar(title = { Text("Adicionar livro") }) }) { p ->
        Column(
            Modifier
                .padding(p)
                .fillMaxSize()
        ) {
            TabRow(selectedTabIndex = tab) {
                listOf("Código", "Capa", "ISBN", "Pesquisar").forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t, maxLines = 1) })
                }
            }
            when (tab) {
                0 -> ScanTab(vm, onEdit)
                1 -> CoverTab(onSearch = { q -> pendingQuery = q; tab = 3 })
                2 -> IsbnTab(vm, onEdit)
                else -> SearchTab(vm, onEdit, initialQuery = pendingQuery, onConsumed = { pendingQuery = null })
            }
        }
    }
}

@Composable
private fun CoverTab(onSearch: (String) -> Unit) {
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var message by remember { mutableStateOf("Fotografe a capa do livro: o texto (título, autor) é lido e pesquisado online.") }
    var shotKey by remember { mutableIntStateOf(0) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        if (lines.isEmpty()) {
            key(shotKey) {
                CoverReader(
                    onLines = { l ->
                        lines = l.take(12)
                        selected = l.take(3).toSet()
                        message = "Escolha as linhas que correspondem ao título e ao autor:"
                    },
                    onError = { message = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            }
            Text(message, modifier = Modifier.padding(top = 12.dp))
        } else {
            Text(message, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(lines) { line ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = if (line in selected) selected - line else selected + line }
                            .padding(vertical = 4.dp)
                    ) {
                        Checkbox(checked = line in selected, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(line)
                    }
                }
            }
            val query = lines.filter { it in selected }.joinToString(" ")
            Button(
                onClick = { onSearch(query) },
                enabled = query.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            ) { Text("Pesquisar \"${query.take(40)}\"") }
            OutlinedButton(
                onClick = { lines = emptyList(); shotKey++ },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Fotografar de novo") }
        }
    }
}

@Composable
private fun ScanTab(vm: LibraryViewModel, onEdit: () -> Unit) {
    val scope = rememberCoroutineScope()
    var quick by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Aponte a câmara ao código de barras na contracapa do livro.") }
    var scanKey by remember { mutableIntStateOf(0) }
    val log = remember { mutableStateListOf<String>() }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        key(scanKey) {
            BarcodeScanner(
                onIsbn = { isbn ->
                    scope.launch {
                        busy = true
                        status = "ISBN $isbn — a procurar…"
                        if (quick) {
                            val msg = vm.quickAdd(isbn)
                            log.add(0, msg)
                            status = msg
                            busy = false
                            delay(1500)
                            scanKey++
                        } else {
                            vm.prepareFromIsbn(isbn)
                            busy = false
                            onEdit()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
            Switch(checked = quick, onCheckedChange = { quick = it })
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Modo rápido", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Guarda cada livro automaticamente e continua a ler — ideal para catalogar uma estante inteira.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(status, modifier = Modifier.padding(vertical = 8.dp))
        LazyColumn {
            items(log) { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp)) }
        }
    }
}

@Composable
private fun IsbnTab(vm: LibraryViewModel, onEdit: () -> Unit) {
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun go() {
        val isbn = Isbn.to13(text)
        if (isbn == null) {
            error = "ISBN inválido (verifique os dígitos)"
            return
        }
        scope.launch {
            busy = true
            vm.prepareFromIsbn(isbn)
            busy = false
            onEdit()
        }
    }

    val err = error
    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it; error = null },
            label = { Text("ISBN (10 ou 13 dígitos)") },
            singleLine = true,
            isError = err != null,
            supportingText = if (err != null) {
                { Text(err) }
            } else null,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                capitalization = KeyboardCapitalization.Characters,
                imeAction = ImeAction.Search
            ),
            keyboardActions = KeyboardActions(onSearch = { go() }),
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = { go() }, enabled = !busy && text.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text("Procurar")
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        HorizontalDivider()
        OutlinedButton(onClick = { vm.draft = Book(); onEdit() }, modifier = Modifier.fillMaxWidth()) {
            Text("Adicionar manualmente")
        }
    }
}

@Composable
private fun SearchTab(
    vm: LibraryViewModel,
    onEdit: () -> Unit,
    initialQuery: String? = null,
    onConsumed: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var q by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(SearchMode.ALL) }
    var results by remember { mutableStateOf<List<BookInfo>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }

    fun doSearch() {
        if (q.isBlank()) return
        scope.launch {
            busy = true
            results = vm.searchOnline(q.trim(), mode)
            searched = true
            busy = false
        }
    }

    LaunchedEffect(initialQuery) {
        if (initialQuery != null) {
            q = initialQuery
            mode = SearchMode.ALL
            onConsumed()
            doSearch()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(12.dp))
        ModeChips(mode) { mode = it }
        OutlinedTextField(
            value = q,
            onValueChange = { q = it },
            label = { Text("Autor, título, colecção ou tema") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { doSearch() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )
        Button(
            onClick = { doSearch() },
            enabled = !busy && q.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp, 8.dp)
        ) { Text("Pesquisar online") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (searched && !busy && results.isEmpty()) {
            Text("Sem resultados. Tente outros termos ou adicione manualmente.", modifier = Modifier.padding(16.dp))
        }
        LazyColumn {
            items(results) { r ->
                ListItem(
                    modifier = Modifier.clickable(enabled = !busy) {
                        scope.launch {
                            busy = true
                            vm.prepareFromResult(r)
                            busy = false
                            onEdit()
                        }
                    },
                    leadingContent = { Cover(r.coverUrl, Modifier.size(44.dp, 66.dp)) },
                    headlineContent = { Text(r.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(
                            listOf(r.authors.joinToString(", "), r.year, r.source).filter { it.isNotBlank() }.joinToString(" · "),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
                HorizontalDivider()
            }
        }
    }
}
