package com.mdj.minibrowser.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mdj.minibrowser.domain.ShortcutActionType
import com.mdj.minibrowser.ui.theme.LocalMdjGlassColors

private fun Modifier.defaultIconSize(defaultWidth: Dp, defaultHeight: Dp): Modifier = this.layout { measurable, constraints ->
    val targetWidth = if (constraints.hasFixedWidth) {
        constraints.maxWidth
    } else {
        defaultWidth.roundToPx().coerceIn(constraints.minWidth, constraints.maxWidth)
    }
    val targetHeight = if (constraints.hasFixedHeight) {
        constraints.maxHeight
    } else {
        defaultHeight.roundToPx().coerceIn(constraints.minHeight, constraints.maxHeight)
    }
    val placeable = measurable.measure(Constraints.fixed(targetWidth, targetHeight))
    layout(placeable.width, placeable.height) {
        placeable.placeRelative(0, 0)
    }
}

/**
 * Drop-in replacement for Material3 Icon that renders vector artwork as a sculpted
 * 3D glossy glass/crystal object with floating drop shadow, lower bevel extrusion,
 * multi-stop 3D gradient lighting, and a clipped upper-left specular reflection.
 */
@Composable
fun MdjGlossyIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current
) {
    val glass = LocalMdjGlassColors.current
    val painter = rememberVectorPainter(imageVector)
    val resolvedTint = if (tint == Color.Unspecified) LocalContentColor.current else tint

    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics {
            this.contentDescription = contentDescription
            this.role = Role.Image
        }
    } else {
        Modifier
    }

    val palette = remember(resolvedTint, glass.isDark) {
        buildGlossyGlyphPalette(resolvedTint, glass.isDark)
    }

    Canvas(
        modifier = semanticsModifier
            .then(modifier)
            .defaultIconSize(imageVector.defaultWidth, imageVector.defaultHeight)
    ) {
        drawGlossyVectorGlyph(
            painter = painter,
            palette = palette,
            baseAlpha = resolvedTint.alpha
        )
    }
}

private data class GlossyGlyphPalette(
    val topHighlight: Color,
    val upperMid: Color,
    val core: Color,
    val bottomDepth: Color,
    val bevelColor: Color,
    val shadowColor: Color,
    val specularAlpha: Float,
    val rimColor: Color,
    val rimAlpha: Float
)

private fun buildGlossyGlyphPalette(tint: Color, isDark: Boolean): GlossyGlyphPalette {
    val opaqueTint = tint.copy(alpha = 1f)
    val lum = opaqueTint.luminance()
    val alphaFactor = tint.alpha.coerceIn(0f, 1f)

    return when {
        // Dark ink tints (Light-mode primary text or Dark-mode on-cyan icons)
        lum < 0.16f -> {
            val sheenTint = if (isDark) Color(0xFF93C5FD) else Color(0xFF60A5FA)
            GlossyGlyphPalette(
                topHighlight = lerp(opaqueTint, sheenTint, 0.42f),
                upperMid = lerp(opaqueTint, Color(0xFF334155), 0.35f),
                core = opaqueTint,
                bottomDepth = lerp(opaqueTint, Color.Black, 0.45f),
                bevelColor = lerp(opaqueTint, Color.Black, 0.65f).copy(alpha = 0.42f * alphaFactor),
                shadowColor = Color.Black.copy(alpha = (if (isDark) 0.35f else 0.18f) * alphaFactor),
                specularAlpha = 0.30f * alphaFactor,
                rimColor = Color(0xFF93C5FD),
                rimAlpha = 0.16f * alphaFactor
            )
        }
        // Luminous white/ice tints (Dark-mode primary text or Light-mode on-accent buttons)
        lum > 0.72f -> {
            GlossyGlyphPalette(
                topHighlight = Color.White,
                upperMid = lerp(opaqueTint, Color(0xFFE0F2FE), 0.42f),
                core = opaqueTint,
                bottomDepth = lerp(opaqueTint, Color(0xFF94A3B8), 0.30f),
                bevelColor = Color(0xFF334155).copy(alpha = (if (isDark) 0.68f else 0.36f) * alphaFactor),
                shadowColor = Color.Black.copy(alpha = (if (isDark) 0.50f else 0.24f) * alphaFactor),
                specularAlpha = 0.50f * alphaFactor,
                rimColor = Color(0xFFBAE6FD),
                rimAlpha = 0.22f * alphaFactor
            )
        }
        // Chromatic & mid-slate accents (cyan, indigo, emerald, amber, rose, secondary slate)
        else -> {
            val highlightRatio = if (isDark) 0.56f else 0.44f
            val depthRatio = if (isDark) 0.30f else 0.36f
            GlossyGlyphPalette(
                topHighlight = lerp(opaqueTint, Color.White, highlightRatio),
                upperMid = lerp(opaqueTint, Color.White, 0.16f),
                core = opaqueTint,
                bottomDepth = lerp(opaqueTint, Color.Black, depthRatio),
                bevelColor = lerp(opaqueTint, Color.Black, 0.52f).copy(alpha = 0.66f * alphaFactor),
                shadowColor = lerp(opaqueTint, Color.Black, 0.62f).copy(
                    alpha = (if (isDark) 0.52f else 0.26f) * alphaFactor
                ),
                specularAlpha = (if (isDark) 0.48f else 0.42f) * alphaFactor,
                rimColor = lerp(opaqueTint, Color.White, 0.45f),
                rimAlpha = 0.22f * alphaFactor
            )
        }
    }
}

private fun DrawScope.drawGlossyVectorGlyph(
    painter: VectorPainter,
    palette: GlossyGlyphPalette,
    baseAlpha: Float
) {
    if (size.width <= 0f || size.height <= 0f || baseAlpha <= 0.01f) return

    // Soft floating drop shadow (dual pass for natural Gaussian-like falloff)
    if (palette.shadowColor.alpha > 0.01f) {
        translate(left = 0.55.dp.toPx(), top = 1.9.dp.toPx()) {
            with(painter) {
                draw(
                    size = size,
                    alpha = palette.shadowColor.alpha * 0.42f,
                    colorFilter = ColorFilter.tint(palette.shadowColor.copy(alpha = 1f))
                )
            }
        }
        translate(left = 0.3.dp.toPx(), top = 1.15.dp.toPx()) {
            with(painter) {
                draw(
                    size = size,
                    alpha = palette.shadowColor.alpha * 0.72f,
                    colorFilter = ColorFilter.tint(palette.shadowColor.copy(alpha = 1f))
                )
            }
        }
    }

    // Subtle 3D lower bevel extrusion
    if (palette.bevelColor.alpha > 0.01f) {
        translate(left = 0f, top = 0.5.dp.toPx()) {
            with(painter) {
                draw(
                    size = size,
                    alpha = palette.bevelColor.alpha,
                    colorFilter = ColorFilter.tint(palette.bevelColor.copy(alpha = 1f))
                )
            }
        }
    }

    // Offscreen compositing for 3D body gradient + curved top-left glass reflection
    val bodyBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to palette.topHighlight,
            0.28f to palette.upperMid,
            0.64f to palette.core,
            1.0f to palette.bottomDepth
        ),
        start = Offset(0f, 0f),
        end = Offset(size.width, size.height)
    )

    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(Offset.Zero, size), Paint())
        try {
            with(painter) {
                draw(size = size, alpha = baseAlpha)
            }
            drawRect(
                brush = bodyBrush,
                blendMode = BlendMode.SrcIn
            )
            if (palette.specularAlpha > 0.01f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = palette.specularAlpha),
                            Color.White.copy(alpha = palette.specularAlpha * 0.34f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.28f, size.height * 0.16f),
                        radius = size.maxDimension * 0.62f
                    ),
                    radius = size.maxDimension * 0.62f,
                    center = Offset(size.width * 0.28f, size.height * 0.16f),
                    blendMode = BlendMode.SrcAtop
                )
            }
            if (palette.rimAlpha > 0.01f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            palette.rimColor.copy(alpha = palette.rimAlpha),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.80f, size.height * 0.84f),
                        radius = size.maxDimension * 0.42f
                    ),
                    radius = size.maxDimension * 0.42f,
                    center = Offset(size.width * 0.80f, size.height * 0.84f),
                    blendMode = BlendMode.SrcAtop
                )
            }
        } finally {
            canvas.restore()
        }
    }
}

/**
 * Floating 3D beveled crystal container hosting a glossy 3D icon inside.
 * Adapts crystal depth, specular highlights, and drop shadows for both Light and Dark modes.
 */
@Composable
fun GlossyFeatureBadge(
    icon: ImageVector,
    accentColor: Color,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    shape: Shape = RoundedCornerShape(14.dp),
    iconTint: Color? = null
) {
    val glass = LocalMdjGlassColors.current
    val resolvedIconTint = iconTint ?: if (glass.isDark) {
        lerp(accentColor, Color.White, 0.28f)
    } else {
        lerp(accentColor, Color.Black, 0.20f)
    }

    val crystalTop = if (glass.isDark) {
        lerp(accentColor, Color.White, 0.24f).copy(alpha = 0.34f)
    } else {
        lerp(accentColor, Color.White, 0.72f).copy(alpha = 0.96f)
    }
    val crystalMid = if (glass.isDark) {
        accentColor.copy(alpha = 0.20f)
    } else {
        lerp(accentColor, Color.White, 0.46f).copy(alpha = 0.92f)
    }
    val crystalBottom = if (glass.isDark) {
        lerp(accentColor, Color.Black, 0.48f).copy(alpha = 0.36f)
    } else {
        lerp(accentColor, Color(0xFF0F172A), 0.14f).copy(alpha = 0.24f)
    }

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (glass.isDark) 0.52f else 0.96f),
            accentColor.copy(alpha = if (glass.isDark) 0.56f else 0.58f),
            lerp(accentColor, Color.Black, 0.38f).copy(alpha = if (glass.isDark) 0.45f else 0.28f)
        )
    )

    Box(
        modifier = modifier
            .size(size)
            .shadow(
                elevation = if (glass.isDark) 8.dp else 5.dp,
                shape = shape,
                ambientColor = accentColor.copy(alpha = if (glass.isDark) 0.45f else 0.26f),
                spotColor = Color.Black.copy(alpha = if (glass.isDark) 0.65f else 0.24f)
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to crystalTop,
                        0.52f to crystalMid,
                        1.0f to crystalBottom
                    )
                )
            )
            .border(width = 1.15.dp, brush = borderBrush, shape = shape),
        contentAlignment = Alignment.Center
    ) {
        // Curved dome glass reflection across top half
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawGlossyDomeHighlight(isDark = glass.isDark, intensity = 1f)
        }
        MdjGlossyIcon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = resolvedIconTint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Floating 3D beveled circular crystal frame for wrapping the glossy brand medallion.
 */
@Composable
fun GlossyEmblemFrame(
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    accentColor: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val glass = LocalMdjGlassColors.current
    val glow = accentColor ?: glass.accent
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (glass.isDark) 0.72f else 0.96f),
            glow.copy(alpha = 0.88f),
            lerp(glow, Color.Black, 0.42f).copy(alpha = 0.72f)
        )
    )

    Box(
        modifier = modifier
            .size(size)
            .shadow(
                elevation = if (glass.isDark) 14.dp else 10.dp,
                shape = CircleShape,
                ambientColor = glow.copy(alpha = 0.55f),
                spotColor = Color.Black.copy(alpha = if (glass.isDark) 0.72f else 0.28f)
            )
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        glow.copy(alpha = 0.24f),
                        Color(0xFF08101B)
                    )
                )
            )
            .border(width = 1.8.dp, brush = rimBrush, shape = CircleShape),
        contentAlignment = Alignment.Center
    ) {
        content()
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subtle curved top crystal lens sheen over emblem
            drawGlossyDomeHighlight(isDark = true, intensity = 0.42f)
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.34f),
                        Color.Transparent
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(this.size.width * 0.7f, this.size.height * 0.7f)
                ),
                radius = (this.size.minDimension / 2f) - 1.5.dp.toPx(),
                style = Stroke(width = 1.dp.toPx())
            )
        }
    }
}

/**
 * Floating 3D glossy glass tile for Home Quick Shortcuts & Shortcut Settings.
 * Preserves the short badge text legibility while adding beveling, curved glass sheen,
 * and a subtle 3D action glyph for non-URL browser shortcuts.
 */
@Composable
fun GlossyShortcutBadge(
    badgeText: String,
    accentColor: Color,
    actionType: ShortcutActionType,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    cornerRadius: Dp = 16.dp,
    labelStyle: TextStyle = MaterialTheme.typography.titleSmall
) {
    val glass = LocalMdjGlassColors.current
    val shape = RoundedCornerShape(cornerRadius)

    val labelColor = if (glass.isDark) {
        lerp(accentColor, Color.White, 0.32f)
    } else {
        lerp(accentColor, Color.Black, 0.34f)
    }

    val topFill = if (glass.isDark) {
        lerp(accentColor, Color.White, 0.26f).copy(alpha = 0.36f)
    } else {
        lerp(accentColor, Color.White, 0.74f).copy(alpha = 0.96f)
    }
    val midFill = if (glass.isDark) {
        accentColor.copy(alpha = 0.20f)
    } else {
        lerp(accentColor, Color.White, 0.48f).copy(alpha = 0.88f)
    }
    val bottomFill = if (glass.isDark) {
        lerp(accentColor, Color.Black, 0.45f).copy(alpha = 0.36f)
    } else {
        lerp(accentColor, Color(0xFF0F172A), 0.14f).copy(alpha = 0.26f)
    }

    val borderBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (glass.isDark) 0.56f else 0.96f),
            accentColor.copy(alpha = if (glass.isDark) 0.62f else 0.64f),
            lerp(accentColor, Color.Black, 0.38f).copy(alpha = if (glass.isDark) 0.42f else 0.28f)
        )
    )

    val actionIcon: ImageVector? = when (actionType) {
        ShortcutActionType.OPEN_URL -> null
        ShortcutActionType.OPEN_BOOKMARKS -> Icons.Rounded.Bookmarks
        ShortcutActionType.OPEN_HISTORY -> Icons.Rounded.History
        ShortcutActionType.OPEN_DOWNLOADS -> Icons.Rounded.Download
        ShortcutActionType.OPEN_SECURITY -> Icons.Rounded.Security
        ShortcutActionType.OPEN_STORAGE -> Icons.Rounded.Storage
        ShortcutActionType.NEW_TAB -> Icons.Rounded.AddCircleOutline
    }

    Box(
        modifier = modifier
            .size(size)
            .shadow(
                elevation = if (glass.isDark) 9.dp else 6.dp,
                shape = shape,
                ambientColor = accentColor.copy(alpha = if (glass.isDark) 0.48f else 0.28f),
                spotColor = Color.Black.copy(alpha = if (glass.isDark) 0.68f else 0.24f)
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to topFill,
                        0.50f to midFill,
                        1.0f to bottomFill
                    )
                )
            )
            .border(width = 1.2.dp, brush = borderBrush, shape = shape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawGlossyDomeHighlight(isDark = glass.isDark, intensity = 1f)
            // Subtle inner bottom rim reflection
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        accentColor.copy(alpha = if (glass.isDark) 0.18f else 0.12f)
                    )
                ),
                cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
            )
        }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = badgeText,
                style = labelStyle.copy(
                    fontWeight = FontWeight.Bold,
                    shadow = androidx.compose.ui.graphics.Shadow(
                        color = if (glass.isDark) Color.Black.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.65f),
                        offset = Offset(0f, 1.5f),
                        blurRadius = 3f
                    )
                ),
                color = labelColor,
                maxLines = 1
            )
            if (actionIcon != null) {
                MdjGlossyIcon(
                    imageVector = actionIcon,
                    contentDescription = null,
                    tint = labelColor.copy(alpha = 0.88f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.5.dp)
                        .size(11.dp)
                )
            }
        }
    }
}

/**
 * Glossy 3D spherical color crystal orb used for shortcut accent selection.
 */
@Composable
fun GlossyColorOrb(
    color: Color,
    selected: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    Box(
        modifier = modifier
            .size(36.dp)
            .shadow(
                elevation = if (selected) 8.dp else 4.dp,
                shape = CircleShape,
                ambientColor = color.copy(alpha = 0.55f),
                spotColor = Color.Black.copy(alpha = 0.45f)
            )
            .clip(CircleShape)
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) glass.textPrimary else Color.White.copy(alpha = 0.48f),
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        lerp(color, Color.White, 0.52f),
                        color,
                        lerp(color, Color.Black, 0.36f)
                    ),
                    center = Offset(size.width * 0.28f, size.height * 0.24f),
                    radius = size.minDimension * 0.78f
                )
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.72f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.30f, size.height * 0.24f),
                    radius = size.minDimension * 0.34f
                ),
                radius = size.minDimension * 0.34f,
                center = Offset(size.width * 0.30f, size.height * 0.24f)
            )
        }
        if (selected) {
            MdjGlossyIcon(
                imageVector = Icons.Rounded.Check,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Shared curved glass reflection arc drawn across the upper surface of glossy badges.
 */
internal fun DrawScope.drawGlossyDomeHighlight(
    isDark: Boolean,
    intensity: Float = 1f
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return

    val domePath = Path().apply {
        moveTo(0f, 0f)
        lineTo(w, 0f)
        lineTo(w, h * 0.40f)
        quadraticTo(w * 0.50f, h * 0.56f, 0f, h * 0.42f)
        close()
    }
    val topAlpha = (if (isDark) 0.28f else 0.72f) * intensity
    val midAlpha = (if (isDark) 0.08f else 0.22f) * intensity
    drawPath(
        path = domePath,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = topAlpha),
                Color.White.copy(alpha = midAlpha),
                Color.Transparent
            ),
            startY = 0f,
            endY = h * 0.55f
        )
    )
    // Specular glint near top-left edge
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = (if (isDark) 0.36f else 0.80f) * intensity),
                Color.Transparent
            ),
            center = Offset(w * 0.28f, h * 0.14f),
            radius = w * 0.32f
        ),
        topLeft = Offset(w * 0.08f, h * 0.04f),
        size = Size(w * 0.42f, h * 0.22f)
    )
}
