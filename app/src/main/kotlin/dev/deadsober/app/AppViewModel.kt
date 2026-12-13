package dev.deadsober.app

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.deadsober.core.model.LocationEngine
import dev.deadsober.core.model.PreferencesRepository
import dev.deadsober.core.model.UserPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * App-level state: which screen shows, the onboarding draft, and location permission status.
 * Everything that has to survive process death lives in [savedState].
 */
class AppViewModel(
    private val preferencesRepository: PreferencesRepository,
    private val locationEngine: LocationEngine,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    /** Null until DataStore emits, so the UI can hold a blank backdrop instead of guessing. */
    val preferences: StateFlow<UserPreferences?> = preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val replayingOnboarding: StateFlow<Boolean> = savedState.getStateFlow(KEY_REPLAYING, false)

    /** Onboarding choices not yet saved. Null means "same as the saved settings". */
    val draft: StateFlow<OnboardingDraft?> = savedState.getStateFlow(KEY_DRAFT, null)

    private val mutablePermission = MutableStateFlow(
        LocationPermissionState(granted = locationEngine.hasLocationPermission()),
    )
    val locationPermission: StateFlow<LocationPermissionState> = mutablePermission.asStateFlow()

    /** The draft the user is editing, or one seeded from the saved settings if they haven't touched it. */
    fun currentDraft(preferences: UserPreferences): OnboardingDraft =
        draft.value ?: OnboardingDraft.from(preferences)

    fun editDraft(transform: (OnboardingDraft) -> OnboardingDraft) {
        val base = currentDraft(preferences.value ?: UserPreferences())
        savedState[KEY_DRAFT] = transform(base)
    }

    fun startReplay() {
        savedState[KEY_DRAFT] = null
        savedState[KEY_REPLAYING] = true
    }

    fun cancelReplay() {
        savedState[KEY_DRAFT] = null
        savedState[KEY_REPLAYING] = false
    }

    fun finishWithLiveLocation() = finish { prefs, draft -> draft.finishWithLiveLocation(prefs) }

    fun finishWithDemoMode(cityId: String) = finish { prefs, draft -> draft.finishWithDemoMode(prefs, cityId) }

    private fun finish(apply: (UserPreferences, OnboardingDraft) -> UserPreferences) {
        val chosen = currentDraft(preferences.value ?: UserPreferences())
        viewModelScope.launch {
            try {
                preferencesRepository.update { apply(it, chosen) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Nothing was saved. Keep the draft and stay on onboarding so the user can retry.
                return@launch
            }
            savedState[KEY_DRAFT] = null
            savedState[KEY_REPLAYING] = false
        }
    }

    /**
     * Re-reads the permission. Call on every resume, since the user may have changed it in system
     * settings, and after a request returns. Pass [afterRequest] only when the dialog produced an
     * answer: a cancelled request returns an empty result and says nothing about the user's choice.
     */
    fun refreshLocationPermission(shouldShowRationale: Boolean, afterRequest: Boolean = false) {
        if (afterRequest) savedState[KEY_REQUESTED_ONCE] = true
        val granted = locationEngine.hasLocationPermission()
        // After a later revoke in settings, Android shows the dialog again, so start from scratch.
        if (granted) savedState[KEY_REQUESTED_ONCE] = false
        val requestedOnce = savedState.get<Boolean>(KEY_REQUESTED_ONCE) ?: false
        mutablePermission.value = LocationPermissionState(
            granted = granted,
            permanentlyDenied = isLocationPermanentlyDenied(granted, requestedOnce, shouldShowRationale),
        )
    }

    companion object {
        private const val KEY_REPLAYING = "replaying_onboarding"
        private const val KEY_DRAFT = "onboarding_draft"
        private const val KEY_REQUESTED_ONCE = "location_requested_once"

        fun factory(container: DeadSoberAppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                AppViewModel(
                    preferencesRepository = container.dataGraph.preferencesRepository,
                    locationEngine = container.sensorsGraph.locationEngine,
                    savedState = createSavedStateHandle(),
                )
            }
        }
    }
}
