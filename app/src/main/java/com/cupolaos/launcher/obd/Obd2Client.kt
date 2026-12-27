package com.cupolaos.launcher.obd

import android.Manifest
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

data class Obd2Snapshot(
    val connected: Boolean = false,
    val voltageV: Float? = null,
    val coolantTempC: Int? = null,
    val rpm: Int? = null,
    val dtcs: List<String> = emptyList()
)

/**
 * Optional raw Bluetooth SPP ELM327 OBD-II client.
 * Zero RAM / thread footprint until explicitly started when enabled in Settings.
 */
class Obd2Client(
    private val context: Context,
    private val onUpdate: (Obd2Snapshot) -> Unit
) {
    private var executor: ScheduledExecutorService? = null
    private var socket: BluetoothSocket? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null
    @Volatile
    private var running = false
    private var lastSnapshot = Obd2Snapshot()

    fun start(macAddress: String) {
        if (running || macAddress.isBlank()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            onUpdate(Obd2Snapshot(connected = false))
            return
        }
        running = true
        val exec = Executors.newSingleThreadScheduledExecutor()
        executor = exec
        exec.scheduleWithFixedDelay(
            { pollCycle(macAddress) },
            0L,
            2_000L,
            TimeUnit.MILLISECONDS
        )
    }

    fun stop() {
        running = false
        closeSocket()
        executor?.shutdownNow()
        executor = null
    }

    fun readDtcsAsync(macAddress: String, callback: (List<String>) -> Unit) {
        val exec = Executors.newSingleThreadExecutor()
        exec.execute {
            val result = try {
                if (socket == null || socket?.isConnected != true) {
                    connectInternal(macAddress)
                }
                val raw = sendCommand("03")
                Obd2Parser.parseDtcs(raw)
            } catch (_: Exception) {
                emptyList()
            }
            lastSnapshot = lastSnapshot.copy(dtcs = result)
            onUpdate(lastSnapshot)
            callback(result)
            exec.shutdown()
        }
    }

    fun clearDtcsAsync(macAddress: String, callback: (Boolean) -> Unit) {
        val exec = Executors.newSingleThreadExecutor()
        exec.execute {
            val ok = try {
                if (socket == null || socket?.isConnected != true) {
                    connectInternal(macAddress)
                }
                val raw = sendCommand("04")
                Obd2Parser.isClearSuccess(raw)
            } catch (_: Exception) {
                false
            }
            if (ok) {
                lastSnapshot = lastSnapshot.copy(dtcs = emptyList())
                onUpdate(lastSnapshot)
            }
            callback(ok)
            exec.shutdown()
        }
    }

    private fun pollCycle(macAddress: String) {
        if (!running) return
        try {
            if (socket == null || socket?.isConnected != true) {
                if (!connectInternal(macAddress)) {
                    onUpdate(Obd2Snapshot(connected = false))
                    return
                }
            }
            val v = Obd2Parser.parseVoltage(sendCommand("ATRV"))
            val temp = Obd2Parser.parseCoolantTempC(sendCommand("0105"))
            val rpm = Obd2Parser.parseRpm(sendCommand("010C"))
            lastSnapshot = lastSnapshot.copy(
                connected = true,
                voltageV = v ?: lastSnapshot.voltageV,
                coolantTempC = temp ?: lastSnapshot.coolantTempC,
                rpm = rpm ?: lastSnapshot.rpm
            )
            onUpdate(lastSnapshot)
        } catch (_: Exception) {
            closeSocket()
            onUpdate(Obd2Snapshot(connected = false))
        }
    }

    private fun connectInternal(macAddress: String): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return false
        val adapter = bm.adapter ?: return false
        if (!adapter.isEnabled) return false
        val device = try {
            adapter.getRemoteDevice(macAddress)
        } catch (_: Exception) {
            return false
        }
        val sock = try {
            device.createRfcommSocketToServiceRecord(SPP_UUID)
        } catch (_: SecurityException) {
            return false
        }
        sock.connect()
        socket = sock
        input = sock.inputStream
        output = sock.outputStream
        sendCommand("ATZ")
        sendCommand("ATE0")
        sendCommand("ATL0")
        sendCommand("ATS0")
        sendCommand("ATSP0")
        return true
    }

    private fun sendCommand(cmd: String): String {
        val out = output ?: return ""
        val inp = input ?: return ""
        out.write((cmd + "\r").toByteArray(Charsets.US_ASCII))
        out.flush()
        val sb = StringBuilder()
        val buf = ByteArray(128)
        val deadline = System.currentTimeMillis() + 1_200L
        while (System.currentTimeMillis() < deadline) {
            if (inp.available() > 0) {
                val n = inp.read(buf)
                if (n <= 0) break
                val chunk = String(buf, 0, n, Charsets.US_ASCII)
                sb.append(chunk)
                if (chunk.contains('>')) break
            } else {
                Thread.sleep(25L)
            }
        }
        return sb.toString()
    }

    private fun closeSocket() {
        try {
            socket?.close()
        } catch (_: Exception) {
        }
        socket = null
        input = null
        output = null
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
