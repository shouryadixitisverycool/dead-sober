package dev.trueproof.app

import android.content.Context
import dev.trueproof.core.data.TrueProofDataGraph
import dev.trueproof.core.sensors.TrueProofSensorsGraph

/** One per process. Owns the data and sensor graphs that every screen shares. */
class TrueProofAppContainer(context: Context) {
    private val appContext = context.applicationContext

    val dataGraph: TrueProofDataGraph = TrueProofDataGraph.create(appContext)
    val sensorsGraph: TrueProofSensorsGraph = TrueProofSensorsGraph(appContext)
}
