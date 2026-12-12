package app.muse.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.muse.app.ui.AgentScreen
import app.muse.app.ui.DrawingScreen
import app.muse.app.ui.HomeScreen
import app.muse.app.ui.StudioScreen
import app.muse.app.ui.VideoScreen

sealed interface Screen {
    data object Home : Screen
    data object Agent : Screen
    data class Drawing(val id: String) : Screen
    data class Studio(val id: String) : Screen
    data class Video(val id: String) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MuseTheme {
                var screen by remember { mutableStateOf<Screen>(Screen.Home) }
                BackHandler(screen != Screen.Home) { screen = Screen.Home }
                val home = { screen = Screen.Home }
                when (val s = screen) {
                    Screen.Home -> HomeScreen(open = { screen = it })
                    Screen.Agent -> AgentScreen(back = home)
                    is Screen.Drawing -> DrawingScreen(s.id, back = home)
                    is Screen.Studio -> StudioScreen(s.id, back = home)
                    is Screen.Video -> VideoScreen(s.id, back = home)
                }
            }
        }
    }
}

@Composable
fun MuseTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(primary = Color(0xFF9DB7FF))
        else -> lightColorScheme(primary = Color(0xFF3557C7))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
