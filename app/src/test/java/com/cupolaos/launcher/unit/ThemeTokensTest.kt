package com.cupolaos.launcher.unit

import com.cupolaos.launcher.theme.ThemeMode
import com.cupolaos.launcher.theme.ThemeTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ThemeTokensTest {
    @Test
    fun nightPaletteMatchesSpecExactHex() {
        val p = ThemeTokens.paletteFor(ThemeMode.NIGHT)
        assertEquals(0xFF0B0C0E.toInt(), p.bg)
        assertEquals(0xFF14161A.toInt(), p.surface)
        assertEquals(0xFF252932.toInt(), p.divider)
        assertEquals(0xFFF4F5F7.toInt(), p.textPrimary)
        assertEquals(0xFF8B92A1.toInt(), p.textMuted)
        assertEquals(0xFFF59E0B.toInt(), p.accentAmber)
        assertEquals(0xFFEF4444.toInt(), p.alertRed)
        assertEquals(0xFF22C55E.toInt(), p.goodGreen)
    }

    @Test
    fun dayPaletteMatchesSpecExactHex() {
        val p = ThemeTokens.paletteFor(ThemeMode.DAY)
        assertEquals(0xFFEFECE6.toInt(), p.bg)
        assertEquals(0xFFFFFFFF.toInt(), p.surface)
        assertEquals(0xFFD6D3CB.toInt(), p.divider)
        assertEquals(0xFF111317.toInt(), p.textPrimary)
        assertEquals(0xFF5A606B.toInt(), p.textMuted)
        assertEquals(0xFFB45309.toInt(), p.accentAmber)
        assertEquals(0xFFDC2626.toInt(), p.alertRed)
        assertEquals(0xFF15803D.toInt(), p.goodGreen)
    }

    @Test
    fun eclipsePaletteMatchesSpecExactHex() {
        val p = ThemeTokens.paletteFor(ThemeMode.ECLIPSE)
        assertEquals(0xFF050505.toInt(), p.bg)
        assertEquals(0xFF050505.toInt(), p.surface)
        assertEquals(0xFF1F1205.toInt(), p.divider)
        assertEquals(0xFFD97706.toInt(), p.textPrimary)
        assertEquals(0xFF78350F.toInt(), p.textMuted)
    }

    @Test
    fun touchTargetsAndTabularDigitsMeetErgonomicStandards() {
        assertEquals(64, ThemeTokens.MIN_TOUCH_DP)
        assertEquals(88, ThemeTokens.PRIMARY_TOUCH_DP)
        assertEquals(1, ThemeTokens.DIVIDER_DP)
        assertEquals("tnum", ThemeTokens.TNUM_FEATURE)
        assertNotEquals(ThemeTokens.NIGHT.bg, ThemeTokens.DAY.bg)
        assertNotEquals(ThemeTokens.NIGHT.bg, ThemeTokens.ECLIPSE.bg)
    }
}
