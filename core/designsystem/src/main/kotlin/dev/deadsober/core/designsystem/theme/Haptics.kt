package dev.deadsober.core.designsystem.theme

import androidx.compose.runtime.staticCompositionLocalOf
import dev.deadsober.core.model.HapticGuidanceController
import dev.deadsober.core.model.NoOpHapticGuidanceController

/**
 * The app's haptic engine. The app root provides the hardware-backed controller; previews, tests,
 * and anything outside the app get [NoOpHapticGuidanceController], which plays nothing.
 *
 * Static because the controller is created once per process and never swapped, so reading it
 * costs nothing at recomposition.
 */
val LocalDeadSoberHaptics = staticCompositionLocalOf<HapticGuidanceController> { NoOpHapticGuidanceController }
