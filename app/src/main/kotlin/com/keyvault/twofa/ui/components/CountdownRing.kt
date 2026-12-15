package com.keyvault.twofa.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.keyvault.twofa.R

/**
 * Circular countdown drawn on a Canvas. The ViewModel ticks once per second; between ticks the arc is
 * animated linearly towards the next second, so it moves smoothly without per-frame recomposition
 * (the animated value is read only in the draw phase). Turns to the error colour when [isExpiring].
 */
@Composable
fun CountdownRing(
    remainingMillis: Long,
    periodMillis: Long,
    isExpiring: Boolean,
    modifier: Modifier = Modifier,
    diameter: Dp = 36.dp,
    strokeWidth: Dp = 4.dp,
) {
    val progress = remember { Animatable(fraction(remainingMillis, periodMillis)) }
    LaunchedEffect(remainingMillis, periodMillis) {
        val step = minOf(1_000L, remainingMillis)
        progress.snapTo(fraction(remainingMillis, periodMillis))
        progress.animateTo(
            targetValue = fraction(remainingMillis - step, periodMillis),
            animationSpec = tween(durationMillis = step.toInt(), easing = LinearEasing),
        )
    }
    val color by animateColorAsState(
        targetValue = if (isExpiring) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        label = "countdownColor",
    )
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val seconds = ((remainingMillis + 999) / 1_000).toInt()
    val description = pluralStringResource(R.plurals.vault_seconds_left, seconds, seconds)

    Box(
        modifier = modifier
            .size(diameter)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(diameter)) {
            val stroke = strokeWidth.toPx()
            val topLeft = Offset(stroke / 2, stroke / 2)
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(trackColor, 0f, 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke))
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * progress.value,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Text(text = seconds.toString(), style = MaterialTheme.typography.labelSmall, color = color)
    }
}

private fun fraction(remainingMillis: Long, periodMillis: Long): Float =
    (remainingMillis.toFloat() / periodMillis).coerceIn(0f, 1f)
