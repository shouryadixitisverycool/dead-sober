package dev.trueproof.app

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trueproof.core.designsystem.theme.LocalTrueProofHaptics
import dev.trueproof.core.designsystem.theme.TrueProofMotion
import dev.trueproof.core.designsystem.theme.TrueProofTheme
import dev.trueproof.core.model.ThemeMode
import dev.trueproof.core.model.UserPreferences
import dev.trueproof.feature.compass.CompassRoute
import dev.trueproof.feature.compass.CompassViewModel
import dev.trueproof.feature.onboarding.OnboardingScreen

private val LocationPermissions = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

@Composable
fun TrueProofApp(
    container: TrueProofAppContainer,
    onSystemBarsDarkChanged: (Boolean) -> Unit,
) {
    val appViewModel: AppViewModel = viewModel(factory = AppViewModel.factory(container))
    val preferences by appViewModel.preferences.collectAsStateWithLifecycle()
    val replaying by appViewModel.replayingOnboarding.collectAsStateWithLifecycle()
    val permission by appViewModel.locationPermission.collectAsStateWithLifecycle()
    val destination = resolveDestination(preferences, replaying)

    val activity = LocalActivity.current
    val shouldShowRationale = { activity?.shouldShowLocationRationale() ?: false }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        // An interrupted dialog returns an empty map. That is not a denial.
        appViewModel.refreshLocationPermission(shouldShowRationale(), afterRequest = results.isNotEmpty())
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        appViewModel.refreshLocationPermission(shouldShowRationale())
    }
    val openAppSettings = { activity?.openAppSettings() ?: Unit }
    val requestLocation = {
        if (permission.permanentlyDenied) openAppSettings() else permissionLauncher.launch(LocationPermissions)
    }

    // Before the first DataStore read the backdrop is plain obsidian, matching the window background.
    val themeMode = preferences?.themeMode ?: ThemeMode.DARK
    val darkBars = useDarkSystemBars(themeMode, isSystemInDarkTheme())
    // SideEffect runs before the frame draws. The activity skips repeat calls with the same value.
    SideEffect { onSystemBarsDarkChanged(darkBars) }

    // Registered before onboarding's own handler, so onboarding still steps back a page first.
    BackHandler(enabled = replaying && destination == AppDestination.Onboarding) {
        appViewModel.cancelReplay()
    }

    // One haptic engine for the whole app. Synced here, at the root, so onboarding (first run and
    // replay) respects the user's haptic settings as well as the compass does.
    val haptics = container.sensorsGraph.hapticController
    val hapticsEnabled = preferences?.hapticGuidanceEnabled
    val hapticIntensity = preferences?.hapticIntensity
    LaunchedEffect(haptics, hapticsEnabled, hapticIntensity) {
        if (hapticsEnabled != null) haptics.setEnabled(hapticsEnabled)
        if (hapticIntensity != null) haptics.setIntensity(hapticIntensity)
    }

    CompositionLocalProvider(LocalTrueProofHaptics provides haptics) {
        TrueProofTheme(themeMode = themeMode, dynamicColor = preferences?.dynamicColorEnabled ?: false) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                AnimatedContent(
                    targetState = destination,
                    transitionSpec = { destinationTransition() },
                    label = "destination",
                ) { target ->
                    // resolveDestination only leaves Loading once prefs exist. The null check is for the compiler.
                    val prefs = preferences
                    when {
                        target == AppDestination.Loading || prefs == null -> Box(Modifier.fillMaxSize())
                        target == AppDestination.Onboarding -> OnboardingDestination(
                            appViewModel = appViewModel,
                            preferences = prefs,
                            container = container,
                            permission = permission,
                            onRequestLocationPermission = { permissionLauncher.launch(LocationPermissions) },
                            onOpenAppSettings = openAppSettings,
                        )
                        else -> CompassDestination(
                            container = container,
                            hasLocationPermission = permission.granted,
                            onReplayOnboarding = appViewModel::startReplay,
                            onRequestLocationPermission = requestLocation,
                        )
                    }
                }
            }
        }
    }
}

private fun AnimatedContentTransitionScope<AppDestination>.destinationTransition(): ContentTransform {
    val enter = fadeIn(TrueProofMotion.ExpressiveEffects()) +
        scaleIn(TrueProofMotion.ExpressiveSpatial(), initialScale = 0.94f)
    val exit = fadeOut(TrueProofMotion.ExpressiveEffects()) +
        scaleOut(TrueProofMotion.ExpressiveSpatial(), targetScale = 1.04f)
    // The first frame after a cold start should only fade, so nothing appears to jump.
    return if (initialState == AppDestination.Loading) {
        fadeIn(TrueProofMotion.ExpressiveEffects()) togetherWith fadeOut(TrueProofMotion.ExpressiveEffects())
    } else {
        enter togetherWith exit
    }
}

@Composable
private fun OnboardingDestination(
    appViewModel: AppViewModel,
    preferences: UserPreferences,
    container: TrueProofAppContainer,
    permission: LocationPermissionState,
    onRequestLocationPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    val savedDraft by appViewModel.draft.collectAsStateWithLifecycle()
    val draft = savedDraft ?: OnboardingDraft.from(preferences)
    val cities = remember(container) { container.dataGraph.poiRepository.availableDemoCities() }
    OnboardingScreen(
        state = draft.toUiState(permission, cities),
        onSelectCategory = { category -> appViewModel.editDraft { it.copy(category = category) } },
        onToggleMysteryMode = { enabled -> appViewModel.editDraft { it.copy(mysteryMode = enabled) } },
        onSelectDistanceUnit = { unit -> appViewModel.editDraft { it.copy(distanceUnit = unit) } },
        onTogglePreCache = { enabled -> appViewModel.editDraft { it.copy(preCache = enabled) } },
        onRequestLocationPermission = onRequestLocationPermission,
        onSelectDemoCity = { id -> appViewModel.editDraft { it.copy(demoCityId = id) } },
        onFinishWithLiveLocation = appViewModel::finishWithLiveLocation,
        onFinishWithDemoMode = appViewModel::finishWithDemoMode,
        onOpenAppSettings = onOpenAppSettings,
    )
}

@Composable
private fun CompassDestination(
    container: TrueProofAppContainer,
    hasLocationPermission: Boolean,
    onReplayOnboarding: () -> Unit,
    onRequestLocationPermission: () -> Unit,
) {
    val sensors = container.sensorsGraph
    val data = container.dataGraph
    val compassViewModel: CompassViewModel = viewModel(
        factory = CompassViewModel.factory(
            compassEngine = sensors.compassEngine,
            locationEngine = sensors.locationEngine,
            hapticController = sensors.hapticController,
            poiRepository = data.poiRepository,
            offlinePackManager = data.offlinePackManager,
            preferencesRepository = data.preferencesRepository,
        ),
    )
    // The permission result lands before the compass resumes. Push it through right away.
    LaunchedEffect(hasLocationPermission) { compassViewModel.refreshPermissions() }
    CompassRoute(
        viewModel = compassViewModel,
        onReplayOnboarding = onReplayOnboarding,
        onRequestLocationPermission = onRequestLocationPermission,
    )
}

private fun Activity.shouldShowLocationRationale(): Boolean = LocationPermissions.any {
    ActivityCompat.shouldShowRequestPermissionRationale(this, it)
}

private fun Context.openAppSettings() {
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    try {
        startActivity(details)
    } catch (_: ActivityNotFoundException) {
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            // No settings app at all. Nothing sensible left to open.
        }
    }
}
