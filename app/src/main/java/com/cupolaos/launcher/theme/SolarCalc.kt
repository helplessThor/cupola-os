package com.cupolaos.launcher.theme

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Pure-math NOAA solar elevation calculator (zero network dependency).
 */
object SolarCalc {
    private const val SUNRISE_ELEVATION_DEG = -0.833
    private const val TWILIGHT_HYSTERESIS_DEG = 0.5
    private const val MILLIS_PER_DAY = 86_400_000.0
    private const val UNIX_EPOCH_JULIAN_DAY = 2440587.5

    /**
     * Computes solar elevation angle in degrees above horizon for the given UTC epoch millis
     * and geographic coordinates. Returns [Double.NaN] for invalid inputs.
     */
    fun solarElevationDeg(epochMillis: Long, latDeg: Double, lonDeg: Double): Double {
        if (!latDeg.isFinite() || !lonDeg.isFinite()) return Double.NaN
        if (latDeg < -90.0 || latDeg > 90.0 || lonDeg < -180.0 || lonDeg > 180.0) return Double.NaN

        val jd = epochMillis / MILLIS_PER_DAY + UNIX_EPOCH_JULIAN_DAY
        val t = (jd - 2451545.0) / 36525.0

        // Geometric mean longitude & anomaly of sun (deg)
        val l0 = normalizeDeg(280.46646 + t * (36000.76983 + 0.0003032 * t))
        val m = normalizeDeg(357.52911 + t * (35999.05029 - 0.0001537 * t))
        val mRad = Math.toRadians(m)

        // Eccentricity of Earth's orbit
        val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)

        // Sun's equation of center (deg)
        val c = sin(mRad) * (1.914602 - t * (0.004817 + 0.000014 * t)) +
            sin(2.0 * mRad) * (0.019993 - 0.000101 * t) +
            sin(3.0 * mRad) * 0.000289

        val trueLong = l0 + c
        val omega = 125.04 - 1934.136 * t
        val apparentLong = trueLong - 0.00569 - 0.00478 * sin(Math.toRadians(omega))

        // Mean & corrected obliquity of ecliptic (deg)
        val meanObliq = 23.0 + (26.0 + (21.448 - t * (46.815 + t * (0.00059 - t * 0.001813))) / 60.0) / 60.0
        val obliqCorr = meanObliq + 0.00256 * cos(Math.toRadians(omega))

        val sinDecl = sin(Math.toRadians(obliqCorr)) * sin(Math.toRadians(apparentLong))
        val declRad = asin(sinDecl.coerceIn(-1.0, 1.0))

        // Equation of time (minutes)
        val y = tan(Math.toRadians(obliqCorr / 2.0)).let { it * it }
        val l0Rad = Math.toRadians(l0)
        val eqTimeMin = 4.0 * Math.toDegrees(
            y * sin(2.0 * l0Rad) -
                2.0 * e * sin(mRad) +
                4.0 * e * y * sin(mRad) * cos(2.0 * l0Rad) -
                0.5 * y * y * sin(4.0 * l0Rad) -
                1.25 * e * e * sin(2.0 * mRad)
        )

        // Minutes past UTC midnight (safe across negative/positive epoch)
        val utcMillisOfDay = ((epochMillis % 86_400_000L) + 86_400_000L) % 86_400_000L
        val utcMinutes = utcMillisOfDay / 60_000.0

        // True solar time (minutes)
        val trueSolarTime = ((utcMinutes + eqTimeMin + 4.0 * lonDeg) % 1440.0 + 1440.0) % 1440.0
        val hourAngleDeg = trueSolarTime / 4.0 - 180.0
        val hourAngleRad = Math.toRadians(hourAngleDeg)
        val latRad = Math.toRadians(latDeg)

        val sinElev = (sin(latRad) * sin(declRad) + cos(latRad) * cos(declRad) * cos(hourAngleRad))
            .coerceIn(-1.0, 1.0)
        return Math.toDegrees(asin(sinElev))
    }

    /**
     * Determines daytime vs nighttime with optional hysteresis around twilight to prevent
     * rapid theme flickering. Defaults safely to false (NIGHT) if coordinates are invalid.
     */
    fun isDaytime(
        epochMillis: Long,
        latDeg: Double,
        lonDeg: Double,
        currentlyDay: Boolean? = null
    ): Boolean {
        val elev = solarElevationDeg(epochMillis, latDeg, lonDeg)
        if (!elev.isFinite()) return false
        return when (currentlyDay) {
            null -> elev >= SUNRISE_ELEVATION_DEG
            true -> elev >= (SUNRISE_ELEVATION_DEG - TWILIGHT_HYSTERESIS_DEG)
            false -> elev >= (SUNRISE_ELEVATION_DEG + TWILIGHT_HYSTERESIS_DEG)
        }
    }

    private fun normalizeDeg(deg: Double): Double {
        val r = deg % 360.0
        return if (r < 0.0) r + 360.0 else r
    }
}
