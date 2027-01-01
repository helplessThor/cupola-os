package com.cupolaos.launcher.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.view.KeyEvent
import com.cupolaos.launcher.system.AppScanner

data class MediaSnapshot(
    val title: String? = null,
    val artist: String? = null,
    val sourceLabel: String? = null,
    val isPlaying: Boolean = false,
    val albumArt: Bitmap? = null,
    val hasActiveSession: Boolean = false
)

/**
 * Unified universal media controller via MediaSessionManager + NotificationListenerService,
 * with zero-crash fallback to AudioManager.dispatchMediaKeyEvent when OEM blocks notification access.
 */
class MediaControllerBridge(
    private val context: Context,
    private val onStateChanged: (MediaSnapshot) -> Unit
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val sessionManager = appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    private val listenerComponent = ComponentName(appContext, MediaAccessService::class.java)

    private var activeController: MediaController? = null
    private var currentArt: Bitmap? = null
    private var started = false

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        bindPrimaryController(controllers)
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            emitCurrentState()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            emitCurrentState()
        }

        override fun onSessionDestroyed() {
            activeController = null
            emitCurrentState()
        }
    }

    fun start() {
        if (started) return
        started = true
        activeInstance = this
        attachSessions()
    }

    fun stop() {
        if (!started) return
        started = false
        if (activeInstance === this) activeInstance = null
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
        }
        unbindController()
    }

    fun refresh() {
        if (started) attachSessions()
    }

    fun playPause() {
        val ctrl = activeController
        val isCurrentlyPlaying = ctrl?.playbackState?.state == PlaybackState.STATE_PLAYING
        if (!isCurrentlyPlaying) {
            ensureMusicUnmutedIfNormal()
        }
        if (ctrl != null) {
            try {
                if (isCurrentlyPlaying) {
                    ctrl.transportControls.pause()
                } else {
                    ctrl.transportControls.play()
                }
                return
            } catch (_: Exception) {
            }
        }
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    }

    private fun ensureMusicUnmutedIfNormal() {
        val am = audioManager ?: return
        try {
            if (am.mode != AudioManager.MODE_NORMAL) return
            if (am.isStreamMute(AudioManager.STREAM_MUSIC)) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
            }
        } catch (_: Exception) {
        }
    }

    fun next() {
        val ctrl = activeController
        if (ctrl != null) {
            try {
                ctrl.transportControls.skipToNext()
                return
            } catch (_: Exception) {
            }
        }
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
    }

    fun previous() {
        val ctrl = activeController
        if (ctrl != null) {
            try {
                ctrl.transportControls.skipToPrevious()
                return
            } catch (_: Exception) {
            }
        }
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    }

    fun releaseBitmaps() {
        currentArt?.let {
            if (!it.isRecycled) it.recycle()
        }
        currentArt = null
    }

    private fun attachSessions() {
        val sm = sessionManager ?: run {
            onStateChanged(MediaSnapshot())
            return
        }
        try {
            sm.removeOnActiveSessionsChangedListener(sessionsChangedListener)
            sm.addOnActiveSessionsChangedListener(sessionsChangedListener, listenerComponent)
            bindPrimaryController(sm.getActiveSessions(listenerComponent))
        } catch (_: SecurityException) {
            // Notification access not granted or OEM blocked; KeyEvent fallback still works
            unbindController()
            onStateChanged(MediaSnapshot())
        } catch (_: Exception) {
            unbindController()
            onStateChanged(MediaSnapshot())
        }
    }

    private fun bindPrimaryController(controllers: List<MediaController>?) {
        unbindController()
        if (controllers.isNullOrEmpty()) {
            onStateChanged(MediaSnapshot())
            return
        }
        val preferred = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.first()
        activeController = preferred
        try {
            preferred.registerCallback(controllerCallback)
        } catch (_: Exception) {
        }
        emitCurrentState()
    }

    private fun unbindController() {
        try {
            activeController?.unregisterCallback(controllerCallback)
        } catch (_: Exception) {
        }
        activeController = null
    }

    private fun emitCurrentState() {
        val ctrl = activeController
        if (ctrl == null) {
            onStateChanged(MediaSnapshot())
            return
        }
        val meta = try {
            ctrl.metadata
        } catch (_: Exception) {
            null
        }
        val pb = try {
            ctrl.playbackState
        } catch (_: Exception) {
            null
        }

        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
        val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.takeIf { it.isNotBlank() }
        val rawArt = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val scaledArt = downsampleBitmap(rawArt, MAX_ART_PX)
        if (scaledArt !== currentArt) {
            releaseBitmaps()
            currentArt = scaledArt
        }

        val src = AppScanner.loadAppLabel(appContext, ctrl.packageName)?.uppercase()
        val playing = pb?.state == PlaybackState.STATE_PLAYING

        onStateChanged(
            MediaSnapshot(
                title = title,
                artist = artist,
                sourceLabel = src,
                isPlaying = playing,
                albumArt = currentArt,
                hasActiveSession = title != null || playing
            )
        )
    }

    private fun downsampleBitmap(src: Bitmap?, maxDim: Int): Bitmap? {
        if (src == null || src.isRecycled) return null
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) return null
        if (w <= maxDim && h <= maxDim) return src.copy(Bitmap.Config.RGB_565, false)
        val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
        val nw = (w * scale).toInt().coerceAtLeast(1)
        val nh = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, nw, nh, true)
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val am = audioManager ?: return
        val eventTime = SystemClock.uptimeMillis()
        try {
            am.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val MAX_ART_PX = 160

        @Volatile
        private var activeInstance: MediaControllerBridge? = null

        fun notifyListenerConnected() {
            activeInstance?.refresh()
        }
    }
}
