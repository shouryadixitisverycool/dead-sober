package dev.trueproof.feature.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import dev.trueproof.core.designsystem.theme.TrueProofPolygons
import dev.trueproof.core.designsystem.theme.TrueProofTheme
import dev.trueproof.core.designsystem.theme.addTo
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min

/**
 * A 0..1 sawtooth that only ticks while [active]. Pages pass `active = false` when they are off
 * screen, so their ambient loops stop costing frames. Pausing keeps the current value, so a page
 * picks up where it left off.
 */
@Composable
internal fun rememberLoopProgress(active: Boolean, periodMillis: Int): State<Float> {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(active, periodMillis) {
        if (!active) return@LaunchedEffect
        while (true) {
            val remaining = ((1f - progress.value) * periodMillis).toInt().coerceAtLeast(1)
            progress.animateTo(1f, tween(remaining, easing = LinearEasing))
            progress.snapTo(0f)
        }
    }
    return progress.asState()
}

/**
 * Layered parallax for page content. [pageOffset] is how far this page sits from the settled
 * position, in pages. Deeper layers trail the swipe and fade sooner. Everything happens in the
 * graphics layer, so a swipe never recomposes the page.
 */
internal fun Modifier.parallax(pageOffset: () -> Float, depth: Float): Modifier = graphicsLayer {
    val offset = pageOffset()
    val distance = abs(offset).coerceIn(0f, 1f)
    translationX = offset * size.width * depth
    alpha = 1f - distance * 0.85f
    val scale = 1f - distance * 0.06f * (1f + depth)
    scaleX = scale
    scaleY = scale
}

/**
 * Scrollable page body. Content centers vertically when it fits and scrolls when it doesn't, so
 * a 640dp phone and a 900dp phone both look composed and nothing ever clips.
 */
@Composable
internal fun OnboardingPageColumn(
    modifier: Modifier = Modifier,
    spacing: Dp = 20.dp,
    content: @Composable ColumnScope.(BoxWithConstraintsScope) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val box = this
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                content(box)
            }
        }
    }
}

private class AmbientBlob(
    val polygon: RoundedPolygon,
    val anchorX: Float,
    val anchorY: Float,
    val sizeFraction: Float,
    val depth: Float,
    val spin: Float,
    val alpha: Float,
)

private val Blobs = listOf(
    AmbientBlob(TrueProofPolygons.SoftClover, anchorX = 0.92f, anchorY = 0.12f, sizeFraction = 0.62f, depth = 0.22f, spin = 1f, alpha = 0.10f),
    AmbientBlob(TrueProofPolygons.ScallopedCookie, anchorX = -0.04f, anchorY = 0.58f, sizeFraction = 0.54f, depth = 0.38f, spin = -0.6f, alpha = 0.08f),
    AmbientBlob(TrueProofPolygons.CompassBadge, anchorX = 0.98f, anchorY = 0.9f, sizeFraction = 0.46f, depth = 0.55f, spin = 0.4f, alpha = 0.07f),
)

/**
 * Full-bleed backdrop behind the pager: a soft glow whose hue drifts from page to page, plus three
 * slow-turning Material shapes that slide at different speeds as you swipe. The whole thing is
 * one draw pass that reads [position] and [spin] during draw, so it never recomposes.
 *
 * @param position pager position in pages, e.g. 1.4 while swiping from page 1 to page 2.
 * @param spin 0..1 loop driving shape rotation.
 */
@Composable
internal fun OnboardingBackdrop(
    position: () -> Float,
    spin: () -> Float,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = TrueProofTheme.colors.isDark
    val accents = remember(scheme) {
        listOf(scheme.primary, scheme.secondary, scheme.tertiary, scheme.primary)
    }
    val background = scheme.background
    val glowAlpha = if (isDark) 0.22f else 0.26f

    Box(
        modifier
            .fillMaxSize()
            .drawWithCache {
                val blobSizes = Blobs.map { it.sizeFraction * min(size.width, size.height * 0.75f) }
                val blobPaths = Blobs.mapIndexed { i, blob ->
                    Path().also { blob.polygon.addTo(it, Size(blobSizes[i], blobSizes[i])) }
                }
                onDrawBehind {
                    drawRect(background)
                    val p = position().coerceIn(0f, (accents.size - 1).toFloat())
                    val accent = accentAt(accents, p)

                    // Glow drifts sideways a little as you swipe, like light through a window.
                    val glowCenter = Offset(size.width * (0.5f + 0.12f * (p - 1.5f) / 1.5f), size.height * 0.16f)
                    drawRect(
                        Brush.radialGradient(
                            0f to accent.copy(alpha = glowAlpha),
                            0.55f to accent.copy(alpha = glowAlpha * 0.25f),
                            1f to Color.Transparent,
                            center = glowCenter,
                            radius = size.maxDimension * 0.75f,
                        ),
                    )

                    val turn = spin() * 360f
                    Blobs.forEachIndexed { i, blob ->
                        val s = blobSizes[i]
                        val x = size.width * blob.anchorX - s / 2f - p * size.width * blob.depth * 0.35f
                        val y = size.height * blob.anchorY - s / 2f
                        val tint = accentAt(accents, (p + i * 0.7f) % accents.size)
                        translate(x, y) {
                            rotate(turn * blob.spin, pivot = Offset(s / 2f, s / 2f)) {
                                drawPath(blobPaths[i], tint.copy(alpha = blob.alpha))
                            }
                        }
                    }
                }
            },
    )
}

private fun accentAt(accents: List<Color>, position: Float): Color {
    val clamped = position.coerceIn(0f, (accents.size - 1).toFloat())
    val index = floor(clamped).toInt().coerceAtMost(accents.size - 2)
    return lerp(accents[index], accents[index + 1], clamped - index)
}
