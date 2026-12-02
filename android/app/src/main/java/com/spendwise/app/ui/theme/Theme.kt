package com.spendwise.app.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Composable
fun SpendwiseTheme(
    themeId: AppThemeId = AppThemeId.ROYAL_PLUM,
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val targetSpec = ThemeRegistry.specFor(themeId, isDark = darkTheme)
    val base = buildSpendwiseColors(targetSpec, isDark = darkTheme)
    val animSpec = tween<Color>(durationMillis = 250)

    val animBg by animateColorAsState(base.background, animSpec, label = "bg")
    val animBgEnd by animateColorAsState(base.backgroundEnd, animSpec, label = "bgEnd")
    val animGlow by animateColorAsState(base.backgroundGlow, animSpec, label = "glow")
    val animSurface by animateColorAsState(base.surface, animSpec, label = "surface")
    val animSurfaceBorder by animateColorAsState(base.surfaceBorder, animSpec, label = "surfaceBorder")
    val animPrimary by animateColorAsState(base.primary, animSpec, label = "primary")
    val animOnPrimary by animateColorAsState(base.onPrimary, animSpec, label = "onPrimary")
    val animAccent by animateColorAsState(base.accent, animSpec, label = "accent")
    val animTextPrimary by animateColorAsState(base.textPrimary, animSpec, label = "textPrimary")
    val animTextMuted by animateColorAsState(base.textMuted, animSpec, label = "textMuted")
    val animInputFill by animateColorAsState(base.inputFill, animSpec, label = "inputFill")
    val animInputBorder by animateColorAsState(base.inputBorder, animSpec, label = "inputBorder")
    val animSolidSurface by animateColorAsState(base.solidSurface, animSpec, label = "solidSurface")
    val animSolidElevated by animateColorAsState(base.solidSurfaceElevated, animSpec, label = "solidElevated")
    val animIncome by animateColorAsState(base.income, animSpec, label = "income")
    val animExpense by animateColorAsState(base.expense, animSpec, label = "expense")
    val animWarning by animateColorAsState(base.warning, animSpec, label = "warning")
    val animLogoStart by animateColorAsState(base.logoTileStart, animSpec, label = "logoStart")
    val animLogoEnd by animateColorAsState(base.logoTileEnd, animSpec, label = "logoEnd")
    val animLogoInk by animateColorAsState(base.logoInk, animSpec, label = "logoInk")

    val borderBrush = Brush.verticalGradient(
        colors = listOf(animSurfaceBorder, animSurfaceBorder.copy(alpha = 0.18f), animSurfaceBorder.copy(alpha = 0.08f))
    )
    val lensBorderBrush = Brush.verticalGradient(
        colors = listOf(animSurfaceBorder.copy(alpha = 0.45f), animSurfaceBorder, animSurfaceBorder.copy(alpha = 0.12f))
    )

    val animatedColors = base.copy(
        background = animBg,
        backgroundEnd = animBgEnd,
        backgroundGlow = animGlow,
        surface = animSurface,
        surfaceBorder = animSurfaceBorder,
        primary = animPrimary,
        onPrimary = animOnPrimary,
        accent = animAccent,
        textPrimary = animTextPrimary,
        textMuted = animTextMuted,
        inputFill = animInputFill,
        inputBorder = animInputBorder,
        income = animIncome,
        expense = animExpense,
        warning = animWarning,
        logoTileStart = animLogoStart,
        logoTileEnd = animLogoEnd,
        logoInk = animLogoInk,
        pageBackgroundStart = animBg,
        pageBackgroundEnd = animBgEnd,
        pageBackgroundBrush = Brush.verticalGradient(listOf(animBg, animBgEnd)),
        glowPrimary = animGlow,
        glowSecondary = animAccent,
        glassFill = animSurface,
        glassBorderBrush = borderBrush,
        glassLensBorderBrush = lensBorderBrush,
        solidSurface = animSolidSurface,
        solidSurfaceElevated = animSolidElevated,
        textSecondary = animTextMuted,
        textDisabled = animTextMuted.copy(alpha = 0.6f),
        primaryBrand = animPrimary,
        primaryButtonBg = animPrimary,
        primaryButtonText = animOnPrimary,
        secondaryButtonOutline = animAccent,
        accentGold = animAccent,
        accentGoldText = animAccent,
        inputBg = animInputFill,
        inputBorderFocused = animAccent,
        inputPlaceholder = animTextMuted,
        bottomBarGlass = animSolidSurface.copy(alpha = 0.90f),
        bottomBarBorderBrush = borderBrush,
        bottomBarActive = animPrimary,
        bottomBarInactive = animTextMuted,
        bottomBarAddButton = animPrimary,
        bottomBarAddIcon = animOnPrimary
    )

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = animPrimary,
            onPrimary = animOnPrimary,
            primaryContainer = animSolidElevated,
            onPrimaryContainer = animTextPrimary,
            secondary = animIncome,
            onSecondary = animOnPrimary,
            secondaryContainer = animSolidElevated,
            onSecondaryContainer = animTextPrimary,
            tertiary = animAccent,
            onTertiary = animOnPrimary,
            background = animBg,
            onBackground = animTextPrimary,
            surface = animSolidSurface,
            onSurface = animTextPrimary,
            surfaceVariant = animSolidElevated,
            onSurfaceVariant = animTextMuted,
            outline = animSurfaceBorder,
            outlineVariant = animInputBorder,
            error = animExpense,
            onError = animOnPrimary
        )
    } else {
        lightColorScheme(
            primary = animPrimary,
            onPrimary = animOnPrimary,
            primaryContainer = animSolidElevated,
            onPrimaryContainer = animTextPrimary,
            secondary = animIncome,
            onSecondary = Color.White,
            secondaryContainer = animSolidElevated,
            onSecondaryContainer = animTextPrimary,
            tertiary = animAccent,
            onTertiary = Color.White,
            background = animBg,
            onBackground = animTextPrimary,
            surface = animSolidSurface,
            onSurface = animTextPrimary,
            surfaceVariant = animSolidElevated,
            onSurfaceVariant = animTextMuted,
            outline = animSurfaceBorder,
            outlineVariant = animInputBorder,
            error = animExpense,
            onError = Color.White
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                window.statusBarColor = Color.Transparent.toArgb()
                window.navigationBarColor = Color.Transparent.toArgb()
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !darkTheme
                insetsController.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalSpendwiseColors provides animatedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}
