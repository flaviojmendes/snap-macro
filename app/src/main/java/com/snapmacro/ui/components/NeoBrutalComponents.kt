package com.snapmacro.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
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
    if (isSystemInDarkTheme()) BrutalCanvas.copy(alpha = 0.85f) else BrutalInk

@Composable
fun brutalShadowColor(): Color =
    if (isSystemInDarkTheme()) BrutalDarkShadow else BrutalInk

/**
 * Swiss Neo-Brutalist card with a crisp 2dp border and solid unblurred hard-offset drop shadow.
 */
@Composable
fun BrutalCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = brutalBorderColor(),
    shadowColor: Color = brutalShadowColor(),
    cornerRadius: Dp = 12.dp,
    borderWidth: Dp = 2.dp,
    shadowOffset: Dp = 4.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier.padding(end = shadowOffset, bottom = shadowOffset),
    ) {
        // Hard unblurred Neo-Brutalist offset shadow
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = shadowOffset, y = shadowOffset)
                .clip(shape)
                .background(shadowColor),
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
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
}

/**
 * Compact Neo-Brutalist pill/tag with crisp ink outline.
 */
@Composable
fun BrutalPill(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    borderColor: Color = brutalBorderColor(),
    borderWidth: Dp = 1.5.dp,
    cornerRadius: Dp = 8.dp,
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
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            content = content,
        )
    }
}

/**
 * Chunky Neo-Brutalist action button with crisp 2dp border and solid 3dp offset shadow.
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
    cornerRadius: Dp = 10.dp,
    shadowOffset: Dp = 3.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val effectiveBg = if (enabled) containerColor else containerColor.copy(alpha = 0.45f)
    Box(
        modifier = modifier.padding(end = shadowOffset, bottom = shadowOffset),
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(x = shadowOffset, y = shadowOffset)
                .clip(shape)
                .background(if (enabled) shadowColor else shadowColor.copy(alpha = 0.35f)),
        )
        Surface(
            modifier = Modifier
                .clip(shape)
                .clickable(enabled = enabled, onClick = onClick),
            shape = shape,
            color = effectiveBg,
            contentColor = contentColor,
            border = BorderStroke(2.dp, borderColor),
        ) {
            Row(
                modifier = Modifier.padding(contentPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                content = content,
            )
        }
    }
}

/**
 * Signature Huemint-inspired BiteLog geometric brand mark:
 * Solid ink circle dot + "Bite" (Umber/Light) + "Log" (Signal Red).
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
                .size(16.dp)
                .clip(CircleShape)
                .background(if (dark) BrutalCanvas else BrutalInk),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "Bite",
            fontWeight = FontWeight.Black,
            fontSize = 22.sp,
            letterSpacing = (-0.5).sp,
            color = if (dark) BrutalCanvas else BrutalUmber,
        )
        Text(
            text = "Log",
            fontWeight = FontWeight.Black,
            fontSize = 22.sp,
            letterSpacing = (-0.5).sp,
            color = BrutalRed,
        )
    }
}

@Composable
fun BrutalSectionHeader(
    title: String,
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
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(BrutalRed)
                    .border(1.5.dp, brutalBorderColor()),
            )
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        trailing?.invoke()
    }
}
