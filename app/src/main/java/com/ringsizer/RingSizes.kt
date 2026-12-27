package com.ringsizer

import kotlin.math.PI
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * Ring size conversions from the inner diameter in millimetres.
 *
 * US size: diameter(mm) = 11.63 + 0.812 * US  (standard conversion,
 * e.g. US 7 = 17.3 mm, US 10 = 19.8 mm).
 * EU / ISO size: the inner circumference in millimetres.
 */
object RingSizes {

    fun circumferenceMm(diameterMm: Double): Double = PI * diameterMm

    /** Exact US size (not rounded), e.g. 7.24 */
    fun usExact(diameterMm: Double): Double = (diameterMm - 11.63) / 0.812

    /** Nearest US half size, e.g. 7.0 or 7.5 */
    fun usNearestHalf(diameterMm: Double): Double =
        round(usExact(diameterMm) * 2.0) / 2.0

    /** EU / ISO size = circumference in mm, nearest whole number. */
    fun euIso(diameterMm: Double): Int = circumferenceMm(diameterMm).roundToInt()

    fun formatUs(us: Double): String =
        if (us == us.roundToInt().toDouble()) us.roundToInt().toString()
        else String.format(java.util.Locale.US, "%.1f", us)
}
