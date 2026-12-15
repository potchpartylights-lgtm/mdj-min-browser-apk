package com.mdj.minibrowser.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mdj.minibrowser.ui.theme.LocalMdjGlassColors

@Composable
fun MdjAmbientBackdrop(modifier: Modifier = Modifier) {
    val glass = LocalMdjGlassColors.current
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(glass.canvasBackground, glass.canvasSecondary)
                )
            )
    ) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glass.glowPrimary, Color.Transparent),
                center = Offset(size.width * 0.18f, size.height * 0.14f),
                radius = size.maxDimension * 0.45f
            ),
            radius = size.maxDimension * 0.45f,
            center = Offset(size.width * 0.18f, size.height * 0.14f)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glass.glowSecondary, Color.Transparent),
                center = Offset(size.width * 0.85f, size.height * 0.78f),
                radius = size.maxDimension * 0.48f
            ),
            radius = size.maxDimension * 0.48f,
            center = Offset(size.width * 0.85f, size.height * 0.78f)
        )
    }
}

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    strong: Boolean = false,
    elevation: Dp = 10.dp,
    borderColor: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val glass = LocalMdjGlassColors.current
    val fillColor = if (strong) glass.glassSurfaceStrong else glass.glassSurface
    val sheenBrush = Brush.verticalGradient(
        colors = listOf(
            glass.glassTopSheen.copy(alpha = if (glass.isDark) 0.14f else 0.45f),
            Color.Transparent
        )
    )
    val strokeBrush = if (borderColor != null) {
        Brush.verticalGradient(listOf(borderColor, borderColor.copy(alpha = 0.55f)))
    } else {
        Brush.verticalGradient(
            colors = listOf(
                glass.glassTopSheen,
                glass.glassBorder
            )
        )
    }

    Surface(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.55f else 0.18f),
                spotColor = Color.Black.copy(alpha = if (glass.isDark) 0.65f else 0.22f)
            )
            .border(width = 1.dp, brush = strokeBrush, shape = shape),
        shape = shape,
        color = fillColor,
        tonalElevation = 0.dp
    ) {
        Box(
            modifier = Modifier.background(sheenBrush),
            content = content
        )
    }
}

@Composable
fun GlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    testTag: String? = null,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val tagMod = if (testTag != null) Modifier.testTag(testTag) else Modifier
    Box(
        modifier = modifier
            .then(tagMod)
            .minimumInteractiveComponentSize()
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = ripple(bounded = true, radius = 22.dp),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
fun TabCountBadge(
    count: Int,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    val label = if (count > 99) "99+" else count.toString()
    val shape = RoundedCornerShape(7.5.dp)

    val fillBrush = if (glass.isDark) {
        Brush.linearGradient(
            colors = listOf(
                glass.accent.copy(alpha = 0.34f),
                Color(0xFF172233).copy(alpha = 0.88f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.96f),
                lerp(glass.accent, Color.White, 0.72f).copy(alpha = 0.92f)
            )
        )
    }
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            if (glass.isDark) Color.White.copy(alpha = 0.85f) else glass.textPrimary.copy(alpha = 0.92f),
            glass.accent.copy(alpha = 0.88f),
            glass.textPrimary.copy(alpha = 0.56f)
        )
    )

    Box(
        modifier = modifier
            .size(24.dp)
            .shadow(
                elevation = if (glass.isDark) 5.dp else 3.dp,
                shape = shape,
                ambientColor = glass.accent.copy(alpha = 0.45f),
                spotColor = Color.Black.copy(alpha = if (glass.isDark) 0.6f else 0.22f)
            )
            .clip(shape)
            .background(fillBrush)
            .border(width = 1.6.dp, brush = borderBrush, shape = shape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawGlossyDomeHighlight(isDark = glass.isDark, intensity = 0.85f)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (count > 9) 10.sp else 11.sp,
                fontWeight = FontWeight.Bold,
                shadow = Shadow(
                    color = if (glass.isDark) Color.Black.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.7f),
                    offset = Offset(0f, 1.2f),
                    blurRadius = 2.5f
                )
            ),
            color = glass.textPrimary,
            maxLines = 1
        )
    }
}

@Composable
fun DomainAvatarBadge(
    title: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp
) {
    val glass = LocalMdjGlassColors.current
    val letter = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"
    val shape = RoundedCornerShape(14.dp)

    val topFill = if (glass.isDark) {
        lerp(accentColor, Color.White, 0.24f).copy(alpha = 0.36f)
    } else {
        lerp(accentColor, Color.White, 0.72f).copy(alpha = 0.96f)
    }
    val bottomFill = if (glass.isDark) {
        lerp(accentColor, Color.Black, 0.44f).copy(alpha = 0.34f)
    } else {
        lerp(accentColor, Color(0xFF0F172A), 0.14f).copy(alpha = 0.24f)
    }
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (glass.isDark) 0.54f else 0.96f),
            accentColor.copy(alpha = if (glass.isDark) 0.58f else 0.58f),
            lerp(accentColor, Color.Black, 0.38f).copy(alpha = if (glass.isDark) 0.42f else 0.26f)
        )
    )
    val letterColor = if (glass.isDark) {
        lerp(accentColor, Color.White, 0.28f)
    } else {
        lerp(accentColor, Color.Black, 0.30f)
    }

    Box(
        modifier = modifier
            .size(size)
            .shadow(
                elevation = if (glass.isDark) 7.dp else 4.dp,
                shape = shape,
                ambientColor = accentColor.copy(alpha = 0.42f),
                spotColor = Color.Black.copy(alpha = if (glass.isDark) 0.62f else 0.22f)
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(topFill, accentColor.copy(alpha = if (glass.isDark) 0.22f else 0.44f), bottomFill)
                )
            )
            .border(width = 1.15.dp, brush = borderBrush, shape = shape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawGlossyDomeHighlight(isDark = glass.isDark, intensity = 0.95f)
        }
        Text(
            text = letter,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                shadow = Shadow(
                    color = if (glass.isDark) Color.Black.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.65f),
                    offset = Offset(0f, 1.5f),
                    blurRadius = 3f
                )
            ),
            color = letterColor,
            modifier = Modifier.padding(2.dp)
        )
    }
}
