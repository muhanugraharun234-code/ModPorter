package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Stable
class CreeperExplosionController(
    private val hapticFeedback: HapticFeedback?
) {
    internal val activeExplosions = mutableStateListOf<CreeperExplosionInstance>()
    internal var screenShakeToken by mutableStateOf(0L)
        private set

    fun triggerAt(rootOffset: Offset, label: String = "BOOM!") {
        val id = System.nanoTime()
        activeExplosions.add(
            CreeperExplosionInstance(
                id = id,
                origin = rootOffset,
                label = label,
                particles = generateBlastParticles(id)
            )
        )
        hapticFeedback?.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    internal fun notifyDetonated() {
        screenShakeToken = System.nanoTime()
        hapticFeedback?.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    internal fun removeExplosion(id: Long) {
        activeExplosions.removeAll { it.id == id }
    }

    private fun generateBlastParticles(seed: Long): List<BlastParticle> {
        val rng = Random(seed)
        val palette = listOf(
            Color(0xFFEDF2F7), // white smoke
            Color(0xFFB0BEC5), // ash gray
            Color(0xFF546E7A), // dark smoke
            Color(0xFF4CAF50), // creeper green chunk
            Color(0xFF81C784), // light creeper pixel
            Color(0xFFFFB74D), // ember orange
            Color(0xFFFF6B6B)  // blast spark
        )
        return List(24) { idx ->
            val angle = (idx / 24.0) * (2.0 * PI) + rng.nextDouble(-0.22, 0.22)
            val speed = rng.nextFloat() * 145f + 55f
            BlastParticle(
                angleRad = angle.toFloat(),
                speedPx = speed,
                sizeDp = rng.nextFloat() * 9f + 5f,
                color = palette[rng.nextInt(palette.size)],
                isSmoke = idx % 3 == 0,
                rotationSpeed = rng.nextFloat() * 180f - 90f
            )
        }
    }
}

internal data class BlastParticle(
    val angleRad: Float,
    val speedPx: Float,
    val sizeDp: Float,
    val color: Color,
    val isSmoke: Boolean,
    val rotationSpeed: Float
)

internal data class CreeperExplosionInstance(
    val id: Long,
    val origin: Offset,
    val label: String,
    val particles: List<BlastParticle>
)

val LocalCreeperExplosionController = compositionLocalOf<CreeperExplosionController?> { null }

@Composable
fun ProvideCreeperExplosionHost(
    modifier: Modifier = Modifier,
    onScreenShake: () -> Unit = {},
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val controller = remember(haptic) { CreeperExplosionController(haptic) }
    var overlaySize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(controller.screenShakeToken) {
        if (controller.screenShakeToken != 0L) {
            onScreenShake()
        }
    }

    CompositionLocalProvider(LocalCreeperExplosionController provides controller) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .onGloballyPositioned { overlaySize = it.size }
        ) {
            content()

            // Non-blocking overlay rendering active Creeper explosions above all UI
            if (controller.activeExplosions.isNotEmpty()) {
                Box(modifier = Modifier.fillMaxSize()) {
                    controller.activeExplosions.forEach { instance ->
                        CreeperExplosionEffect(
                            instance = instance,
                            bounds = overlaySize,
                            onDetonate = { controller.notifyDetonated() },
                            onFinished = { controller.removeExplosion(instance.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CreeperExplosionEffect(
    instance: CreeperExplosionInstance,
    bounds: IntSize,
    onDetonate: () -> Unit,
    onFinished: () -> Unit
) {
    // 0f..0.42f = Creeper fuse swell + white flash, 0.42f..1f = Explosion shockwave + pixel debris
    val progress = remember(instance.id) { Animatable(0f) }
    val density = LocalDensity.current

    LaunchedEffect(instance.id) {
        // Fuse phase
        progress.animateTo(
            targetValue = 0.42f,
            animationSpec = tween(durationMillis = 420, easing = LinearEasing)
        )
        onDetonate()
        // Blast phase
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing)
        )
        delay(40)
        onFinished()
    }

    val t = progress.value
    val marginPx = with(density) { 44.dp.toPx() }
    val clampedX = if (bounds.width > 0) {
        instance.origin.x.coerceIn(marginPx, (bounds.width - marginPx).coerceAtLeast(marginPx))
    } else {
        instance.origin.x
    }
    val clampedY = if (bounds.height > 0) {
        instance.origin.y.coerceIn(marginPx, (bounds.height - marginPx).coerceAtLeast(marginPx))
    } else {
        instance.origin.y
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(clampedX, clampedY)
        if (t < 0.42f) {
            // Phase 1: Creeper appears, swells, jitters, and flashes white before detonation
            val fuseT = (t / 0.42f).coerceIn(0f, 1f)
            val swellScale = 0.85f + fuseT * 0.52f
            val flashOn = ((fuseT * 7f).toInt() % 2 == 1)
            val jitterX = sin(fuseT * 42f) * 3.5.dp.toPx() * fuseT
            val jitterY = cos(fuseT * 36f) * 2.dp.toPx() * fuseT
            val creeperCenter = Offset(center.x + jitterX, center.y - 16.dp.toPx() + jitterY)

            // Danger fuse ring around the target
            drawCircle(
                color = if (flashOn) Color.White.copy(alpha = 0.65f) else Color(0xFF4CAF50).copy(alpha = 0.45f),
                radius = (26.dp.toPx() * (1f + fuseT * 0.45f)),
                center = creeperCenter,
                style = Stroke(width = 2.5.dp.toPx())
            )

            drawPixelCreeper(
                center = creeperCenter,
                pixelSize = 4.dp.toPx() * swellScale,
                whiteFlashAlpha = if (flashOn) 0.78f else 0f
            )
        } else {
            // Phase 2: Blast flash, shockwave rings, and voxel smoke/debris burst
            val blastT = ((t - 0.42f) / 0.58f).coerceIn(0f, 1f)
            val blastCenter = Offset(center.x, center.y - 14.dp.toPx())

            // Initial bright core flash
            if (blastT < 0.35f) {
                val flashAlpha = (1f - blastT / 0.35f) * 0.9f
                drawCircle(
                    color = Color(0xFFFFF8E1).copy(alpha = flashAlpha),
                    radius = 24.dp.toPx() + blastT * 95.dp.toPx(),
                    center = blastCenter
                )
            }

            // Expanding blast shockwave ring
            val ringAlpha = (1f - blastT).coerceIn(0f, 1f) * 0.75f
            drawCircle(
                color = Color(0xFFFFB74D).copy(alpha = ringAlpha),
                radius = 18.dp.toPx() + blastT * 88.dp.toPx(),
                center = blastCenter,
                style = Stroke(width = (5.dp.toPx() * (1f - blastT)).coerceAtLeast(1f))
            )

            // Secondary emerald/white puff ring
            drawCircle(
                color = Color.White.copy(alpha = ringAlpha * 0.55f),
                radius = 12.dp.toPx() + blastT * 64.dp.toPx(),
                center = blastCenter,
                style = Stroke(width = (3.dp.toPx() * (1f - blastT)).coerceAtLeast(1f))
            )

            // Voxel particles flying outward with subtle gravity
            val gravityPx = 90.dp.toPx() * blastT * blastT
            instance.particles.forEach { p ->
                val dist = p.speedPx * blastT * (if (p.isSmoke) 0.85f else 1.1f)
                val px = blastCenter.x + cos(p.angleRad) * dist
                val py = blastCenter.y + sin(p.angleRad) * dist + gravityPx * (if (p.isSmoke) -0.25f else 0.75f)
                val fade = (1f - blastT).coerceIn(0f, 1f)
                val sizePx = p.sizeDp.dp.toPx() * (if (p.isSmoke) (0.9f + blastT * 0.8f) else (1f - blastT * 0.4f))
                drawRect(
                    color = p.color.copy(alpha = fade * if (p.isSmoke) 0.78f else 0.95f),
                    topLeft = Offset(px - sizePx / 2f, py - sizePx / 2f),
                    size = Size(sizePx, sizePx)
                )
            }
        }
    }
}

private fun DrawScope.drawPixelCreeper(
    center: Offset,
    pixelSize: Float,
    whiteFlashAlpha: Float
) {
    // Classic 8x12 iconic Creeper head + upper torso pixel silhouette
    val rows = arrayOf(
        "LGDGDLGD",
        "GDGGGGDG",
        "DBBGGDBB",
        "DBBGGDBB",
        "GGGBBGGG",
        "GGBBBBGG",
        "GGBBBBGG",
        "GGBGGBGG",
        ".DGGGGD.",
        ".GGDDGG.",
        ".DGGGGD.",
        ".GDGGDG."
    )
    val totalW = 8 * pixelSize
    val totalH = rows.size * pixelSize
    val startX = center.x - totalW / 2f
    val startY = center.y - totalH / 2f

    // Subtle dark drop shadow
    drawRect(
        color = Color(0x66000000),
        topLeft = Offset(startX + 2f, startY + 2f),
        size = Size(totalW, totalH)
    )

    rows.forEachIndexed { r, row ->
        row.forEachIndexed { c, ch ->
            if (ch != '.') {
                val baseColor = when (ch) {
                    'L' -> Color(0xFF81C784)
                    'G' -> Color(0xFF4CAF50)
                    'D' -> Color(0xFF2E7D32)
                    'B' -> Color(0xFF101414)
                    else -> Color(0xFF4CAF50)
                }
                val finalColor = if (whiteFlashAlpha > 0f && ch != 'B') {
                    blendWhite(baseColor, whiteFlashAlpha)
                } else {
                    baseColor
                }
                drawRect(
                    color = finalColor,
                    topLeft = Offset(startX + c * pixelSize, startY + r * pixelSize),
                    size = Size(pixelSize + 0.6f, pixelSize + 0.6f)
                )
            }
        }
    }
}

private fun blendWhite(color: Color, alpha: Float): Color {
    return Color(
        red = color.red + (1f - color.red) * alpha,
        green = color.green + (1f - color.green) * alpha,
        blue = color.blue + (1f - color.blue) * alpha,
        alpha = color.alpha
    )
}
