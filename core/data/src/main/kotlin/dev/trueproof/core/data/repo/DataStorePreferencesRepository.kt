package dev.trueproof.core.data.repo

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.trueproof.core.model.DistanceUnit
import dev.trueproof.core.model.HapticIntensity
import dev.trueproof.core.model.PoiCategory
import dev.trueproof.core.model.PreferencesRepository
import dev.trueproof.core.model.ThemeMode
import dev.trueproof.core.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

internal val Context.trueProofDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "trueproof_preferences",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class DataStorePreferencesRepository(
    private val dataStore: DataStore<Preferences>,
) : PreferencesRepository {

    override val preferences: Flow<UserPreferences> = dataStore.data
        .map { it.toUserPreferences() }
        .catch { error ->
            if (error is IOException) emit(UserPreferences()) else throw error
        }
        .distinctUntilChanged()

    override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        dataStore.edit { prefs ->
            val current = prefs.toUserPreferences()
            val updated = transform(current)
            // Existing callers still toggle only the boolean. An intensity change takes precedence.
            val intensity = if (updated.hapticIntensity == current.hapticIntensity &&
                updated.hapticGuidanceEnabled != current.hapticGuidanceEnabled
            ) {
                legacyHapticIntensity(updated.hapticGuidanceEnabled)
            } else {
                updated.hapticIntensity
            }
            prefs.write(updated, intensity)
        }
    }

    private fun Preferences.toUserPreferences(): UserPreferences {
        val defaults = UserPreferences()
        val intensity = enumValue(
            this[Keys.hapticIntensity],
            legacyHapticIntensity(this[Keys.hapticGuidanceEnabled] ?: defaults.hapticGuidanceEnabled),
        )
        return UserPreferences(
            onboardingCompleted = this[Keys.onboardingCompleted] ?: defaults.onboardingCompleted,
            selectedCategory = PoiCategory.fromId(this[Keys.selectedCategory] ?: defaults.selectedCategory.id),
            distanceUnit = enumValue(this[Keys.distanceUnit], defaults.distanceUnit),
            mysteryModeDefault = this[Keys.mysteryModeDefault] ?: defaults.mysteryModeDefault,
            openNowOnly = this[Keys.openNowOnly] ?: defaults.openNowOnly,
            dynamicColorEnabled = this[Keys.dynamicColorEnabled] ?: defaults.dynamicColorEnabled,
            themeMode = enumValue(this[Keys.themeMode], defaults.themeMode),
            hapticGuidanceEnabled = intensity != HapticIntensity.OFF,
            trueNorthEnabled = this[Keys.trueNorthEnabled] ?: defaults.trueNorthEnabled,
            demoModeEnabled = this[Keys.demoModeEnabled] ?: defaults.demoModeEnabled,
            demoCityId = this[Keys.demoCityId] ?: defaults.demoCityId,
            offlineStorageBudgetMb = this[Keys.offlineStorageBudgetMb] ?: defaults.offlineStorageBudgetMb,
            autoPrefetchOnWifi = this[Keys.autoPrefetchOnWifi] ?: defaults.autoPrefetchOnWifi,
            hapticIntensity = intensity,
        )
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.write(
        value: UserPreferences,
        intensity: HapticIntensity,
    ) {
        this[Keys.onboardingCompleted] = value.onboardingCompleted
        this[Keys.selectedCategory] = value.selectedCategory.id
        this[Keys.distanceUnit] = value.distanceUnit.name
        this[Keys.mysteryModeDefault] = value.mysteryModeDefault
        this[Keys.openNowOnly] = value.openNowOnly
        this[Keys.dynamicColorEnabled] = value.dynamicColorEnabled
        this[Keys.themeMode] = value.themeMode.name
        this[Keys.hapticGuidanceEnabled] = intensity != HapticIntensity.OFF
        this[Keys.hapticIntensity] = intensity.name
        this[Keys.trueNorthEnabled] = value.trueNorthEnabled
        this[Keys.demoModeEnabled] = value.demoModeEnabled
        this[Keys.demoCityId] = value.demoCityId
        this[Keys.offlineStorageBudgetMb] = value.offlineStorageBudgetMb
        this[Keys.autoPrefetchOnWifi] = value.autoPrefetchOnWifi
    }

    private fun legacyHapticIntensity(enabled: Boolean): HapticIntensity =
        if (enabled) HapticIntensity.BALANCED else HapticIntensity.OFF

    private inline fun <reified T : Enum<T>> enumValue(raw: String?, default: T): T {
        if (raw.isNullOrBlank()) return default
        return enumValues<T>().firstOrNull { it.name == raw } ?: default
    }

    private object Keys {
        val onboardingCompleted = booleanPreferencesKey("onboarding_completed")
        val selectedCategory = stringPreferencesKey("selected_category")
        val distanceUnit = stringPreferencesKey("distance_unit")
        val mysteryModeDefault = booleanPreferencesKey("mystery_mode_default")
        val openNowOnly = booleanPreferencesKey("open_now_only")
        val dynamicColorEnabled = booleanPreferencesKey("dynamic_color_enabled")
        val themeMode = stringPreferencesKey("theme_mode")
        val hapticGuidanceEnabled = booleanPreferencesKey("haptic_guidance_enabled")
        val hapticIntensity = stringPreferencesKey("haptic_intensity")
        val trueNorthEnabled = booleanPreferencesKey("true_north_enabled")
        val demoModeEnabled = booleanPreferencesKey("demo_mode_enabled")
        val demoCityId = stringPreferencesKey("demo_city_id")
        val offlineStorageBudgetMb = intPreferencesKey("offline_storage_budget_mb")
        val autoPrefetchOnWifi = booleanPreferencesKey("auto_prefetch_on_wifi")
    }
}
