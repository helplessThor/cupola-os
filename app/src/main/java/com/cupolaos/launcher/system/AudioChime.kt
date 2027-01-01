package com.cupolaos.launcher.system

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator

/**
 * Lightweight synthesized audio feedback using Android ToneGenerator (zero audio file bloat).
 * Guards against interfering with active Bluetooth/phone calls (MODE_IN_CALL / MODE_RINGTONE)
 * and uses STREAM_MUSIC to avoid triggering OEM head-unit Navi/Notification audio-ducking bugs.
 */
object AudioChime {
    @Volatile
    private var lastOverspeedChimeMs = 0L

    fun playOverspeedChime(context: Context? = null) {
        if (!isAudioModeSafe(context)) return
        val now = System.currentTimeMillis()
        if (now - lastOverspeedChimeMs < 4_000L) return
        lastOverspeedChimeMs = now
        playTone(ToneGenerator.TONE_PROP_BEEP, 120, 45)
    }

    fun playBootChime(context: Context? = null) {
        if (!isAudioModeSafe(context)) return
        playTone(ToneGenerator.TONE_PROP_ACK, 180, 40)
    }

    private fun isAudioModeSafe(context: Context?): Boolean {
        val am = context?.applicationContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return true
        return try {
            am.mode == AudioManager.MODE_NORMAL
        } catch (_: Exception) {
            true
        }
    }

    private fun playTone(toneType: Int, durationMs: Int, volume: Int) {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_MUSIC, volume)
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
