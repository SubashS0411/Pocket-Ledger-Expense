package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

/**
 * Full-bleed atmospheric deep forest teal gradient canvas accented with soft ambient radial
 * glow orbs for calm, modern fintech depth at 60fps across all Android API levels.
 */
@Composable
fun ForestTealAtmosphereBackground(
    isDark: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val bgBrush = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF061E1A),
                Color(0xFF0A332C),
                Color(0xFF0B2924),
                Color(0xFF061714)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF0B463B),
                Color(0xFF106354),
                Color(0xFF0F4C41),
                Color(0xFF092E28)
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgBrush)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Top-right luminous emerald orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF28C2A2).copy(alpha = if (isDark) 0.24f else 0.30f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.90f, h * 0.12f),
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = Offset(w * 0.90f, h * 0.12f)
            )
            // Mid-left warm amber/mint accent glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFE5B869).copy(alpha = if (isDark) 0.10f else 0.13f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.08f, h * 0.48f),
                    radius = w * 0.58f
                ),
                radius = w * 0.58f,
                center = Offset(w * 0.08f, h * 0.48f)
            )
            // Bottom-center deep teal lift behind CTA dock
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF1BA88C).copy(alpha = if (isDark) 0.18f else 0.22f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.52f, h * 0.92f),
                    radius = w * 0.80f
                ),
                radius = w * 0.80f,
                center = Offset(w * 0.52f, h * 0.92f)
            )
        }
        content()
    }
}

/**
 * Soft translucent glass card with a subtle top-lit gradient fill and crisp 1.dp hairline rim.
 * Safe and smooth across all API levels without heavy live RenderEffect blur jitter.
 */
@Composable
fun GlassSurfaceCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    topAlpha: Float = 0.16f,
    bottomAlpha: Float = 0.08f,
    borderAlpha: Float = 0.24f,
    shadowElevation: Dp = 0.dp,
    tintColor: Color = Color.White,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val fillBrush = Brush.verticalGradient(
        colors = listOf(
            tintColor.copy(alpha = topAlpha),
            tintColor.copy(alpha = bottomAlpha)
        )
    )
    val borderBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = borderAlpha),
            Color.White.copy(alpha = borderAlpha * 0.35f)
        )
    )
    val baseModifier = modifier
        .then(
            if (shadowElevation > 0.dp) {
                Modifier.shadow(
                    elevation = shadowElevation,
                    shape = shape,
                    ambientColor = Color(0x2806241F),
                    spotColor = Color(0x3606241F)
                )
            } else {
                Modifier
            }
        )
        .clip(shape)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)

    Surface(
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, borderBrush),
        modifier = baseModifier
    ) {
        Box(
            modifier = Modifier.background(fillBrush),
            content = content
        )
    }
}

/**
 * Loads bundled raster hero artwork asynchronously via Coil with preview fallback.
 */
@Composable
fun HeroDrawableImage(
    @DrawableRes drawableRes: Int,
    contentDescription: String,
    modifier: Modifier = Modifier,
    aspectRatio: Float = 4f / 3f,
    shape: Shape = RoundedCornerShape(24.dp)
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(drawableRes)
    } else {
        null
    }
    AsyncImage(
        model = drawableRes,
        contentDescription = contentDescription,
        placeholder = previewPainter,
        error = previewPainter,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(shape)
    )
}
