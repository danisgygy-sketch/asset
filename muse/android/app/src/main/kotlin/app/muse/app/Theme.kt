package app.muse.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Muse's colours: soft lavender in light mode, a deep ink with a lavender accent in dark mode (the editors use dark). */
val MuseViolet = Color(0xFF7466F0)
val MuseVioletLight = Color(0xFF9C91FA)

private val Dark = darkColorScheme(
    primary = Color(0xFF9D93FF), onPrimary = Color(0xFF17124A), primaryContainer = Color(0xFF3B3394), onPrimaryContainer = Color(0xFFE5E1FF),
    secondary = Color(0xFFC2BCF2), onSecondary = Color(0xFF231E4D), secondaryContainer = Color(0xFF2F2B4A), onSecondaryContainer = Color(0xFFE5E1FF),
    tertiary = Color(0xFF8FB8FF), onTertiary = Color(0xFF0B254D),
    background = Color(0xFF111017), onBackground = Color(0xFFECEAF5), surface = Color(0xFF111017), onSurface = Color(0xFFECEAF5),
    surfaceVariant = Color(0xFF262533), onSurfaceVariant = Color(0xFFA9A6BD), outline = Color(0xFF6E6B85), outlineVariant = Color(0xFF2F2D3D),
    surfaceContainerLowest = Color(0xFF0B0A10), surfaceContainerLow = Color(0xFF16151D), surfaceContainer = Color(0xFF1B1A23),
    surfaceContainerHigh = Color(0xFF22212B), surfaceContainerHighest = Color(0xFF2A2934), surfaceBright = Color(0xFF33323E), surfaceDim = Color(0xFF111017),
    inverseSurface = Color(0xFFECEAF5), inverseOnSurface = Color(0xFF1B1A23), inversePrimary = MuseViolet,
)
private val Light = lightColorScheme(
    primary = MuseViolet, onPrimary = Color.White, primaryContainer = Color(0xFFE6E2FF), onPrimaryContainer = Color(0xFF221A6B),
    secondary = Color(0xFF6B66A0), onSecondary = Color.White, secondaryContainer = Color(0xFFE9E6FB), onSecondaryContainer = Color(0xFF221D4F),
    tertiary = Color(0xFF4F7BE8), onTertiary = Color.White,
    background = Color(0xFFF6F5FF), onBackground = Color(0xFF1B1A2E), surface = Color(0xFFF6F5FF), onSurface = Color(0xFF1B1A2E),
    surfaceVariant = Color(0xFFE7E4F8), onSurfaceVariant = Color(0xFF5E5B78), outline = Color(0xFF8C88A8), outlineVariant = Color(0xFFDAD6EF),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF9F8FF), surfaceContainer = Color(0xFFF0EEFE),
    surfaceContainerHigh = Color(0xFFEBE8FC), surfaceContainerHighest = Color(0xFFE4E0F9), surfaceBright = Color.White, surfaceDim = Color(0xFFDEDAF2),
    inverseSurface = Color(0xFF2A2934), inverseOnSurface = Color(0xFFF2F0FB), inversePrimary = Color(0xFFC9C2FF),
)

private val MuseShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp),
)

private val MuseType = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.Bold), headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold), titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold), labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun MuseTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = MuseShapes, typography = MuseType, content = content)
}

/** The violet gradient of the main call to action (New project, the + button). */
val MuseGradient get() = Brush.linearGradient(listOf(MuseVioletLight, MuseViolet))

/** Muse's mark: a four-pointed sparkle in the brand gradient. */
@Composable
fun MuseMark(size: Dp, modifier: Modifier = Modifier, colors: List<Color> = listOf(Color(0xFFB4A9FF), MuseViolet, Color(0xFF5B4CE0))) =
    Canvas(modifier.size(size)) {
        val w = this.size.width; val h = this.size.height; val c = Offset(w / 2, h / 2)
        val k = 0.16f // how far the curves pinch toward the centre
        val path = Path().apply {
            moveTo(c.x, 0f)
            quadraticTo(c.x + w * k, c.y - h * k, w, c.y)
            quadraticTo(c.x + w * k, c.y + h * k, c.x, h)
            quadraticTo(c.x - w * k, c.y + h * k, 0f, c.y)
            quadraticTo(c.x - w * k, c.y - h * k, c.x, 0f)
            close()
        }
        drawPath(path, Brush.linearGradient(colors, Offset(0f, 0f), Offset(w, h)))
    }

/** The word mark: sparkle + "muse". */
@Composable
fun MuseWordmark(height: Dp, modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    MuseMark(height * 1.1f)
    Spacer(Modifier.width(height * 0.18f))
    Text("muse", style = TextStyle(fontSize = (height.value * 1.05f).sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp), color = MaterialTheme.colorScheme.onBackground)
}

/** A soft lavender backdrop with large faint curves, used by the brand screen. */
@Composable
fun MuseBackdrop(modifier: Modifier = Modifier) {
    val bg = MaterialTheme.colorScheme.background
    val tint = MaterialTheme.colorScheme.primary
    Canvas(modifier.fillMaxSize().background(bg)) {
        drawCircle(tint.copy(alpha = 0.08f), size.width * 0.9f, Offset(size.width * 0.05f, size.height * 0.05f))
        drawCircle(bg, size.width * 0.72f, Offset(-size.width * 0.12f, size.height * 0.02f))
        drawCircle(tint.copy(alpha = 0.07f), size.width * 0.8f, Offset(size.width * 1.1f, size.height * 0.95f))
        drawCircle(bg, size.width * 0.62f, Offset(size.width * 1.15f, size.height * 1.02f))
    }
}

/** The brand screen shown when Muse starts: the mark, the name and the tagline, then [done]. */
@Composable
fun SplashScreen(millis: Long = 1100, done: () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(450)); delay(millis); done() }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        MuseBackdrop()
        MuseMark(26.dp, Modifier.align(Alignment.Center).offset(70.dp, (-96).dp).alpha(0.55f * a.value),
            listOf(Color(0xFFD9D3FF), Color(0xFFB4A9FF)))
        Column(Modifier.alpha(a.value), horizontalAlignment = Alignment.CenterHorizontally) {
            MuseWordmark(48.dp)
            Spacer(Modifier.height(12.dp))
            Text("Create. Edit. Inspire.", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
