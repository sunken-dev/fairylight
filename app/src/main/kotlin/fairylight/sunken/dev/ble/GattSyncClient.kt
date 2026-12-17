package fairylight.sunken.dev.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattConnectionSettings
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel

/** Runs a [SyncPull] over a GATT connection to a nearby phone, then disconnects. */
@SuppressLint("MissingPermission") // Only used after the setup guide confirmed the permissions.
class GattSyncClient(private val context: Context, private val log: (String) -> Unit) {
    /** The peer's answer, or null when anything failed or took too long. */
    suspend fun sync(device: BluetoothDevice, request: ByteArray): ByteArray? {
        val events = Channel<SyncPullEvent>(Channel.UNLIMITED)
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                events.trySend(SyncPullEvent.Connection(status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED))
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                events.trySend(SyncPullEvent.Mtu(mtu.takeIf { status == BluetoothGatt.GATT_SUCCESS }))
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                events.trySend(SyncPullEvent.Services(status == BluetoothGatt.GATT_SUCCESS))
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                events.trySend(SyncPullEvent.Written(status == BluetoothGatt.GATT_SUCCESS))
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                events.trySend(SyncPullEvent.Written(status == BluetoothGatt.GATT_SUCCESS))
            }

            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
                events.trySend(SyncPullEvent.Frame(value))
            }

            @Deprecated("Called instead of the value-taking overload below API 33")
            @Suppress("DEPRECATION")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) events.trySend(SyncPullEvent.Frame(characteristic.value ?: return))
            }
        }
        val gatt = try {
            connect(device, callback)
        } catch (e: SecurityException) {
            log("connect not permitted: ${e.message}")
            null
        } ?: return null
        return try {
            SyncPull(Link(gatt), events).run(request)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            log("sync exchange failed: ${e.javaClass.simpleName}")
            null
        } finally {
            try {
                gatt.disconnect()
                gatt.close()
            } catch (_: SecurityException) {
            }
            events.close()
        }
    }

    private class Link(private val gatt: BluetoothGatt) : SyncPullLink {
        private var request: BluetoothGattCharacteristic? = null
        private var data: BluetoothGattCharacteristic? = null
        private var config: BluetoothGattDescriptor? = null

        override fun requestFastConnection() {
            gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
        }

        override fun requestMtu(mtu: Int): Boolean = gatt.requestMtu(mtu)

        override fun discoverServices(): Boolean = gatt.discoverServices()

        override fun findSync(): Boolean {
            val service = gatt.getService(BleIds.SERVICE) ?: return false
            request = service.getCharacteristic(BleIds.SYNC_REQUEST)
            data = service.getCharacteristic(BleIds.SYNC_DATA)
            config = data?.getDescriptor(BleIds.CLIENT_CONFIG)
            return request != null && config != null
        }

        override fun enableAnswers(): Boolean {
            val data = data ?: return false
            val config = config ?: return false
            return gatt.setCharacteristicNotification(data, true) && writeDescriptor(config)
        }

        override fun writeRequest(frame: ByteArray, confirmed: Boolean): Boolean =
            request?.let { writeCharacteristic(it, frame, confirmed) } ?: false

        @Suppress("DEPRECATION") // Value-taking overloads exist only from API 33.
        private fun writeDescriptor(descriptor: BluetoothGattDescriptor): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
            } else {
                descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                gatt.writeDescriptor(descriptor)
            }

        @Suppress("DEPRECATION") // Value-taking overloads exist only from API 33.
        private fun writeCharacteristic(characteristic: BluetoothGattCharacteristic, value: ByteArray, confirmed: Boolean): Boolean {
            val writeType = if (confirmed) BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                try {
                    gatt.writeCharacteristic(characteristic, value, writeType) == BluetoothStatusCodes.SUCCESS
                } catch (_: IllegalArgumentException) {
                    false
                }
            } else {
                characteristic.writeType = writeType
                characteristic.value = value
                gatt.writeCharacteristic(characteristic)
            }
        }
    }

    @Suppress("DEPRECATION") // The settings-based overload exists only from API 37.
    private fun connect(device: BluetoothDevice, callback: BluetoothGattCallback): BluetoothGatt? =
        if (Build.VERSION.SDK_INT >= 37) {
            val settings = BluetoothGattConnectionSettings.Builder()
                .setTransport(BluetoothDevice.TRANSPORT_LE)
                .setAutoConnectEnabled(false)
                .build()
            device.connectGatt(settings, context.mainExecutor, callback)
        } else {
            device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        }
}
