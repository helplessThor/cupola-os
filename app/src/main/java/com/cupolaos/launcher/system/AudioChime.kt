package com.cupolaos.launcher.system

import android.media.AudioManager
import android.media.ToneGenerator

/**
 * Lightweight synthesized audio feedback using Android ToneGenerator (zero audio file bloat).
 */
object AudioChime {
    @Volatile
    private var lastOverspeedChimeMs = 0L

    fun playOverspeedChime() {
        val now = System.currentTimeMillis()
        if (now - lastOverspeedChimeMs < 4_000L) return
        lastOverspeedChimeMs = now
        playTone(ToneGenerator.TONE_PROP_BEEP, 120, 45)
    }

    fun playBootChime() {
        playTone(ToneGenerator.TONE_PROP_ACK, 180, 40)
    }

    private fun playTone(toneType: Int, durationMs: Int, volume: Int) {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, volume)
            tg.startTone(toneType, durationMs)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                try {
                    tg.release()
                } catch (_: Exception) {
                }
            }, (durationMs + 150).toLong())
        } catch (_: Exception) {
            // Audio hardware unavailable or busy
        }
    }
}
