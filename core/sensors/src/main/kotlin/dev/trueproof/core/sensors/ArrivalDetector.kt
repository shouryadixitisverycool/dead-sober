package dev.trueproof.core.sensors

class ArrivalDetector {
    private var activeTargetId: Long? = null

    var isArrived: Boolean = false
        private set

    /** Returns the current arrival state. Pass a null ID when guidance ends. */
    fun update(targetId: Long?, distanceMeters: Double): Boolean {
        if (targetId != activeTargetId) {
            activeTargetId = targetId
            isArrived = false
        }
        if (targetId != null && distanceMeters >= 0.0) {
            if (distanceMeters <= 25.0) isArrived = true
            if (distanceMeters > 45.0) isArrived = false
        }
        return isArrived
    }
}
