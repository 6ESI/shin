package dev.shizzi.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class ShizziColors(
    val primary: Color,
    val onPrimary: Color,

    val primaryBright: Color,
    val background: Color,
    val surface: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val border: Color,
    val shadow: Color,
    val isDark: Boolean,
    val primaryContainer: Color = primary,
    val onPrimaryContainer: Color = onPrimary,
    val secondary: Color = primary,
    val tertiary: Color = primaryBright,
    val surfaceVariant: Color = surface,
    val surfaceContainer: Color = surface,

    /** The band across the top of a screen, as on the guests' sign-in page. */
    val hero: Color = primary,
    val onHero: Color = onPrimary,
    val onHeroMuted: Color = onHero.copy(alpha = 0.86f),
    /** Rings and chips drawn on the band. */
    val heroChip: Color = onHero.copy(alpha = 0.16f),

    /** Thin lines between rows and around fields. */
    val divider: Color = if (isDark) Color(0xFF24324D) else Color(0xFFE2E8F0),

    val good: Color = if (isDark) Color(0xFF4ADE80) else Color(0xFF15803D),
    val goodContainer: Color = if (isDark) Color(0x2422C55E) else Color(0xFFDCFCE7),
    val caution: Color = if (isDark) Color(0xFFFBBF24) else Color(0xFF92400E),
    val cautionContainer: Color = if (isDark) Color(0x1AF59E0B) else Color(0xFFFEF3C7),
    val cautionEdge: Color = if (isDark) Color(0xFF78350F) else Color(0xFFFCD34D),
    val danger: Color = if (isDark) Color(0xFFF87171) else Color(0xFFB91C1C),
    val dangerContainer: Color = if (isDark) Color(0x1AF87171) else Color(0xFFFEF2F2),
    val dangerEdge: Color = if (isDark) Color(0xFF991B1B) else Color(0xFFFCA5A5),
)

private val OnBlue = Color(0xFFFFFFFF)

// Model A, "formal, like airports", the look the owner approved for the guest
// pages and the app alike. Light: blue band, white cards on a cool grey page.
val LightColors = ShizziColors(
    primary = Color(0xFF1D4ED8),
    onPrimary = OnBlue,
    primaryBright = Color(0xFF60A5FA),
    background = Color(0xFFEEF1F6),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    onSurfaceMuted = Color(0xFF475569),
    border = Color(0xFFCBD5E1),
    shadow = Color(0xFF0F172A),
    isDark = false,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF1D4ED8),
    tertiary = Color(0xFF2563EB),
    surfaceVariant = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFF1F5F9),
    hero = Color(0xFF1D4ED8),
    onHero = OnBlue,
)

// Dark: deep navy page, a darker band, cards edged so they read without shadows.
// The button blue keeps white text above 4.5:1.
val DarkColors = ShizziColors(
    primary = Color(0xFF2563EB),
    onPrimary = OnBlue,
    primaryBright = Color(0xFF93B4F8),
    background = Color(0xFF0B1120),
    surface = Color(0xFF121A2E),
    onSurface = Color(0xFFE8EEFB),
    onSurfaceMuted = Color(0xFF9FB0C7),
    border = Color(0xFF24324D),
    shadow = Color(0xFF000000),
    isDark = true,
    primaryContainer = Color(0xFF1A2B55),
    onPrimaryContainer = Color(0xFFDBE6FF),
    secondary = Color(0xFF3B82F6),
    tertiary = Color(0xFF93B4F8),
    surfaceVariant = Color(0xFF0B1120),
    surfaceContainer = Color(0xFF17223A),
    hero = Color(0xFF0F1B3A),
    onHero = Color(0xFFE8EEFB),
    heroChip = Color(0x2E60A5FA),
)
