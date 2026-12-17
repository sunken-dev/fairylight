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
 * screen off; the 13-byte payload travels in the scan response. Presence repeats once a second
 * (peers are forgotten only after 30 s); while this phone's own call is open, and for alerts, it
 * repeats every 100 ms so the call spreads and can be found quickly.
 */
@SuppressLint("MissingPermission") // Only started after the setup guide confirmed the permissions.
class BleAdvertiser(
    private val adapter: BluetoothAdapter,
    private val now: () -> Long,
    private val log: (String) -> Unit,
    private val onFailure: () -> Unit,
) {
    private var presenceRetryAt = 0L
    private var presenceStartedAt = 0L
    private var stopped = false
    private var presence: AdvertisingSet? = null
    private var presenceCallback: AdvertisingSetCallback? = null
    private var presenceLowLatency = false
    private var alert: AdvertisingSet? = null
    private var alertCallback: AdvertisingSetCallback? = null

    /** What each running set shows, so an unchanged payload is not handed to the controller again. */
    private var presenceShown: ByteArray? = null
    private var alertShown: ByteArray? = null

    /** False when the controller cannot run a second set; alerts then alternate in the presence set. */
    @Volatile
    var secondSetAvailable = adapter.isMultipleAdvertisementSupported
        private set

    val canAdvertise: Boolean get() = adapter.bluetoothLeAdvertiser != null

    fun secondAdvertisingSetAvailable(): Boolean = secondSetAvailable

    private companion object {
        const val RETRY_AFTER_FAILURE_MILLIS = 30_000L
        const val START_TIMEOUT_MILLIS = 10_000L
    }

    @Synchronized
    fun showPresence(payload: ByteArray, lowLatency: Boolean) {
        if (stopped) return
        val current = presence
        if (current != null && lowLatency == presenceLowLatency) {
            if (!payload.contentEquals(presenceShown) && guarded { current.setScanResponseData(scanResponse(payload)) }) presenceShown = payload
            return
        }
        if (presenceCallback != null && current == null) {
            if (now() - presenceStartedAt < START_TIMEOUT_MILLIS) return // still starting
            log("advertising set start timed out")
        }
        if (now() < presenceRetryAt) return
        stopPresence()
        presenceLowLatency = lowLatency
        presenceStartedAt = now()
        presenceCallback = start(payload, connectable = true, lowLatency = lowLatency, onFailed = {
            synchronized(this) {
                presenceCallback = null
                presenceRetryAt = now() + RETRY_AFTER_FAILURE_MILLIS
            }
        }, onDataRejected = { synchronized(this) { presenceShown = null } }) {
            synchronized(this) {
                presence = it
                presenceShown = payload
            }
        }
    }

    /** Shows [payload] in the alert set, or stops it when null. Returns false when no second set exists. */
    @Synchronized
    fun showAlert(payload: ByteArray?): Boolean {
        if (stopped) return true
        if (payload == null) {
            stopAlert()
            return true
        }
        if (!secondSetAvailable) return false
        val current = alert
        if (current != null) {
            if (!payload.contentEquals(alertShown) && guarded { current.setScanResponseData(scanResponse(payload)) }) alertShown = payload
        } else if (alertCallback == null) {
            // Any failure of the second set means alerts alternate in the presence set instead.
            alertCallback = start(payload, connectable = false, lowLatency = true, onFailed = {
                synchronized(this) {
                    secondSetAvailable = false
                    alertCallback = null
                }
            }, onDataRejected = { synchronized(this) { alertShown = null } }) {
                synchronized(this) {
                    alert = it
                    alertShown = payload
                }
            }
            if (alertCallback == null) secondSetAvailable = false
        }
        return secondSetAvailable
    }

    /** Final: a stopped advertiser never starts a set again (a new one is created on restart). */
    @Synchronized
    fun stop() {
        stopped = true
        stopPresence()
        stopAlert()
    }

    private fun stopPresence() {
        presenceCallback?.let(::stopSet)
        presenceCallback = null
        presence = null
        presenceShown = null
    }

    private fun stopAlert() {
        alertCallback?.let(::stopSet)
        alertCallback = null
        alert = null
        alertShown = null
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
        onFailed: () -> Unit,
        onDataRejected: () -> Unit,
        onStarted: (AdvertisingSet) -> Unit,
    ): AdvertisingSetCallback? {
        val advertiser = adapter.bluetoothLeAdvertiser ?: return null
        val parameters = AdvertisingSetParameters.Builder()
            .setLegacyMode(true)
            .setConnectable(connectable)
            .setScannable(true)
            .setInterval(if (lowLatency) AdvertisingSetParameters.INTERVAL_LOW else AdvertisingSetParameters.INTERVAL_HIGH)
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
                    onFailed()
                }
            }

            override fun onScanResponseDataSet(set: AdvertisingSet?, status: Int) {
                if (status != ADVERTISE_SUCCESS) onDataRejected()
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
        } catch (e: IllegalStateException) {
            log("advertising not possible now: ${e.message}")
            onFailure()
            null
        }
    }

    /** False when the call was refused. */
    private inline fun guarded(block: () -> Unit): Boolean =
        try {
            block()
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalStateException) {
            false
        }

    private fun scanResponse(payload: ByteArray) = AdvertiseData.Builder()
        .addServiceData(BleIds.SERVICE_PARCEL, payload)
        .setIncludeDeviceName(false)
        .setIncludeTxPowerLevel(false)
        .build()
}
