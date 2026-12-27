package com.cupolaos.launcher.telemetry

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.cupolaos.launcher.R
import com.cupolaos.launcher.data.FuelRepository
import com.cupolaos.launcher.data.PrefsStore
import com.cupolaos.launcher.data.TripRepository
import com.cupolaos.launcher.ui.HomeActivity

/**
 * Optional lightweight foreground trip-distance service (zero wake-locks).
 * Only started if user explicitly enables background trip logging in Settings.
 */
class TripTrackingService : Service() {
    private var engine: TelemetryEngine? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val prefs = PrefsStore(this)
        val fuelRepo = FuelRepository(this, prefs)
        val tripRepo = TripRepository(this, prefs)
        engine = TelemetryEngine(
            context = this,
            prefs = prefs,
            onTelemetry = { update ->
                if (update.deltaDistanceKm > 0.0) {
                    fuelRepo.addDrivenDistanceKm(update.deltaDistanceKm)
                }
            },
            onTripCompleted = { trip, pin ->
                if (trip != null) tripRepo.saveTrip(trip)
                if (pin != null) tripRepo.saveParkedPin(pin)
            }
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notif = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        engine?.start()
        return START_STICKY
    }

    override fun onDestroy() {
        engine?.forceCloseTrip()
        engine?.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val ch = NotificationChannel(CHANNEL_ID, "Cupola Trip Logger", NotificationManager.IMPORTANCE_LOW)
        ch.setShowBadge(false)
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, HomeActivity::class.java)
        val pi = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_cupola_mark)
            .setContentTitle("Cupola OS Trip Logger")
            .setContentText("Recording GPS trip distance")
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "cupola_trip"
        private const val NOTIF_ID = 1001
    }
}
