package dev.deadsober.app

import android.content.Context
import dev.deadsober.core.data.DeadSoberDataGraph
import dev.deadsober.core.sensors.DeadSoberSensorsGraph

/** One per process. Owns the data and sensor graphs that every screen shares. */
class DeadSoberAppContainer(context: Context) {
    private val appContext = context.applicationContext

    val dataGraph: DeadSoberDataGraph = DeadSoberDataGraph.create(appContext)
    val sensorsGraph: DeadSoberSensorsGraph = DeadSoberSensorsGraph(appContext)
}
