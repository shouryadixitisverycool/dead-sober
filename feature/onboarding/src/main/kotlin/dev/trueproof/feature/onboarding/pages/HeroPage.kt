package dev.trueproof.feature.onboarding.pages

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import dev.trueproof.core.designsystem.theme.TrueProofMotion
import dev.trueproof.feature.onboarding.CompassDialState
import dev.trueproof.feature.onboarding.DialReadout
import dev.trueproof.feature.onboarding.LivingCompassDial
import dev.trueproof.feature.onboarding.OnboardingPageColumn
import dev.trueproof.feature.onboarding.parallax

@Composable
internal fun HeroPage(
    dialState: CompassDialState,
    active: Boolean,
    pageOffset: () -> Float,
    modifier: Modifier = Modifier,
) {
    // The dial rises in once, on first launch of the screen.
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f, TrueProofMotion.ExpressiveSlowSpatial()) }

    OnboardingPageColumn(modifier, spacing = 24.dp) { box ->
        val dialSize = min(min(box.maxWidth - 64.dp, box.maxHeight * 0.44f), 340.dp).coerceAtLeast(180.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .parallax(pageOffset, depth = 0.5f)
                .graphicsLayer {
                    val e = entrance.value
                    alpha = e.coerceIn(0f, 1f)
                    val s = 0.82f + 0.18f * e
                    scaleX = s
                    scaleY = s
                    translationY = (1f - e) * 48.dp.toPx()
                },
            contentAlignment = Alignment.Center,
        ) {
            LivingCompassDial(state = dialState, active = active, dialSize = dialSize)
        }
        DialReadout(dialState, Modifier.parallax(pageOffset, depth = 0.4f))
        PageHeader(
            eyebrow = "TRUEPROOF",
            title = "Never wander dry.",
            body = "One needle, one job. It points at the closest liquor store and ignores everything else.",
            pageOffset = pageOffset,
            titleStyle = MaterialTheme.typography.displayMedium,
            centered = true,
        )
    }
}
