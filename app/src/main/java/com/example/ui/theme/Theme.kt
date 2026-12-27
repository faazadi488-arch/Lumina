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
    onPrimary = Color(0xFF241700),
    primaryContainer = AmberContainer,
    onPrimaryContainer = Color(0xFFFFDFAA),
    secondary = SageAccent,
    onSecondary = Color(0xFF0A261B),
    secondaryContainer = Color(0xFF1A3A2E),
    onSecondaryContainer = Color(0xFFC5EBD9),
    tertiary = Color(0xFF83B9E8),
    background = InkVoid,
    onBackground = ParchmentText,
    surface = InkSurface,
    onSurface = ParchmentText,
    surfaceVariant = InkElevated,
    onSurfaceVariant = ParchmentMuted,
    outline = InkBorder,
    outlineVariant = Color(0xFF232838),
    error = CoralAlert,
    onError = Color(0xFF3A0B0B)
)

private val LuminaLightColorScheme = lightColorScheme(
    primary = BurntAmber,
    onPrimary = Color.White,
    primaryContainer = AmberSoftLight,
    onPrimaryContainer = Color(0xFF3B1B00),
    secondary = ForestAccent,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E9E0),
    onSecondaryContainer = Color(0xFF0C2D23),
    tertiary = Color(0xFF3C6382),
    background = PaperLight,
    onBackground = CharcoalInk,
    surface = PaperSurface,
    onSurface = CharcoalInk,
    surfaceVariant = PaperElevated,
    onSurfaceVariant = CharcoalMuted,
    outline = PaperBorder,
    outlineVariant = Color(0xFFE7E0D3),
    error = Color(0xFFB43B3B),
    onError = Color.White
)

private val LuminaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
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
    primary = AmberGlow,
    onPrimary = Color(0xFF241700),
    primaryContainer = Color(0xFF2E220D),
    onPrimaryContainer = Color(0xFFFFDFAA),
    secondary = SageAccent,
    onSecondary = Color(0xFF0A261B),
    secondaryContainer = Color(0xFF132920),
    onSecondaryContainer = Color(0xFFC5EBD9),
    tertiary = Color(0xFF83B9E8),
    background = Color(0xFF000000),
    onBackground = Color(0xFFEBE4D6),
    surface = Color(0xFF0A0B0F),
    onSurface = Color(0xFFEBE4D6),
    surfaceVariant = Color(0xFF14161D),
    onSurfaceVariant = Color(0xFF9EA4B3),
    outline = Color(0xFF2A2E3A),
    outlineVariant = Color(0xFF1B1E28),
    error = CoralAlert,
    onError = Color(0xFF3A0B0B)
)

// High-contrast monochrome E-Ink mode for crisp daylight reading & low-refresh displays
private val LuminaEInkColorScheme = lightColorScheme(
    primary = Color(0xFF111111),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE6E6E6),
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
    surfaceVariant = Color(0xFFF0F0F0),
    onSurfaceVariant = Color(0xFF2E2E2E),
    outline = Color(0xFF1A1A1A),
    outlineVariant = Color(0xFFCCCCCC),
    error = Color(0xFF000000),
    onError = Color(0xFFFFFFFF)
)

// Calm matte charcoal-grey mode for zero-glare reading everywhere in the app
private val LuminaGreyColorScheme = darkColorScheme(
    primary = Color(0xFFE5B15E),
    onPrimary = Color(0xFF211706),
    primaryContainer = Color(0xFF3E3526),
    onPrimaryContainer = Color(0xFFF6DEB4),
    secondary = Color(0xFF83B8A2),
    onSecondary = Color(0xFF10241C),
    secondaryContainer = Color(0xFF2D3A36),
    onSecondaryContainer = Color(0xFFD0E5DC),
    tertiary = Color(0xFF94B4D1),
    background = Color(0xFF22252B),
    onBackground = Color(0xFFDCDFE6),
    surface = Color(0xFF2B2F37),
    onSurface = Color(0xFFDCDFE6),
    surfaceVariant = Color(0xFF353A44),
    onSurfaceVariant = Color(0xFFA7AFBF),
    outline = Color(0xFF454B58),
    outlineVariant = Color(0xFF383D48),
    error = Color(0xFFE08080),
    onError = Color(0xFF3A0B0B)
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
        label = "Obsidian",
        background = InkVoid,
        surface = InkSurface,
        ink = ParchmentText,
        mutedInk = ParchmentMuted,
        accent = AmberGlow,
        glowFill = Color(0x55F5B041),
        glowText = Color(0xFFFFF3D4),
        isDark = true,
        dialogueTint = Color(0xFF91D0EA)
    ),
    GREY(
        id = "grey",
        label = "Matte Grey",
        background = Color(0xFF24272E),
        surface = Color(0xFF2E323B),
        ink = Color(0xFFDCE0E6),
        mutedInk = Color(0xFF9DA5B4),
        accent = Color(0xFFE5B15E),
        glowFill = Color(0x50E5B15E),
        glowText = Color(0xFFFFF1D6),
        isDark = true,
        dialogueTint = Color(0xFF95C8E0)
    ),
    OLED(
        id = "oled",
        label = "OLED Black",
        background = OledBlack,
        surface = OledSurface,
        ink = OledInk,
        mutedInk = Color(0xFF8C8C96),
        accent = AmberGlow,
        glowFill = Color(0x60F5B041),
        glowText = Color(0xFFFFF6DE),
        isDark = true,
        dialogueTint = Color(0xFF8CD5B5)
    ),
    SEPIA(
        id = "sepia",
        label = "Sepia",
        background = SepiaCanvas,
        surface = SepiaSurface,
        ink = SepiaInk,
        mutedInk = Color(0xFF7A634C),
        accent = SepiaAccent,
        glowFill = Color(0x55E08E36),
        glowText = Color(0xFF281709),
        isDark = false,
        dialogueTint = Color(0xFF265A73)
    ),
    DAYLIGHT(
        id = "daylight",
        label = "Paper",
        background = PaperLight,
        surface = PaperSurface,
        ink = CharcoalInk,
        mutedInk = CharcoalMuted,
        accent = ForestAccent,
        glowFill = Color(0x45E6A635),
        glowText = Color(0xFF1F1600),
        isDark = false,
        dialogueTint = Color(0xFF25596B)
    ),
    EINK(
        id = "eink",
        label = "Sage E-Ink",
        background = EInkSage,
        surface = EInkSurface,
        ink = EInkInk,
        mutedInk = Color(0xFF53695B),
        accent = EInkAccent,
        glowFill = Color(0x453C8E71),
        glowText = Color(0xFF0A241A),
        isDark = false,
        dialogueTint = Color(0xFF5B3F6E)
    );

    companion object {
        fun fromId(id: String): ReaderThemePreset = entries.firstOrNull { it.id == id } ?: OBSIDIAN
    }
}
