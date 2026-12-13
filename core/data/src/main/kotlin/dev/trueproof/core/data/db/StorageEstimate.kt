package dev.trueproof.core.data.db

internal object StorageEstimate {
    const val BYTES_PER_POI: Long = 96L
    const val HARD_CAP_MB: Int = 25
    const val DEFAULT_BUDGET_MB: Int = 15

    fun bytesFor(pois: Collection<PoiEntity>): Long {
        if (pois.isEmpty()) return 0L
        var textBytes = 0L
        for (poi in pois) {
            textBytes += poi.name.length
            textBytes += poi.address?.length ?: 0
            textBytes += poi.openingHoursRaw?.length ?: 0
            textBytes += poi.phone?.length ?: 0
            textBytes += poi.website?.length ?: 0
        }
        val sqliteOverhead = 128L + pois.size * 16L
        return pois.size * BYTES_PER_POI + textBytes + sqliteOverhead
    }

    fun budgetBytes(budgetMb: Int): Long {
        val mb = when {
            budgetMb > HARD_CAP_MB -> HARD_CAP_MB
            budgetMb < 1 -> DEFAULT_BUDGET_MB
            else -> budgetMb
        }
        return mb * 1024L * 1024L
    }
}

internal object CachePolicy {
    const val FRESH_TTL_MS: Long = 24L * 60L * 60L * 1000L
    const val PACK_RETENTION_MS: Long = 14L * 24L * 60L * 60L * 1000L
    const val OPEN_TIE_BREAK_METERS: Double = 50.0

    fun isFresh(fetchedAtEpochMs: Long, nowEpochMs: Long): Boolean {
        val age = nowEpochMs - fetchedAtEpochMs
        return age in 0..FRESH_TTL_MS
    }
}
