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
    val Violet = Color(0xFF7C4DFF)
    val Purple = Color(0xFFA855F7)
    val Pink = Color(0xFFE040FB)
    val Cyan = Color(0xFF22D3EE)
    val Blue = Color(0xFF3B82F6)
    val Teal = Color(0xFF14B8A6)
    val Orange = Color(0xFFF97316)
    val Bg = Color(0xFF0D0A1E)
    val Surface = Color(0xFF17132E)
    val Surface2 = Color(0xFF221C42)
    val Outline = Color(0xFF3A2F6E)
    val Text = Color(0xFFF4F2FF)
    val TextDim = Color(0xFFA8A3C7)
    val Error = Color(0xFFFF6B81)

    val gradient: Brush get() = Brush.linearGradient(listOf(Violet, Pink))
    val gradientCool: Brush get() = Brush.linearGradient(listOf(Violet, Cyan))
    val heroGradient: Brush
        get() = Brush.linearGradient(listOf(Color(0xFF2B1B7A), Color(0xFF6D28D9), Color(0xFFC026D3)))
    /** Bingkai neon ungu untuk kad. */
    val glowBorder: Brush
        get() = Brush.linearGradient(listOf(Color(0xFF8B5CF6), Color(0xFF4C3A9E), Color(0xFFD946EF)))
    /** Latar app: biru-ungu gelap. */
    val background: Brush
        get() = Brush.verticalGradient(listOf(Color(0xFF130E2E), Color(0xFF0D0A1E), Color(0xFF0A0817)))
    fun tile(a: Color, b: Color): Brush = Brush.linearGradient(listOf(a, b))
}

private val scheme = darkColorScheme(
    primary = Brand.Violet,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2E2466),
    onPrimaryContainer = Color(0xFFE5DEFF),
    secondary = Brand.Cyan,
    onSecondary = Color(0xFF00242B),
    secondaryContainer = Color(0xFF5B34D6),
    onSecondaryContainer = Color.White,
    tertiary = Brand.Pink,
    background = Color.Transparent,
    onBackground = Brand.Text,
    surface = Brand.Surface,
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
