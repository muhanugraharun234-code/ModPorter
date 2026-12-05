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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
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

/**
 * Clean animated RGB perimeter border for inner tables, stat grids, and preview boxes
 * inside the app (never placed on outer screen-edge cards).
 */
@Composable
fun Modifier.rgbTableBorder(
    enabled: Boolean = true,
    cornerRadiusDp: Float = 12f,
    strokeWidthDp: Float = 1.6f,
    phaseOffset: Float = 0f
): Modifier {
    if (!enabled) return this
    val transition = rememberInfiniteTransition(label = "table_rgb_border")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "table_rgb_phase"
    )

    return this.drawWithContent {
        drawContent()
        val p = (phase + phaseOffset) % 1f
        val c1 = hsvColor(p, 0.85f)
        val c2 = hsvColor((p + 0.25f) % 1f, 0.85f)
        val c3 = hsvColor((p + 0.50f) % 1f, 0.85f)
        val c4 = hsvColor((p + 0.75f) % 1f, 0.85f)
        val strokePx = strokeWidthDp.dp.toPx()
        val halfStroke = strokePx / 2f
        val radiusPx = cornerRadiusDp.dp.toPx()

        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(c1, c2, c3, c4, c1),
                start = Offset(0f, 0f),
                end = Offset(size.width, size.height)
            ),
            topLeft = Offset(halfStroke, halfStroke),
            size = Size(
                (size.width - strokePx).coerceAtLeast(1f),
                (size.height - strokePx).coerceAtLeast(1f)
            ),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(radiusPx, radiusPx),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx)
        )
    }
}

private fun hsvColor(hueZeroToOne: Float, alpha: Float): Color {
    val h = (hueZeroToOne % 1f) * 360f
    return Color.hsv(hue = h, saturation = 0.82f, value = 0.96f, alpha = alpha)
}

/**
 * High-detail Deep Dark / Ancient City animated banner showing articulated pixel-art Steve
 * (with Enchanted Diamond Sword & sweat drops) sprinting while chased by a towering,
 * voxel-textured Minecraft Warden with branching acoustic sculk antlers, curved ribcage
 * Soul Core heartbeat, hulking bone-plated arms, and Sonic Boom shockwave rings.
 */
@Composable
fun SteveWardenChaseBanner(
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "steve_warden_chase")
    val chaseProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "chase_x"
    )
    val runCycle by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 360, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "run_cycle"
    )
    val heartbeatPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sculk_heartbeat"
    )
    val sonicWave by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1750, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sonic_wave"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val floorHeight = 12.dp.toPx()
        val floorY = h - floorHeight

        // Double-beat Warden heartbeat pulse (lub-dub)
        val sculkPulse = when {
            heartbeatPhase < 0.18f -> 0.45f + (heartbeatPhase / 0.18f) * 0.55f
            heartbeatPhase < 0.34f -> 1f - ((heartbeatPhase - 0.18f) / 0.16f) * 0.45f
            heartbeatPhase < 0.50f -> 0.55f + ((heartbeatPhase - 0.34f) / 0.16f) * 0.45f
            else -> 1f - ((heartbeatPhase - 0.50f) / 0.50f) * 0.65f
        }.coerceIn(0.35f, 1f)

        // 1. Deep Dark Ancient City sky + eerie bioluminescent mist
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF03070C), Color(0xFF07111A), Color(0xFF0B1C26))
            ),
            size = Size(w, h)
        )

        // Background Ancient City Deepslate pillars & reinforced arches (parallax)
        val pillarSpacing = 78.dp.toPx()
        val pillarScroll = (chaseProgress * w * 0.55f) % pillarSpacing
        val pillarCount = (w / pillarSpacing).toInt() + 3
        for (i in 0 until pillarCount) {
            val px = i * pillarSpacing - pillarScroll
            val pillarH = if (i % 2 == 0) h * 0.76f else h * 0.56f
            val pw = 18.dp.toPx()
            drawRect(
                color = Color(0xFF0B1520),
                topLeft = Offset(px, floorY - pillarH),
                size = Size(pw, pillarH)
            )
            // Deepslate brick trim
            drawRect(
                color = Color(0xFF132433),
                topLeft = Offset(px, floorY - pillarH),
                size = Size(pw, 4.dp.toPx())
            )
            if (i % 2 == 0) {
                // Soul lantern glowing on pillar
                drawRect(
                    color = Color(0xFF00E5FF).copy(alpha = 0.18f * sculkPulse),
                    topLeft = Offset(px + 3.dp.toPx(), floorY - pillarH + 7.dp.toPx()),
                    size = Size(12.dp.toPx(), 12.dp.toPx())
                )
                drawRect(
                    color = Color(0xFF84FFFF).copy(alpha = 0.55f * sculkPulse),
                    topLeft = Offset(px + 6.dp.toPx(), floorY - pillarH + 10.dp.toPx()),
                    size = Size(6.dp.toPx(), 6.dp.toPx())
                )
            }
        }

        // 2. Textured Deepslate & Sculk floor blocks + glowing sculk sensors
        val tileW = 20.dp.toPx()
        val tileScroll = (chaseProgress * w * 1.55f) % tileW
        val tileCount = (w / tileW).toInt() + 3
        for (i in 0 until tileCount) {
            val tx = i * tileW - tileScroll
            val isAlt = i % 2 == 0
            drawRect(
                color = if (isAlt) Color(0xFF121F2B) else Color(0xFF182836),
                topLeft = Offset(tx, floorY),
                size = Size(tileW - 1.dp.toPx(), floorHeight)
            )
            drawRect(
                color = if (i % 3 == 0) Color(0xFF0B303D) else Color(0xFF213546),
                topLeft = Offset(tx, floorY),
                size = Size(tileW - 1.dp.toPx(), 3.dp.toPx())
            )
            if (i % 3 == 0) {
                drawRect(
                    color = Color(0xFF00E5FF).copy(alpha = 0.55f * sculkPulse),
                    topLeft = Offset(tx + 4.dp.toPx(), floorY + 1.dp.toPx()),
                    size = Size(8.dp.toPx(), 2.5.dp.toPx())
                )
                // Mini animated sculk sensor tendril
                val tendrilTilt = sin(runCycle + i).toFloat() * 1.5.dp.toPx()
                drawRect(
                    color = Color(0xFF18FFFF).copy(alpha = 0.55f * sculkPulse),
                    topLeft = Offset(tx + 7.dp.toPx() + tendrilTilt, floorY - 4.dp.toPx()),
                    size = Size(2.5.dp.toPx(), 4.dp.toPx())
                )
            }
        }

        // Compute character positions across the stage
        val span = w + 230.dp.toPx()
        val steveX = -36.dp.toPx() + chaseProgress * span
        val lungeOffset = sin(chaseProgress * 4f * PI).toFloat() * 12.dp.toPx()
        val wardenX = steveX - 92.dp.toPx() + lungeOffset

        // Eerie radial Darkness aura & pulsing Soul glow behind Warden
        val wardenCoreCenter = Offset(wardenX + 3.dp.toPx(), floorY - 32.dp.toPx())
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF00E5FF).copy(alpha = 0.28f * sculkPulse),
                    Color(0xFF006064).copy(alpha = 0.14f * sculkPulse),
                    Color.Transparent
                ),
                center = wardenCoreCenter,
                radius = 48.dp.toPx()
            ),
            radius = 48.dp.toPx(),
            center = wardenCoreCenter
        )

        // Trailing floating soul particles behind the charging Warden
        for (p in 0..4) {
            val particleShift = ((sonicWave + p * 0.22f) % 1f)
            val px = wardenX - 18.dp.toPx() - particleShift * 26.dp.toPx()
            val py = floorY - (14 + p * 9).dp.toPx() - sin(particleShift * PI).toFloat() * 6.dp.toPx()
            val pAlpha = (1f - particleShift) * 0.65f
            drawRect(
                color = if (p % 2 == 0) Color(0xFF00E5FF).copy(alpha = pAlpha) else Color(0xFF84FFFF).copy(alpha = pAlpha),
                topLeft = Offset(px, py),
                size = Size(3.dp.toPx(), 3.dp.toPx())
            )
        }

        // 3. Minecraft-style Sonic Boom rings firing from Warden's ribcage toward Steve
        if (sonicWave < 0.85f) {
            val waveProgress = sonicWave / 0.85f
            val beamStartX = wardenX + 12.dp.toPx()
            val beamEndX = beamStartX + waveProgress * 68.dp.toPx()
            val beamY = floorY - 32.dp.toPx()
            val waveAlpha = (1f - waveProgress) * 0.9f

            // Inner glowing sonic core beam
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF00E5FF).copy(alpha = waveAlpha * 0.35f),
                        Color(0xFF84FFFF).copy(alpha = waveAlpha * 0.75f)
                    ),
                    startX = beamStartX,
                    endX = beamEndX
                ),
                start = Offset(beamStartX, beamY),
                end = Offset(beamEndX, beamY),
                strokeWidth = 3.dp.toPx()
            )

            // 3 staggered glowing Sonic Boom rings
            for (ringIdx in 0..2) {
                val ringT = (waveProgress - ringIdx * 0.14f).coerceIn(0f, 1f)
                if (ringT > 0.02f) {
                    val rx = beamStartX + ringT * 66.dp.toPx()
                    val radiusY = 5.5.dp.toPx() + ringT * 10.dp.toPx()
                    val radiusX = 3.2.dp.toPx() + ringT * 3.8.dp.toPx()
                    val alpha = (1f - ringT) * (0.9f - ringIdx * 0.2f)
                    drawOval(
                        color = Color(0xFF00E5FF).copy(alpha = alpha),
                        topLeft = Offset(rx - radiusX, beamY - radiusY),
                        size = Size(radiusX * 2f, radiusY * 2f),
                        style = Stroke(width = 2.6.dp.toPx())
                    )
                    drawOval(
                        color = Color(0xFFE0F7FA).copy(alpha = alpha * 0.85f),
                        topLeft = Offset(rx - radiusX * 0.65f, beamY - radiusY * 0.65f),
                        size = Size(radiusX * 1.3f, radiusY * 1.3f),
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                }
            }
        }

        // 4. Speed lines & dust puffs behind Steve
        val dustShift = (sin(runCycle) * 4f).dp.toPx()
        drawRect(
            color = Color(0xFF80CBC4).copy(alpha = 0.45f),
            topLeft = Offset(steveX - 18.dp.toPx() - dustShift, floorY - 4.dp.toPx()),
            size = Size(5.dp.toPx(), 4.dp.toPx())
        )
        drawRect(
            color = Color(0xFFB2DFDB).copy(alpha = 0.3f),
            topLeft = Offset(steveX - 28.dp.toPx(), floorY - 8.dp.toPx()),
            size = Size(4.dp.toPx(), 3.dp.toPx())
        )
        drawLine(
            color = Color(0x66FFFFFF),
            start = Offset(steveX - 32.dp.toPx(), floorY - 24.dp.toPx()),
            end = Offset(steveX - 16.dp.toPx(), floorY - 24.dp.toPx()),
            strokeWidth = 1.5.dp.toPx()
        )
        drawLine(
            color = Color(0x4484FFFF),
            start = Offset(steveX - 36.dp.toPx(), floorY - 17.dp.toPx()),
            end = Offset(steveX - 19.dp.toPx(), floorY - 17.dp.toPx()),
            strokeWidth = 1.5.dp.toPx()
        )

        // 5. Draw towering, sculpted pixel-art Warden
        drawDetailedWarden(
            centerX = wardenX,
            groundY = floorY,
            p = 1.95.dp.toPx(),
            stride = sin(runCycle),
            sculkPulse = sculkPulse,
            wavePhase = sonicWave
        )

        // 6. Draw sprinting Steve with Enchanted Diamond Sword & panic sweat drop
        drawDetailedSteve(
            centerX = steveX,
            groundY = floorY,
            u = 1.9.dp.toPx(),
            stride = sin(runCycle + 0.5f),
            sweatPhase = sonicWave
        )
    }
}

private fun DrawScope.drawDetailedSteve(
    centerX: Float,
    groundY: Float,
    u: Float,
    stride: Float,
    sweatPhase: Float
) {
    val bob = abs(stride) * u * 0.9f
    val baseY = groundY - bob
    val legAngle = stride * 38f
    val armAngle = -stride * 44f

    // Back Arm
    val shoulderPivot = Offset(centerX, baseY - u * 10.2f)
    rotate(degrees = -armAngle, pivot = shoulderPivot) {
        drawRect(
            color = Color(0xFF00838F),
            topLeft = Offset(centerX - u * 0.8f, shoulderPivot.y),
            size = Size(u * 1.8f, u * 2.2f)
        )
        drawRect(
            color = Color(0xFFC68E53),
            topLeft = Offset(centerX - u * 0.8f, shoulderPivot.y + u * 2.2f),
            size = Size(u * 1.8f, u * 3.0f)
        )
    }

    // Back Leg
    val hipPivot = Offset(centerX, baseY - u * 5.2f)
    rotate(degrees = -legAngle, pivot = hipPivot) {
        drawRect(
            color = Color(0xFF1A237E),
            topLeft = Offset(centerX - u * 1.0f, hipPivot.y),
            size = Size(u * 2.0f, u * 4.2f)
        )
        drawRect(
            color = Color(0xFF37474F),
            topLeft = Offset(centerX - u * 1.0f, hipPivot.y + u * 4.2f),
            size = Size(u * 2.0f, u * 1.1f)
        )
    }

    // Front Leg
    rotate(degrees = legAngle, pivot = hipPivot) {
        drawRect(
            color = Color(0xFF283593),
            topLeft = Offset(centerX - u * 1.0f, hipPivot.y),
            size = Size(u * 2.0f, u * 4.2f)
        )
        drawRect(
            color = Color(0xFF546E7A),
            topLeft = Offset(centerX - u * 1.0f, hipPivot.y + u * 4.2f),
            size = Size(u * 2.0f, u * 1.1f)
        )
    }

    // Shaded Torso (Cyan shirt + collar)
    val torsoTop = baseY - u * 10.6f
    drawRect(
        color = Color(0xFF00ACC1),
        topLeft = Offset(centerX - u * 1.6f, torsoTop),
        size = Size(u * 3.2f, u * 5.5f)
    )
    drawRect(
        color = Color(0xFF26C6DA),
        topLeft = Offset(centerX + u * 0.4f, torsoTop),
        size = Size(u * 1.2f, u * 1.2f)
    )

    // Detailed Steve Head (Multi-shade skin, hair, wide eye looking back, panicked mouth)
    val headSize = u * 4.8f
    val headLeft = centerX - u * 2.1f
    val headTop = torsoTop - headSize
    drawRect(
        color = Color(0xFFE0AC69),
        topLeft = Offset(headLeft, headTop),
        size = Size(headSize, headSize)
    )
    drawRect(
        color = Color(0xFFC68E53),
        topLeft = Offset(headLeft, headTop + headSize * 0.65f),
        size = Size(headSize * 0.5f, headSize * 0.35f)
    )
    drawRect(
        color = Color(0xFF4E342E),
        topLeft = Offset(headLeft, headTop),
        size = Size(headSize, u * 1.4f)
    )
    drawRect(
        color = Color(0xFF3E2723),
        topLeft = Offset(headLeft, headTop),
        size = Size(u * 1.4f, u * 3.2f)
    )
    drawRect(
        color = Color(0xFF6D4C41),
        topLeft = Offset(headLeft + u * 1.4f, headTop),
        size = Size(u * 1.4f, u * 0.8f)
    )
    // Panicked Eye looking back at the Warden
    drawRect(
        color = Color.White,
        topLeft = Offset(headLeft + u * 2.6f, headTop + u * 1.9f),
        size = Size(u * 1.6f, u * 1.0f)
    )
    drawRect(
        color = Color(0xFF1A237E),
        topLeft = Offset(headLeft + u * 2.7f, headTop + u * 1.9f),
        size = Size(u * 0.8f, u * 1.0f)
    )
    drawRect(
        color = Color(0xFF5D4037),
        topLeft = Offset(headLeft + u * 3.0f, headTop + u * 3.4f),
        size = Size(u * 1.4f, u * 0.9f)
    )

    // Animated sweat drop
    val sweatY = headTop + u * 0.6f + sweatPhase * u * 1.6f
    drawRect(
        color = Color(0xFF84FFFF).copy(alpha = (1f - sweatPhase).coerceIn(0f, 1f)),
        topLeft = Offset(headLeft - u * 1.2f - sweatPhase * u * 2f, sweatY),
        size = Size(u * 0.9f, u * 1.2f)
    )

    // Front Arm + Enchanted Diamond Sword
    rotate(degrees = armAngle, pivot = shoulderPivot) {
        drawRect(
            color = Color(0xFF00ACC1),
            topLeft = Offset(centerX - u * 0.8f, shoulderPivot.y),
            size = Size(u * 1.9f, u * 2.2f)
        )
        drawRect(
            color = Color(0xFFE0AC69),
            topLeft = Offset(centerX - u * 0.8f, shoulderPivot.y + u * 2.2f),
            size = Size(u * 1.9f, u * 3.0f)
        )
        val handX = centerX + u * 0.6f
        val handY = shoulderPivot.y + u * 4.6f
        drawRect(
            color = Color(0xFF5D4037),
            topLeft = Offset(handX - u * 0.4f, handY - u * 0.5f),
            size = Size(u * 1.2f, u * 0.8f)
        )
        drawRect(
            color = Color(0xFF00838F),
            topLeft = Offset(handX + u * 0.4f, handY - u * 1.2f),
            size = Size(u * 0.8f, u * 2.2f)
        )
        drawRect(
            color = Color(0xFF26C6DA),
            topLeft = Offset(handX + u * 1.2f, handY - u * 0.6f),
            size = Size(u * 4.6f, u * 1.0f)
        )
        drawRect(
            color = Color(0xFFB2EBF2),
            topLeft = Offset(handX + u * 1.4f, handY - u * 0.4f),
            size = Size(u * 4.2f, u * 0.4f)
        )
    }
}

private fun DrawScope.drawDetailedWarden(
    centerX: Float,
    groundY: Float,
    p: Float,
    stride: Float,
    sculkPulse: Float,
    wavePhase: Float
) {
    // Palette closely inspired by Minecraft Deep Dark Warden textures
    val sculkVoid = Color(0xFF030B10)
    val sculkDark = Color(0xFF071A23)
    val sculkMid = Color(0xFF0C2B38)
    val sculkLight = Color(0xFF134152)
    val boneHighlight = Color(0xFFE2E9EC)
    val boneMid = Color(0xFFB4C2C9)
    val boneShadow = Color(0xFF748994)
    val soulCyan = Color(0xFF00E5FF)
    val soulBright = Color(0xFF9EFFFF)
    val soulTeal = Color(0xFF0097A7)

    val stomp = abs(stride) * p * 1.1f
    val baseY = groundY - stomp
    val legAngle = stride * 24f
    val armAngle = -stride * 28f

    // Helper for crisp pixel-aligned voxel rectangles
    fun px(x: Float, y: Float, w: Float, h: Float, color: Color) {
        drawRect(
            color = color,
            topLeft = Offset(x, y),
            size = Size(w * p, h * p)
        )
    }

    // 1. Back Arm (dark hulking silhouette behind torso)
    val backShoulder = Offset(centerX + 3f * p, baseY - 22f * p)
    rotate(degrees = -armAngle + 14f, pivot = backShoulder) {
        px(backShoulder.x - 2.2f * p, backShoulder.y, 4.4f, 13f, sculkDark)
        px(backShoulder.x - 2.2f * p, backShoulder.y, 4.4f, 2f, boneShadow)
        px(backShoulder.x - 1.5f * p, backShoulder.y + 7f * p, 3.6f, 2f, boneShadow)
        // Glowing claws
        px(backShoulder.x - 1.6f * p, backShoulder.y + 12.2f * p, 1f, 2.2f, soulTeal)
        px(backShoulder.x + 0.2f * p, backShoulder.y + 12.5f * p, 1f, 2.4f, soulCyan.copy(alpha = 0.7f))
    }

    // 2. Back Leg (thick pillar leg with bone knee plate)
    val hipPivot = Offset(centerX, baseY - 9.5f * p)
    rotate(degrees = -legAngle, pivot = hipPivot) {
        px(centerX - 2.8f * p, hipPivot.y, 5.2f, 9.5f, sculkDark)
        px(centerX - 2.8f * p, hipPivot.y + 7.5f * p, 5.6f, 2f, sculkVoid)
        px(centerX + 0.5f * p, hipPivot.y + 3f * p, 1.8f, 2f, boneShadow)
    }

    // 3. Front Leg (textured sculk + pale cartilage knee guard & cyan spot)
    rotate(degrees = legAngle, pivot = hipPivot) {
        px(centerX - 2.5f * p, hipPivot.y, 5.4f, 9.5f, sculkMid)
        px(centerX - 1.5f * p, hipPivot.y + 1f * p, 2f, 6f, sculkLight)
        // Pale bone knee guard
        px(centerX + 0.6f * p, hipPivot.y + 2.2f * p, 2.4f, 2.5f, boneMid)
        px(centerX + 1.2f * p, hipPivot.y + 2.2f * p, 1.8f, 1.2f, boneHighlight)
        // Glowing sculk fleck on shin
        px(centerX - 0.5f * p, hipPivot.y + 5.8f * p, 1.5f, 1.4f, soulCyan.copy(alpha = 0.7f * sculkPulse))
        // Heavy foot
        px(centerX - 2.6f * p, hipPivot.y + 8.0f * p, 6.2f, 1.6f, sculkDark)
    }

    // 4. Massive Broad Hunched Torso (3/4 angled right toward Steve)
    val torsoW = 13.5f * p
    val torsoH = 14.5f * p
    val torsoLeft = centerX - 6.2f * p
    val torsoTop = baseY - 23.5f * p

    // Main sculk torso block + textured pixel shading
    px(torsoLeft, torsoTop, 13.5f, 14.5f, sculkMid)
    px(torsoLeft, torsoTop, 4f, 14.5f, sculkDark) // shaded back side
    px(torsoLeft + 4f * p, torsoTop + 2f * p, 8f, 11f, sculkLight)
    // Lower waist dark belt & sculk speckles
    px(torsoLeft + 1f * p, torsoTop + 11.5f * p, 11.5f, 3f, sculkDark)
    px(torsoLeft + 2f * p, torsoTop + 10.2f * p, 1.6f, 1.4f, soulCyan.copy(alpha = 0.55f * sculkPulse))
    px(torsoLeft + 10.5f * p, torsoTop + 9.5f * p, 1.6f, 1.5f, soulCyan.copy(alpha = 0.7f * sculkPulse))

    // Pale Cartilage Shoulder Ridge & Collar Armor (iconic broad top frame)
    px(torsoLeft - 0.8f * p, torsoTop, 15.2f, 2.2f, boneMid)
    px(torsoLeft - 0.2f * p, torsoTop, 13.8f, 1.1f, boneHighlight)
    px(torsoLeft - 0.8f * p, torsoTop + 2.2f * p, 15.2f, 1.1f, boneShadow)

    // 5. Iconic Open Chest Ribcage & Swirling Soul Core
    val coreLeft = torsoLeft + 4.4f * p
    val coreTop = torsoTop + 3.6f * p
    val coreW = 8.4f
    val coreH = 7.4f
    // Dark hollow chest pit
    px(coreLeft, coreTop, coreW, coreH, sculkVoid)

    // Animated pulsing soul energy inside ribcage
    val swirlOffset = sin(wavePhase * 2f * PI).toFloat() * 0.7f * p
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                soulBright.copy(alpha = 0.85f * sculkPulse),
                soulCyan.copy(alpha = 0.65f * sculkPulse),
                Color.Transparent
            ),
            center = Offset(coreLeft + 4.2f * p, coreTop + 3.7f * p),
            radius = 5.5f * p
        ),
        radius = 5.5f * p,
        center = Offset(coreLeft + 4.2f * p, coreTop + 3.7f * p)
    )
    // Twin trapped soul pixels inside chest
    px(coreLeft + 2.5f * p + swirlOffset, coreTop + 1.5f * p, 2f, 2f, soulBright.copy(alpha = sculkPulse))
    px(coreLeft + 4.2f * p - swirlOffset, coreTop + 3.8f * p, 2.2f, 2f, soulCyan.copy(alpha = 0.9f * sculkPulse))

    // 3 Pairs of Curved Bone-Pale Ribs framing the glowing soul pit
    for (r in 0..2) {
        val ry = coreTop + 0.7f * p + r * 2.2f * p
        // Left rib tip curving inward
        px(coreLeft - 0.4f * p, ry, 2.8f, 1.1f, boneHighlight)
        px(coreLeft + 1.8f * p, ry + 0.2f * p, 1.2f, 0.9f, boneShadow)
        // Right rib tip curving inward
        px(coreLeft + (coreW - 2.6f) * p, ry, 3.0f, 1.1f, boneHighlight)
        px(coreLeft + (coreW - 3.4f) * p, ry + 0.2f * p, 1.2f, 0.9f, boneShadow)
    }

    // 6. Broad Blind Sculpted Warden Head (Eyeless pale bone mask + gaping roaring jaw)
    val headLeft = torsoLeft + 2.2f * p
    val headTop = torsoTop - 7.8f * p
    // Base skull
    px(headLeft, headTop, 11.4f, 8.2f, sculkMid)
    px(headLeft, headTop, 3f, 8.2f, sculkDark)
    // Pale cartilage outer skull rim (left cheek, brow crest, right brow)
    px(headLeft, headTop, 11.4f, 1.6f, boneHighlight) // brow crest
    px(headLeft, headTop + 1.6f * p, 11.4f, 0.9f, boneMid)
    px(headLeft - 0.4f * p, headTop + 1.2f * p, 2.6f, 6.8f, boneMid) // thick side jaw plate
    px(headLeft - 0.4f * p, headTop + 1.2f * p, 1.4f, 6.2f, boneHighlight)
    // Eyeless dark sculk upper face (characteristic blind sockets)
    px(headLeft + 3.4f * p, headTop + 2.7f * p, 6.8f, 1.7f, sculkLight)
    px(headLeft + 4.4f * p, headTop + 3.0f * p, 1.8f, 1.1f, sculkDark)
    px(headLeft + 8.0f * p, headTop + 3.0f * p, 1.8f, 1.1f, sculkDark)
    // Wide Gaping Snarling Mouth with teeth & sonic throat glow
    px(headLeft + 3.8f * p, headTop + 4.6f * p, 7.2f, 3.0f, sculkVoid)
    px(headLeft + 4.6f * p, headTop + 5.2f * p, 4.4f, 1.6f, soulCyan.copy(alpha = 0.55f * sculkPulse))
    // Bone fangs/teeth
    px(headLeft + 4.6f * p, headTop + 4.5f * p, 1.0f, 0.9f, boneHighlight)
    px(headLeft + 7.2f * p, headTop + 4.5f * p, 1.0f, 0.9f, boneHighlight)
    px(headLeft + 9.4f * p, headTop + 4.5f * p, 1.0f, 0.9f, boneHighlight)
    px(headLeft + 5.8f * p, headTop + 6.9f * p, 1.0f, 0.8f, boneMid)
    px(headLeft + 8.4f * p, headTop + 6.9f * p, 1.0f, 0.8f, boneMid)
    // Pale chin border
    px(headLeft + 2.2f * p, headTop + 7.6f * p, 9.0f, 0.9f, boneShadow)

    // 7. Iconic Branching Ribbed Sculk Antlers (protruding left & right from sides of head)
    val vib = cos(wavePhase * 8f * PI).toFloat() * 0.55f * p

    // Back / Left Antler (branching upward & back)
    val leftEarX = headLeft - 1.4f * p
    val leftEarY = headTop + 0.8f * p + vib
    px(leftEarX - 2.6f * p, leftEarY - 1.2f * p, 3.0f, 2.2f, sculkLight) // stalk
    px(leftEarX - 3.8f * p, leftEarY - 4.4f * p, 2.2f, 4.2f, soulTeal)   // main upright branch
    px(leftEarX - 3.4f * p, leftEarY - 4.0f * p, 1.4f, 3.2f, soulCyan.copy(alpha = 0.85f * sculkPulse))
    px(leftEarX - 5.4f * p, leftEarY - 5.6f * p, 2.0f, 2.2f, soulBright.copy(alpha = sculkPulse)) // upper outer prong
    px(leftEarX - 2.2f * p, leftEarY - 6.2f * p, 1.8f, 2.2f, soulCyan.copy(alpha = 0.9f * sculkPulse)) // inner prong

    // Front / Right Antler (larger, brighter foreground acoustic horn)
    val rightEarX = headLeft + 9.6f * p
    val rightEarY = headTop + 0.2f * p - vib
    px(rightEarX + 0.8f * p, rightEarY - 1.6f * p, 3.0f, 2.2f, sculkLight) // stalk
    px(rightEarX + 2.2f * p, rightEarY - 4.8f * p, 2.4f, 4.4f, soulTeal)   // main upright branch
    px(rightEarX + 2.6f * p, rightEarY - 4.4f * p, 1.6f, 3.4f, soulCyan)
    px(rightEarX + 4.0f * p, rightEarY - 6.0f * p, 2.0f, 2.4f, soulBright.copy(alpha = sculkPulse)) // outer glowing tip
    px(rightEarX + 1.0f * p, rightEarY - 6.6f * p, 1.8f, 2.4f, soulBright.copy(alpha = 0.9f * sculkPulse)) // inner prong

    // Acoustic vibration ripples radiating above antlers
    if (wavePhase < 0.7f) {
        val rippleAlpha = (1f - wavePhase / 0.7f) * 0.55f
        drawArc(
            color = soulBright.copy(alpha = rippleAlpha),
            startAngle = 210f,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = Offset(headLeft - 4f * p, headTop - 8.5f * p - wavePhase * 2.5f * p),
            size = Size(19f * p, 5.5f * p),
            style = Stroke(width = 1.4.dp.toPx())
        )
    }

    // 8. Front Hulking Lunging Arm (long muscular forearm + bone cuff + glowing cyan claws)
    val frontShoulder = Offset(torsoLeft + 1.2f * p, torsoTop + 2.0f * p)
    rotate(degrees = armAngle - 34f, pivot = frontShoulder) {
        // Massive shoulder cap
        px(frontShoulder.x - 2.6f * p, frontShoulder.y - 1.0f * p, 5.8f, 4.2f, boneMid)
        px(frontShoulder.x - 2.6f * p, frontShoulder.y - 1.0f * p, 5.8f, 1.6f, boneHighlight)
        // Upper & lower muscular sculk arm
        px(frontShoulder.x - 2.4f * p, frontShoulder.y + 2.8f * p, 5.2f, 11.2f, sculkMid)
        px(frontShoulder.x - 1.2f * p, frontShoulder.y + 3.2f * p, 2.6f, 9.6f, sculkLight)
        // Pale bone gauntlet / wrist cuff
        px(frontShoulder.x - 2.5f * p, frontShoulder.y + 8.8f * p, 5.4f, 2.4f, boneMid)
        px(frontShoulder.x - 2.0f * p, frontShoulder.y + 8.8f * p, 4.4f, 1.0f, boneHighlight)
        // Glowing cyan sculk vein on forearm
        px(frontShoulder.x - 0.6f * p, frontShoulder.y + 5.2f * p, 1.6f, 2.8f, soulCyan.copy(alpha = 0.8f * sculkPulse))
        // 3 Sharp Glowing Claws reaching toward Steve
        px(frontShoulder.x - 2.2f * p, frontShoulder.y + 13.8f * p, 1.2f, 2.4f, soulCyan)
        px(frontShoulder.x - 0.4f * p, frontShoulder.y + 14.0f * p, 1.3f, 2.8f, soulBright)
        px(frontShoulder.x + 1.4f * p, frontShoulder.y + 13.8f * p, 1.2f, 2.4f, soulCyan)
    }
}




