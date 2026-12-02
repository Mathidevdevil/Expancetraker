package com.spendwise.app.ui.components.glass

import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.spendwise.app.ui.theme.*
import kotlin.math.cos
import kotlin.math.sin

/**
 * Themed Aurora Canvas driven by MaterialTheme.spendwiseColors.
 * Dark mode: Deep background with soft backgroundGlow ambient blobs.
 * Light mode: Light tinted ground with soft ambient glows.
 * Respects Android "Reduce Motion" system setting.
 */
@Composable
fun AuroraBackground(
    modifier: Modifier = Modifier,
    isDark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.spendwiseColors
    val context = LocalContext.current
    val isReduceMotion = remember {
        try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
            scale == 0f
        } catch (_: Exception) {
            false
        }
    }

    // 25-second slow organic looping progress
    val infiniteTransition = rememberInfiniteTransition(label = "AuroraPlumTransition")
    val animProgress by if (!isReduceMotion) {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 25000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "AuroraPlumDrift"
        )
    } else {
        remember { mutableFloatStateOf(0.8f) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.pageBackgroundBrush)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height

            if (width > 0 && height > 0) {
                val orb1X = width * 0.15f + (width * 0.10f) * sin(animProgress.toDouble()).toFloat()
                val orb1Y = height * 0.15f + (height * 0.08f) * cos(animProgress.toDouble()).toFloat()
                val orb1Radius = width * 0.75f

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.backgroundGlow.copy(alpha = colors.glowAlpha),
                            colors.backgroundGlow.copy(alpha = colors.glowAlpha * 0.35f),
                            Color.Transparent
                        ),
                        center = Offset(orb1X, orb1Y),
                        radius = orb1Radius
                    ),
                    radius = orb1Radius,
                    center = Offset(orb1X, orb1Y)
                )

                val orb2X = width * 0.85f + (width * 0.08f) * cos((animProgress * 0.8).toDouble()).toFloat()
                val orb2Y = height * 0.82f + (height * 0.09f) * sin((animProgress * 0.8).toDouble()).toFloat()
                val orb2Radius = width * 0.65f

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.accent.copy(alpha = if (colors.isDark) 0.16f else 0.22f),
                            Color.Transparent
                        ),
                        center = Offset(orb2X, orb2Y),
                        radius = orb2Radius
                    ),
                    radius = orb2Radius,
                    center = Offset(orb2X, orb2Y)
                )
            }
        }

        content()
    }
}
