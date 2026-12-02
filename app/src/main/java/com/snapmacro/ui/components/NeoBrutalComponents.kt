package com.snapmacro.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.snapmacro.ui.theme.BrutalCanvas
import com.snapmacro.ui.theme.BrutalDarkShadow
import com.snapmacro.ui.theme.BrutalInk
import com.snapmacro.ui.theme.BrutalRed
import com.snapmacro.ui.theme.BrutalUmber

@Composable
fun brutalBorderColor(): Color =
    if (isSystemInDarkTheme()) Color(0xFF3A3F42) else BrutalInk

@Composable
fun brutalSubtleBorderColor(): Color =
    if (isSystemInDarkTheme()) Color(0xFF2F3437) else BrutalInk.copy(alpha = 0.16f)

@Composable
fun brutalShadowColor(): Color =
    if (isSystemInDarkTheme()) BrutalDarkShadow else BrutalInk

/**
 * Draws an exact-fit unblurred Neo-Brutalist offset shadow behind the composable
 * without breaking width/weight layout measurements.
 */
fun Modifier.brutalHardShadow(
    color: Color,
    cornerRadius: Dp = 12.dp,
    offset: Dp = 3.dp,
): Modifier = if (offset <= 0.dp) {
    this
} else {
    this
        .padding(end = offset, bottom = offset)
        .drawBehind {
            val px = offset.toPx()
            val radius = cornerRadius.toPx()
            drawRoundRect(
                color = color,
                topLeft = Offset(px, px),
                size = size,
                cornerRadius = CornerRadius(radius, radius),
            )
        }
}

/**
 * Clean Swiss Neo-Brutalist surface card.
 * Defaults to crisp 1.5dp architectural border with zero noisy shadow; pass [shadowOffset] > 0.dp
 * only for hero/primary focal blocks.
 */
@Composable
fun BrutalCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = brutalBorderColor(),
    shadowColor: Color = brutalShadowColor(),
    cornerRadius: Dp = 14.dp,
    borderWidth: Dp = 1.5.dp,
    shadowOffset: Dp = 0.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .brutalHardShadow(
                color = shadowColor,
                cornerRadius = cornerRadius,
                offset = shadowOffset,
            )
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor),
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

/**
 * Compact Swiss pill/chip with restrained stroke and balanced padding.
 */
@Composable
fun BrutalPill(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = brutalBorderColor(),
    borderWidth: Dp = 1.25.dp,
    cornerRadius: Dp = 999.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            content = content,
        )
    }
}

/**
 * Tactile Neo-Brutalist button with exact-fit hard offset shadow (works cleanly with weight(1f),
 * fillMaxWidth(), and wrapContentWidth()).
 */
@Composable
fun BrutalActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = BrutalRed,
    contentColor: Color = Color.White,
    borderColor: Color = brutalBorderColor(),
    shadowColor: Color = brutalShadowColor(),
    cornerRadius: Dp = 12.dp,
    shadowOffset: Dp = 3.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 13.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val effectiveBg = if (enabled) containerColor else containerColor.copy(alpha = 0.45f)
    val effectiveShadow = if (enabled) shadowColor else shadowColor.copy(alpha = 0.25f)

    Surface(
        modifier = modifier
            .brutalHardShadow(
                color = effectiveShadow,
                cornerRadius = cornerRadius,
                offset = shadowOffset,
            )
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        shape = shape,
        color = effectiveBg,
        contentColor = contentColor,
        border = BorderStroke(1.5.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content,
        )
    }
}

/**
 * Signature Huemint-inspired BiteLog geometric brand mark:
 * Solid ink circle dot + "Bite" (Umber/Mist) + "Log" (Signal Red).
 */
@Composable
fun BiteLogWordmark(
    modifier: Modifier = Modifier,
) {
    val dark = isSystemInDarkTheme()
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(if (dark) BrutalCanvas else BrutalInk),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Bite",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 21.sp,
            letterSpacing = (-0.5).sp,
            color = if (dark) BrutalCanvas else BrutalUmber,
        )
        Text(
            text = "Log",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 21.sp,
            letterSpacing = (-0.5).sp,
            color = BrutalRed,
        )
    }
}

@Composable
fun BrutalSectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}
