package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * Floating Minecraft XP orbs & Nether/Ender-style voxel sparks drifting upward.
 */
@Composable
fun MinecraftFloatingParticles(
    modifier: Modifier = Modifier,
    particleCount: Int = 14
) {
    val transition = rememberInfiniteTransition(label = "mc_particles")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "particle_phase"
    )

    val seeds = remember(particleCount) {
        List(particleCount) { idx ->
            ParticleSeed(
                xRatio = ((idx * 37 + 13) % 100) / 100f,
                yOffset = ((idx * 53 + 7) % 100) / 100f,
                sizeDp = 3f + (idx % 4) * 1.8f,
                isXpOrb = idx % 3 == 0,
                isAmber = idx % 3 == 1
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        seeds.forEachIndexed { idx, seed ->
            val progress = (seed.yOffset + phase) % 1f
            val y = size.height * (1f - progress)
            val sway = sin((progress * 2f * PI + idx).toDouble()).toFloat() * 8.dp.toPx()
            val x = (size.width * seed.xRatio + sway).coerceIn(4f, size.width - 4f)
            val alpha = sin(progress * PI).toFloat().coerceIn(0f, 1f) * 0.55f
            val boxSize = seed.sizeDp.dp.toPx()

            val color = when {
                seed.isXpOrb -> Color(0xFF3DDC84)
                seed.isAmber -> Color(0xFFFFB74D)
                else -> Color(0xFF4FC3F7)
            }
            if (seed.isXpOrb) {
                drawCircle(
                    color = color.copy(alpha = alpha),
                    radius = boxSize * 0.65f,
                    center = Offset(x, y)
                )
            } else {
                drawRect(
                    color = color.copy(alpha = alpha),
                    topLeft = Offset(x - boxSize / 2f, y - boxSize / 2f),
                    size = Size(boxSize, boxSize)
                )
            }
        }
    }
}

private data class ParticleSeed(
    val xRatio: Float,
    val yOffset: Float,
    val sizeDp: Float,
    val isXpOrb: Boolean,
    val isAmber: Boolean
)

/**
 * Animated isometric voxel block transitioning between Java Amber and Bedrock Emerald.
 */
@Composable
fun AnimatedVoxelBridgeCube(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "voxel_cube")
    val bob by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bob"
    )
    val glowPulse by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glow"
    )

    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f + bob * 4.dp.toPx()
        val r = size.minDimension * 0.36f
        val halfW = r * 0.866f
        val halfH = r * 0.5f

        // Ambient portal glow behind block
        drawCircle(
            color = Color(0xFF3DDC84).copy(alpha = 0.16f * glowPulse),
            radius = r * 1.45f,
            center = Offset(cx, cy)
        )

        // Top face (Emerald Grass/Crystal)
        val topPath = Path().apply {
            moveTo(cx, cy - r)
            lineTo(cx + halfW, cy - halfH)
            lineTo(cx, cy)
            lineTo(cx - halfW, cy - halfH)
            close()
        }
        drawPath(topPath, Color(0xFF4EEB96))

        // Left face (Java Amber Forge)
        val leftPath = Path().apply {
            moveTo(cx - halfW, cy - halfH)
            lineTo(cx, cy)
            lineTo(cx, cy + r)
            lineTo(cx - halfW, cy + halfH)
            close()
        }
        drawPath(leftPath, Color(0xFFE68A1E))

        // Right face (Bedrock Deep Emerald)
        val rightPath = Path().apply {
            moveTo(cx + halfW, cy - halfH)
            lineTo(cx, cy)
            lineTo(cx, cy + r)
            lineTo(cx + halfW, cy + halfH)
            close()
        }
        drawPath(rightPath, Color(0xFF147A4B))

        // Pixel highlight edge
        drawLine(
            color = Color.White.copy(alpha = 0.45f * glowPulse),
            start = Offset(cx, cy - r),
            end = Offset(cx, cy),
            strokeWidth = 1.5.dp.toPx()
        )
    }
}

/**
 * Minecraft Enchantment Glint sweep modifier for active cards or primary buttons.
 */
@Composable
fun Modifier.enchantmentGlint(enabled: Boolean = true): Modifier {
    if (!enabled) return this
    val transition = rememberInfiniteTransition(label = "enchant_glint")
    val shift by transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "glint_shift"
    )
    return this.drawWithContent {
        drawContent()
        val startX = size.width * shift
        val brush = Brush.linearGradient(
            colors = listOf(
                Color.Transparent,
                Color(0x28A7F3C8),
                Color(0x38CE93D8),
                Color.Transparent
            ),
            start = Offset(startX - size.width * 0.25f, 0f),
            end = Offset(startX + size.width * 0.25f, size.height)
        )
        drawRect(brush = brush)
    }
}
