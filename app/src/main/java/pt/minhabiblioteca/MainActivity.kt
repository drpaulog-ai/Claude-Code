package pt.minhabiblioteca

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import pt.minhabiblioteca.ui.App
import pt.minhabiblioteca.ui.BibliotecaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            BibliotecaTheme {
                App()
            }
        }
    }
}
