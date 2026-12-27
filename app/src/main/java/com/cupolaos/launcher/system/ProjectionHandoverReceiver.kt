package com.cupolaos.launcher.system

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.cupolaos.launcher.data.PrefsStore

/**
 * Optional wireless CarPlay / Android Auto handover: launches the user's selected projection
 * receiver (ZLink/TLink/CarLink/AutoKit/OpenHeadUnit) when the chosen paired phone connects via BT ACL.
 */
class ProjectionHandoverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        val prefs = PrefsStore(context)
        if (!prefs.projectionAutoLaunchEnabled) return
        val targetPkg = prefs.projectionPackage ?: return
        val targetMac = prefs.projectionPhoneMac ?: return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

        val mac = try {
            device?.address
        } catch (_: SecurityException) {
            null
        } ?: return

        if (mac.equals(targetMac, ignoreCase = true)) {
            AppScanner.launchPackage(context, targetPkg)
        }
    }
}
