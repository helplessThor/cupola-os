package com.cupolaos.launcher.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppScannerTest {

    @Test
    fun parseComponentKey_handlesFullComponentShortClassLegacyPackageAndInvalid() {
        assertEquals(
            "com.tw.bt" to "com.tw.bt.BtMusicActivity",
            AppScanner.parseComponentKey("com.tw.bt/com.tw.bt.BtMusicActivity")
        )
        assertEquals(
            "com.tw.bt" to "com.tw.bt.BtMusicActivity",
            AppScanner.parseComponentKey("com.tw.bt/.BtMusicActivity")
        )
        assertEquals(
            "com.spotify.music" to null,
            AppScanner.parseComponentKey("com.spotify.music")
        )
        assertEquals(
            "com.tw.bt" to null,
            AppScanner.parseComponentKey("com.tw.bt/")
        )
        assertNull(AppScanner.parseComponentKey(null))
        assertNull(AppScanner.parseComponentKey("   "))
        assertNull(AppScanner.parseComponentKey("/OnlyClass"))
    }
}
