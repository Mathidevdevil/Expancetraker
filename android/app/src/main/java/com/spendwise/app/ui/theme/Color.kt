package com.spendwise.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

// =========================================================================
// Spendwise Role-Based Design System (6 Themes x Dark / Light)
// =========================================================================

// Semantic shared tokens
val IncomeDark = ThemeRegistry.incomeDark
val IncomeLight = ThemeRegistry.incomeLight
val ExpenseDark = ThemeRegistry.expenseDark
val ExpenseLight = ThemeRegistry.expenseLight
val WarningDark = ThemeRegistry.warningDark
val WarningLight = ThemeRegistry.warningLight

// Google G identity colors (kept in theme layer for GoogleLogoVector)
val GoogleBlue = Color(0xFF4285F4)
val GoogleGreen = Color(0xFF34A853)
val GoogleYellow = Color(0xFFFBBC05)
val GoogleRed = Color(0xFFEA4335)

const val DEFAULT_CATEGORY_COLOR_HEX = "#5B4BE8"
val CATEGORY_SWATCH_HEXES = listOf(
    "#5B4BE8",
    "#10B981",
    "#F43F5E",
    "#F59E0B",
    "#06B6D4",
    "#8B5CF6",
    "#EC4899",
    "#3B82F6"
)

// Royal Plum compatibility defaults for non-theme references during migration
private val defaultDarkSpec = ThemeRegistry.specFor(AppThemeId.ROYAL_PLUM, isDark = true)
private val defaultLightSpec = ThemeRegistry.specFor(AppThemeId.ROYAL_PLUM, isDark = false)

val Plum950 = defaultDarkSpec.background
val Plum900 = defaultDarkSpec.onPrimary
val Plum800 = defaultDarkSpec.solidSurfaceElevated
val Plum700 = defaultDarkSpec.logoTileStart
val Plum600 = defaultDarkSpec.backgroundGlow
val Plum500 = defaultDarkSpec.chartColors[0]
val Plum300 = defaultDarkSpec.chartColors[3]

val Taupe700 = defaultLightSpec.textMuted
val Taupe500 = defaultDarkSpec.inputBorder
val Taupe300 = defaultDarkSpec.textMuted
val Gold300 = defaultDarkSpec.accent
val Gold500 = defaultDarkSpec.primary
val Gold700 = defaultLightSpec.chartColors[1]
val GoldTextOnLight = defaultLightSpec.accent
val Cream50 = defaultDarkSpec.textPrimary
val Cream100 = defaultLightSpec.background
val Cream200 = defaultLightSpec.solidSurfaceElevated

val SpendwiseChartColors = defaultDarkSpec.chartColors

val DarkGlassFill = Color.White.copy(alpha = 0.07f)
val DarkGlassFillElevated = Color.White.copy(alpha = 0.14f)
val DarkGlassFillSubtle = Color.White.copy(alpha = 0.05f)
val LightGlassFill = Color.White.copy(alpha = 0.60f)
val LightGlassFillElevated = Color.White.copy(alpha = 0.80f)
val LightGlassFillSubtle = Color.White.copy(alpha = 0.45f)

val DarkGlassBorderBrush = Brush.verticalGradient(
    colors = listOf(Gold300.copy(alpha = 0.25f), Gold300.copy(alpha = 0.16f), Gold300.copy(alpha = 0.08f))
)
val LightGlassBorderBrush = Brush.verticalGradient(
    colors = listOf(Plum700.copy(alpha = 0.25f), Plum700.copy(alpha = 0.16f), Plum700.copy(alpha = 0.08f))
)
val DarkGlassLensBorderBrush = Brush.verticalGradient(
    colors = listOf(Gold300.copy(alpha = 0.40f), Gold300.copy(alpha = 0.25f), Gold300.copy(alpha = 0.10f))
)
val LightGlassLensBorderBrush = Brush.verticalGradient(
    colors = listOf(Plum700.copy(alpha = 0.40f), Plum700.copy(alpha = 0.25f), Plum700.copy(alpha = 0.10f))
)

@Immutable
data class SpendwiseColors(
    val themeId: AppThemeId,
    val isDark: Boolean,
    // Core Spec Color Roles
    val background: Color,
    val backgroundEnd: Color,
    val backgroundGlow: Color,
    val glowAlpha: Float,
    val surface: Color,
    val surfaceBorder: Color,
    val primary: Color,
    val onPrimary: Color,
    val accent: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val inputFill: Color,
    val inputBorder: Color,
    val income: Color,
    val expense: Color,
    val warning: Color,
    val chartColors: List<Color>,
    val logoTileStart: Color,
    val logoTileEnd: Color,
    val logoInk: Color,
    // Derived Helpers & Brushes
    val pageBackgroundStart: Color,
    val pageBackgroundEnd: Color,
    val pageBackgroundBrush: Brush,
    val glowPrimary: Color,
    val glowSecondary: Color,
    val glassFill: Color,
    val glassFillElevated: Color,
    val glassFillSubtle: Color,
    val glassBorderBrush: Brush,
    val glassLensBorderBrush: Brush,
    val solidSurface: Color,
    val solidSurfaceElevated: Color,
    val textSecondary: Color,
    val textDisabled: Color,
    val primaryBrand: Color,
    val primaryButtonBg: Color,
    val primaryButtonText: Color,
    val secondaryButtonOutline: Color,
    val accentGold: Color,
    val accentGoldText: Color,
    val inputBg: Color,
    val inputBorderFocused: Color,
    val inputPlaceholder: Color,
    val bottomBarGlass: Color,
    val bottomBarBorderBrush: Brush,
    val bottomBarActive: Color,
    val bottomBarInactive: Color,
    val bottomBarAddButton: Color,
    val bottomBarAddIcon: Color,
    val categoryColors: List<Color>
)

fun buildSpendwiseColors(spec: ThemePaletteSpec, isDark: Boolean): SpendwiseColors {
    val surfaceOverlay = if (isDark) Color.White.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.60f)
    val surfaceElevated = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.80f)
    val surfaceSubtle = if (isDark) Color.White.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.45f)
    val surfaceBorder = if (isDark) spec.accent.copy(alpha = 0.25f) else spec.primary.copy(alpha = 0.25f)
    val inputFill = if (isDark) Color.Black.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.80f)
    val solidSurface = if (isDark) lerp(spec.background, Color.White, 0.07f) else lerp(spec.background, Color.White, 0.60f)
    val borderBrush = Brush.verticalGradient(
        colors = listOf(surfaceBorder, surfaceBorder.copy(alpha = 0.18f), surfaceBorder.copy(alpha = 0.08f))
    )
    val lensBorderBrush = Brush.verticalGradient(
        colors = listOf(surfaceBorder.copy(alpha = 0.45f), surfaceBorder, surfaceBorder.copy(alpha = 0.12f))
    )

    val income = if (isDark) IncomeDark else IncomeLight
    val expense = if (isDark) ExpenseDark else ExpenseLight
    val warning = if (isDark) WarningDark else WarningLight

    return SpendwiseColors(
        themeId = spec.id,
        isDark = isDark,
        background = spec.background,
        backgroundEnd = spec.backgroundEnd,
        backgroundGlow = spec.backgroundGlow,
        glowAlpha = spec.glowAlpha,
        surface = surfaceOverlay,
        surfaceBorder = surfaceBorder,
        primary = spec.primary,
        onPrimary = spec.onPrimary,
        accent = spec.accent,
        textPrimary = spec.textPrimary,
        textMuted = spec.textMuted,
        inputFill = inputFill,
        inputBorder = spec.inputBorder,
        income = income,
        expense = expense,
        warning = warning,
        chartColors = spec.chartColors,
        logoTileStart = spec.logoTileStart,
        logoTileEnd = spec.logoTileEnd,
        logoInk = spec.logoInk,
        pageBackgroundStart = spec.background,
        pageBackgroundEnd = spec.backgroundEnd,
        pageBackgroundBrush = Brush.verticalGradient(listOf(spec.background, spec.backgroundEnd)),
        glowPrimary = spec.backgroundGlow,
        glowSecondary = spec.accent,
        glassFill = surfaceOverlay,
        glassFillElevated = surfaceElevated,
        glassFillSubtle = surfaceSubtle,
        glassBorderBrush = borderBrush,
        glassLensBorderBrush = lensBorderBrush,
        solidSurface = solidSurface,
        solidSurfaceElevated = spec.solidSurfaceElevated,
        textSecondary = spec.textMuted,
        textDisabled = spec.textMuted.copy(alpha = 0.6f),
        primaryBrand = spec.primary,
        primaryButtonBg = spec.primary,
        primaryButtonText = spec.onPrimary,
        secondaryButtonOutline = spec.accent,
        accentGold = spec.accent,
        accentGoldText = spec.accent,
        inputBg = inputFill,
        inputBorderFocused = spec.accent,
        inputPlaceholder = spec.textMuted,
        bottomBarGlass = solidSurface.copy(alpha = 0.90f),
        bottomBarBorderBrush = borderBrush,
        bottomBarActive = spec.primary,
        bottomBarInactive = spec.textMuted,
        bottomBarAddButton = spec.primary,
        bottomBarAddIcon = spec.onPrimary,
        categoryColors = spec.chartColors
    )
}

val DarkSpendwiseColors = buildSpendwiseColors(defaultDarkSpec, isDark = true)
val LightSpendwiseColors = buildSpendwiseColors(defaultLightSpec, isDark = false)

val LocalSpendwiseColors = staticCompositionLocalOf { DarkSpendwiseColors }

val androidx.compose.material3.MaterialTheme.spendwiseColors: SpendwiseColors
    @Composable
    @ReadOnlyComposable
    get() = LocalSpendwiseColors.current

// --- Legacy Aliases Mapped to Royal Plum Defaults for Smooth Migration ---
val GlassFillLight = LightGlassFill
val GlassFillElevatedLight = LightGlassFillElevated
val GlassFillSubtleLight = LightGlassFillSubtle
val GlassFillDark = DarkGlassFill
val GlassFillElevatedDark = DarkGlassFillElevated
val GlassFillSubtleDark = DarkGlassFillSubtle
val SolidFallbackLight = LightSpendwiseColors.solidSurface
val SolidFallbackDark = DarkSpendwiseColors.solidSurface
val AppleIndigo = Plum700
val AppleIndigoLight = Gold500
val AppleIndigoDark = Plum900
val IncomeEmerald = IncomeLight
val IncomeEmeraldLuminous = IncomeDark
val ExpenseRose = ExpenseLight
val ExpenseRoseLuminous = ExpenseDark
val WarningAmber = WarningDark
val TravelCyan = Gold500
val TextPrimaryDark = Cream50
val TextMutedDark = Taupe300
val TextTertiaryDark = Taupe500
val TextPrimaryLight = Plum900
val TextMutedLight = Taupe700
val TextTertiaryLight = Taupe500
val DarkSurface1 = DarkSpendwiseColors.solidSurface
val DarkBorder = DarkSpendwiseColors.surfaceBorder
val LightBorder = LightSpendwiseColors.surfaceBorder
val IndigoPrimary = Plum700
val IndigoPrimaryLight = Gold500
val BrandGold = Gold500
