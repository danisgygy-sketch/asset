package app.muse.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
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
    // the app may be closed or killed once it is off screen: get the last saves onto disk first
    override fun onStop() { super.onStop(); museApp.projects.flush() }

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

/** Neutral by design: black and greys in dark mode, white and greys in light mode, so the artwork carries the colour. */
private val DarkNeutral = darkColorScheme(
    primary = Color(0xFFF5F5F5), onPrimary = Color(0xFF0A0A0A), primaryContainer = Color(0xFF2B2B2B), onPrimaryContainer = Color(0xFFF5F5F5),
    secondary = Color(0xFFD4D4D4), onSecondary = Color(0xFF0A0A0A), secondaryContainer = Color(0xFF333333), onSecondaryContainer = Color(0xFFF5F5F5),
    tertiary = Color(0xFFE5E5E5), onTertiary = Color(0xFF0A0A0A),
    background = Color(0xFF0A0A0A), onBackground = Color(0xFFF2F2F2), surface = Color(0xFF0A0A0A), onSurface = Color(0xFFF2F2F2),
    surfaceVariant = Color(0xFF242424), onSurfaceVariant = Color(0xFFA3A3A3), outline = Color(0xFF5C5C5C), outlineVariant = Color(0xFF2E2E2E),
    surfaceContainerLowest = Color(0xFF000000), surfaceContainerLow = Color(0xFF111111), surfaceContainer = Color(0xFF161616),
    surfaceContainerHigh = Color(0xFF1C1C1C), surfaceContainerHighest = Color(0xFF242424), surfaceBright = Color(0xFF2A2A2A), surfaceDim = Color(0xFF0A0A0A),
    inverseSurface = Color(0xFFF2F2F2), inverseOnSurface = Color(0xFF111111), inversePrimary = Color(0xFF0A0A0A),
)
private val LightNeutral = lightColorScheme(
    primary = Color(0xFF0A0A0A), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFFE8E8E8), onPrimaryContainer = Color(0xFF0A0A0A),
    secondary = Color(0xFF2B2B2B), onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFE3E3E3), onSecondaryContainer = Color(0xFF0A0A0A),
    tertiary = Color(0xFF3D3D3D), onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFFFFFF), onBackground = Color(0xFF0A0A0A), surface = Color(0xFFFFFFFF), onSurface = Color(0xFF0A0A0A),
    surfaceVariant = Color(0xFFEDEDED), onSurfaceVariant = Color(0xFF5C5C5C), outline = Color(0xFF8A8A8A), outlineVariant = Color(0xFFDADADA),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF7F7F7), surfaceContainer = Color(0xFFF2F2F2),
    surfaceContainerHigh = Color(0xFFEBEBEB), surfaceContainerHighest = Color(0xFFE3E3E3), surfaceBright = Color(0xFFFFFFFF), surfaceDim = Color(0xFFDDDDDD),
    inverseSurface = Color(0xFF1C1C1C), inverseOnSurface = Color(0xFFF2F2F2), inversePrimary = Color(0xFFF5F5F5),
)

@Composable
fun MuseTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkNeutral else LightNeutral, content = content)
}
