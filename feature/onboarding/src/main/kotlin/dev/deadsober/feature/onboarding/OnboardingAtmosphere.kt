package dev.deadsober.feature.onboarding

import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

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

/**
 * Full-bleed backdrop behind the pager: the plain page background. Nothing is drawn on top of it,
 * so the dial and badges sit on a clean surface.
 */
@Composable
internal fun OnboardingBackdrop(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    )
}
