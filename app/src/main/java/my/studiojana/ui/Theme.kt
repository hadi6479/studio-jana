package my.studiojana.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Warna jenama Studio Jana — gelap dengan ungu & cyan. */
object Brand {
    val Violet = Color(0xFF7C5CFF)
    val Pink = Color(0xFFFF4FD8)
    val Cyan = Color(0xFF22D3EE)
    val Bg = Color(0xFF0B0C12)
    val Surface = Color(0xFF151722)
    val Surface2 = Color(0xFF1D2030)
    val Outline = Color(0xFF2C3045)
    val Text = Color(0xFFF2F3FA)
    val TextDim = Color(0xFF9EA3BC)
    val Error = Color(0xFFFF6B81)

    val gradient: Brush get() = Brush.linearGradient(listOf(Violet, Pink))
    val gradientCool: Brush get() = Brush.linearGradient(listOf(Violet, Cyan))
    val heroGradient: Brush
        get() = Brush.linearGradient(listOf(Color(0xFF3A2A8C), Color(0xFF7C3AED), Color(0xFFDB2777)))
}

private val scheme = darkColorScheme(
    primary = Brand.Violet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2E2466),
    onPrimaryContainer = Color(0xFFE5DEFF),
    secondary = Brand.Cyan,
    onSecondary = Color(0xFF00242B),
    secondaryContainer = Color(0xFF123B45),
    onSecondaryContainer = Color(0xFFCFF7FF),
    tertiary = Brand.Pink,
    background = Brand.Bg,
    onBackground = Brand.Text,
    surface = Brand.Bg,
    onSurface = Brand.Text,
    surfaceVariant = Brand.Surface2,
    onSurfaceVariant = Brand.TextDim,
    surfaceContainer = Brand.Surface,
    surfaceContainerLow = Brand.Surface,
    surfaceContainerHigh = Brand.Surface2,
    surfaceContainerHighest = Brand.Surface2,
    outline = Brand.Outline,
    outlineVariant = Brand.Outline,
    error = Brand.Error,
)

private val shapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, shapes = shapes, content = content)
}
