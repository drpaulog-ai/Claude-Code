package pt.minhabiblioteca.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import pt.minhabiblioteca.LibraryViewModel
import pt.minhabiblioteca.net.SearchMode

@Composable
fun BibliotecaTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(primary = Color(0xFFD7B19D))
        else -> lightColorScheme(primary = Color(0xFF6D4C41), secondary = Color(0xFF8D6E63))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

private data class Dest(val route: String, val label: String, val icon: ImageVector)

private val topLevel = listOf(
    Dest("library", "Biblioteca", Icons.Filled.LocalLibrary),
    Dest("add", "Adicionar", Icons.Filled.Add),
    Dest("explore", "Explorar", Icons.Filled.Explore),
)

private fun NavHostController.goTop(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun App(vm: LibraryViewModel = viewModel()) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    // Leva o utilizador à biblioteca já filtrada (ex.: tocar num autor ou tema)
    val showFiltered: (String, SearchMode) -> Unit = { q, m ->
        vm.setSearch(q, m)
        nav.navigate("library") {
            popUpTo(nav.graph.findStartDestination().id) { inclusive = false }
            launchSingleTop = true
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (topLevel.any { it.route == route }) {
                NavigationBar {
                    topLevel.forEach { d ->
                        NavigationBarItem(
                            selected = route == d.route,
                            onClick = { nav.goTop(d.route) },
                            icon = { Icon(d.icon, contentDescription = null) },
                            label = { Text(d.label) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            nav,
            startDestination = "library",
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding)
        ) {
            composable("library") {
                LibraryScreen(vm, onOpen = { nav.navigate("detail/$it") }, onAdd = { nav.goTop("add") })
            }
            composable("add") {
                AddScreen(vm, onEdit = { nav.navigate("edit/0") })
            }
            composable("explore") {
                ExploreScreen(vm, onPick = showFiltered)
            }
            composable("detail/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                BookDetailScreen(
                    vm,
                    id = e.arguments?.getLong("id") ?: 0L,
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate("edit/$it") },
                    onFilter = showFiltered,
                )
            }
            composable("edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                BookEditScreen(vm, id = e.arguments?.getLong("id") ?: 0L, onDone = { nav.popBackStack() })
            }
        }
    }
}
