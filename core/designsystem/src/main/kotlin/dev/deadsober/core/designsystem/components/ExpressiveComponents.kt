package dev.deadsober.core.designsystem.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.deadsober.core.designsystem.theme.LocalDeadSoberHaptics
import dev.deadsober.core.designsystem.theme.DeadSoberColors
import dev.deadsober.core.designsystem.theme.DeadSoberMotion
import dev.deadsober.core.designsystem.theme.DeadSoberTheme
import dev.deadsober.core.designsystem.theme.ensureContrast
import dev.deadsober.core.designsystem.theme.eyebrow
import dev.deadsober.core.designsystem.theme.rememberLoopProgress
import dev.deadsober.core.designsystem.theme.readoutMedium
import dev.deadsober.core.designsystem.theme.tabular
import dev.deadsober.core.model.OpeningStatus
import kotlin.math.abs

// region Tonal metric card

/**
 * One cell of the telemetry row (`HEADING`, `BEARING`, `UNIT`). [value] is drawn with tabular
 * figures so a live number never shifts sideways as it ticks.
 */
@Composable
fun TonalMetricCard(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (highlighted) scheme.primaryContainer else scheme.surfaceContainerHigh,
        animationSpec = DeadSoberMotion.ExpressiveEffects(),
        label = "metricContainer",
    )
    val content by animateColorAsState(
        targetValue = if (highlighted) scheme.onPrimaryContainer else scheme.onSurface,
        animationSpec = DeadSoberMotion.ExpressiveEffects(),
        label = "metricContent",
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = DeadSoberMotion.ExpressiveFastSpatial(),
        label = "metricScale",
    )

    val shape = MaterialTheme.shapes.large
    val body = @Composable {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val labelStyle = MaterialTheme.typography.eyebrow
            BasicText(
                text = label.uppercase(),
                style = labelStyle,
                color = { content.copy(alpha = 0.72f) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 9.sp,
                    maxFontSize = labelStyle.fontSize,
                    stepSize = 0.5.sp,
                ),
            )
            // Shrinks to fit instead of clipping when three cards share a narrow phone.
            val valueStyle = MaterialTheme.typography.readoutMedium
            BasicText(
                text = value,
                style = valueStyle,
                color = { content },
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 13.sp,
                    maxFontSize = valueStyle.fontSize,
                    stepSize = 1.sp,
                ),
            )
        }
    }
    val cardModifier = modifier.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = cardModifier,
            shape = shape,
            color = container,
            contentColor = content,
            interactionSource = interaction,
            content = body,
        )
    } else {
        Surface(
            modifier = cardModifier.semantics(mergeDescendants = true) {},
            shape = shape,
            color = container,
            contentColor = content,
            content = body,
        )
    }
}

// endregion

// region Pill button

enum class PillEmphasis { Filled, Tonal }

/**
 * High-emphasis pill button. Pressing squeezes it slightly and squares off the corners, the
 * Material 3 Expressive press feedback. Both run in the graphics layer, so a press never
 * recomposes the button.
 *
 * With [enableHaptics] on, a click plays a soft tap through [LocalDeadSoberHaptics]. It is off by
 * default because most click handlers already play their own signature, and two would stack.
 */
@Composable
fun ExpressivePillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasis: PillEmphasis = PillEmphasis.Filled,
    enabled: Boolean = true,
    height: Dp = 56.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 28.dp),
    enableHaptics: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val haptics = LocalDeadSoberHaptics.current
    val scheme = MaterialTheme.colorScheme
    val targetContainer = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.12f)
        emphasis == PillEmphasis.Filled -> scheme.primary
        else -> scheme.secondaryContainer
    }
    val targetContent = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.38f)
        emphasis == PillEmphasis.Filled -> scheme.onPrimary
        else -> scheme.onSecondaryContainer
    }
    val container by animateColorAsState(targetContainer, DeadSoberMotion.ExpressiveEffects(), label = "pillContainer")
    val contentColor by animateColorAsState(targetContent, DeadSoberMotion.ExpressiveEffects(), label = "pillContent")

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = DeadSoberMotion.ExpressiveFastSpatial(),
        label = "pillPress",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = height)
            .graphicsLayer {
                val s = 1f - 0.04f * press
                scaleX = s
                scaleY = s
                // Full pill at rest, a softer rounded rect while held down.
                val radius = size.height / 2f * (1f - 0.42f * press)
                shape = RoundedCornerShape(radius)
                clip = true
            }
            .background(container)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = contentColor),
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    if (enableHaptics) haptics.onSoftTap()
                    onClick()
                },
            )
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                content = {
                    ProvideTextStyle(MaterialTheme.typography.titleMedium) {
                        content()
                    }
                },
            )
        }
    }
}

/** Text-and-icon convenience overload of [ExpressivePillButton]. */
@Composable
fun ExpressivePillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasis: PillEmphasis = PillEmphasis.Filled,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    height: Dp = 56.dp,
    enableHaptics: Boolean = false,
) {
    ExpressivePillButton(
        onClick = onClick,
        modifier = modifier,
        emphasis = emphasis,
        enabled = enabled,
        height = height,
        enableHaptics = enableHaptics,
    ) {
        if (leadingIcon != null) Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailingIcon != null) Icon(trailingIcon, contentDescription = null, modifier = Modifier.size(20.dp))
    }
}

// endregion

// region Opening status

/**
 * Fill color of the status pill, or null when no pill should show. The app only surfaces venues
 * it believes are open, so `OPEN` and `UNKNOWN` get no badge. Only the exceptions are flagged.
 */
internal fun OpeningStatus.pillFill(colors: DeadSoberColors): Color? = when (this) {
    OpeningStatus.CLOSING_SOON -> colors.closingSoonBadge
    OpeningStatus.CLOSED -> colors.closedBadge
    OpeningStatus.OPEN, OpeningStatus.UNKNOWN -> null
}

/**
 * Label and icon color on a solid [fill]. Starts from the page surface (dark ink on the pale dark
 * theme badges, pale ink on the deep light theme badges) and is pushed to 4.5:1 if a palette needs it.
 */
internal fun statusPillContent(fill: Color, scheme: ColorScheme): Color = scheme.surface.ensureContrast(fill)

private fun OpeningStatus.label(): String = when (this) {
    OpeningStatus.CLOSING_SOON -> "Closing soon"
    OpeningStatus.CLOSED -> "Closed"
    OpeningStatus.OPEN -> "Open"
    OpeningStatus.UNKNOWN -> "Hours unknown"
}

/**
 * Solid accent badge for venues that are `Closed` or `Closing soon`. Emits nothing for `OPEN` and
 * `UNKNOWN`: open is the assumed state, so it needs no badge.
 */
@Composable
fun OpeningStatusPill(
    status: OpeningStatus,
    modifier: Modifier = Modifier,
) {
    val fill = status.pillFill(DeadSoberTheme.colors) ?: return
    val content = statusPillContent(fill, MaterialTheme.colorScheme)
    val label = status.label()
    Row(
        modifier = modifier
            // Text rather than contentDescription, so a parent that merges its children (a venue
            // row, the revealed card) still reads its own name and distance alongside the status.
            .clearAndSetSemantics { text = AnnotatedString(label) }
            .background(fill, CircleShape)
            .padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = if (status == OpeningStatus.CLOSED) Icons.Rounded.Block else Icons.Rounded.Schedule,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// endregion

// region Redacted reveal bar

/**
 * The signature `TAP TO REVEAL` bar. Hidden, it shows censor blocks with a slow sheen running
 * across them. Tapped, the blocks collapse and the venue card springs open in their place.
 * Tapping again hides it.
 *
 * Plays no haptics itself. The owner of [onToggleReveal] plays `onMysteryReveal` or
 * `onMysteryHide`, since it knows which way the toggle went (the compass does this in its
 * view model).
 */
@Composable
fun RedactedRevealBar(
    revealed: Boolean,
    revealedTitle: String,
    revealedSubtitle: String?,
    openingStatus: OpeningStatus,
    onToggleReveal: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    // Primary is a mid-tone in some palettes (Warm Amber Light copper hits 4.2:1 here), so nudge it.
    val revealAccent = scheme.primary.ensureContrast(scheme.surfaceContainerHigh)
    val container by animateColorAsState(
        targetValue = if (revealed) scheme.surfaceContainerHighest else scheme.surfaceContainerHigh,
        animationSpec = DeadSoberMotion.ExpressiveEffects(),
        label = "revealContainer",
    )
    Surface(
        onClick = onToggleReveal,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                stateDescription = if (revealed) "Revealed" else "Hidden"
                if (!revealed) contentDescription = "Hidden venue. Tap to reveal."
            },
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
    ) {
        AnimatedContent(
            targetState = revealed,
            transitionSpec = {
                val enter: EnterTransition = fadeIn(DeadSoberMotion.ExpressiveEffects()) +
                    scaleIn(DeadSoberMotion.ExpressiveSpatial(), initialScale = 0.94f) +
                    slideInVertically(DeadSoberMotion.ExpressiveSpatial()) { it / 6 }
                val exit: ExitTransition = fadeOut(DeadSoberMotion.ExpressiveFastEffects()) +
                    scaleOut(DeadSoberMotion.ExpressiveFastSpatial(), targetScale = 1.03f)
                (enter togetherWith exit).using(
                    SizeTransform(clip = false) { _, _ -> DeadSoberMotion.ExpressiveSpatial() },
                )
            },
            contentAlignment = Alignment.CenterStart,
            label = "reveal",
        ) { isRevealed ->
            if (isRevealed) {
                RevealedVenue(
                    title = revealedTitle,
                    subtitle = revealedSubtitle,
                    status = openingStatus,
                )
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val labelMaxWidth = maxWidth * 0.72f
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        RedactedBlocks(
                            active = active,
                            modifier = Modifier
                                .weight(1f)
                                .animateEnterExit(exit = shrinkHorizontally(tween(220), Alignment.Start) + fadeOut(tween(160))),
                        )
                        // Sized to its text, so the blocks fill everything up to the label. Capped
                        // so the blocks keep some width, and at large font sizes the label wraps
                        // onto a second line instead of clipping.
                        Row(
                            modifier = Modifier.widthIn(max = labelMaxWidth),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Visibility,
                                contentDescription = null,
                                tint = revealAccent,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                "TAP TO REVEAL",
                                style = MaterialTheme.typography.eyebrow,
                                color = revealAccent,
                                maxLines = 2,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RevealedVenue(title: String, subtitle: String?, status: OpeningStatus) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Emits nothing for OPEN and UNKNOWN, so an open venue shows only its name and distance.
            OpeningStatusPill(status)
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            Icons.Rounded.VisibilityOff,
            contentDescription = "Hide again",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Two rows of solid censor bars with a sheen running across them. Bars use full-strength
 * onSurface with near-square corners so they read as blacked-out text, not a loading skeleton.
 * One canvas; the sheen only redraws, and it stops when [active] is false.
 */
@Composable
private fun RedactedBlocks(active: Boolean, modifier: Modifier = Modifier) {
    val block = MaterialTheme.colorScheme.onSurface
    val sheenColor = MaterialTheme.colorScheme.primary
    val sweep = rememberLoopProgress(active, periodMillis = 2200)
    Canvas(
        modifier
            .height(40.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
    ) {
        drawRedactedRows(block)
        val x = size.width * (-0.4f + 1.8f * sweep.value)
        val band = size.width * 0.35f
        drawRect(
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                0.5f to sheenColor.copy(alpha = 0.55f),
                1f to Color.Transparent,
                startX = x - band,
                endX = x + band,
            ),
            blendMode = BlendMode.SrcAtop,
        )
    }
}

private val TopRow = floatArrayOf(0.38f, 0.2f, 0.3f)
private val BottomRow = floatArrayOf(0.26f, 0.42f)

private fun DrawScope.drawRedactedRows(color: Color) {
    val gap = 6.dp.toPx()
    val topHeight = 18.dp.toPx()
    val bottomHeight = 12.dp.toPx()
    val radius = CornerRadius(2.dp.toPx())
    fun row(fractions: FloatArray, y: Float, h: Float, alpha: Float) {
        // Fractions split the width left after the gaps, so the last bar never runs off the edge.
        val available = (size.width - gap * (fractions.size - 1)).coerceAtLeast(0f)
        var x = 0f
        for (f in fractions) {
            val w = available * f
            drawRoundRect(color.copy(alpha = alpha), Offset(x, y), Size(w, h), radius)
            x += w + gap
        }
    }
    row(TopRow, 0f, topHeight, 1f)
    row(BottomRow, size.height - bottomHeight, bottomHeight, 0.8f)
}

// endregion

// region Page indicator

private val DotSize = 8.dp
private val ActiveWidth = 28.dp
private val DotGap = 8.dp

/**
 * Pill dots where the active dot stretches into a bar and hands its length to the next dot as
 * you swipe. Total width stays constant, so nothing around it shifts.
 */
@Composable
fun ExpressivePageIndicator(
    pageCount: Int,
    currentPage: Int,
    currentPageOffsetFraction: Float,
    modifier: Modifier = Modifier,
) {
    PageIndicatorCanvas(pageCount, currentPage, modifier) { currentPage + currentPageOffsetFraction }
}

/**
 * [PagerState] overload. Reads the scroll position during draw, so swiping redraws the dots
 * without recomposing anything.
 */
@Composable
fun ExpressivePageIndicator(
    pagerState: PagerState,
    modifier: Modifier = Modifier,
) {
    PageIndicatorCanvas(pagerState.pageCount, pagerState.currentPage, modifier) {
        pagerState.currentPage + pagerState.currentPageOffsetFraction
    }
}

@Composable
private fun PageIndicatorCanvas(pageCount: Int, settledPage: Int, modifier: Modifier, position: () -> Float) {
    val active = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
    val count = pageCount.coerceAtLeast(1)
    val width = DotSize * count + (ActiveWidth - DotSize) + DotGap * (count - 1)
    Box(
        modifier
            .width(width)
            .height(DotSize)
            .semantics { contentDescription = "Page ${settledPage + 1} of $count" }
            .drawWithCache {
                val dot = DotSize.toPx()
                val extra = ActiveWidth.toPx() - dot
                val gap = DotGap.toPx()
                val radius = CornerRadius(dot / 2f)
                onDrawBehind {
                    val p = position().coerceIn(0f, (count - 1).toFloat())
                    var x = 0f
                    for (i in 0 until count) {
                        val activity = (1f - abs(p - i)).coerceIn(0f, 1f)
                        val w = dot + extra * activity
                        drawRoundRect(
                            color = lerp(inactive, active, activity),
                            topLeft = Offset(x, 0f),
                            size = Size(w, dot),
                            cornerRadius = radius,
                        )
                        x += w + gap
                    }
                }
            },
    )
}

// endregion
