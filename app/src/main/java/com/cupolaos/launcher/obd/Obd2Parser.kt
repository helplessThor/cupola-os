package com.cupolaos.launcher.obd

/**
 * Pure ELM327 OBD-II ASCII frame parser for ATRV, 0105, 010C, 03, and 04.
 * Tolerates echoes, whitespace, prompts ('>'), SEARCHING..., and malformed/partial frames.
 */
object Obd2Parser {
    private val VOLTAGE_REGEX = Regex("""(\d{1,2}(?:\.\d{1,2})?)\s*[Vv]""")
    private val HEX_CLEAN_REGEX = Regex("""[^0-9A-Fa-f]""")

    fun parseVoltage(raw: String): Float? {
        if (raw.isBlank()) return null
        val match = VOLTAGE_REGEX.find(raw) ?: return null
        val v = match.groupValues[1].toFloatOrNull() ?: return null
        return if (v in 5.0f..20.0f) v else null
    }

    fun parseCoolantTempC(raw: String): Int? {
        val bytes = extractPidPayload(raw, "4105", expectedDataBytes = 1) ?: return null
        val tempC = bytes[0] - 40
        return if (tempC in -40..215) tempC else null
    }

    fun parseRpm(raw: String): Int? {
        val bytes = extractPidPayload(raw, "410C", expectedDataBytes = 2) ?: return null
        val rpm = ((bytes[0] * 256) + bytes[1]) / 4
        return if (rpm in 0..16383) rpm else null
    }

    /**
     * Parses Mode 03 DTC response (e.g., "43 01 33 00 00" -> ["P0133"]).
     */
    fun parseDtcs(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val upper = raw.uppercase()
        if (upper.contains("NO DATA") || upper.contains("ERROR") || upper.contains("UNABLE")) {
            return emptyList()
        }

        val dtcs = LinkedHashSet<String>()
        val lines = upper.split('\r', '\n')
        for (line in lines) {
            val cleaned = HEX_CLEAN_REGEX.replace(line, "")
            val idx = cleaned.indexOf("43")
            if (idx < 0 || idx + 6 > cleaned.length) continue
            val payload = cleaned.substring(idx + 2)
            var i = 0
            while (i + 4 <= payload.length) {
                val chunk = payload.substring(i, i + 4)
                i += 4
                if (chunk == "0000") continue
                val firstNibble = chunk[0].digitToIntOrNull(16) ?: continue
                val prefix = when ((firstNibble shr 2) and 0x3) {
                    0 -> 'P'
                    1 -> 'C'
                    2 -> 'B'
                    else -> 'U'
                }
                val d1 = firstNibble and 0x3
                val rest = chunk.substring(1)
                if (rest.all { it.digitToIntOrNull(16) != null }) {
                    dtcs.add("$prefix$d1$rest")
                }
            }
        }
        return dtcs.toList()
    }

    fun isClearSuccess(raw: String): Boolean {
        val upper = raw.uppercase()
        if (upper.contains("ERROR") || upper.contains("NO DATA") || upper.contains("?")) return false
        val cleaned = HEX_CLEAN_REGEX.replace(upper, "")
        return cleaned.contains("44") || upper.contains("OK")
    }

    private fun extractPidPayload(raw: String, headerHex: String, expectedDataBytes: Int): IntArray? {
        if (raw.isBlank()) return null
        val upper = raw.uppercase()
        if (upper.contains("NO DATA") || upper.contains("ERROR") || upper.contains("UNABLE")) {
            return null
        }
        val lines = upper.split('\r', '\n')
        for (line in lines) {
            val cleaned = HEX_CLEAN_REGEX.replace(line, "")
            val idx = cleaned.indexOf(headerHex)
            val neededLen = idx + headerHex.length + expectedDataBytes * 2
            if (idx >= 0 && neededLen <= cleaned.length) {
                val out = IntArray(expectedDataBytes)
                var ok = true
                for (b in 0 until expectedDataBytes) {
                    val start = idx + headerHex.length + b * 2
                    val v = cleaned.substring(start, start + 2).toIntOrNull(16)
                    if (v == null) {
                        ok = false
                        break
                    }
                    out[b] = v
                }
                if (ok) return out
            }
        }
        return null
    }
}
