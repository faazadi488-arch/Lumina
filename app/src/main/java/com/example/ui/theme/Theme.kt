package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LuminaDarkColorScheme = darkColorScheme(
    primary = AmberGlow,
    onPrimary = Color(0xFFFFF8F5),
    primaryContainer = AmberContainer,
    onPrimaryContainer = Color(0xFFF6C6B9),
    secondary = SageAccent,
    onSecondary = Color(0xFF221A0B),
    secondaryContainer = Color(0xFF2F281C),
    onSecondaryContainer = Color(0xFFEBD7B0),
    tertiary = Color(0xFF7FA886),
    background = InkVoid,
    onBackground = ParchmentText,
    surface = InkSurface,
    onSurface = ParchmentText,
    surfaceVariant = InkElevated,
    onSurfaceVariant = ParchmentMuted,
    outline = InkBorder,
    outlineVariant = Color(0xFF292622),
    error = CoralAlert,
    onError = Color(0xFF330C08)
)

private val LuminaLightColorScheme = lightColorScheme(
    primary = BurntAmber,
    onPrimary = Color(0xFFFFFAF7),
    primaryContainer = AmberSoftLight,
    onPrimaryContainer = Color(0xFF47160B),
    secondary = ForestAccent,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9E4DE),
    onSecondaryContainer = Color(0xFF102B20),
    tertiary = Color(0xFF6B5A3E),
    background = PaperLight,
    onBackground = CharcoalInk,
    surface = PaperSurface,
    onSurface = CharcoalInk,
    surfaceVariant = PaperElevated,
    onSurfaceVariant = CharcoalMuted,
    outline = PaperBorder,
    outlineVariant = Color(0xFFDFD8CA),
    error = Color(0xFFA23026),
    onError = Color.White
)

// Crisp print-inspired architectural shapes (no puffy bubble corners)
private val LuminaShapes = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp)
)

enum class AppAppearance(val id: String, val label: String) {
    DARK("dark", "Dark"),
    OLED("oled", "OLED"),
    GREY("grey", "Grey"),
    LIGHT("light", "Light"),
    EINK("eink", "E-Ink");

    companion object {
        fun fromId(id: String): AppAppearance = entries.firstOrNull { it.id == id } ?: DARK
    }
}

val LocalIsEInkMode = androidx.compose.runtime.compositionLocalOf { false }

private val LuminaOledColorScheme = darkColorScheme(
    primary = Color(0xFFDC6D53),
    onPrimary = Color(0xFF1A0704),
    primaryContainer = Color(0xFF2A1612),
    onPrimaryContainer = Color(0xFFF6C6B9),
    secondary = SageAccent,
    onSecondary = Color(0xFF1F170A),
    secondaryContainer = Color(0xFF221D13),
    onSecondaryContainer = Color(0xFFE7D3AD),
    tertiary = Color(0xFF7FA886),
    background = OledBlack,
    onBackground = OledInk,
    surface = OledSurface,
    onSurface = OledInk,
    surfaceVariant = Color(0xFF171513),
    onSurfaceVariant = Color(0xFF9C958B),
    outline = Color(0xFF2B2824),
    outlineVariant = Color(0xFF1E1C19),
    error = CoralAlert,
    onError = Color(0xFF330C08)
)

// High-contrast monochrome E-Ink mode for crisp daylight reading & low-refresh displays
private val LuminaEInkColorScheme = lightColorScheme(
    primary = Color(0xFF111111),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE8E8E8),
    onPrimaryContainer = Color(0xFF000000),
    secondary = Color(0xFF333333),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEEEEEE),
    onSecondaryContainer = Color(0xFF111111),
    tertiary = Color(0xFF444444),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFFAFAFA),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFF1F1F1),
    onSurfaceVariant = Color(0xFF2E2E2E),
    outline = Color(0xFF1A1A1A),
    outlineVariant = Color(0xFFC8C8C8),
    error = Color(0xFF000000),
    onError = Color(0xFFFFFFFF)
)

// Matte Slate Linen grey mode for calm, glare-free reading across the app
private val LuminaGreyColorScheme = darkColorScheme(
    primary = Color(0xFFD8755C),
    onPrimary = Color(0xFF210A05),
    primaryContainer = Color(0xFF3C2822),
    onPrimaryContainer = Color(0xFFF5CBC0),
    secondary = Color(0xFFC8A66D),
    onSecondary = Color(0xFF1E170A),
    secondaryContainer = Color(0xFF352F23),
    onSecondaryContainer = Color(0xFFEBDCBF),
    tertiary = Color(0xFF83AB8E),
    background = Color(0xFF242320),
    onBackground = Color(0xFFE4DFD5),
    surface = Color(0xFF2C2B27),
    onSurface = Color(0xFFE4DFD5),
    surfaceVariant = Color(0xFF35332F),
    onSurfaceVariant = Color(0xFFA8A196),
    outline = Color(0xFF48443E),
    outlineVariant = Color(0xFF3A3732),
    error = Color(0xFFE07A72),
    onError = Color(0xFF330C08)
)

@Composable
fun LuminaTheme(
    appearance: AppAppearance = AppAppearance.DARK,
    content: @Composable () -> Unit,
) {
    val colorScheme = when (appearance) {
        AppAppearance.DARK -> LuminaDarkColorScheme
        AppAppearance.OLED -> LuminaOledColorScheme
        AppAppearance.GREY -> LuminaGreyColorScheme
        AppAppearance.LIGHT -> LuminaLightColorScheme
        AppAppearance.EINK -> LuminaEInkColorScheme
    }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalIsEInkMode provides (appearance == AppAppearance.EINK)
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LuminaTypography,
            shapes = LuminaShapes,
            content = content
        )
    }
}

enum class ReaderThemePreset(
    val id: String,
    val label: String,
    val background: Color,
    val surface: Color,
    val ink: Color,
    val mutedInk: Color,
    val accent: Color,
    val glowFill: Color,
    val glowText: Color,
    val isDark: Boolean,
    val dialogueTint: Color,
) {
    OBSIDIAN(
        id = "obsidian",
        label = "Espresso",
        background = InkVoid,
        surface = InkSurface,
        ink = ParchmentText,
        mutedInk = ParchmentMuted,
        accent = AmberGlow,
        glowFill = Color(0x50D46046),
        glowText = Color(0xFFFFF4EE),
        isDark = true,
        dialogueTint = Color(0xFF8EC2DD)
    ),
    GREY(
        id = "grey",
        label = "Slate Linen",
        background = Color(0xFF242320),
        surface = Color(0xFF2C2B27),
        ink = Color(0xFFE4DFD5),
        mutedInk = Color(0xFFA49C90),
        accent = Color(0xFFD8755C),
        glowFill = Color(0x4AD8755C),
        glowText = Color(0xFFFFF2ED),
        isDark = true,
        dialogueTint = Color(0xFF93C3D9)
    ),
    OLED(
        id = "oled",
        label = "OLED Black",
        background = OledBlack,
        surface = OledSurface,
        ink = OledInk,
        mutedInk = Color(0xFF8C857C),
        accent = Color(0xFFDC6D53),
        glowFill = Color(0x55DC6D53),
        glowText = Color(0xFFFFF5F0),
        isDark = true,
        dialogueTint = Color(0xFF8DC9A8)
    ),
    SEPIA(
        id = "sepia",
        label = "Sepia",
        background = SepiaCanvas,
        surface = SepiaSurface,
        ink = SepiaInk,
        mutedInk = Color(0xFF7A634C),
        accent = SepiaAccent,
        glowFill = Color(0x489E4226),
        glowText = Color(0xFF26140A),
        isDark = false,
        dialogueTint = Color(0xFF24556E)
    ),
    DAYLIGHT(
        id = "daylight",
        label = "Cotton Rag",
        background = PaperLight,
        surface = PaperSurface,
        ink = CharcoalInk,
        mutedInk = CharcoalMuted,
        accent = BurntAmber,
        glowFill = Color(0x3DB03E27),
        glowText = Color(0xFF241008),
        isDark = false,
        dialogueTint = Color(0xFF245568)
    ),
    EINK(
        id = "eink",
        label = "Sage E-Ink",
        background = EInkSage,
        surface = EInkSurface,
        ink = EInkInk,
        mutedInk = Color(0xFF53695B),
        accent = EInkAccent,
        glowFill = Color(0x40254D3E),
        glowText = Color(0xFF0A241A),
        isDark = false,
        dialogueTint = Color(0xFF5B3F6E)
    );

    companion object {
        fun fromId(id: String): ReaderThemePreset = entries.firstOrNull { it.id == id } ?: OBSIDIAN
    }
}
