package com.insou.autoa11y.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun BoxScope.MiuixRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    topOffset: Dp,
) {
    val transition = rememberInfiniteTransition(label = "refresh rotation")
    val rotation = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "refresh rotation",
    )
    val fraction = state.distanceFraction.coerceIn(0f, 1f)
    val visible = isRefreshing || fraction > 0f
    val color = MiuixTheme.colorScheme.primary
    val track = color.copy(alpha = 0.16f)

    Canvas(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .offset(y = topOffset + 8.dp + (fraction * 20).dp)
            .size(24.dp)
            .alpha(if (visible) 1f else 0f),
    ) {
        val strokeWidth = 2.5.dp.toPx()
        val inset = strokeWidth / 2f
        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
        val topLeft = Offset(inset, inset)
        drawArc(track, -90f, 300f, false, topLeft, arcSize, style = Stroke(strokeWidth, cap = StrokeCap.Round))
        drawArc(
            color = color,
            startAngle = if (isRefreshing) rotation.value - 90f else -90f,
            sweepAngle = if (isRefreshing) 95f else (fraction * 300f).coerceAtLeast(18f),
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(strokeWidth, cap = StrokeCap.Round),
        )
    }
}
