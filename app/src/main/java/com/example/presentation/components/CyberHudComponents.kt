package com.example.presentation.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.DangerLevel
import com.example.domain.model.FusedObstacle
import com.example.domain.model.MotionTrend
import com.example.ui.theme.CyberCardBg
import com.example.ui.theme.CyberPanelBg
import com.example.ui.theme.HazardAmber
import com.example.ui.theme.HazardCrimson
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SafeEmerald
import com.example.ui.theme.TelemetryTextStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

fun dangerColor(level: DangerLevel): Color = when (level) {
    DangerLevel.CRITICAL -> HazardCrimson
    DangerLevel.HIGH -> HazardCrimson
    DangerLevel.MODERATE -> HazardAmber
    DangerLevel.LOW -> NeonCyan
}

fun dangerIcon(level: DangerLevel): ImageVector = when (level) {
    DangerLevel.CRITICAL -> Icons.Filled.Error
    DangerLevel.HIGH -> Icons.Filled.Warning
    DangerLevel.MODERATE -> Icons.Filled.Info
    DangerLevel.LOW -> Icons.Filled.CheckCircle
}

@Composable
fun DangerBadge(
    level: DangerLevel,
    modifier: Modifier = Modifier
) {
    val accent = dangerColor(level)
    Surface(
        modifier = modifier,
        color = accent.copy(alpha = 0.18f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.85f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = dangerIcon(level),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = level.hudLabel,
                style = TelemetryTextStyle,
                color = accent
            )
        }
    }
}

/**
 * Draws real-time cyberpunk HUD corner brackets, directional zone dividers,
 * and normalized bounding boxes over the live camera preview.
 */
@Composable
fun DetectionOverlayCanvas(
    obstacles: List<FusedObstacle>,
    simplifiedHud: Boolean,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            // Subtle directional third guides (LEFT | CENTER | RIGHT)
            if (!simplifiedHud) {
                val guideColor = NeonCyan.copy(alpha = 0.12f)
                val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 14f), 0f)
                drawLine(
                    color = guideColor,
                    start = Offset(w / 3f, h * 0.14f),
                    end = Offset(w / 3f, h * 0.78f),
                    strokeWidth = 1.5f,
                    pathEffect = dash
                )
                drawLine(
                    color = guideColor,
                    start = Offset(w * 2f / 3f, h * 0.14f),
                    end = Offset(w * 2f / 3f, h * 0.78f),
                    strokeWidth = 1.5f,
                    pathEffect = dash
                )
            }

            // Draw bounding boxes with anime-inspired tactical corner brackets
            obstacles.forEach { obs ->
                val box = obs.boundingBox
                val left = box.left * w
                val top = box.top * h
                val right = box.right * w
                val bottom = box.bottom * h
                val boxW = (right - left).coerceAtLeast(16f)
                val boxH = (bottom - top).coerceAtLeast(16f)
                val color = dangerColor(obs.dangerLevel)

                // Soft translucent fill + outer frame
                drawRect(
                    color = color.copy(alpha = 0.08f),
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH)
                )
                drawRect(
                    color = color.copy(alpha = 0.45f),
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH),
                    style = Stroke(width = 2.dp.toPx())
                )

                // Corner brackets for futuristic Japanese HUD look
                val cornerLen = minOf(boxW, boxH) * 0.22f
                val strokeW = 3.5.dp.toPx()
                // Top-left
                drawLine(color, Offset(left, top), Offset(left + cornerLen, top), strokeW)
                drawLine(color, Offset(left, top), Offset(left, top + cornerLen), strokeW)
                // Top-right
                drawLine(color, Offset(right, top), Offset(right - cornerLen, top), strokeW)
                drawLine(color, Offset(right, top), Offset(right, top + cornerLen), strokeW)
                // Bottom-left
                drawLine(color, Offset(left, bottom), Offset(left + cornerLen, bottom), strokeW)
                drawLine(color, Offset(left, bottom), Offset(left, bottom - cornerLen), strokeW)
                // Bottom-right
                drawLine(color, Offset(right, bottom), Offset(right - cornerLen, bottom), strokeW)
                drawLine(color, Offset(right, bottom), Offset(right, bottom - cornerLen), strokeW)
            }
        }

        // Compose labels anchored near each bounding box top-left (clamped inside screen)
        if (!simplifiedHud) {
            obstacles.take(4).forEach { obs ->
                val color = dangerColor(obs.dangerLevel)
                val distLabel = if (obs.isDistanceReliable && obs.distanceMeters != null) {
                    val m = ((obs.distanceMeters * 10f).roundToInt() / 10f)
                    "$m M"
                } else {
                    "DIST N/A"
                }
                val confPct = (obs.confidence * 100).roundToInt()
                val approachTag = if (obs.motionTrend == MotionTrend.APPROACHING) " • APPROACHING" else ""

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = (obs.boundingBox.left.coerceIn(0.02f, 0.58f) * 320).dp,
                            top = (obs.boundingBox.top.coerceIn(0.12f, 0.65f) * 520).dp
                        )
                ) {
                    Surface(
                        color = CyberPanelBg.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, color.copy(alpha = 0.9f))
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Text(
                                text = "${obs.label.uppercase()} $confPct%",
                                style = TelemetryTextStyle,
                                color = color
                            )
                            Text(
                                text = "$distLabel • ${obs.direction.name}$approachTag",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Subtle corner holographic mini avatar and audio waveform visualizer that activates
 * during speech playback without obstructing the camera preview.
 */
@Composable
fun HolographicCompanionWidget(
    isSpeaking: Boolean,
    spokenText: String,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "holoWave")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "waveAmp"
    )

    val activeBorder = if (isSpeaking) NeonCyan else NeonViolet.copy(alpha = 0.6f)

    Surface(
        modifier = modifier.semantics {
            contentDescription = if (isSpeaking) {
                "SightGuard voice assistant speaking: $spokenText"
            } else {
                "SightGuard voice assistant standby"
            }
        },
        color = CyberPanelBg.copy(alpha = 0.82f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, activeBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, activeBorder, CircleShape)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_cyber_guide_avatar),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Compact holographic audio waveform bars
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.height(22.dp)
            ) {
                val multipliers = listOf(0.45f, 0.9f, 0.65f, 1.0f, 0.55f)
                multipliers.forEachIndexed { idx, mult ->
                    val frac = if (isSpeaking) {
                        val offset = if (idx % 2 == 0) wavePhase else (1.35f - wavePhase)
                        (mult * offset).coerceIn(0.25f, 1.0f)
                    } else {
                        0.22f
                    }
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height((20f * frac).dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (isSpeaking) NeonCyan else TextSecondary.copy(alpha = 0.5f))
                    )
                }
            }

            if (isSpeaking && spokenText.isNotBlank()) {
                Text(
                    text = spokenText,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(120.dp)
                )
            }
        }
    }
}

@Composable
fun HudStatusPill(
    label: String,
    accentColor: Color,
    isActive: Boolean = true,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = CyberCardBg.copy(alpha = 0.85f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = if (isActive) 0.7f else 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isActive) accentColor else TextSecondary)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isActive) TextPrimary else TextSecondary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}
