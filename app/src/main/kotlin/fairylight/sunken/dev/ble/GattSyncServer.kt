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
import fairylight.core.ble.SyncProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * Answers sync requests from nearby phones: the request arrives as framed writes, the answer
 * goes back as framed notifications. One reply per phone at a time, notifications strictly one
 * after another, every connection limited in size and time; nothing here may crash the app.
 */
@SuppressLint("MissingPermission") // Only started after the setup guide confirmed the permissions.
class GattSyncServer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val answer: (ByteArray) -> ByteArray,
    private val log: (String) -> Unit,
) {
    @Volatile private var server: BluetoothGattServer? = null
    @Volatile private var dataCharacteristic: BluetoothGattCharacteristic? = null
    private val mtus = ConcurrentHashMap<String, Int>()
    private val requests = ConcurrentHashMap<String, Framing.Reassembler>()
    private val replies = ConcurrentHashMap<String, Job>()
    private val connectionTimers = ConcurrentHashMap<String, Job>()
    private val sent = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    /** Below API 33 the value lives on the shared characteristic, so notifications must never overlap. */
    private val notifyLock = Mutex()

    @Synchronized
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
                BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
                BluetoothGattCharacteristic.PERMISSION_WRITE,
            ),
        )
        val data = BluetoothGattCharacteristic(BleIds.SYNC_DATA, BluetoothGattCharacteristic.PROPERTY_NOTIFY, 0)
        data.addDescriptor(BluetoothGattDescriptor(BleIds.CLIENT_CONFIG, BluetoothGattDescriptor.PERMISSION_WRITE))
        service.addCharacteristic(data)
        opened.addService(service)
        dataCharacteristic = data
        server = opened
    }

    @Synchronized
    fun stop() {
        replies.values.forEach(Job::cancel)
        connectionTimers.values.forEach(Job::cancel)
        try {
            server?.close()
        } catch (_: SecurityException) {
        }
        server = null
        replies.clear()
        connectionTimers.clear()
        requests.clear()
        mtus.clear()
    }

    private val callback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            val address = device.address
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                // A peer that connects and never finishes must not hold one of the few connection slots.
                connectionTimers.put(address, scope.launch {
                    delay(MeshTiming.SYNC_TIMEOUT_MILLIS + MeshTiming.GATT_CONNECT_TIMEOUT_MILLIS)
                    try {
                        server?.cancelConnection(device)
                    } catch (_: SecurityException) {
                    }
                })?.cancel()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                connectionTimers.remove(address)?.cancel()
                replies.remove(address)?.cancel()
                requests.remove(address)
                mtus.remove(address)
                sent.remove(address)?.complete(false)
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            mtus[device.address] = mtu
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice, requestId: Int, descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?,
        ) {
            val ok = descriptor.uuid == BleIds.CLIENT_CONFIG && !preparedWrite && offset == 0
            if (responseNeeded) respond(device, requestId, if (ok) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED)
        }

        override fun onDescriptorReadRequest(device: BluetoothDevice, requestId: Int, offset: Int, descriptor: BluetoothGattDescriptor) {
            respond(device, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED)
        }

        override fun onCharacteristicReadRequest(device: BluetoothDevice, requestId: Int, offset: Int, characteristic: BluetoothGattCharacteristic) {
            respond(device, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED)
        }

        override fun onExecuteWrite(device: BluetoothDevice, requestId: Int, execute: Boolean) {
            respond(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED)
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?,
        ) {
            val ok = characteristic.uuid == BleIds.SYNC_REQUEST && !preparedWrite && offset == 0
            if (responseNeeded) respond(device, requestId, if (ok && value != null) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE)
            if (!ok || value == null) return
            val address = device.address
            if (replies[address]?.isActive == true) return
            val reassembler = requests.getOrPut(address) { Framing.Reassembler(MAX_REQUEST_BYTES) }
            val request = reassembler.add(value) ?: return
            if (replies.size >= MAX_CONCURRENT_REPLIES) return
            replies[address] = scope.launch { reply(device, request) }
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            sent.remove(device.address)?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }
    }

    private suspend fun reply(device: BluetoothDevice, request: ByteArray) {
        try {
            val characteristic = dataCharacteristic ?: return
            val chunk = Framing.frameSize(mtus[device.address] ?: DEFAULT_MTU)
            val frames = Framing.split(answer(request), chunk)
            val delivered = withTimeoutOrNull(MeshTiming.SYNC_TIMEOUT_MILLIS) {
                frames.all { frame -> notify(device, characteristic, frame) }
            }
            if (delivered != true) log("sync answer not delivered to a peer")
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            log("sync answer failed: ${e.javaClass.simpleName}")
        } finally {
            replies.remove(device.address)
        }
    }

    @Suppress("DEPRECATION") // The value-taking overload exists only from API 33.
    private suspend fun notify(device: BluetoothDevice, characteristic: BluetoothGattCharacteristic, frame: ByteArray): Boolean =
        notifyLock.withLock {
            val gattServer = server ?: return@withLock false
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
            } catch (_: IllegalArgumentException) {
                false
            }
            started && done.await()
        }

    private fun respond(device: BluetoothDevice, requestId: Int, status: Int) {
        try {
            server?.sendResponse(device, requestId, status, 0, null)
        } catch (_: SecurityException) {
        }
    }

    private companion object {
        const val DEFAULT_MTU = 23
        const val MAX_REQUEST_BYTES = SyncProtocol.MAX_REQUEST_BYTES
        const val MAX_CONCURRENT_REPLIES = 3
    }
}
