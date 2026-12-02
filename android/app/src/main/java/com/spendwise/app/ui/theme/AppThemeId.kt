package com.spendwise.app.ui.theme

import androidx.compose.ui.graphics.Color

enum class AppThemeId(val wireKey: String, val displayName: String) {
    ROYAL_PLUM("royal_plum", "Royal Plum"),
    CHAMPAGNE_GOLD("champagne_gold", "Champagne Gold"),
    ROYAL_SAPPHIRE("royal_sapphire", "Royal Sapphire"),
    AMETHYST("amethyst", "Amethyst"),
    LAVENDER_ROSE("lavender_rose", "Lavender Rose"),
    MIDNIGHT_EMERALD("midnight_emerald", "Midnight Emerald");

    companion object {
        fun fromWireKey(raw: String?): AppThemeId =
            entries.firstOrNull { it.wireKey == raw } ?: ROYAL_PLUM
    }
}

enum class AppThemeMode(val wireKey: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromWireKey(raw: String?): AppThemeMode = when (raw) {
            "light" -> LIGHT
            "system" -> SYSTEM
            "dark" -> DARK
            else -> DARK
        }
    }
}

data class ThemePaletteSpec(
    val id: AppThemeId,
    val background: Color,
    val backgroundEnd: Color,
    val backgroundGlow: Color,
    val glowAlpha: Float,
    val primary: Color,
    val onPrimary: Color,
    val accent: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val inputBorder: Color,
    val solidSurfaceElevated: Color,
    val chartColors: List<Color>,
    val logoTileStart: Color,
    val logoTileEnd: Color,
    val logoInk: Color
)

object ThemeRegistry {
    val incomeDark = Color(0xFF7FD1A8)
    val expenseDark = Color(0xFFF1887A)
    val warningDark = Color(0xFFF2A65A)

    val incomeLight = Color(0xFF1E8A5E)
    val expenseLight = Color(0xFFB8372C)
    val warningLight = Color(0xFFB7650F)

    fun specFor(themeId: AppThemeId, isDark: Boolean): ThemePaletteSpec = when (themeId) {
        AppThemeId.ROYAL_PLUM -> if (isDark) ThemePaletteSpec(
            id = themeId,
            background = Color(0xFF1A0810),
            backgroundEnd = Color(0xFF2A0F1A),
            backgroundGlow = Color(0xFF7A2A3F),
            glowAlpha = 0.34f,
            primary = Color(0xFFD4AF6A),
            onPrimary = Color(0xFF2A0F1A),
            accent = Color(0xFFE8CC94),
            textPrimary = Color(0xFFFBF5EA),
            textMuted = Color(0xFFC4B8A4),
            inputBorder = Color(0xFF8F8272),
            solidSurfaceElevated = Color(0xFF3E1426),
            chartColors = listOf(
                Color(0xFF9C4259),
                Color(0xFFD4AF6A),
                Color(0xFFB9AD9A),
                Color(0xFFD98BA0),
                Color(0xFF8FB39A),
                Color(0xFF8A6A52)
            ),
            logoTileStart = Color(0xFF5A1A2E),
            logoTileEnd = Color(0xFF2A0F1A),
            logoInk = Color(0xFFD4AF6A)
        ) else ThemePaletteSpec(
            id = themeId,
            background = Color(0xFFF3E6D3),
            backgroundEnd = Color(0xFFFBF5EA),
            backgroundGlow = Color(0xFFD4AF6A),
            glowAlpha = 0.30f,
            primary = Color(0xFF5A1A2E),
            onPrimary = Color(0xFFFBF5EA),
            accent = Color(0xFF7A5A14),
            textPrimary = Color(0xFF2A0F1A),
            textMuted = Color(0xFF6B5F52),
            inputBorder = Color(0xFFB9AD9A),
            solidSurfaceElevated = Color(0xFFE9D8BF),
            chartColors = listOf(
                Color(0xFF9C4259),
                Color(0xFFB08433),
                Color(0xFF9B8A6E),
                Color(0xFFCF6C87),
                Color(0xFF669775),
                Color(0xFF8A6A52)
            ),
            logoTileStart = Color(0xFF5A1A2E),
            logoTileEnd = Color(0xFF2A0F1A),
            logoInk = Color(0xFFD4AF6A)
        )

        AppThemeId.CHAMPAGNE_GOLD -> if (isDark) ThemePaletteSpec(
            id = themeId,
            background = Color(0xFF2E1A05),
            backgroundEnd = Color(0xFF2E1A05),
            backgroundGlow = Color(0xFFA66B2E),
            glowAlpha = 0.34f,
            primary = Color(0xFFD1A450),
            onPrimary = Color(0xFF2E1A05),
            accent = Color(0xFFF2D7A4),
            textPrimary = Color(0xFFFFF5E1),
            textMuted = Color(0xFFC0B39F),
            inputBorder = Color(0xFF8E795E),
            solidSurfaceElevated = Color(0xFF5C3311),
            chartColors = listOf(
                Color(0xFFD1A450),
                Color(0xFFF2D7A4),
                Color(0xFFA66B2E),
                Color(0xFF38BDF8),
                Color(0xFFC98A9A),
                Color(0xFF5EBE97)
            ),
            logoTileStart = Color(0xFF5C3311),
            logoTileEnd = Color(0xFF2E1A05),
            logoInk = Color(0xFFF2D7A4)
        ) else ThemePaletteSpec(
            id = themeId,
            background = Color(0xFFFFF5E1),
            backgroundEnd = Color(0xFFFFFDF7),
            backgroundGlow = Color(0xFFD1A450),
            glowAlpha = 0.30f,
            primary = Color(0xFF5C3311),
            onPrimary = Color(0xFFFFF5E1),
            accent = Color(0xFF99622A),
            textPrimary = Color(0xFF2E1A05),
            textMuted = Color(0xFF695743),
            inputBorder = Color(0xFFC7B293),
            solidSurfaceElevated = Color(0xFFF5E5C6),
            chartColors = listOf(
                Color(0xFFB68730),
                Color(0xFFBC841B),
                Color(0xFFA66B2E),
                Color(0xFF0897D7),
                Color(0xFFC27A8C),
                Color(0xFF409F78)
            ),
            logoTileStart = Color(0xFF5C3311),
            logoTileEnd = Color(0xFF2E1A05),
            logoInk = Color(0xFFF2D7A4)
        )

        AppThemeId.ROYAL_SAPPHIRE -> if (isDark) ThemePaletteSpec(
            id = themeId,
            background = Color(0xFF091747),
            backgroundEnd = Color(0xFF091747),
            backgroundGlow = Color(0xFF1746A2),
            glowAlpha = 0.38f,
            primary = Color(0xFF3B82F6),
            onPrimary = Color(0xFF091747),
            accent = Color(0xFF7DB2FF),
            textPrimary = Color(0xFFE6F0FF),
            textMuted = Color(0xFFA4AFC8),
            inputBorder = Color(0xFF586B92),
            solidSurfaceElevated = Color(0xFF0D2C8E),
            chartColors = listOf(
                Color(0xFF3B82F6),
                Color(0xFF7DB2FF),
                Color(0xFFD1A450),
                Color(0xFFF472B6),
                Color(0xFF5EBE97),
                Color(0xFFA56DE2)
            ),
            logoTileStart = Color(0xFF0D2C8E),
            logoTileEnd = Color(0xFF091747),
            logoInk = Color(0xFF7DB2FF)
        ) else ThemePaletteSpec(
            id = themeId,
            background = Color(0xFFE6F0FF),
            backgroundEnd = Color(0xFFF5F9FF),
            backgroundGlow = Color(0xFF7DB2FF),
            glowAlpha = 0.30f,
            primary = Color(0xFF0D2C8E),
            onPrimary = Color(0xFFE6F0FF),
            accent = Color(0xFF1746A2),
            textPrimary = Color(0xFF091747),
            textMuted = Color(0xFF47547B),
            inputBorder = Color(0xFFA3B6DA),
            solidSurfaceElevated = Color(0xFFD3E3FC),
            chartColors = listOf(
                Color(0xFF3B82F6),
                Color(0xFF3D8CFF),
                Color(0xFFB4862F),
                Color(0xFFF14FA4),
                Color(0xFF3F9D77),
                Color(0xFFA56DE2)
            ),
            logoTileStart = Color(0xFF0D2C8E),
            logoTileEnd = Color(0xFF091747),
            logoInk = Color(0xFF7DB2FF)
        )

        AppThemeId.AMETHYST -> if (isDark) ThemePaletteSpec(
            id = themeId,
            background = Color(0xFF24103D),
            backgroundEnd = Color(0xFF24103D),
            backgroundGlow = Color(0xFF7038A5),
            glowAlpha = 0.36f,
            primary = Color(0xFFA56DE2),
            onPrimary = Color(0xFF24103D),
            accent = Color(0xFFD6B6F5),
            textPrimary = Color(0xFFF3E8FF),
            textMuted = Color(0xFFB5A7C5),
            inputBorder = Color(0xFF796295),
            solidSurfaceElevated = Color(0xFF4B1E7A),
            chartColors = listOf(
                Color(0xFFA56DE2),
                Color(0xFFD6B6F5),
                Color(0xFFF0A6CA),
                Color(0xFF38BDF8),
                Color(0xFFD1A450),
                Color(0xFF5EBE97)
            ),
            logoTileStart = Color(0xFF4B1E7A),
            logoTileEnd = Color(0xFF24103D),
            logoInk = Color(0xFFD6B6F5)
        ) else ThemePaletteSpec(
            id = themeId,
            background = Color(0xFFF3E8FF),
            backgroundEnd = Color(0xFFFAF5FF),
            backgroundGlow = Color(0xFFD6B6F5),
            glowAlpha = 0.40f,
            primary = Color(0xFF4B1E7A),
            onPrimary = Color(0xFFF3E8FF),
            accent = Color(0xFF7038A5),
            textPrimary = Color(0xFF24103D),
            textMuted = Color(0xFF5E4C73),
            inputBorder = Color(0xFFC0A9D8),
            solidSurfaceElevated = Color(0xFFE4D0FA),
            chartColors = listOf(
                Color(0xFFA56DE2),
                Color(0xFFAE6EEB),
                Color(0xFFE35C9E),
                Color(0xFF0795D4),
                Color(0xFFB2842F),
                Color(0xFF3F9D77)
            ),
            logoTileStart = Color(0xFF4B1E7A),
            logoTileEnd = Color(0xFF24103D),
            logoInk = Color(0xFFD6B6F5)
        )

        AppThemeId.LAVENDER_ROSE -> if (isDark) ThemePaletteSpec(
            id = themeId,
            background = Color(0xFF1B1530),
            backgroundEnd = Color(0xFF1B1530),
            backgroundGlow = Color(0xFF9C89B8),
            glowAlpha = 0.32f,
            primary = Color(0xFFF0A6CA),
            onPrimary = Color(0xFF1B1530),
            accent = Color(0xFFE7BCDE),
            textPrimary = Color(0xFFF2F4EE),
            textMuted = Color(0xFFB1B1B5),
            inputBorder = Color(0xFF6F6388),
            solidSurfaceElevated = Color(0xFF42355F),
            chartColors = listOf(
                Color(0xFFF0A6CA),
                Color(0xFF9C89B8),
                Color(0xFFB8BEDD),
                Color(0xFFE7BCDE),
                Color(0xFF5EBE97),
                Color(0xFFD1A450)
            ),
            logoTileStart = Color(0xFF9C89B8),
            logoTileEnd = Color(0xFF5E4B7E),
            logoInk = Color(0xFFFFFFFF)
        ) else ThemePaletteSpec(
            id = themeId,
            background = Color(0xFFF2F4EE),
            backgroundEnd = Color(0xFFFBFBF9),
            backgroundGlow = Color(0xFFF0A6CA),
            glowAlpha = 0.35f,
            primary = Color(0xFF5E4B7E),
            onPrimary = Color(0xFFFFFFFF),
            accent = Color(0xFF6B4E8C),
            textPrimary = Color(0xFF2A2140),
            textMuted = Color(0xFF5A5070),
            inputBorder = Color(0xFFB8BEDD),
            solidSurfaceElevated = Color(0xFFEAE2ED),
            chartColors = listOf(
                Color(0xFFE460A0),
                Color(0xFF9986B6),
                Color(0xFF818BC3),
                Color(0xFFCB6FB8),
                Color(0xFF409F78),
                Color(0xFFB4862F)
            ),
            logoTileStart = Color(0xFF9C89B8),
            logoTileEnd = Color(0xFF5E4B7E),
            logoInk = Color(0xFFFFFFFF)
        )

        AppThemeId.MIDNIGHT_EMERALD -> if (isDark) ThemePaletteSpec(
            id = themeId,
            background = Color(0xFF071D16),
            backgroundEnd = Color(0xFF071D16),
            backgroundGlow = Color(0xFF2E7D5B),
            glowAlpha = 0.35f,
            primary = Color(0xFF5EBE97),
            onPrimary = Color(0xFF071D16),
            accent = Color(0xFF9FE3C4),
            textPrimary = Color(0xFFD6F7E8),
            textMuted = Color(0xFF98B6A9),
            inputBorder = Color(0xFF476B5C),
            solidSurfaceElevated = Color(0xFF0E3B2E),
            chartColors = listOf(
                Color(0xFF5EBE97),
                Color(0xFF9FE3C4),
                Color(0xFFD1A450),
                Color(0xFFF472B6),
                Color(0xFF38BDF8),
                Color(0xFFA56DE2)
            ),
            logoTileStart = Color(0xFF174D38),
            logoTileEnd = Color(0xFF071D16),
            logoInk = Color(0xFF9FE3C4)
        ) else ThemePaletteSpec(
            id = themeId,
            background = Color(0xFFD6F7E8),
            backgroundEnd = Color(0xFFEFFDF7),
            backgroundGlow = Color(0xFF5EBE97),
            glowAlpha = 0.35f,
            primary = Color(0xFF0E3B2E),
            onPrimary = Color(0xFFD6F7E8),
            accent = Color(0xFF174D38),
            textPrimary = Color(0xFF071D16),
            textMuted = Color(0xFF415A51),
            inputBorder = Color(0xFF8BBFA8),
            solidSurfaceElevated = Color(0xFFBEEAD6),
            chartColors = listOf(
                Color(0xFF3F9D77),
                Color(0xFF2FA16D),
                Color(0xFFB4862F),
                Color(0xFFF14FA4),
                Color(0xFF0897D7),
                Color(0xFFA56DE2)
            ),
            logoTileStart = Color(0xFF174D38),
            logoTileEnd = Color(0xFF071D16),
            logoInk = Color(0xFF9FE3C4)
        )
    }
}
