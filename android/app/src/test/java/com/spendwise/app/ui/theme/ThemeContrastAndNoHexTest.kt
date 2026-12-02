package com.spendwise.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class ThemeContrastAndNoHexTest {

    private fun linearize(channel: Float): Double {
        val c = channel.toDouble().coerceIn(0.0, 1.0)
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(color: Color): Double {
        return 0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)
    }

    private fun compositeOver(fg: Color, bg: Color): Color {
        val a = fg.alpha.coerceIn(0f, 1f)
        val invA = 1f - a
        return Color(
            red = fg.red * a + bg.red * invA,
            green = fg.green * a + bg.green * invA,
            blue = fg.blue * a + bg.blue * invA,
            alpha = 1f
        )
    }

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val opaqueBg = if (bg.alpha < 1f) compositeOver(bg, Color.Black) else bg
        val opaqueFg = if (fg.alpha < 1f) compositeOver(fg, opaqueBg) else fg
        val l1 = relativeLuminance(opaqueFg)
        val l2 = relativeLuminance(opaqueBg)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    @Test
    fun defaultsAndPersistenceWireKeysMatchSpec() {
        assertEquals(AppThemeId.ROYAL_PLUM, AppThemeId.fromWireKey(null))
        assertEquals(AppThemeId.ROYAL_PLUM, AppThemeId.fromWireKey("unknown_theme"))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromWireKey(null))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromWireKey("invalid"))

        assertEquals(6, AppThemeId.entries.size)
        AppThemeId.entries.forEach { themeId ->
            assertEquals(themeId, AppThemeId.fromWireKey(themeId.wireKey))
        }

        assertEquals(3, AppThemeMode.entries.size)
        AppThemeMode.entries.forEach { mode ->
            assertEquals(mode, AppThemeMode.fromWireKey(mode.wireKey))
        }
    }

    @Test
    fun allTwelveThemeModesMeetWcagAaAndChartContrast() {
        val failures = mutableListOf<String>()

        AppThemeId.entries.forEach { themeId ->
            listOf(true, false).forEach { isDark ->
                val modeName = if (isDark) "Dark" else "Light"
                val spec = ThemeRegistry.specFor(themeId, isDark = isDark)
                val colors = buildSpendwiseColors(spec, isDark = isDark)
                val compositedSurface = compositeOver(colors.surface, colors.background)

                val textPrimaryBg = contrastRatio(colors.textPrimary, colors.background)
                val textPrimarySurface = contrastRatio(colors.textPrimary, compositedSurface)
                val textMutedBg = contrastRatio(colors.textMuted, colors.background)
                val textMutedSurface = contrastRatio(colors.textMuted, compositedSurface)
                val accentSurface = contrastRatio(colors.accent, compositedSurface)
                val onPrimaryPrimary = contrastRatio(colors.onPrimary, colors.primary)
                val incomeSurface = contrastRatio(colors.income, compositedSurface)
                val expenseSurface = contrastRatio(colors.expense, compositedSurface)
                val warningSurface = contrastRatio(colors.warning, compositedSurface)

                println(
                    String.format(
                        "THEME_CONTRAST | %s (%s) | tp/bg=%.2f | tp/surf=%.2f | tm/bg=%.2f | tm/surf=%.2f | acc/surf=%.2f | onP/p=%.2f | inc=%.2f | exp=%.2f | warn=%.2f",
                        themeId.displayName,
                        modeName,
                        textPrimaryBg,
                        textPrimarySurface,
                        textMutedBg,
                        textMutedSurface,
                        accentSurface,
                        onPrimaryPrimary,
                        incomeSurface,
                        expenseSurface,
                        warningSurface
                    )
                )

                fun check(label: String, ratio: Double, minRatio: Double) {
                    if (ratio < minRatio) {
                        failures += "${themeId.displayName} ($modeName) $label = ${String.format("%.2f", ratio)}:1 (< $minRatio:1)"
                    }
                }

                check("textPrimary/background", textPrimaryBg, 4.5)
                check("textPrimary/surface", textPrimarySurface, 4.5)
                check("textMuted/background", textMutedBg, 4.5)
                check("textMuted/surface", textMutedSurface, 4.5)
                check("accent/surface", accentSurface, 4.5)
                check("onPrimary/primary", onPrimaryPrimary, 4.5)

                assertEquals(6, colors.chartColors.size)
                if (!isDark) {
                    colors.chartColors.forEachIndexed { idx, chartColor ->
                        val chartRatio = contrastRatio(chartColor, compositedSurface)
                        check("light chartColors[$idx]/surface", chartRatio, 3.0)
                    }
                }
            }
        }

        assertTrue("WCAG AA failures:\n${failures.joinToString("\n")}", failures.isEmpty())
    }

    @Test
    fun noHardcodedHexOrLegacyPaletteConstantsInScreensOrComponents() {
        val candidates = listOf(
            File("app/src/main/java/com/spendwise/app/ui"),
            File("src/main/java/com/spendwise/app/ui"),
            File("android/app/src/main/java/com/spendwise/app/ui")
        )
        val uiRoot = candidates.firstOrNull { it.exists() && it.isDirectory }
            ?: error("Could not locate ui source directory from working dir ${File(".").absolutePath}")

        val forbiddenPattern = Regex(
            """Color\(0x|#[0-9A-Fa-f]{3,8}|\bPlum(?:50|100|200|300|400|500|600|700|800|900|950)\b|\bGold(?:50|100|200|300|400|500|600|700|800|900)\b|\bCream(?:50|100|200|300|400|500)\b|\bTaupe(?:300|400|500|600)\b|\bAppleIndigo\w*|\bIncomeEmerald\b|\bExpenseRose\b|\bWarningAmber\b|\bEmeraldIncome\b|\bTextPrimary(?:Dark|Light)\b|\bTextMuted(?:Dark|Light)\b|\bTextTertiary(?:Dark|Light)\b|\bSolidFallback\w*|\bDarkGlass\w*|\bLightGlass\w*|\bGlassFill(?:Dark|Light)\b"""
        )

        val violations = mutableListOf<String>()
        uiRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { !it.invariantSeparatorsPath.contains("/ui/theme/") }
            .forEach { file ->
                file.readLines().forEachIndexed { index, line ->
                    val match = forbiddenPattern.find(line)
                    if (match != null) {
                        violations += "${file.invariantSeparatorsPath}:${index + 1}: matched '${match.value}'"
                    }
                }
            }

        assertTrue("Found hardcoded hex or legacy color tokens:\n${violations.joinToString("\n")}", violations.isEmpty())
    }
}
