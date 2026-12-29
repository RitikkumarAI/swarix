package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.LocalSwarixColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Symmetrical Centered Golden Spectrum Waveform matching Swarix Mobile Playback UI.
 * Bars radiate vertically around the center axis with tall organic peaks flanking the center
 * and smooth harmonic motion during active playback.
 */
@Composable
fun VisualWaveformComponent(
    isPlaying: Boolean,
    bassHapticsEnabled: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = LocalSwarixColors.current

    val phaseState: State<Float>? = if (isPlaying) {
        val infiniteTransition = rememberInfiniteTransition(label = "waveform_anim")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(1350, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "phase"
        )
    } else {
        null
    }

    Canvas(modifier = modifier) {
        val phase = phaseState?.value ?: 0f
        val barCount = 34
        val totalWidth = size.width
        val totalHeight = size.height
        val slotWidth = totalWidth / barCount
        val barWidth = (slotWidth * 0.48f).coerceIn(2.2f, 5.5f)
        val centerY = totalHeight / 2f

        val topGold = Color(0xFFF6D98E)
        val midGold = colors.primaryAccent
        val edgeGold = Color(0xFFB38638)

        val brush = Brush.verticalGradient(
            colors = listOf(topGold, midGold, edgeGold)
        )

        for (i in 0 until barCount) {
            val norm = (i.toFloat() / (barCount - 1).coerceAtLeast(1)) // 0..1 across width
            val distFromCenter = abs(norm - 0.5f) * 2f // 0 center .. 1 edges

            // Dual-lobe symmetric vocal/beat envelope (tapers at far edges & dips cleanly at very middle like reference)
            val lobe = sin(distFromCenter * PI.toFloat()).coerceIn(0.18f, 1f)
            val centerDip = if (distFromCenter < 0.12f) 0.35f + distFromCenter * 3f else 1f
            val baseEnvelope = (lobe * centerDip).coerceIn(0.14f, 1f)

            val dynamicAmplitude = if (isPlaying) {
                val h1 = abs(sin(norm * 10.5f + phase))
                val h2 = abs(sin(norm * 18.0f - phase * 1.4f))
                val boost = if (bassHapticsEnabled && distFromCenter > 0.35f) 1.15f else 1.0f
                (baseEnvelope * (0.34f + 0.66f * (0.65f * h1 + 0.35f * h2)) * boost).coerceIn(0.12f, 1f)
            } else {
                (baseEnvelope * 0.38f).coerceIn(0.10f, 0.42f)
            }

            val barHeight = (totalHeight * dynamicAmplitude).coerceAtLeast(4f)
            val topY = centerY - barHeight / 2f
            val x = i * slotWidth + (slotWidth - barWidth) / 2f
            val alpha = (0.45f + 0.55f * (1f - distFromCenter * 0.45f)).coerceIn(0.35f, 1f)

            drawRoundRect(
                brush = brush,
                topLeft = Offset(x, topY),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                alpha = alpha
            )
        }
    }
}
