package fairylight.sunken.dev.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertisingSet
import android.bluetooth.le.AdvertisingSetCallback
import android.bluetooth.le.AdvertisingSetParameters

/**
 * Up to two legacy advertising sets: "presence" (connectable, always) and "alert" (only while
 * alerts are relayed). The advertisement holds the service UUID so scans can filter with the
 * screen off; the 13-byte payload travels in the scan response.
 */
@SuppressLint("MissingPermission") // Only started after the setup guide confirmed the permissions.
class BleAdvertiser(private val adapter: BluetoothAdapter, private val log: (String) -> Unit, private val onFailure: () -> Unit) {
    private var presence: AdvertisingSet? = null
    private var presenceCallback: AdvertisingSetCallback? = null
    private var presenceLowLatency = false
    private var alert: AdvertisingSet? = null
    private var alertCallback: AdvertisingSetCallback? = null

    /** False once the controller refused a second set; alerts then alternate in the presence set. */
    var secondSetAvailable = true
        private set

    val canAdvertise: Boolean get() = adapter.bluetoothLeAdvertiser != null

    fun secondAdvertisingSetAvailable(): Boolean = secondSetAvailable

    fun showPresence(payload: ByteArray, lowLatency: Boolean) {
        val current = presence
        if (current != null && lowLatency == presenceLowLatency) {
            current.setScanResponseData(scanResponse(payload))
            return
        }
        stopPresence()
        presenceLowLatency = lowLatency
        presenceCallback = start(payload, connectable = true, lowLatency = lowLatency) { presence = it }
    }

    /** Shows [payload] in the alert set, or stops it when null. Returns false when no second set exists. */
    fun showAlert(payload: ByteArray?): Boolean {
        if (payload == null) {
            stopAlert()
            return true
        }
        if (!secondSetAvailable) return false
        val current = alert
        if (current != null) {
            current.setScanResponseData(scanResponse(payload))
        } else if (alertCallback == null) {
            alertCallback = start(payload, connectable = false, lowLatency = true, onTooMany = {
                secondSetAvailable = false
                alertCallback = null
            }) { alert = it }
        }
        return true
    }

    fun stop() {
        stopPresence()
        stopAlert()
    }

    private fun stopPresence() {
        presenceCallback?.let(::stopSet)
        presenceCallback = null
        presence = null
    }

    private fun stopAlert() {
        alertCallback?.let(::stopSet)
        alertCallback = null
        alert = null
    }

    private fun stopSet(callback: AdvertisingSetCallback) {
        try {
            adapter.bluetoothLeAdvertiser?.stopAdvertisingSet(callback)
        } catch (_: SecurityException) {
        } catch (_: IllegalStateException) {
        }
    }

    private fun start(
        payload: ByteArray,
        connectable: Boolean,
        lowLatency: Boolean,
        onTooMany: () -> Unit = {},
        onStarted: (AdvertisingSet) -> Unit,
    ): AdvertisingSetCallback? {
        val advertiser = adapter.bluetoothLeAdvertiser ?: return null
        val parameters = AdvertisingSetParameters.Builder()
            .setLegacyMode(true)
            .setConnectable(connectable)
            .setScannable(true)
            .setInterval(if (lowLatency) AdvertisingSetParameters.INTERVAL_LOW else AdvertisingSetParameters.INTERVAL_MEDIUM)
            .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH)
            .build()
        val data = AdvertiseData.Builder()
            .addServiceUuid(BleIds.SERVICE_PARCEL)
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .build()
        val callback = object : AdvertisingSetCallback() {
            override fun onAdvertisingSetStarted(set: AdvertisingSet?, txPower: Int, status: Int) {
                if (status == ADVERTISE_SUCCESS && set != null) {
                    onStarted(set)
                } else {
                    log("advertising set failed: status=$status connectable=$connectable")
                    onFailure()
                    if (status == ADVERTISE_FAILED_TOO_MANY_ADVERTISERS) onTooMany()
                }
            }
        }
        return try {
            advertiser.startAdvertisingSet(parameters, data, scanResponse(payload), null, null, callback)
            callback
        } catch (e: SecurityException) {
            log("advertising not permitted: ${e.message}")
            onFailure()
            null
        } catch (e: IllegalArgumentException) {
            log("advertising rejected: ${e.message}")
            onFailure()
            null
        }
    }

    private fun scanResponse(payload: ByteArray) = AdvertiseData.Builder()
        .addServiceData(BleIds.SERVICE_PARCEL, payload)
        .setIncludeDeviceName(false)
        .setIncludeTxPowerLevel(false)
        .build()
}
