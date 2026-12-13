package dev.trueproof.core.data.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.trueproof.core.data.TrueProofDataGraph
import dev.trueproof.core.model.GeoPoint

class PrefetchPoiWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val latitude = inputData.getDouble(KEY_LAT, Double.NaN)
        val longitude = inputData.getDouble(KEY_LON, Double.NaN)
        if (!latitude.isFinite() || !longitude.isFinite()) return Result.failure()
        val graph = TrueProofDataGraph.create(applicationContext)
        graph.poiRepository.ensureSeedLoaded()
        val refreshed = graph.poiRepository.refreshNearby(
            origin = GeoPoint(latitude, longitude),
            radiusMeters = 5_000.0,
            forceNetwork = false,
        )
        return if (refreshed.isSuccess) Result.success() else Result.retry()
    }

    companion object {
        const val KEY_LAT = "lat"
        const val KEY_LON = "lon"
        const val UNIQUE_WORK_NAME = "trueproof-prefetch-nearby"
    }
}
