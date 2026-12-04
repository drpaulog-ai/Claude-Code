@file:OptIn(ExperimentalMaterial3Api::class)

package pt.minhabiblioteca.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pt.minhabiblioteca.LibraryViewModel
import pt.minhabiblioteca.data.Book
import pt.minhabiblioteca.data.norm
import pt.minhabiblioteca.data.splitList
import pt.minhabiblioteca.net.SearchMode

private data class Group(val name: String, val count: Int)

@Composable
fun ExploreScreen(vm: LibraryViewModel, onPick: (String, SearchMode) -> Unit) {
    val all by vm.allBooks.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf("") }

    val tabs = listOf(
        Triple("Autores", SearchMode.AUTHOR) { b: Book -> b.authors },
        Triple("Temas", SearchMode.SUBJECT) { b: Book -> b.subjects },
        Triple("Colecções", SearchMode.SERIES) { b: Book -> b.series },
        Triple("Locais", SearchMode.ALL) { b: Book -> b.location },
        Triple("Emprestados", SearchMode.ALL) { b: Book -> b.loanedTo },
    )
    val (_, mode, selector) = tabs[tab]

    val groups = remember(all, tab) {
        all.flatMap { selector(it).splitList() }
            .groupBy { norm(it) }
            .map { (_, names) -> Group(names.first(), names.size) }
            .sortedWith(compareByDescending<Group> { it.count }.thenBy { norm(it.name) })
    }
    val shown = remember(groups, filter) {
        val f = norm(filter)
        if (f.isBlank()) groups else groups.filter { norm(it.name).contains(f) }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Explorar") }) }) { p ->
        Column(
            Modifier
                .padding(p)
                .fillMaxSize()
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp, 0.dp, 16.dp, 8.dp)
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    Stat("${all.size}", "livros")
                    Stat("${all.count { it.read }}", "lidos")
                    Stat("${all.flatMap { it.authors.splitList() }.map { norm(it) }.distinct().size}", "autores")
                    Stat("${all.count { it.loanedTo.isNotBlank() }}", "emprestados")
                }
            }
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                tabs.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t.first) }) }
            }
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                placeholder = { Text("Filtrar…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp, 8.dp)
            )
            if (shown.isEmpty()) {
                Text("Nada para mostrar ainda.", modifier = Modifier.padding(16.dp))
            }
            LazyColumn {
                items(shown, key = { it.name }) { g ->
                    ListItem(
                        modifier = Modifier.clickable { onPick(g.name, mode) },
                        leadingContent = if (tab == 0) {
                            {
                                Box(
                                    Modifier
                                        .size(14.dp, 28.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(colorForKey(g.name))
                                )
                            }
                        } else null,
                        headlineContent = { Text(g.name) },
                        trailingContent = { Text("${g.count}", style = MaterialTheme.typography.labelLarge) }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}
