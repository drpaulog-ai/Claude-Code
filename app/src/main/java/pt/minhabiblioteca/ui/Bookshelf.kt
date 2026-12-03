package pt.minhabiblioteca.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pt.minhabiblioteca.data.Book
import pt.minhabiblioteca.data.norm

// Cores de lombadas de livros (tons de encadernação)
private val spineColors = listOf(
    Color(0xFF7B2D26), Color(0xFF1F4E5F), Color(0xFF2E4A2E), Color(0xFF3B3355),
    Color(0xFF8A5A19), Color(0xFF2B2B2B), Color(0xFF5C3A21), Color(0xFF1E3A6E),
    Color(0xFF6B6B3A), Color(0xFFA23E48), Color(0xFF345E5A), Color(0xFFC08A3E),
    Color(0xFFE6DCC3), Color(0xFF8C2F39), Color(0xFF4F6D7A),
)
private val gold = Color(0xFFD4AF37)
private val woodDark = Color(0xFF3B2618)
private val woodBack = Color(0xFF5A3D2B)

private fun spineColor(b: Book): Color = spineColors[Math.floorMod((b.title + b.authors).hashCode(), spineColors.size)]

/** Largura proporcional ao número de páginas. */
private fun spineWidth(b: Book): Dp = (b.pageCount?.let { 18 + it / 28 } ?: 26).coerceIn(18, 46).dp

/** Alturas ligeiramente diferentes, como numa estante real. */
private fun spineHeight(b: Book): Dp = (128 + Math.floorMod((b.isbn + b.title).hashCode() / 7, 6) * 7).dp

/** Mede o texto deitado e roda-o para ficar ao alto na lombada. */
private fun Modifier.verticalText(): Modifier = this
    .layout { measurable, constraints ->
        val p = measurable.measure(Constraints(maxWidth = constraints.maxHeight, maxHeight = constraints.maxWidth))
        layout(p.height, p.width) {
            p.place(x = -(p.width - p.height) / 2, y = (p.width - p.height) / 2)
        }
    }
    .rotate(-90f)

/** Distribui as lombadas por prateleiras conforme a largura do ecrã. */
private fun pack(books: List<Book>, available: Dp, gap: Dp): List<List<Book>> {
    val rows = mutableListOf<List<Book>>()
    var current = mutableListOf<Book>()
    var used = 0.dp
    for (b in books) {
        val w = spineWidth(b)
        if (current.isNotEmpty() && used + gap + w > available) {
            rows += current
            current = mutableListOf()
            used = 0.dp
        }
        used += if (current.isEmpty()) w else gap + w
        current += b
    }
    if (current.isNotEmpty()) rows += current
    return rows
}

@Composable
fun Bookshelf(
    books: List<Book>,
    groupByLocation: Boolean,
    onOpen: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(woodDark)
    ) {
        val available = maxWidth - 24.dp
        val sections = remember(books, groupByLocation) {
            if (!groupByLocation) {
                listOf<Pair<String?, List<Book>>>(null to books)
            } else {
                books.groupBy { it.location.trim() }
                    .toList()
                    .sortedWith(compareBy({ it.first.isBlank() }, { norm(it.first) }))
                    .map { (loc, list) -> loc.ifBlank { "Sem localização" } to list }
            }
        }
        val shelves = remember(sections, available) {
            sections.map { (label, list) -> label to pack(list, available, 2.dp) }
        }

        LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp)) {
            item(key = "legenda") {
                Text(
                    "Toque numa lombada para abrir o livro  ·  fita vermelha = lido  ·  esbatido = emprestado",
                    color = Color(0xFFE8D9C0),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            shelves.forEach { (label, rows) ->
                if (label != null) {
                    item(key = "h-$label") { ShelfLabel(label, rows.sumOf { it.size }) }
                }
                items(rows.size, key = { i -> "r-${label ?: "todos"}-$i" }) { i ->
                    ShelfRow(rows[i], onOpen)
                }
            }
        }
    }
}

@Composable
private fun ShelfLabel(label: String, count: Int) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        // Plaquinha de latão com o nome da localização
        Text(
            "$label  ($count)",
            color = Color(0xFF2B1A0E),
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Serif,
            fontSize = 14.sp,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFF1D27A), Color(0xFFC9A440))))
                .padding(horizontal = 14.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ShelfRow(row: List<Book>, onOpen: (Long) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        // Fundo do nicho da estante
        Row(
            Modifier
                .fillMaxWidth()
                .height(178.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFF24170E), woodBack)))
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            row.forEach { b -> Spine(b) { onOpen(b.id) } }
        }
        // Prateleira de madeira
        Box(
            Modifier
                .fillMaxWidth()
                .height(14.dp)
                .background(Brush.verticalGradient(listOf(Color(0xFFB98656), Color(0xFF8A5A33), Color(0xFF55351E))))
        )
        // Sombra por baixo da prateleira
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .background(Brush.verticalGradient(listOf(Color(0xAA000000), Color.Transparent)))
        )
    }
}

@Composable
private fun Spine(b: Book, onClick: () -> Unit) {
    val base = spineColor(b)
    val dark = lerp(base, Color.Black, 0.38f)
    val light = lerp(base, Color.White, 0.14f)
    val textColor = if (base.luminance() > 0.45f) Color(0xFF1E1A16) else Color(0xFFF6ECD8)
    val width = spineWidth(b)
    val loaned = b.loanedTo.isNotBlank()

    Box(
        Modifier
            .width(width)
            .height(spineHeight(b))
            .alpha(if (loaned) 0.4f else 1f)
            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp, bottomStart = 1.dp, bottomEnd = 1.dp))
            .background(Brush.horizontalGradient(listOf(dark, light, base, base, dark)))
            .semantics { contentDescription = "Lombada: ${b.title}" }
            .clickable(onClick = onClick)
    ) {
        // Filetes dourados
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 9.dp)
                .fillMaxWidth()
                .height(2.dp)
                .background(gold.copy(alpha = 0.8f))
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 9.dp)
                .fillMaxWidth()
                .height(2.dp)
                .background(gold.copy(alpha = 0.8f))
        )
        Text(
            b.title.ifBlank { "Sem título" },
            color = textColor,
            fontSize = if (width >= 30.dp) 12.sp else 10.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.Center)
                .verticalText()
                .padding(horizontal = 16.dp)
        )
        // Marcador de "lido"
        if (b.read) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 3.dp)
                    .width(5.dp)
                    .height(18.dp)
                    .background(Color(0xFFD32F2F))
            )
        }
    }
}
