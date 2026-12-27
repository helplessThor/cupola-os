package com.cupolaos.launcher.theme

enum class ThemeMode {
    NIGHT,
    DAY,
    ECLIPSE
}

data class ThemePalette(
    val bg: Int,
    val surface: Int,
    val surfaceAlt: Int,
    val divider: Int,
    val textPrimary: Int,
    val textMuted: Int,
    val accentAmber: Int,
    val alertRed: Int,
    val goodGreen: Int
)

object ThemeTokens {
    const val MIN_TOUCH_DP = 64
    const val PRIMARY_TOUCH_DP = 88
    const val DIVIDER_DP = 1
    const val TNUM_FEATURE = "tnum"

    val NIGHT = ThemePalette(
        bg = 0xFF0B0C0E.toInt(),
        surface = 0xFF14161A.toInt(),
        surfaceAlt = 0xFF1C1F26.toInt(),
        divider = 0xFF252932.toInt(),
        textPrimary = 0xFFF4F5F7.toInt(),
        textMuted = 0xFF8B92A1.toInt(),
        accentAmber = 0xFFF59E0B.toInt(),
        alertRed = 0xFFEF4444.toInt(),
        goodGreen = 0xFF22C55E.toInt()
    )

    val DAY = ThemePalette(
        bg = 0xFFEFECE6.toInt(),
        surface = 0xFFFFFFFF.toInt(),
        surfaceAlt = 0xFFE4E0D8.toInt(),
        divider = 0xFFD6D3CB.toInt(),
        textPrimary = 0xFF111317.toInt(),
        textMuted = 0xFF5A606B.toInt(),
        accentAmber = 0xFFB45309.toInt(),
        alertRed = 0xFFDC2626.toInt(),
        goodGreen = 0xFF15803D.toInt()
    )

    val ECLIPSE = ThemePalette(
        bg = 0xFF050505.toInt(),
        surface = 0xFF050505.toInt(),
        surfaceAlt = 0xFF0A0602.toInt(),
        divider = 0xFF1F1205.toInt(),
        textPrimary = 0xFFD97706.toInt(),
        textMuted = 0xFF78350F.toInt(),
        accentAmber = 0xFFD97706.toInt(),
        alertRed = 0xFFB91C1C.toInt(),
        goodGreen = 0xFF92400E.toInt()
    )

    fun paletteFor(mode: ThemeMode): ThemePalette = when (mode) {
        ThemeMode.NIGHT -> NIGHT
        ThemeMode.DAY -> DAY
        ThemeMode.ECLIPSE -> ECLIPSE
    }
}
