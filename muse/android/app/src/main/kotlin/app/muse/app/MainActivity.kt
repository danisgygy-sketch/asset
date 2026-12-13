package app.muse.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
                // the brand screen on a cold start, then straight to Home (a rotation does not show it again)
                var intro by rememberSaveable { mutableStateOf(true) }
                if (intro) { SplashScreen { intro = false }; return@MuseTheme }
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
