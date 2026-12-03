@file:OptIn(ExperimentalMaterial3Api::class)

package pt.minhabiblioteca.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import pt.minhabiblioteca.data.Book
import pt.minhabiblioteca.net.SearchMode

@Composable
fun Cover(url: String, modifier: Modifier = Modifier) {
    val m = modifier.clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
    if (url.isBlank()) {
        Box(m, contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Book, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        AsyncImage(model = url, contentDescription = "Capa", modifier = m, contentScale = ContentScale.Crop)
    }
}

@Composable
fun ModeChips(
    selected: SearchMode,
    extra: @Composable RowScope.() -> Unit = {},
    onSelect: (SearchMode) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SearchMode.entries.forEach { m ->
            FilterChip(selected = m == selected, onClick = { onSelect(m) }, label = { Text(m.label) })
        }
        extra()
    }
}

@Composable
fun BookRow(b: Book, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Cover(b.coverUrl, Modifier.size(48.dp, 72.dp)) },
        headlineContent = {
            Text(b.title.ifBlank { "(sem título)" }, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Column {
                if (b.authors.isNotBlank()) Text(b.authors, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val extra = listOf(b.series, b.year).filter { it.isNotBlank() }.joinToString(" · ")
                if (extra.isNotBlank()) {
                    Text(extra, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (b.loanedTo.isNotBlank()) {
                    Text(
                        "Emprestado a ${b.loanedTo}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        },
        trailingContent = if (b.read) {
            { Icon(Icons.Filled.CheckCircle, contentDescription = "Lido", tint = MaterialTheme.colorScheme.primary) }
        } else null
    )
}

@Composable
fun Field(
    label: String,
    value: String,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    )
}
