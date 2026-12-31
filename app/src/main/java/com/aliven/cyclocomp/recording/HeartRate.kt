package com.aliven.cyclocomp.recording

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import com.aliven.cyclocomp.core.HeartRateMeasurement
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

data class HrDevice(val address: String, val name: String)

/** Live heart rate from any sensor or watch that sends the standard Bluetooth heart rate broadcast. */
@SuppressLint("MissingPermission") // every entry point checks hasPermission first
object HeartRate {
    private val SERVICE = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    private val MEASUREMENT = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    private val NOTIFY_CONFIG = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    private const val PREFS = "cyclocomp_hr"
    private const val STALE_MS = 6000L

    private val _bpm = MutableStateFlow<Int?>(null)
    val bpm: StateFlow<Int?> = _bpm

    @Volatile private var lastMs = 0L
    private var gatt: BluetoothGatt? = null
    private var scan: ScanCallback? = null

    /** The latest value, or null if the sensor has gone quiet. */
    fun current(): Int? = _bpm.value.takeIf { System.currentTimeMillis() - lastMs < STALE_MS }

    val permissions: Array<String> =
        if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION) // Android 11 and older scan under location
        }

    fun hasPermission(context: Context) =
        permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun savedDevice(context: Context): HrDevice? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val address = p.getString("address", null) ?: return null
        return HrDevice(address, p.getString("name", null) ?: address)
    }

    fun save(context: Context, device: HrDevice?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("address", device?.address).putString("name", device?.name).apply()
    }

    private fun adapter(context: Context) =
        context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }

    /** Returns false if scanning is not possible (Bluetooth off or no permission). */
    fun startScan(context: Context, onFound: (HrDevice) -> Unit): Boolean {
        stopScan(context)
        if (!hasPermission(context)) return false
        val scanner = adapter(context)?.bluetoothLeScanner ?: return false
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: result.device.name ?: result.device.address
                onFound(HrDevice(result.device.address, name))
            }
        }
        scan = callback
        scanner.startScan(
            listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()),
            ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
            callback,
        )
        return true
    }

    fun stopScan(context: Context) {
        val callback = scan ?: return
        scan = null
        if (hasPermission(context)) adapter(context)?.bluetoothLeScanner?.stopScan(callback)
    }

    /** Connects to the saved sensor and keeps reconnecting until [disconnect]. */
    fun connect(context: Context) {
        if (gatt != null || !hasPermission(context)) return
        val saved = savedDevice(context) ?: return
        val device = adapter(context)?.getRemoteDevice(saved.address) ?: return
        gatt = device.connectGatt(context.applicationContext, false, callback)
    }

    fun disconnect() {
        val g = gatt ?: return
        gatt = null
        try {
            g.disconnect()
            g.close()
        } catch (e: SecurityException) {
            // The permission was taken away; nothing left to release.
        }
        _bpm.value = null
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                _bpm.value = null
                if (g === gatt) g.connect() // waits for the sensor to come back
            }
        }

        @Suppress("DEPRECATION") // the replacement needs Android 13
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val c = g.getService(SERVICE)?.getCharacteristic(MEASUREMENT) ?: return
            g.setCharacteristicNotification(c, true)
            val d = c.getDescriptor(NOTIFY_CONFIG) ?: return
            d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            g.writeDescriptor(d)
        }

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            val value = HeartRateMeasurement.parse(c.value ?: return) ?: return
            lastMs = System.currentTimeMillis()
            _bpm.value = value
        }
    }
}
