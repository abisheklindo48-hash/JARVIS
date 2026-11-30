package com.example.ui.components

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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.CobaltBlue
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.ObsidianVoid

@Composable
fun ArcReactorOrb(
    isListening: Boolean,
    isProcessing: Boolean,
    rmsDb: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "jarvis_orb")
    val outerAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isProcessing) 1600 else if (isListening) 3200 else 9000,
                easing = LinearEasing
            )
        ),
        label = "outer_angle"
    )
    val innerAngle by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isProcessing) 1200 else 6000,
                easing = LinearEasing
            )
        ),
        label = "inner_angle"
    )
    val breath by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )

    val normalizedRms = ((rmsDb + 2f) / 14f).coerceIn(0f, 1f)
    val pulseScale by animateFloatAsState(
        targetValue = if (isListening) 1f + normalizedRms * 0.22f else breath,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 350f),
        label = "rms_scale"
    )

    val coreColor = when {
        isListening -> EmeraldPulse
        isProcessing -> CobaltBlue
        else -> ArcCyan
    }

    val contentDesc = if (isListening) {
        stringResource(R.string.mic_stop_desc)
    } else {
        stringResource(R.string.mic_content_desc)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(188.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = coreColor),
                role = Role.Button,
                onClickLabel = contentDesc,
                onClick = onClick
            )
            .testTag("jarvis_voice_orb")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = size.minDimension / 2f

            // Ambient radial halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreColor.copy(alpha = if (isListening) 0.34f else 0.18f),
                        coreColor.copy(alpha = 0.04f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius * pulseScale.coerceAtMost(1.1f)
                ),
                radius = maxRadius,
                center = center
            )

            // Outer rotating segmented telemetry ring
            val outerR = maxRadius * 0.82f
            val outerStroke = 3.5.dp.toPx()
            for (i in 0 until 3) {
                drawArc(
                    color = coreColor.copy(alpha = 0.72f),
                    startAngle = outerAngle + i * 120f,
                    sweepAngle = 74f,
                    useCenter = false,
                    topLeft = Offset(center.x - outerR, center.y - outerR),
                    size = Size(outerR * 2, outerR * 2),
                    style = Stroke(width = outerStroke, cap = StrokeCap.Round)
                )
            }

            // Middle counter-rotating dashed arc
            val midR = maxRadius * 0.67f
            val midStroke = 2.dp.toPx()
            for (i in 0 until 4) {
                drawArc(
                    color = coreColor.copy(alpha = 0.42f),
                    startAngle = innerAngle + i * 90f,
                    sweepAngle = 46f,
                    useCenter = false,
                    topLeft = Offset(center.x - midR, center.y - midR),
                    size = Size(midR * 2, midR * 2),
                    style = Stroke(width = midStroke, cap = StrokeCap.Round)
                )
            }

            // Core glowing disc
            val coreR = maxRadius * 0.50f * (if (isListening) (0.95f + normalizedRms * 0.12f) else 1f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreColor.copy(alpha = 0.92f),
                        coreColor.copy(alpha = 0.35f),
                        ObsidianVoid.copy(alpha = 0.95f)
                    ),
                    center = center,
                    radius = coreR
                ),
                radius = coreR,
                center = center
            )
            drawCircle(
                color = coreColor.copy(alpha = 0.9f),
                radius = coreR,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = when {
                    isListening -> Icons.Rounded.Stop
                    isProcessing -> Icons.Rounded.GraphicEq
                    else -> Icons.Rounded.Mic
                },
                contentDescription = contentDesc,
                tint = ObsidianVoid,
                modifier = Modifier.size(34.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = when {
                    isListening -> "LISTENING"
                    isProcessing -> "THINKING"
                    else -> "TAP TO SPEAK"
                },
                style = MaterialTheme.typography.labelSmall,
                color = ObsidianVoid
            )
        }
    }
}
