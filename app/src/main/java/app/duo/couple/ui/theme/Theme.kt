package app.duo.couple.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/**
 * Design tokens. One warm family (blush ivory by day, deep plum by night) with a single hero gradient,
 * raspberry to coral. Text on that gradient is always white and stays above 4.5:1 contrast.
 */
@Immutable
class DuoColors(
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val ink: Color,
    val inkSoft: Color,
    val line: Color,
    val rose: Color,
    val apricot: Color,
    val success: Color,
    val warning: Color,
    val bubbleTheirs: Color,
    val onBubbleTheirs: Color,
    val isDark: Boolean,
) {
    /** Buttons and my own message bubbles. */
    val brand: Brush = Brush.linearGradient(listOf(Color(0xFFC7316E), Color(0xFFD23F4B)))

    /** Soft decorative glow behind the preview stage. Never carries text. */
    val glow: Brush = Brush.linearGradient(listOf(Color(0xFFE0457B), Color(0xFFFF9A6B)))
}

private val LightDuo = DuoColors(
    bg = Color(0xFFFFF7F3), surface = Color(0xFFFFFFFF), surfaceAlt = Color(0xFFFCEBE6),
    ink = Color(0xFF2B1D26), inkSoft = Color(0xFF7A6670), line = Color(0xFFF0DDD7),
    rose = Color(0xFFC7316E), apricot = Color(0xFFFF9A6B), success = Color(0xFF1F8A70), warning = Color(0xFFB26A00),
    bubbleTheirs = Color(0xFFFFFFFF), onBubbleTheirs = Color(0xFF2B1D26), isDark = false,
)

private val DarkDuo = DuoColors(
    bg = Color(0xFF140E15), surface = Color(0xFF1F1620), surfaceAlt = Color(0xFF2A1E2B),
    ink = Color(0xFFFBEFF3), inkSoft = Color(0xFFBBA6B1), line = Color(0xFF3A2A3B),
    rose = Color(0xFFFF7BA3), apricot = Color(0xFFFFB088), success = Color(0xFF4CD1B0), warning = Color(0xFFFFB74D),
    bubbleTheirs = Color(0xFF2A1E2B), onBubbleTheirs = Color(0xFFFBEFF3), isDark = true,
)

val LocalDuo = staticCompositionLocalOf<DuoColors> { error("DuoTheme is missing") }

object Duo {
    val colors: DuoColors
        @Composable @ReadOnlyComposable get() = LocalDuo.current
}

private val Display = FontFamily.Serif
private val Sans = FontFamily.SansSerif

private val DuoTypography = Typography(
    displayLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 44.sp, lineHeight = 48.sp, letterSpacing = (-0.6).sp),
    headlineLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.3).sp),
    headlineMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.2).sp),
    headlineSmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.2.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.4.sp),
)

/** The wordmark font. Android maps "cursive" to a handwritten face; it only appears in the logo. */
val WordmarkFont: FontFamily = FontFamily.Cursive

@Composable
fun DuoTheme(themeMode: Int, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val d = if (dark) DarkDuo else LightDuo
    val scheme = if (dark) {
        darkColorScheme(
            primary = d.rose, onPrimary = Color(0xFF3A0B20), secondary = d.apricot, onSecondary = Color(0xFF3A1A0B),
            background = d.bg, onBackground = d.ink, surface = d.surface, onSurface = d.ink,
            surfaceVariant = d.surfaceAlt, onSurfaceVariant = d.inkSoft, outline = Color(0xFF5B4560), outlineVariant = d.line,
            error = Color(0xFFFF8A80),
        )
    } else {
        lightColorScheme(
            primary = d.rose, onPrimary = Color.White, secondary = d.apricot, onSecondary = Color(0xFF3A1A0B),
            background = d.bg, onBackground = d.ink, surface = d.surface, onSurface = d.ink,
            surfaceVariant = d.surfaceAlt, onSurfaceVariant = d.inkSoft, outline = Color(0xFFD3BDB7), outlineVariant = d.line,
            error = Color(0xFFC62828),
        )
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context.findActivity()
            if (activity != null) {
                val controller = WindowCompat.getInsetsController(activity.window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalDuo provides d) {
        MaterialTheme(colorScheme = scheme, typography = DuoTypography, content = content)
    }
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
