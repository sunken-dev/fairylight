package fairylight.sunken.dev.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import fairylight.core.ble.ScanThrottle

/** Scans for Fairylight advertisements only; the UUID filter keeps scanning alive with the screen off. */
@SuppressLint("MissingPermission") // Only started after the setup guide confirmed the permissions.
class BleScanner(
    private val adapter: BluetoothAdapter,
    private val throttle: ScanThrottle,
    private val now: () -> Long,
    private val log: (String) -> Unit,
    private val onResult: (ScanResult) -> Unit,
) {
    @Volatile private var running = false
    private var stopped = false
    private var lowLatency = false
    private var startedAt = 0L

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = onResult(result)

        override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach(onResult)

        override fun onScanFailed(errorCode: Int) {
            log("scan failed: $errorCode")
            running = false
        }
    }

    /** Starts, switches mode, or restarts a long-running scan; respects Android's start limit. */
    @Synchronized
    fun ensure(wantLowLatency: Boolean) {
        if (stopped) return
        val due = running && (wantLowLatency != lowLatency || throttle.dueForRestart(startedAt))
        if (running && !due) return
        if (!throttle.mayStart()) return
        stopScan()
        val scanner = adapter.bluetoothLeScanner ?: return
        val settings = ScanSettings.Builder()
            .setScanMode(if (wantLowLatency) ScanSettings.SCAN_MODE_LOW_LATENCY else ScanSettings.SCAN_MODE_BALANCED)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build()
        val filters = listOf(ScanFilter.Builder().setServiceUuid(BleIds.SERVICE_PARCEL).build())
        try {
            scanner.startScan(filters, settings, callback)
            running = true
            lowLatency = wantLowLatency
            startedAt = now()
        } catch (e: SecurityException) {
            log("scan not permitted: ${e.message}")
        } catch (e: IllegalStateException) {
            log("scan not possible: ${e.message}")
        }
    }

    /** Final: a stopped scanner never scans again (a new one is created on restart). */
    @Synchronized
    fun stop() {
        stopped = true
        stopScan()
    }

    private fun stopScan() {
        if (!running) return
        running = false
        try {
            adapter.bluetoothLeScanner?.stopScan(callback)
        } catch (_: SecurityException) {
        } catch (_: IllegalStateException) {
        }
    }
}
