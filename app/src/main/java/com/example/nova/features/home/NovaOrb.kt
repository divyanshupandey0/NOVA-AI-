package com.example.nova.features.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.theme.NovaDeepEmerald
import com.example.ui.theme.NovaEmeraldCore
import com.example.ui.theme.NovaErrorCoral
import com.example.ui.theme.NovaMatteBlack
import com.example.ui.theme.NovaNeonGreen
import com.example.ui.theme.NovaWarningAmber
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal const val ORB_STANDARD_FPS = 60
internal const val ORB_BATTERY_SAVER_FPS = 15

internal fun orbFrameIntervalMs(batterySaverMode: Boolean): Long =
    if (batterySaverMode) 1000L / ORB_BATTERY_SAVER_FPS else 1000L / ORB_STANDARD_FPS

/**
 * Liquid-Emerald 3D Marbled Glass Sphere Orb.
 * Supports Battery-Saving Mode (throttled ~15 FPS coroutine frame pacing with reduced particle work)
 * vs standard VSync-paced fluid animation.
 */
@Composable
fun NovaOrb(
    orbState: NovaOrbState,
    amplitude: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    batterySaverMode: Boolean = false
) {
    val safeAmplitude = amplitude.coerceIn(0f, 1f)

    val (swirlPhase, breathPhase) = if (batterySaverMode) {
        rememberBatterySaverOrbPhases()
    } else {
        rememberStandardOrbPhases()
    }

    val targetScale = when (orbState) {
        NovaOrbState.IDLE -> 0.84f + breathPhase * 0.025f
        NovaOrbState.LISTENING -> 0.94f + breathPhase * 0.025f + safeAmplitude * 0.07f
        NovaOrbState.THINKING -> 0.92f + breathPhase * 0.03f
        NovaOrbState.SPEAKING -> 0.96f + safeAmplitude * 0.10f
        NovaOrbState.ERROR -> 0.88f
    }

    val animatedScale = if (batterySaverMode) {
        targetScale
    } else {
        val animated by animateFloatAsState(
            targetValue = targetScale,
            animationSpec = spring(dampingRatio = 0.74f, stiffness = 240f),
            label = "orb_scale"
        )
        animated
    }

    val smoothAmplitude = if (batterySaverMode) {
        safeAmplitude
    } else {
        val animated by animateFloatAsState(
            targetValue = safeAmplitude,
            animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing),
            label = "orb_amplitude"
        )
        animated
    }

    val primaryGlow by animateColorAsState(
        targetValue = when (orbState) {
            NovaOrbState.IDLE -> NovaDeepEmerald
            NovaOrbState.LISTENING -> NovaNeonGreen
            NovaOrbState.THINKING -> NovaEmeraldCore
            NovaOrbState.SPEAKING -> Color(0xFF28FF8E)
            NovaOrbState.ERROR -> NovaErrorCoral
        },
        animationSpec = tween(if (batterySaverMode) 180 else 300),
        label = "orb_primary_glow"
    )

    val ribbonBright by animateColorAsState(
        targetValue = when (orbState) {
            NovaOrbState.IDLE -> NovaNeonGreen.copy(alpha = 0.82f)
            NovaOrbState.LISTENING -> Color(0xFF4BFF9D)
            NovaOrbState.THINKING -> Color(0xFF72FFB2)
            NovaOrbState.SPEAKING -> Color(0xFFA8FFD0)
            NovaOrbState.ERROR -> NovaWarningAmber
        },
        animationSpec = tween(if (batterySaverMode) 180 else 300),
        label = "orb_ribbon_bright"
    )

    val clipCirclePath = remember { Path() }
    val wavePath1 = remember { Path() }
    val wavePath2 = remember { Path() }
    val wavePath3 = remember { Path() }

    val stateDesc = when (orbState) {
        NovaOrbState.IDLE -> "NOVA orb idle, tap to listen"
        NovaOrbState.LISTENING -> "NOVA is listening, tap to stop"
        NovaOrbState.THINKING -> "NOVA is thinking"
        NovaOrbState.SPEAKING -> "NOVA is speaking, tap to stop"
        NovaOrbState.ERROR -> "NOVA warning state, tap to retry"
    }

    Box(
        modifier = modifier
            .size(236.dp)
            .testTag("nova_orb")
            .semantics { contentDescription = stateDesc }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val center = Offset(cx, cy)
            val radius = (size.minDimension / 2f) * 0.82f * animatedScale

            // 1. Subtle ambient emerald aura outside the sphere
            val auraAlpha = when (orbState) {
                NovaOrbState.IDLE -> 0.16f
                NovaOrbState.LISTENING -> 0.24f + smoothAmplitude * 0.14f
                NovaOrbState.THINKING -> 0.22f + breathPhase * 0.08f
                NovaOrbState.SPEAKING -> 0.30f + smoothAmplitude * 0.22f
                NovaOrbState.ERROR -> 0.20f
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = auraAlpha),
                        primaryGlow.copy(alpha = auraAlpha * 0.3f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius * 1.42f
                ),
                radius = radius * 1.42f,
                center = center
            )

            // 2. Deep obsidian-emerald sphere base
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF062C18),
                        Color(0xFF03170C),
                        NovaMatteBlack
                    ),
                    center = Offset(cx - radius * 0.25f, cy + radius * 0.15f),
                    radius = radius * 1.25f
                ),
                radius = radius,
                center = center
            )

            // 3. Swirling liquid marbled emerald ribbons clipped inside the glass sphere
            clipCirclePath.reset()
            clipCirclePath.addOval(
                Rect(
                    left = cx - radius,
                    top = cy - radius,
                    right = cx + radius,
                    bottom = cy + radius
                )
            )

            val speedMult = when (orbState) {
                NovaOrbState.IDLE -> 1f
                NovaOrbState.LISTENING -> 1.45f
                NovaOrbState.THINKING -> 2.1f
                NovaOrbState.SPEAKING -> 1.85f
                NovaOrbState.ERROR -> 0.65f
            }
            val p = swirlPhase * speedMult
            val audioWarp = radius * (0.14f + smoothAmplitude * 0.26f)

            clipPath(clipCirclePath) {
                // Deep emerald swirl mist pool
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryGlow.copy(alpha = 0.65f),
                            Color(0xFF064C27).copy(alpha = 0.35f),
                            Color.Transparent
                        ),
                        center = Offset(
                            cx - radius * 0.45f + cos(p) * radius * 0.18f,
                            cy + radius * 0.35f + sin(p) * radius * 0.15f
                        ),
                        radius = radius * 0.95f
                    ),
                    radius = radius * 0.95f,
                    center = Offset(
                        cx - radius * 0.45f + cos(p) * radius * 0.18f,
                        cy + radius * 0.35f + sin(p) * radius * 0.15f
                    )
                )

                // Ribbon 1 — Bold sweeping S-curve
                wavePath1.reset()
                wavePath1.moveTo(cx - radius * 1.15f, cy - radius * 0.20f + sin(p) * audioWarp)
                wavePath1.cubicTo(
                    cx - radius * 0.35f, cy - radius * 0.95f + cos(p * 1.2f) * audioWarp,
                    cx + radius * 0.25f, cy + radius * 0.78f + sin(p * 1.4f) * audioWarp,
                    cx + radius * 1.18f, cy + radius * 0.05f + cos(p) * audioWarp
                )
                drawPath(
                    path = wavePath1,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            NovaDeepEmerald.copy(alpha = 0.75f),
                            ribbonBright,
                            NovaEmeraldCore.copy(alpha = 0.8f)
                        ),
                        start = Offset(cx - radius, cy - radius * 0.4f),
                        end = Offset(cx + radius, cy + radius * 0.4f)
                    ),
                    style = Stroke(width = radius * 0.24f, cap = StrokeCap.Round)
                )

                // Ribbon 2 — Secondary interlaced emerald flow
                wavePath2.reset()
                wavePath2.moveTo(cx - radius * 1.05f, cy + radius * 0.48f + cos(p) * audioWarp)
                wavePath2.cubicTo(
                    cx - radius * 0.20f, cy - radius * 0.35f + sin(p * 1.5f) * audioWarp,
                    cx + radius * 0.45f, cy - radius * 0.78f + cos(p) * audioWarp,
                    cx + radius * 1.12f, cy - radius * 0.15f + sin(p) * audioWarp
                )
                drawPath(
                    path = wavePath2,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            primaryGlow.copy(alpha = 0.85f),
                            ribbonBright.copy(alpha = 0.9f),
                            Color(0xFF032312)
                        ),
                        start = Offset(cx - radius, cy + radius * 0.5f),
                        end = Offset(cx + radius, cy - radius * 0.5f)
                    ),
                    style = Stroke(width = radius * 0.16f, cap = StrokeCap.Round)
                )

                // Ribbon 3 — Fine bright silk filament (skipped in battery-saver idle to save fill rate)
                if (!batterySaverMode || orbState != NovaOrbState.IDLE) {
                    wavePath3.reset()
                    wavePath3.moveTo(cx - radius * 0.95f, cy - radius * 0.65f + sin(p * 1.3f) * audioWarp)
                    wavePath3.cubicTo(
                        cx - radius * 0.15f, cy + radius * 0.32f + cos(p) * audioWarp,
                        cx + radius * 0.55f, cy + radius * 0.25f + sin(p) * audioWarp,
                        cx + radius * 1.05f, cy + radius * 0.65f
                    )
                    drawPath(
                        path = wavePath3,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFFD6FFE8).copy(alpha = if (orbState == NovaOrbState.SPEAKING) 0.85f else 0.55f),
                                primaryGlow.copy(alpha = 0.65f)
                            ),
                            start = Offset(cx - radius, cy - radius * 0.6f),
                            end = Offset(cx + radius, cy + radius * 0.6f)
                        ),
                        style = Stroke(width = radius * 0.06f, cap = StrokeCap.Round)
                    )
                }

                // Dark obsidian core vignette for 3D depth
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF020905).copy(alpha = 0.55f),
                            Color(0xFF010503).copy(alpha = 0.92f)
                        ),
                        center = Offset(cx - radius * 0.1f, cy + radius * 0.1f),
                        radius = radius * 1.04f
                    ),
                    radius = radius,
                    center = center
                )

                // Reactive sparkle flecks inside glass (fewer in battery-saving mode)
                val sparkleCount = when {
                    batterySaverMode && orbState == NovaOrbState.IDLE -> 0
                    batterySaverMode -> 5
                    orbState == NovaOrbState.SPEAKING || orbState == NovaOrbState.LISTENING -> 14
                    else -> 8
                }
                for (i in 0 until sparkleCount) {
                    val ang = p * 0.7f + (i * (2f * PI.toFloat() / sparkleCount))
                    val dist = radius * (0.28f + ((i * 19) % 55) / 100f)
                    val sx = cx + cos(ang) * dist
                    val sy = cy + sin(ang * 1.2f) * dist * 0.82f
                    val dotRadius = (1.3.dp.toPx() + smoothAmplitude * 1.8.dp.toPx())
                    drawCircle(
                        color = ribbonBright.copy(alpha = 0.45f + smoothAmplitude * 0.45f),
                        radius = dotRadius,
                        center = Offset(sx, sy)
                    )
                }

                // Glossy crescent specular highlight on top-right glass curve
                drawArc(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.92f),
                            Color(0xFFB5FFD6).copy(alpha = 0.55f),
                            Color.Transparent
                        ),
                        start = Offset(cx + radius * 0.15f, cy - radius * 0.92f),
                        end = Offset(cx + radius * 0.85f, cy - radius * 0.15f)
                    ),
                    startAngle = -74f,
                    sweepAngle = 56f,
                    useCenter = false,
                    topLeft = Offset(cx - radius * 0.90f, cy - radius * 0.90f),
                    size = androidx.compose.ui.geometry.Size(radius * 1.80f, radius * 1.80f),
                    style = Stroke(width = radius * 0.085f, cap = StrokeCap.Round)
                )
            }

            // 4. Crisp outer luminous glass rim
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        ribbonBright.copy(alpha = 0.9f),
                        primaryGlow.copy(alpha = 0.55f),
                        NovaNeonGreen.copy(alpha = 0.85f)
                    ),
                    start = Offset(cx + radius, cy - radius),
                    end = Offset(cx - radius, cy + radius)
                ),
                radius = radius,
                center = center,
                style = Stroke(width = 1.8.dp.toPx())
            )
        }
    }
}

@Composable
private fun rememberStandardOrbPhases(): Pair<Float, Float> {
    val infiniteTransition = rememberInfiniteTransition(label = "nova_liquid_orb")
    val swirlPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "swirl_phase"
    )
    val breathPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath_phase"
    )
    return swirlPhase to breathPhase
}

@Composable
private fun rememberBatterySaverOrbPhases(): Pair<Float, Float> {
    var swirlPhase by remember { mutableFloatStateOf(0f) }
    var breathPhase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        val intervalMs = orbFrameIntervalMs(batterySaverMode = true)
        val twoPi = (2.0 * PI).toFloat()
        val swirlStep = twoPi * (intervalMs / 8500f)
        var breathProgress = 0f
        val breathStep = intervalMs / 2600f
        while (isActive) {
            delay(intervalMs)
            swirlPhase = (swirlPhase + swirlStep) % twoPi
            breathProgress = (breathProgress + breathStep) % 2f
            breathPhase = 1f - abs(breathProgress - 1f)
        }
    }
    return swirlPhase to breathPhase
}
