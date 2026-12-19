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
import kotlinx.coroutines.CoroutineScope
import java.util.concurrent.ConcurrentHashMap

/**
 * Answers sync requests from nearby phones over GATT; [SyncServerSessions] holds the rules for
 * each connected phone. Nothing here may crash the app.
 */
@SuppressLint("MissingPermission") // Only started after the setup guide confirmed the permissions.
class GattSyncServer(
    private val context: Context,
    scope: CoroutineScope,
    answer: suspend (ByteArray) -> ByteArray,
    private val log: (String) -> Unit,
) {
    @Volatile private var server: BluetoothGattServer? = null
    @Volatile private var dataCharacteristic: BluetoothGattCharacteristic? = null

    /** The connected devices by address, which keys the sessions. */
    private val devices = ConcurrentHashMap<String, BluetoothDevice>()
    private val sessions = SyncServerSessions(scope, answer, Link(), log)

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
        sessions.stop()
        devices.clear()
        try {
            server?.close()
        } catch (_: SecurityException) {
        }
        server = null
    }

    private val callback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    devices[device.address] = device
                    sessions.connected(device.address)
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    sessions.disconnected(device.address)
                    devices.remove(device.address)
                }
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            sessions.mtuChanged(device.address, mtu)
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
            val ok = characteristic.uuid == BleIds.SYNC_REQUEST && sessions.accepts(preparedWrite, offset, value)
            if (responseNeeded) respond(device, requestId, if (ok) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE)
            if (ok && value != null) {
                devices[device.address] = device
                sessions.requestFrame(device.address, value)
            }
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            sessions.notificationSent(device.address, status == BluetoothGatt.GATT_SUCCESS)
        }
    }

    private inner class Link : SyncServerLink<String> {
        @Suppress("DEPRECATION") // The value-taking overload exists only from API 33.
        override fun notify(peer: String, frame: ByteArray): Boolean {
            val gattServer = server ?: return false
            val characteristic = dataCharacteristic ?: return false
            val device = devices[peer] ?: return false
            return try {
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
        }

        override fun disconnect(peer: String) {
            val device = devices[peer] ?: return
            try {
                server?.cancelConnection(device)
            } catch (_: SecurityException) {
            }
        }
    }

    private fun respond(device: BluetoothDevice, requestId: Int, status: Int) {
        try {
            server?.sendResponse(device, requestId, status, 0, null)
        } catch (_: SecurityException) {
        }
    }
}
