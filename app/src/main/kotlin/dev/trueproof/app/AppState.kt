package dev.trueproof.app

import dev.trueproof.core.model.DemoCity
import dev.trueproof.core.model.DistanceUnit
import dev.trueproof.core.model.PoiCategory
import dev.trueproof.core.model.ThemeMode
import dev.trueproof.core.model.UserPreferences
import dev.trueproof.feature.onboarding.OnboardingUiState
import java.io.Serializable

/** Top-level screens. [Loading] covers the gap before DataStore's first emission. */
enum class AppDestination { Loading, Onboarding, Compass }

fun resolveDestination(preferences: UserPreferences?, replayingOnboarding: Boolean): AppDestination = when {
    preferences == null -> AppDestination.Loading
    !preferences.onboardingCompleted || replayingOnboarding -> AppDestination.Onboarding
    else -> AppDestination.Compass
}

/** True when the system bars should use light icons on a dark scrim. */
fun useDarkSystemBars(themeMode: ThemeMode, systemInDarkTheme: Boolean): Boolean = when (themeMode) {
    ThemeMode.DARK, ThemeMode.AMOLED -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> systemInDarkTheme
}

/**
 * Android only reports "Don't ask again" indirectly. Before the first request
 * `shouldShowRequestPermissionRationale` is also false, so a denial only counts as permanent once
 * we have asked at least once in this task.
 */
fun isLocationPermanentlyDenied(
    granted: Boolean,
    requestedOnce: Boolean,
    shouldShowRationale: Boolean,
): Boolean = !granted && requestedOnce && !shouldShowRationale

data class LocationPermissionState(
    val granted: Boolean,
    val permanentlyDenied: Boolean = false,
)

/**
 * Choices made during onboarding. They stay here until the user finishes, so backing out of a
 * replay leaves the saved settings alone.
 */
data class OnboardingDraft(
    val category: PoiCategory,
    val mysteryMode: Boolean,
    val distanceUnit: DistanceUnit,
    val preCache: Boolean,
    val demoCityId: String,
) : Serializable {

    fun finishWithLiveLocation(preferences: UserPreferences): UserPreferences = preferences.copy(
        onboardingCompleted = true,
        demoModeEnabled = false,
        selectedCategory = category,
        distanceUnit = distanceUnit,
        mysteryModeDefault = mysteryMode,
        autoPrefetchOnWifi = preCache,
    )

    fun finishWithDemoMode(preferences: UserPreferences, cityId: String): UserPreferences = preferences.copy(
        onboardingCompleted = true,
        demoModeEnabled = true,
        demoCityId = cityId,
        selectedCategory = category,
        distanceUnit = distanceUnit,
        mysteryModeDefault = mysteryMode,
        autoPrefetchOnWifi = preCache,
    )

    fun toUiState(permission: LocationPermissionState, cities: List<DemoCity>): OnboardingUiState =
        OnboardingUiState(
            selectedCategory = category,
            mysteryModeEnabled = mysteryMode,
            distanceUnit = distanceUnit,
            hasLocationPermission = permission.granted,
            availableDemoCities = cities,
            selectedDemoCityId = demoCityId,
            preCacheRequested = preCache,
            locationPermanentlyDenied = permission.permanentlyDenied,
        )

    companion object {
        private const val serialVersionUID = 1L

        fun from(preferences: UserPreferences) = OnboardingDraft(
            category = preferences.selectedCategory,
            mysteryMode = preferences.mysteryModeDefault,
            distanceUnit = preferences.distanceUnit,
            preCache = preferences.autoPrefetchOnWifi,
            demoCityId = preferences.demoCityId,
        )
    }
}
