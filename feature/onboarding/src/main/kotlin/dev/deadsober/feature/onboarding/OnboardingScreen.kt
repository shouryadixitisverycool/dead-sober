package dev.deadsober.feature.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.deadsober.core.designsystem.components.ExpressivePageIndicator
import dev.deadsober.core.designsystem.components.ExpressivePillButton
import dev.deadsober.core.designsystem.theme.LocalDeadSoberHaptics
import dev.deadsober.core.designsystem.theme.DeadSoberMotion
import dev.deadsober.core.designsystem.theme.rememberLoopProgress
import dev.deadsober.core.designsystem.theme.DeadSoberTheme
import dev.deadsober.core.model.DemoCity
import dev.deadsober.core.model.DistanceUnit
import dev.deadsober.core.model.GeoPoint
import dev.deadsober.core.model.PoiCategory
import dev.deadsober.core.model.ThemeMode
import dev.deadsober.feature.onboarding.pages.HeroPage
import dev.deadsober.feature.onboarding.pages.LaunchPage
import dev.deadsober.feature.onboarding.pages.OfflinePage
import dev.deadsober.feature.onboarding.pages.PourPage
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

data class OnboardingUiState(
    val selectedCategory: PoiCategory = PoiCategory.LIQUOR_STORE,
    val mysteryModeEnabled: Boolean = true,
    val distanceUnit: DistanceUnit = DistanceUnit.IMPERIAL,
    val hasLocationPermission: Boolean = false,
    val availableDemoCities: List<DemoCity> = emptyList(),
    val selectedDemoCityId: String = "nyc_east_village",
    val preCacheRequested: Boolean = true,
    /** True once the system will no longer show the permission dialog ("Don't ask again"). */
    val locationPermanentlyDenied: Boolean = false,
)

/**
 * Four-step onboarding: a live compass hero, category and unit picks, offline and Mystery Mode
 * demos, then the location permission and a demo-city escape hatch.
 *
 * Stateless apart from the pager position and two bits of local demo state. Every user choice
 * goes straight out through a callback, so the caller owns persistence.
 *
 * @param onOpenAppSettings called instead of [onRequestLocationPermission] when
 *   [OnboardingUiState.locationPermanentlyDenied] is true. Open the app's system settings page.
 */
@Composable
fun OnboardingScreen(
    state: OnboardingUiState,
    onSelectCategory: (PoiCategory) -> Unit,
    onToggleMysteryMode: (Boolean) -> Unit,
    onSelectDistanceUnit: (DistanceUnit) -> Unit,
    onTogglePreCache: (Boolean) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onSelectDemoCity: (String) -> Unit,
    onFinishWithLiveLocation: () -> Unit,
    onFinishWithDemoMode: (cityId: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenAppSettings: () -> Unit = {},
) {
    OnboardingContent(
        state = state,
        pagerState = rememberPagerState(pageCount = { OnboardingPage.Count }),
        onSelectCategory = onSelectCategory,
        onToggleMysteryMode = onToggleMysteryMode,
        onSelectDistanceUnit = onSelectDistanceUnit,
        onTogglePreCache = onTogglePreCache,
        onRequestLocationPermission = onRequestLocationPermission,
        onSelectDemoCity = onSelectDemoCity,
        onFinishWithLiveLocation = onFinishWithLiveLocation,
        onFinishWithDemoMode = onFinishWithDemoMode,
        modifier = modifier,
        onOpenAppSettings = onOpenAppSettings,
    )
}

@Composable
internal fun OnboardingContent(
    state: OnboardingUiState,
    pagerState: PagerState,
    onSelectCategory: (PoiCategory) -> Unit,
    onToggleMysteryMode: (Boolean) -> Unit,
    onSelectDistanceUnit: (DistanceUnit) -> Unit,
    onTogglePreCache: (Boolean) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onSelectDemoCity: (String) -> Unit,
    onFinishWithLiveLocation: () -> Unit,
    onFinishWithDemoMode: (cityId: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenAppSettings: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalDeadSoberHaptics.current
    val dialState = remember { CompassDialState(HeroTargetBearing) }
    val currentPage by remember { derivedStateOf { pagerState.targetPage } }

    // A soft thud each time the pager comes to rest on a different page. The first value is the
    // page we opened on, so it is dropped.
    LaunchedEffect(pagerState, haptics) {
        snapshotFlow { pagerState.settledPage }
            .drop(1)
            .collect { haptics.onPageSettle() }
    }

    fun goTo(page: Int) {
        scope.launch {
            pagerState.animateScrollToPage(
                page.coerceIn(0, OnboardingPage.LastIndex),
                animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
            )
        }
    }

    BackHandler(enabled = canGoBack(currentPage)) { goTo(currentPage - 1) }

    val backdropSpin = rememberLoopProgress(active = true, periodMillis = 90_000)
    val position = { pagerState.currentPage + pagerState.currentPageOffsetFraction }

    Box(modifier.fillMaxSize()) {
        OnboardingBackdrop(position = position, spin = { backdropSpin.value })

        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .fadeBottomEdge(28.dp),
                beyondViewportPageCount = 1,
                flingBehavior = PagerDefaults.flingBehavior(
                    state = pagerState,
                    snapAnimationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
                ),
                key = { it },
            ) { page ->
                val pageOffset = { (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction }
                val active by remember(page) {
                    derivedStateOf { page == pagerState.currentPage || page == pagerState.targetPage }
                }
                when (OnboardingPage.entries[page]) {
                    OnboardingPage.Hero -> HeroPage(
                        dialState = dialState,
                        active = active,
                        pageOffset = pageOffset,
                    )

                    OnboardingPage.Pour -> PourPage(
                        selectedCategory = state.selectedCategory,
                        distanceUnit = state.distanceUnit,
                        onSelectCategory = onSelectCategory,
                        onSelectDistanceUnit = onSelectDistanceUnit,
                        pageOffset = pageOffset,
                    )

                    OnboardingPage.Offline -> OfflinePage(
                        preCacheRequested = state.preCacheRequested,
                        mysteryModeEnabled = state.mysteryModeEnabled,
                        distanceUnit = state.distanceUnit,
                        onTogglePreCache = onTogglePreCache,
                        onToggleMysteryMode = onToggleMysteryMode,
                        active = active,
                        pageOffset = pageOffset,
                    )

                    OnboardingPage.Launch -> {
                        // Resolved once so the highlighted chip and the launched city always agree.
                        val demoCity = resolveDemoCity(state.availableDemoCities, state.selectedDemoCityId)
                        LaunchPage(
                            hasLocationPermission = state.hasLocationPermission,
                            locationPermanentlyDenied = state.locationPermanentlyDenied,
                            availableDemoCities = state.availableDemoCities,
                            selectedDemoCity = demoCity,
                            onSelectDemoCity = onSelectDemoCity,
                            onLaunchDemo = { demoCity?.let { onFinishWithDemoMode(it.id) } },
                            active = active,
                            pageOffset = pageOffset,
                        )
                    }
                }
            }

            OnboardingBottomBar(
                pagerState = pagerState,
                page = currentPage,
                hasLocationPermission = state.hasLocationPermission,
                locationPermanentlyDenied = state.locationPermanentlyDenied,
                onBack = {
                    haptics.onSoftTap()
                    goTo(currentPage - 1)
                },
                onSkip = {
                    haptics.onSoftTap()
                    goTo(OnboardingPage.LastIndex)
                },
                onPrimary = { action ->
                    when (action) {
                        PrimaryAction.Advance -> goTo(currentPage + 1)
                        PrimaryAction.RequestPermission -> onRequestLocationPermission()
                        PrimaryAction.OpenSettings -> onOpenAppSettings()
                        PrimaryAction.FinishLive -> {
                            haptics.onTargetAlignedLock()
                            onFinishWithLiveLocation()
                        }
                    }
                },
            )
        }
    }
}

/** Fades scrolled content into the bottom bar instead of cutting it off on a hard line. */
private fun Modifier.fadeBottomEdge(length: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = length.toPx()
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Black,
                1f to Color.Transparent,
                startY = size.height - fade,
                endY = size.height,
            ),
            topLeft = Offset(0f, size.height - fade),
            blendMode = BlendMode.DstIn,
        )
    }

@Composable
private fun OnboardingBottomBar(
    pagerState: PagerState,
    page: Int,
    hasLocationPermission: Boolean,
    locationPermanentlyDenied: Boolean,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onPrimary: (PrimaryAction) -> Unit,
) {
    val action = primaryActionFor(page, hasLocationPermission, locationPermanentlyDenied)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ExpressivePageIndicator(pagerState = pagerState)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                visible = canGoBack(page),
                enter = fadeIn(DeadSoberMotion.ExpressiveEffects()) +
                    scaleIn(DeadSoberMotion.ExpressiveFastSpatial(), initialScale = 0.6f) +
                    expandHorizontally(DeadSoberMotion.ExpressiveSpatial(), expandFrom = Alignment.Start),
                exit = fadeOut(DeadSoberMotion.ExpressiveFastEffects()) +
                    scaleOut(DeadSoberMotion.ExpressiveFastSpatial(), targetScale = 0.6f) +
                    shrinkHorizontally(DeadSoberMotion.ExpressiveSpatial(), shrinkTowards = Alignment.Start),
            ) {
                FilledTonalIconButton(onClick = onBack, modifier = Modifier.padding(end = 4.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            }
            AnimatedVisibility(
                visible = canSkip(page),
                enter = fadeIn(DeadSoberMotion.ExpressiveEffects()),
                exit = fadeOut(DeadSoberMotion.ExpressiveFastEffects()),
            ) {
                TextButton(onClick = onSkip) { Text("Skip") }
            }
            // Takes whatever Back and Skip leave and pins the pill to the end. The pill is never
            // wider than this, so at large text its label wraps instead of running off screen.
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                ExpressivePillButton(
                    onClick = { onPrimary(action) },
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                    enableHaptics = action != PrimaryAction.FinishLive,
                ) {
                    AnimatedContent(
                        // Keyed on the action, so the label only moves when it actually changes. Enum order
                        // runs Advance first, so heading back from the last page slides the other way.
                        targetState = action,
                        transitionSpec = {
                            val forward = targetState.ordinal >= initialState.ordinal
                            val dir = if (forward) 1 else -1
                            (
                                slideInVertically(DeadSoberMotion.ExpressiveSpatial()) { it * dir / 2 } +
                                    fadeIn(DeadSoberMotion.ExpressiveEffects())
                                ).togetherWith(
                                slideOutVertically(DeadSoberMotion.ExpressiveSpatial()) { -it * dir / 2 } +
                                    fadeOut(DeadSoberMotion.ExpressiveFastEffects()),
                            ).using(SizeTransform(clip = false) { _, _ -> DeadSoberMotion.ExpressiveSpatial() })
                        },
                        contentAlignment = Alignment.Center,
                        label = "primaryAction",
                    ) { targetAction ->
                        PrimaryActionLabel(targetAction)
                    }
                }
            }
        }
    }
}

@Composable
private fun PrimaryActionLabel(action: PrimaryAction) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (action) {
            PrimaryAction.RequestPermission -> Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(20.dp))
            PrimaryAction.OpenSettings -> Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(20.dp))
            PrimaryAction.FinishLive -> {
                // Celebratory check badge, inverted from the pill colors.
                val pill = MaterialTheme.colorScheme.primary
                Box(
                    Modifier
                        .size(24.dp)
                        .background(LocalContentColor.current, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = pill, modifier = Modifier.size(16.dp))
                }
            }
            PrimaryAction.Advance -> Unit
        }
        Text(
            primaryActionLabel(action),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (action == PrimaryAction.Advance) {
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

// region Previews

internal val PreviewCities = listOf(
    DemoCity("nyc_east_village", "NYC East Village", "Bodegas and dive bars", GeoPoint(40.7265, -73.9815)),
    DemoCity("london_soho", "London Soho", "Pubs every fifty steps", GeoPoint(51.5136, -0.1365)),
    DemoCity("tokyo_shibuya", "Tokyo Shibuya", "Konbini on every corner", GeoPoint(35.6595, 139.7005)),
)

private val PreviewState = OnboardingUiState(availableDemoCities = PreviewCities)

@Composable
private fun PreviewHost(themeMode: ThemeMode, initialPage: Int, state: OnboardingUiState = PreviewState) {
    DeadSoberTheme(themeMode = themeMode, dynamicColor = false) {
        OnboardingContent(
            state = state,
            pagerState = rememberPagerState(initialPage = initialPage, pageCount = { OnboardingPage.Count }),
            onSelectCategory = {},
            onToggleMysteryMode = {},
            onSelectDistanceUnit = {},
            onTogglePreCache = {},
            onRequestLocationPermission = {},
            onSelectDemoCity = {},
            onFinishWithLiveLocation = {},
            onFinishWithDemoMode = {},
        )
    }
}

@Preview(name = "Hero, dark", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun HeroDarkPreview() = PreviewHost(ThemeMode.DARK, 0)

@Preview(name = "Hero, light", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun HeroLightPreview() = PreviewHost(ThemeMode.LIGHT, 0)

@Preview(name = "Hero, AMOLED", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun HeroAmoledPreview() = PreviewHost(ThemeMode.AMOLED, 0)

@Preview(name = "Pour, dark", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun PourDarkPreview() = PreviewHost(ThemeMode.DARK, 1, PreviewState.copy(selectedCategory = PoiCategory.BREWERY))

@Preview(name = "Offline, light", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun OfflineLightPreview() = PreviewHost(ThemeMode.LIGHT, 2)

@Preview(name = "Launch, AMOLED, granted", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun LaunchAmoledPreview() = PreviewHost(ThemeMode.AMOLED, 3, PreviewState.copy(hasLocationPermission = true))

@Preview(name = "Launch, light, location blocked", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun LaunchDeniedPreview() = PreviewHost(ThemeMode.LIGHT, 3, PreviewState.copy(locationPermanentlyDenied = true))

@Preview(name = "Launch, dark, no demo cities", showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun LaunchNoCitiesPreview() = PreviewHost(ThemeMode.DARK, 3, OnboardingUiState())

@Preview(name = "Pour, small phone", showBackground = true, widthDp = 320, heightDp = 568)
@Composable
private fun PourSmallPreview() = PreviewHost(ThemeMode.DARK, 1)

// endregion
