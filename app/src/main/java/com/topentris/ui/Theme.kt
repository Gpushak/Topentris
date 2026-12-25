package com.topentris.ui

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.topentris.R
import com.topentris.game.Piece
import com.topentris.game.VisualStyle

private val Play = FontFamily(
    Font(R.font.play_regular),
    Font(R.font.play_bold, FontWeight.Bold),
)
private val Unbounded = FontFamily(Font(R.font.unbounded_bold, FontWeight.Bold))
private val Tiny5 = FontFamily(Font(R.font.tiny5))
private val DigitalTypography = typeface(Play)
private val LcdTypography = typeface(Tiny5)

private fun typeface(family: FontFamily) = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = family),
        displayMedium = displayMedium.copy(fontFamily = family),
        displaySmall = displaySmall.copy(fontFamily = family),
        headlineLarge = headlineLarge.copy(fontFamily = family),
        headlineMedium = headlineMedium.copy(fontFamily = family),
        headlineSmall = headlineSmall.copy(fontFamily = family),
        titleLarge = titleLarge.copy(fontFamily = family),
        titleMedium = titleMedium.copy(fontFamily = family),
        titleSmall = titleSmall.copy(fontFamily = family),
        bodyLarge = bodyLarge.copy(fontFamily = family),
        bodyMedium = bodyMedium.copy(fontFamily = family),
        bodySmall = bodySmall.copy(fontFamily = family),
        labelLarge = labelLarge.copy(fontFamily = family),
        labelMedium = labelMedium.copy(fontFamily = family),
        labelSmall = labelSmall.copy(fontFamily = family),
    )
}

internal val VisualStyle.title: String
    get() = when (this) {
        VisualStyle.DIGITAL_VOID -> "Digital Void"
        VisualStyle.SIMPLE -> "Простой"
        VisualStyle.NEON -> "Ночной неон"
        VisualStyle.OLIVE_LCD -> "Ретро"
    }

internal class Visuals(
    val style: VisualStyle,
    val background: Color,
    val panel: Color,
    val field: Color,
    val grid: Color,
    val accent: Color,
    val onAccent: Color,
    val text: Color,
    val muted: Color,
    val key: Color,
    val keyPressed: Color,
    val edge: Color,
    val keyBase: Color,
    val keyText: Color,
    val drop: Color,
    val dropText: Color,
    val scrim: Color,
) {
    val lcd = style == VisualStyle.OLIVE_LCD
    val digital = style == VisualStyle.DIGITAL_VOID
    val simple = style == VisualStyle.SIMPLE
    val plateRadius = when (style) {
        VisualStyle.DIGITAL_VOID -> 15.dp
        VisualStyle.SIMPLE -> 12.dp
        VisualStyle.NEON -> 7.dp
        VisualStyle.OLIVE_LCD -> 0.dp
    }
    val displayFont = when {
        digital -> Play
        lcd -> Tiny5
        else -> FontFamily.Default
    }
    val logoFont = if (digital) Unbounded else displayFont
    val scoreFont = when {
        digital -> Unbounded
        lcd -> Tiny5
        else -> FontFamily.Monospace
    }

    fun piece(type: Piece): Color = when (style) {
        VisualStyle.DIGITAL_VOID -> when (type) {
            Piece.I -> Color(0xFF38DFEF)
            Piece.O -> Color(0xFFFFCA35)
            Piece.T -> Color(0xFFB47AFF)
            Piece.S -> Color(0xFF36E1AD)
            Piece.Z -> Color(0xFFFF4C66)
            Piece.J -> Color(0xFF448FFF)
            Piece.L -> Color(0xFFFF8736)
            Piece.GARBAGE -> Color(0xFF8E8E8E)
        }
        VisualStyle.SIMPLE -> when (type) {
            Piece.I -> Color(0xFF3FCFDE)
            Piece.O -> Color(0xFFE6C14A)
            Piece.T -> Color(0xFFB06AD8)
            Piece.S -> Color(0xFF5CBF63)
            Piece.Z -> Color(0xFFDE5A5A)
            Piece.J -> Color(0xFF5A7FDE)
            Piece.L -> Color(0xFFE2923A)
            Piece.GARBAGE -> GarbageBlockColor
        }
        VisualStyle.NEON -> when (type) {
            Piece.I -> Color(0xFF69DFF0)
            Piece.O -> Color(0xFFF2D973)
            Piece.T -> Color(0xFFB095FF)
            Piece.S -> Color(0xFF73E6A7)
            Piece.Z -> Color(0xFFF582B1)
            Piece.J -> Color(0xFF739CFF)
            Piece.L -> Color(0xFFFFAF69)
            Piece.GARBAGE -> GarbageBlockColor
        }
        VisualStyle.OLIVE_LCD -> when (type) {
            Piece.I, Piece.O -> Color(0xFFA9C58A)
            Piece.T, Piece.J -> Color(0xFFB9D896)
            Piece.S, Piece.Z, Piece.L, Piece.GARBAGE -> Color(0xFF819572)
        }
    }
}

private val GarbageBlockColor = Color(0xFF85888E)

private val Simple = Visuals(
    style = VisualStyle.SIMPLE,
    background = Color(0xFF101218),
    panel = Color(0xFF161A24),
    field = Color(0xFF1A1F2C),
    grid = Color(0xFF2C3344),
    accent = Color(0xFFE2A23A),
    onAccent = Color(0xFF101218),
    text = Color(0xFFE7ECF5),
    muted = Color(0xFF8E98AB),
    key = Color(0xFF222733),
    keyPressed = Color(0xFF343C4E),
    edge = Color(0xFF3C4558),
    keyBase = Color(0xFF0B1018),
    keyText = Color(0xFFE7ECF5),
    drop = Color(0xFF795022),
    dropText = Color(0xFFFFDEA2),
    scrim = Color(0xC0101218),
)

private val Digital = Visuals(
    style = VisualStyle.DIGITAL_VOID,
    background = Color.Black,
    panel = Color(0xF2151515),
    field = Color(0xD9000000),
    grid = Color(0x28FFFFFF),
    accent = Color.White,
    onAccent = Color.Black,
    text = Color.White,
    muted = Color(0xFFCCCCCC),
    key = Color(0xEE101010),
    keyPressed = Color(0xFF555555),
    edge = Color(0xFF777777),
    keyBase = Color.Black,
    keyText = Color.White,
    drop = Color(0xFFDDDDDD),
    dropText = Color.Black,
    scrim = Color(0xAB000000),
)

private val Neon = Visuals(
    style = VisualStyle.NEON,
    background = Color(0xFF10101E),
    panel = Color(0xFF18182C),
    field = Color(0xFF0D1020),
    grid = Color(0xFF242744),
    accent = Color(0xFF73F6EC),
    onAccent = Color(0xFF10212B),
    text = Color(0xFFF4F4FF),
    muted = Color(0xFFB0ACD0),
    key = Color(0xFF22223B),
    keyPressed = Color(0xFF36365A),
    edge = Color(0xFF635485),
    keyBase = Color(0xFF080813),
    keyText = Color(0xFFF4F4FF),
    drop = Color(0xFFA48BFF),
    dropText = Color(0xFF1A0A3F),
    scrim = Color(0xDC10101E),
)

private val OliveLcd = Visuals(
    style = VisualStyle.OLIVE_LCD,
    background = Color(0xFF20251F),
    panel = Color(0xFF282F26),
    field = Color(0xFF111A15),
    grid = Color(0xFF27382B),
    accent = Color(0xFFA9C58A),
    onAccent = Color(0xFF111A15),
    text = Color(0xFFD5E4C9),
    muted = Color(0xFFA1B095),
    key = Color(0xFF303B2D),
    keyPressed = Color(0xFF3A4A35),
    edge = Color(0xFF48564A),
    keyBase = Color(0xFF141A14),
    keyText = Color(0xFFD5E4C9),
    drop = Color(0xFFA9C58A),
    dropText = Color(0xFF111A15),
    scrim = Color(0xED20251F),
)

internal val LocalVisuals = staticCompositionLocalOf { Simple }

@Composable
internal fun TopentrisTheme(style: VisualStyle, content: @Composable () -> Unit) {
    val visuals = when (style) {
        VisualStyle.SIMPLE -> Simple
        VisualStyle.DIGITAL_VOID -> Digital
        VisualStyle.NEON -> Neon
        VisualStyle.OLIVE_LCD -> OliveLcd
    }
    val baseScheme = darkColorScheme().copy(
        primary = visuals.accent,
        onPrimary = visuals.onAccent,
        secondary = if (visuals.lcd) visuals.accent else visuals.text,
        background = visuals.background,
        onBackground = visuals.text,
        surface = visuals.panel,
        onSurface = visuals.text,
    )
    val scheme = if (visuals.lcd || visuals.digital) {
        baseScheme.copy(
            secondaryContainer = visuals.field,
            onSecondaryContainer = visuals.text,
            surfaceContainerHigh = visuals.panel,
            surfaceContainerHighest = visuals.key,
            surfaceVariant = visuals.panel,
            onSurfaceVariant = visuals.muted,
            outline = visuals.edge,
        )
    } else {
        baseScheme
    }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            window.statusBarColor = visuals.background.toArgb()
            window.navigationBarColor = visuals.background.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }
    CompositionLocalProvider(LocalVisuals provides visuals) {
        MaterialTheme(
            colorScheme = scheme,
            typography = when {
                visuals.digital -> DigitalTypography
                visuals.lcd -> LcdTypography
                else -> MaterialTheme.typography
            },
            content = content,
        )
    }
}
