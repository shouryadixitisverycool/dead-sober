package dev.deadsober.app

import androidx.lifecycle.SavedStateHandle
import dev.deadsober.core.model.GeoPoint
import dev.deadsober.core.model.LocationEngine
import dev.deadsober.core.model.LocationReading
import dev.deadsober.core.model.PoiCategory
import dev.deadsober.core.model.PreferencesRepository
import dev.deadsober.core.model.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelTest {
    private val prefs = FakePreferences()
    private val location = FakeLocationEngine()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle()) = AppViewModel(prefs, location, saved)

    @Test
    fun `preferences stay null until the store emits`() {
        val vm = viewModel()
        assertNull(vm.preferences.value)
        prefs.emit(UserPreferences(onboardingCompleted = true))
        assertEquals(AppDestination.Compass, resolveDestination(vm.preferences.value, vm.replayingOnboarding.value))
    }

    @Test
    fun `permission goes from denied to permanently denied to granted`() {
        val vm = viewModel()
        // On resume before any request: not granted, but we may still ask.
        vm.refreshLocationPermission(shouldShowRationale = false)
        assertEquals(LocationPermissionState(granted = false, permanentlyDenied = false), vm.locationPermission.value)

        // First denial. Android offers a rationale, so asking again is fine.
        vm.refreshLocationPermission(shouldShowRationale = true, afterRequest = true)
        assertFalse(vm.locationPermission.value.permanentlyDenied)

        // Second denial without a rationale means "Don't ask again".
        vm.refreshLocationPermission(shouldShowRationale = false, afterRequest = true)
        assertTrue(vm.locationPermission.value.permanentlyDenied)

        // The user flips it on in system settings and comes back.
        location.granted = true
        vm.refreshLocationPermission(shouldShowRationale = false)
        assertEquals(LocationPermissionState(granted = true, permanentlyDenied = false), vm.locationPermission.value)
    }

    @Test
    fun `a cancelled request is not a denial`() {
        val vm = viewModel()
        // The launcher hands back an empty map when the dialog is interrupted, so DeadSoberApp
        // passes afterRequest = false. No rationale yet must not read as "Don't ask again".
        vm.refreshLocationPermission(shouldShowRationale = false, afterRequest = emptyMap<String, Boolean>().isNotEmpty())
        assertFalse(vm.locationPermission.value.permanentlyDenied)
    }

    @Test
    fun `a grant clears the denial history`() {
        val vm = viewModel()
        vm.refreshLocationPermission(shouldShowRationale = false, afterRequest = true)
        assertTrue(vm.locationPermission.value.permanentlyDenied)

        location.granted = true
        vm.refreshLocationPermission(shouldShowRationale = false)
        assertTrue(vm.locationPermission.value.granted)

        // Revoked later in system settings. Android will show the dialog again, so we may ask.
        location.granted = false
        vm.refreshLocationPermission(shouldShowRationale = false)
        assertEquals(LocationPermissionState(granted = false, permanentlyDenied = false), vm.locationPermission.value)
    }

    @Test
    fun `a failed write keeps the draft and the replay`() {
        val vm = viewModel()
        prefs.emit(UserPreferences(onboardingCompleted = true, selectedCategory = PoiCategory.COFFEE))
        vm.startReplay()
        vm.editDraft { it.copy(category = PoiCategory.BREWERY) }
        prefs.failWrites = true

        vm.finishWithLiveLocation()

        assertEquals(PoiCategory.COFFEE, prefs.current.selectedCategory)
        assertEquals(PoiCategory.BREWERY, vm.draft.value?.category)
        assertTrue(vm.replayingOnboarding.value)
        assertEquals(AppDestination.Onboarding, resolveDestination(vm.preferences.value, vm.replayingOnboarding.value))
    }

    @Test
    fun `requested-once survives process death`() {
        val saved = SavedStateHandle()
        viewModel(saved).refreshLocationPermission(shouldShowRationale = false, afterRequest = true)
        val restored = viewModel(saved)
        restored.refreshLocationPermission(shouldShowRationale = false)
        assertTrue(restored.locationPermission.value.permanentlyDenied)
    }

    @Test
    fun `backing out of a replay keeps saved settings`() {
        val vm = viewModel()
        prefs.emit(UserPreferences(onboardingCompleted = true, selectedCategory = PoiCategory.COFFEE))
        vm.startReplay()
        assertEquals(AppDestination.Onboarding, resolveDestination(vm.preferences.value, vm.replayingOnboarding.value))

        vm.editDraft { it.copy(category = PoiCategory.BREWERY) }
        vm.cancelReplay()

        assertEquals(AppDestination.Compass, resolveDestination(vm.preferences.value, vm.replayingOnboarding.value))
        assertEquals(PoiCategory.COFFEE, prefs.current.selectedCategory)
        assertNull(vm.draft.value)
    }

    @Test
    fun `finishing a replay saves the draft and returns to the compass`() {
        val vm = viewModel()
        prefs.emit(UserPreferences(onboardingCompleted = true, demoModeEnabled = false))
        vm.startReplay()
        vm.editDraft { it.copy(category = PoiCategory.WINE_SHOP) }
        vm.finishWithDemoMode("tokyo_shibuya")

        assertEquals(PoiCategory.WINE_SHOP, prefs.current.selectedCategory)
        assertTrue(prefs.current.demoModeEnabled)
        assertEquals("tokyo_shibuya", prefs.current.demoCityId)
        assertFalse(vm.replayingOnboarding.value)
        assertEquals(AppDestination.Compass, resolveDestination(vm.preferences.value, vm.replayingOnboarding.value))
    }

    @Test
    fun `first run finishing with live location completes onboarding`() {
        val vm = viewModel()
        prefs.emit(UserPreferences(demoModeEnabled = true))
        vm.finishWithLiveLocation()
        assertTrue(prefs.current.onboardingCompleted)
        assertFalse(prefs.current.demoModeEnabled)
    }
}

private class FakePreferences : PreferencesRepository {
    private val state = MutableStateFlow<UserPreferences?>(null)
    val current: UserPreferences get() = checkNotNull(state.value)
    var failWrites = false

    fun emit(value: UserPreferences) {
        state.value = value
    }

    override val preferences: Flow<UserPreferences> = state.filterNotNull()

    override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        if (failWrites) throw java.io.IOException("disk full")
        state.value = transform(state.value ?: UserPreferences())
    }
}

private class FakeLocationEngine : LocationEngine {
    var granted = false
    override val locations: Flow<LocationReading> = emptyFlow()
    override fun getLastKnownLocation(): LocationReading? = null
    override fun setSimulatedLocation(point: GeoPoint?) = Unit
    override fun hasLocationPermission(): Boolean = granted
}
