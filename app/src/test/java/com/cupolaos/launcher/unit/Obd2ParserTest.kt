package com.cupolaos.launcher.unit

import com.cupolaos.launcher.obd.Obd2Parser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Obd2ParserTest {
    @Test
    fun parsesVoltageFromCleanAndNoisyFrames() {
        assertEquals(14.1f, Obd2Parser.parseVoltage("ATRV\r14.1V\r>")!!, 0.01f)
        assertEquals(12.6f, Obd2Parser.parseVoltage("12.6 V")!!, 0.01f)
        assertNull(Obd2Parser.parseVoltage("NO DATA"))
        assertNull(Obd2Parser.parseVoltage("?"))
        assertNull(Obd2Parser.parseVoltage("99.9V"))
    }

    @Test
    fun parsesCoolantTempAndRpm() {
        // 0x7B = 123 -> 123 - 40 = 83 C
        assertEquals(83, Obd2Parser.parseCoolantTempC("0105\r41 05 7B \r>"))
        assertEquals(90, Obd2Parser.parseCoolantTempC("410582"))
        assertNull(Obd2Parser.parseCoolantTempC("SEARCHING...\rNO DATA"))

        // 0x0B 0xB8 = 3000 -> 3000 / 4 = 750 RPM
        assertEquals(750, Obd2Parser.parseRpm("41 0C 0B B8\r>"))
        assertEquals(2500, Obd2Parser.parseRpm("7E8 04 41 0C 27 10"))
        assertNull(Obd2Parser.parseRpm("41 0C ZZ"))
    }

    @Test
    fun parsesMode03DtcsAcrossAllPrefixesAndSkipsPadding() {
        // 0133 -> P0133, 4120 -> C0120, 8105 -> B0105, C100 -> U0100, 0000 -> skipped
        val dtcs = Obd2Parser.parseDtcs("43 01 33 41 20\r43 81 05 C1 00 00 00\r>")
        assertEquals(listOf("P0133", "C0120", "B0105", "U0100"), dtcs)
        assertTrue(Obd2Parser.parseDtcs("43 00 00 00 00").isEmpty())
        assertTrue(Obd2Parser.parseDtcs("NO DATA").isEmpty())
    }

    @Test
    fun validatesClearDtcResponse() {
        assertTrue(Obd2Parser.isClearSuccess("44\r>"))
        assertTrue(Obd2Parser.isClearSuccess("OK\r>"))
        assertFalse(Obd2Parser.isClearSuccess("NO DATA"))
        assertFalse(Obd2Parser.isClearSuccess("ERROR"))
    }
}
