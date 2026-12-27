package com.cupolaos.launcher.media

import android.service.notification.NotificationListenerService

/**
 * Minimal NotificationListenerService required by Android MediaSessionManager
 * to inspect active media sessions across Spotify, YouTube Music, Radio, etc.
 */
class MediaAccessService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        MediaControllerBridge.notifyListenerConnected()
    }
}
