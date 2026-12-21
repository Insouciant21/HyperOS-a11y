package com.insou.autoa11y.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Virtualized card row segment for LazyColumn lists: renders outer squircle corners only
 * on the first/last items of a group and uses fast opaque rect + seam bleed on middle rows.
 */
@Composable
fun CardSegment(
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.surfaceContainer,
    contentColor: Color = MiuixTheme.colorScheme.onSurfaceContainer,
    cornerRadius: Dp = CardDefaults.CornerRadius,
    outerHorizontalPadding: Dp = 12.dp,
    outerBottomPadding: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val topCornerRadius = if (isFirst) cornerRadius else 0.dp
    val bottomCornerRadius = if (isLast) cornerRadius else 0.dp
    val overlapBottom = !isLast && bottomCornerRadius == 0.dp && color.alpha == 1f
    val seamBleed = if (overlapBottom) {
        Modifier.drawBehind {
            val bleedTop = (size.height - 2f).coerceAtLeast(0f)
            drawRect(
                color = color,
                topLeft = Offset(0f, bleedTop),
                size = Size(size.width, size.height - bleedTop + 2f),
            )
        }
    } else {
        Modifier
    }
    val background = if (topCornerRadius == 0.dp && bottomCornerRadius == 0.dp) {
        Modifier.background(color)
    } else {
        Modifier.squircleSurface(color, topCornerRadius, topCornerRadius, bottomCornerRadius, bottomCornerRadius)
    }
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(
                    start = outerHorizontalPadding,
                    end = outerHorizontalPadding,
                    bottom = if (isLast) outerBottomPadding else 0.dp,
                )
                .then(seamBleed)
                .then(background),
            content = content,
        )
    }
}
