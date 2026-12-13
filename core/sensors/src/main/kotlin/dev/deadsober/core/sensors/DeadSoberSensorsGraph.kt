package dev.deadsober.core.sensors

import android.content.Context
import dev.deadsober.core.model.CompassEngine
import dev.deadsober.core.model.HapticGuidanceController
import dev.deadsober.core.model.LocationEngine

class DeadSoberSensorsGraph(context: Context) {
    val compassEngine: CompassEngine = AndroidCompassEngine(context)
    val locationEngine: LocationEngine = AndroidLocationEngine(context)
    val hapticController: HapticGuidanceController = AndroidHapticGuidanceController(context)
}
