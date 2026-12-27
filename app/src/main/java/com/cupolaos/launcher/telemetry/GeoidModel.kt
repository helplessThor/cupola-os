package com.cupolaos.launcher.telemetry

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Pure-Kotlin offline EGM96 geoid undulation model (zero network dependency).
 * Converts Android's WGS-84 ellipsoidal GPS altitude to accurate Mean Sea Level (MSL) height:
 *   altitude_msl = altitude_wgs84 - N(lat, lon)
 */
object GeoidModel {
    // High-resolution 5-deg Indian subcontinent EGM96 grid: lat 5..35N (7 rows), lon 65..100E (8 cols)
    // Values in meters (EGM96 N = geoid height above WGS-84 ellipsoid)
    private val INDIA_GRID = arrayOf(
        // lat = 5N (lon 65, 70, 75, 80, 85, 90, 95, 100)
        doubleArrayOf(-76.0, -90.0, -101.0, -105.0, -92.0, -68.0, -40.0, -12.0),
        // lat = 10N
        doubleArrayOf(-74.0, -87.0, -96.0, -97.0, -87.0, -66.0, -41.0, -18.0),
        // lat = 15N
        doubleArrayOf(-68.0, -79.0, -86.0, -86.0, -78.0, -61.0, -41.0, -22.0),
        // lat = 20N
        doubleArrayOf(-58.0, -69.0, -73.0, -72.0, -67.0, -56.0, -40.0, -26.0),
        // lat = 25N
        doubleArrayOf(-46.0, -55.0, -58.0, -57.0, -56.0, -48.0, -37.0, -28.0),
        // lat = 30N
        doubleArrayOf(-33.0, -40.0, -42.0, -36.0, -34.0, -36.0, -33.0, -28.0),
        // lat = 35N
        doubleArrayOf(-24.0, -28.0, -26.0, -24.0, -27.0, -31.0, -30.0, -26.0)
    )

    // Coarse global 30-deg fallback grid: lat -90..90 (7 rows), lon -180..180 (13 cols)
    private val GLOBAL_GRID = arrayOf(
        doubleArrayOf(-30.0, -30.0, -30.0, -30.0, -30.0, -30.0, -30.0, -30.0, -30.0, -30.0, -30.0, -30.0, -30.0), // -90
        doubleArrayOf(-35.0, -38.0, -22.0, -10.0, 12.0, 22.0, 20.0, 26.0, 18.0, -10.0, -25.0, -28.0, -35.0),     // -60
        doubleArrayOf(5.0, -5.0, -10.0, 5.0, 22.0, 10.0, 15.0, 32.0, 10.0, -12.0, -10.0, 18.0, 5.0),            // -30
        doubleArrayOf(12.0, 8.0, -8.0, 4.0, 20.0, -6.0, 14.0, -18.0, -65.0, -80.0, 25.0, 62.0, 12.0),           // 0
        doubleArrayOf(10.0, -8.0, -26.0, -34.0, -25.0, 35.0, 40.0, 12.0, -20.0, -42.0, 5.0, 32.0, 10.0),        // +30
        doubleArrayOf(8.0, 14.0, -8.0, -34.0, -22.0, 24.0, 45.0, 22.0, -5.0, -22.0, -15.0, 8.0, 8.0),           // +60
        doubleArrayOf(14.0, 14.0, 14.0, 14.0, 14.0, 14.0, 14.0, 14.0, 14.0, 14.0, 14.0, 14.0, 14.0)             // +90
    )

    fun geoidUndulationMeters(latDeg: Double, lonDeg: Double): Double {
        if (!latDeg.isFinite() || !lonDeg.isFinite()) return 0.0
        val lat = latDeg.coerceIn(-90.0, 90.0)
        val lon = ((lonDeg + 180.0) % 360.0 + 360.0) % 360.0 - 180.0

        // Use fine 5-degree Indian subcontinent table when inside region
        if (lat in 5.0..35.0 && lon in 65.0..100.0) {
            return bilinear(INDIA_GRID, (lat - 5.0) / 5.0, (lon - 65.0) / 5.0)
        }
        return bilinear(GLOBAL_GRID, (lat + 90.0) / 30.0, (lon + 180.0) / 30.0)
    }

    fun wgs84ToMslMeters(wgs84AltM: Double, latDeg: Double, lonDeg: Double): Double {
        if (!wgs84AltM.isFinite()) return Double.NaN
        return wgs84AltM - geoidUndulationMeters(latDeg, lonDeg)
    }

    private fun bilinear(grid: Array<DoubleArray>, rowF: Double, colF: Double): Double {
        val maxR = grid.size - 1
        val maxC = grid[0].size - 1
        val r0 = floor(rowF).toInt().coerceIn(0, maxR)
        val c0 = floor(colF).toInt().coerceIn(0, maxC)
        val r1 = (r0 + 1).coerceAtMost(maxR)
        val c1 = (c0 + 1).coerceAtMost(maxC)
        val fr = (rowF - r0).coerceIn(0.0, 1.0)
        val fc = (colF - c0).coerceIn(0.0, 1.0)

        val top = grid[r0][c0] * (1.0 - fc) + grid[r0][c1] * fc
        val bot = grid[r1][c0] * (1.0 - fc) + grid[r1][c1] * fc
        return top * (1.0 - fr) + bot * fr
    }
}

/**
 * Circular exponential moving average smoother for compass headings (0..360 deg).
 * Properly handles the 359 <-> 0 degree wrap without jumping through 180 deg.
 */
class HeadingSmoother(private val alpha: Float = 0.22f) {
    private var sinAvg = 0.0
    private var cosAvg = 0.0
    private var initialized = false

    fun update(rawDeg: Float): Float {
        if (!rawDeg.isFinite()) return currentDeg() ?: 0f
        val norm = ((rawDeg % 360f) + 360f) % 360f
        val rad = Math.toRadians(norm.toDouble())
        val s = sin(rad)
        val c = cos(rad)
        if (!initialized) {
            sinAvg = s
            cosAvg = c
            initialized = true
        } else {
            sinAvg = sinAvg * (1.0 - alpha) + s * alpha
            cosAvg = cosAvg * (1.0 - alpha) + c * alpha
        }
        return currentDeg() ?: norm
    }

    fun currentDeg(): Float? {
        if (!initialized) return null
        val deg = Math.toDegrees(atan2(sinAvg, cosAvg))
        return (((deg % 360.0) + 360.0) % 360.0).toFloat()
    }

    fun reset() {
        initialized = false
        sinAvg = 0.0
        cosAvg = 0.0
    }
}
