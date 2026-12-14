package dev.deadsober.feature.onboarding.pages

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.deadsober.core.designsystem.components.RedactedRevealBar
import dev.deadsober.core.designsystem.theme.DeadSoberMotion
import dev.deadsober.core.designsystem.theme.LocalDeadSoberHaptics
import dev.deadsober.core.model.DistanceUnit
import dev.deadsober.core.model.OpeningStatus
import dev.deadsober.feature.onboarding.OnboardingPageColumn
import dev.deadsober.feature.onboarding.parallax
import dev.deadsober.feature.onboarding.sampleSpotSubtitle

/**
 * Mystery Mode, on its own page: a live `TAP TO REVEAL` bar to play with and the switch that turns
 * the mode on. Nearby spots cache automatically, so there are no storage controls here.
 */
@Composable
internal fun MysteryPage(
    mysteryModeEnabled: Boolean,
    distanceUnit: DistanceUnit,
    onToggleMysteryMode: (Boolean) -> Unit,
    active: Boolean,
    pageOffset: () -> Float,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalDeadSoberHaptics.current
    OnboardingPageColumn(modifier, spacing = 20.dp) {
        PageHeader(title = "Keep it a mystery.", pageOffset = pageOffset, centered = true)
        TonalCard(Modifier.parallax(pageOffset, depth = 0.5f)) {
            var revealed by rememberSaveable { mutableStateOf(false) }
            RedactedRevealBar(
                revealed = revealed,
                revealedTitle = "Astor Wines & Spirits",
                revealedSubtitle = sampleSpotSubtitle(distanceUnit),
                openingStatus = OpeningStatus.OPEN,
                // The bar plays nothing itself. The playground owns the toggle, so it plays the feel.
                onToggleReveal = {
                    revealed = !revealed
                    if (revealed) haptics.onMysteryReveal() else haptics.onMysteryHide()
                },
                active = active,
            )
            SwitchRow(
                icon = Icons.Rounded.VisibilityOff,
                title = "Mystery mode",
                spokenLabel = "Mystery mode. Hide venue names until you tap.",
                checked = mysteryModeEnabled,
                onCheckedChange = onToggleMysteryMode,
            )
        }
    }
}

@Composable
private fun TonalCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

/**
 * A switch with a leading icon and a short label. The icon lights up with the switch. TalkBack
 * reads [spokenLabel], which can say more than the two words on screen.
 */
@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    spokenLabel: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val haptics = LocalDeadSoberHaptics.current
    val scheme = MaterialTheme.colorScheme
    val badge by animateColorAsState(
        if (checked) scheme.primaryContainer else scheme.surfaceContainerHighest,
        DeadSoberMotion.ExpressiveEffects(),
        label = "switchBadge",
    )
    val tint by animateColorAsState(
        if (checked) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        DeadSoberMotion.ExpressiveEffects(),
        label = "switchIcon",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { contentDescription = spokenLabel }
            .toggleable(value = checked, role = Role.Switch) { next ->
                // Rising on, falling off.
                haptics.onSwitchToggle(next)
                onCheckedChange(next)
            }
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(36.dp)
                .background(badge, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = scheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clearAndSetSemantics {},
        )
        // The row owns the toggle, so the switch itself stays out of the touch and semantics tree.
        Switch(checked = checked, onCheckedChange = null)
    }
}
