package dev.deadsober.app

import dev.deadsober.core.model.DistanceUnit
import dev.deadsober.core.model.PoiCategory
import dev.deadsober.core.model.ThemeMode
import dev.deadsober.core.model.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStateTest {

    @Test
    fun `loading until preferences arrive`() {
        assertEquals(AppDestination.Loading, resolveDestination(null, replayingOnboarding = false))
        assertEquals(AppDestination.Loading, resolveDestination(null, replayingOnboarding = true))
    }

    @Test
    fun `new users see onboarding and returning users see the compass`() {
        assertEquals(AppDestination.Onboarding, resolveDestination(UserPreferences(), false))
        assertEquals(
            AppDestination.Compass,
            resolveDestination(UserPreferences(onboardingCompleted = true), false),
        )
    }

    @Test
    fun `replay shows onboarding to a returning user`() {
        assertEquals(
            AppDestination.Onboarding,
            resolveDestination(UserPreferences(onboardingCompleted = true), replayingOnboarding = true),
        )
    }

    @Test
    fun `system bar style follows theme mode`() {
        assertTrue(useDarkSystemBars(ThemeMode.DARK, systemInDarkTheme = false))
        assertTrue(useDarkSystemBars(ThemeMode.AMOLED, systemInDarkTheme = false))
        assertFalse(useDarkSystemBars(ThemeMode.LIGHT, systemInDarkTheme = true))
        assertTrue(useDarkSystemBars(ThemeMode.SYSTEM, systemInDarkTheme = true))
        assertFalse(useDarkSystemBars(ThemeMode.SYSTEM, systemInDarkTheme = false))
    }

    @Test
    fun `denial is permanent only after a request with no rationale`() {
        // Before the first request Android also reports no rationale. That is not a denial.
        assertFalse(isLocationPermanentlyDenied(granted = false, requestedOnce = false, shouldShowRationale = false))
        // First denial: Android wants a rationale next time, so we can still ask.
        assertFalse(isLocationPermanentlyDenied(granted = false, requestedOnce = true, shouldShowRationale = true))
        // "Don't ask again", or a second denial on Android 11+.
        assertTrue(isLocationPermanentlyDenied(granted = false, requestedOnce = true, shouldShowRationale = false))
        // Granted from system settings later.
        assertFalse(isLocationPermanentlyDenied(granted = true, requestedOnce = true, shouldShowRationale = false))
    }

    @Test
    fun `finishing with live location saves choices and leaves demo mode`() {
        val draft = OnboardingDraft(PoiCategory.BREWERY, false, DistanceUnit.METRIC, demoCityId = "x")
        val saved = draft.finishWithLiveLocation(UserPreferences(demoModeEnabled = true))
        assertTrue(saved.onboardingCompleted)
        assertFalse(saved.demoModeEnabled)
        assertEquals(PoiCategory.BREWERY, saved.selectedCategory)
        assertEquals(DistanceUnit.METRIC, saved.distanceUnit)
        assertFalse(saved.mysteryModeDefault)
        // Caching is automatic, so onboarding never turns it off.
        assertTrue(saved.autoPrefetchOnWifi)
    }

    @Test
    fun `finishing with demo mode saves the chosen city`() {
        val draft = OnboardingDraft(PoiCategory.BREWERY, true, DistanceUnit.METRIC, demoCityId = "x")
        val saved = draft.finishWithDemoMode(UserPreferences(themeMode = ThemeMode.LIGHT), "london_soho")
        assertTrue(saved.onboardingCompleted)
        assertTrue(saved.demoModeEnabled)
        assertEquals("london_soho", saved.demoCityId)
        assertEquals(PoiCategory.BREWERY, saved.selectedCategory)
        assertTrue(saved.autoPrefetchOnWifi)
        // Settings onboarding doesn't touch are kept.
        assertEquals(ThemeMode.LIGHT, saved.themeMode)
    }

    @Test
    fun `finishing onboarding keeps an existing caching choice from settings`() {
        val draft = OnboardingDraft(PoiCategory.BREWERY, true, DistanceUnit.METRIC, demoCityId = "x")
        val existing = UserPreferences(autoPrefetchOnWifi = false)
        assertFalse(draft.finishWithLiveLocation(existing).autoPrefetchOnWifi)
        assertFalse(draft.finishWithDemoMode(existing, "london_soho").autoPrefetchOnWifi)
    }
}
