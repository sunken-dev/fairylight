package fairylight.sunken.dev.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import fairylight.core.ble.Framing
import fairylight.core.ble.MeshTiming
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Answers sync requests from nearby phones: the request arrives as framed writes, the answer
 * goes back as framed notifications, one at a time. Every connection is bounded in size and time.
 */
@SuppressLint("MissingPermission") // Only started after the setup guide confirmed the permissions.
class GattSyncServer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val answer: (ByteArray) -> ByteArray,
    private val log: (String) -> Unit,
) {
    private var server: BluetoothGattServer? = null
    private var dataCharacteristic: BluetoothGattCharacteristic? = null
    private val mtus = ConcurrentHashMap<String, Int>()
    private val requests = ConcurrentHashMap<String, Framing.Reassembler>()
    private val sent = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    fun start() {
        if (server != null) return
        val manager = context.getSystemService(BluetoothManager::class.java) ?: return
        val opened = try {
            manager.openGattServer(context, callback)
        } catch (e: SecurityException) {
            log("gatt server not permitted: ${e.message}")
            null
        } ?: return
        val service = BluetoothGattService(BleIds.SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        service.addCharacteristic(
            BluetoothGattCharacteristic(
                BleIds.SYNC_REQUEST,
                BluetoothGattCharacteristic.PROPERTY_WRITE,
                BluetoothGattCharacteristic.PERMISSION_WRITE,
            ),
        )
        val data = BluetoothGattCharacteristic(BleIds.SYNC_DATA, BluetoothGattCharacteristic.PROPERTY_NOTIFY, 0)
        data.addDescriptor(
            BluetoothGattDescriptor(BleIds.CLIENT_CONFIG, BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE),
        )
        service.addCharacteristic(data)
        opened.addService(service)
        dataCharacteristic = data
        server = opened
    }

    fun stop() {
        try {
            server?.close()
        } catch (_: SecurityException) {
        }
        server = null
        requests.clear()
        mtus.clear()
    }

    private val callback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                requests.remove(device.address)
                mtus.remove(device.address)
                sent.remove(device.address)?.complete(false)
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            mtus[device.address] = mtu
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice, requestId: Int, descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?,
        ) {
            if (responseNeeded) respond(device, requestId, BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?,
        ) {
            val ok = characteristic.uuid == BleIds.SYNC_REQUEST && !preparedWrite && offset == 0
            if (responseNeeded) respond(device, requestId, if (ok && value != null) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE)
            if (!ok || value == null) return
            val reassembler = requests.getOrPut(device.address) { Framing.Reassembler(MAX_REQUEST_BYTES) }
            val request = reassembler.add(value) ?: return
            scope.launch { reply(device, request) }
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            sent.remove(device.address)?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }
    }

    private suspend fun reply(device: BluetoothDevice, request: ByteArray) {
        val characteristic = dataCharacteristic ?: return
        val chunk = (mtus[device.address] ?: DEFAULT_MTU) - 3
        val frames = Framing.split(answer(request), chunk)
        val delivered = withTimeoutOrNull(MeshTiming.SYNC_TIMEOUT_MILLIS) {
            frames.all { frame -> notify(device, characteristic, frame) }
        }
        if (delivered != true) log("sync answer not delivered to a peer")
    }

    @Suppress("DEPRECATION") // The value-taking overload exists only from API 33.
    private suspend fun notify(device: BluetoothDevice, characteristic: BluetoothGattCharacteristic, frame: ByteArray): Boolean {
        val gattServer = server ?: return false
        val done = CompletableDeferred<Boolean>().also { sent[device.address] = it }
        val started = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gattServer.notifyCharacteristicChanged(device, characteristic, false, frame) == BluetoothStatusCodes.SUCCESS
            } else {
                characteristic.value = frame
                gattServer.notifyCharacteristicChanged(device, characteristic, false)
            }
        } catch (_: SecurityException) {
            false
        }
        return started && done.await()
    }

    private fun respond(device: BluetoothDevice, requestId: Int, status: Int) {
        try {
            server?.sendResponse(device, requestId, status, 0, null)
        } catch (_: SecurityException) {
        }
    }

    private companion object {
        const val DEFAULT_MTU = 23
        const val MAX_REQUEST_BYTES = 2 + MeshTiming.SYNC_MAX_IDS * 8
    }
}
