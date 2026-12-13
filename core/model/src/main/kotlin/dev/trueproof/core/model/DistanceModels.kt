package dev.trueproof.core.model

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.roundToInt

@Serializable
enum class DistanceUnit(val shortLabel: String) {
    IMPERIAL("FT"),
    METRIC("M"),
}

data class FormattedDistance(
    val valueText: String,
    val unitLabel: String,
    val compactText: String,
)

object DistanceFormatter {
    private const val FEET_PER_METER = 3.2808399
    private const val METERS_PER_MILE = 1609.344

    fun format(distanceMeters: Double, unit: DistanceUnit): FormattedDistance {
        val safeMeters = distanceMeters.coerceAtLeast(0.0)
        return when (unit) {
            DistanceUnit.IMPERIAL -> {
                val feet = safeMeters * FEET_PER_METER
                if (feet < 1000.0) {
                    val rounded = feet.roundToInt()
                    FormattedDistance(
                        valueText = rounded.toString(),
                        unitLabel = "ft",
                        compactText = "${rounded}ft",
                    )
                } else {
                    val miles = safeMeters / METERS_PER_MILE
                    val value = if (miles < 10.0) {
                        String.format(Locale.US, "%.1f", miles)
                    } else {
                        miles.roundToInt().toString()
                    }
                    FormattedDistance(
                        valueText = value,
                        unitLabel = "mi",
                        compactText = "${value}mi",
                    )
                }
            }

            DistanceUnit.METRIC -> {
                if (safeMeters < 1000.0) {
                    val rounded = safeMeters.roundToInt()
                    FormattedDistance(
                        valueText = rounded.toString(),
                        unitLabel = "m",
                        compactText = "${rounded}m",
                    )
                } else {
                    val km = safeMeters / 1000.0
                    val value = if (km < 10.0) {
                        String.format(Locale.US, "%.1f", km)
                    } else {
                        km.roundToInt().toString()
                    }
                    FormattedDistance(
                        valueText = value,
                        unitLabel = "km",
                        compactText = "${value}km",
                    )
                }
            }
        }
    }
}
