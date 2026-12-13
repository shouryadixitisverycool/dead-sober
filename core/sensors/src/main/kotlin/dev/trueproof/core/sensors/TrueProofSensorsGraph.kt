package dev.trueproof.core.sensors

import android.content.Context
import dev.trueproof.core.model.CompassEngine
import dev.trueproof.core.model.HapticGuidanceController
import dev.trueproof.core.model.LocationEngine

class TrueProofSensorsGraph(context: Context) {
    val compassEngine: CompassEngine = AndroidCompassEngine(context)
    val locationEngine: LocationEngine = AndroidLocationEngine(context)
    val hapticController: HapticGuidanceController = AndroidHapticGuidanceController(context)
}
