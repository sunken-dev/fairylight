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
import fairylight.core.ble.Framing
import fairylight.core.ble.MeshTiming
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One short pull: connect, send our sync request, collect the answer, disconnect. The connection
 * asks for its fastest interval for these few seconds, and every request frame but the last is
 * written without waiting for an answer; the last one is confirmed, and frames arrive in order.
 */
@SuppressLint("MissingPermission") // Only used after the setup guide confirmed the permissions.
class GattSyncClient(private val context: Context, private val log: (String) -> Unit) {
    private sealed interface Event {
        data class Connection(val connected: Boolean) : Event
        data class Mtu(val mtu: Int) : Event
        data class Services(val ok: Boolean) : Event
        data class Written(val ok: Boolean) : Event
        data class Frame(val bytes: ByteArray) : Event
    }

    /** The peer's answer, or null when anything failed or took too long. */
    suspend fun sync(device: BluetoothDevice, request: ByteArray, maxAnswerBytes: Int = MeshTiming.SYNC_MAX_RESPONSE_BYTES + 64): ByteArray? {
        val events = Channel<Event>(Channel.UNLIMITED)
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                events.trySend(Event.Connection(status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED))
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                events.trySend(Event.Mtu(if (status == BluetoothGatt.GATT_SUCCESS) mtu else DEFAULT_MTU))
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                events.trySend(Event.Services(status == BluetoothGatt.GATT_SUCCESS))
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                events.trySend(Event.Written(status == BluetoothGatt.GATT_SUCCESS))
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                events.trySend(Event.Written(status == BluetoothGatt.GATT_SUCCESS))
            }

            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
                events.trySend(Event.Frame(value))
            }

            @Deprecated("Called instead of the value-taking overload below API 33")
            @Suppress("DEPRECATION")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) events.trySend(Event.Frame(characteristic.value ?: return))
            }
        }
        val gatt = try {
            connect(device, callback)
        } catch (e: SecurityException) {
            log("connect not permitted: ${e.message}")
            null
        } ?: return null
        return try {
            withTimeoutOrNull(MeshTiming.SYNC_TIMEOUT_MILLIS) { exchange(gatt, events, request, maxAnswerBytes) }
        } catch (_: Disconnected) {
            null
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

    private suspend fun exchange(gatt: BluetoothGatt, events: Channel<Event>, request: ByteArray, maxAnswerBytes: Int): ByteArray? {
        val connected = withTimeoutOrNull(MeshTiming.GATT_CONNECT_TIMEOUT_MILLIS) { events.next<Event.Connection>() }
        if (connected?.connected != true) return null
        gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
        val mtu = if (gatt.requestMtu(MeshTiming.REQUESTED_MTU)) events.next<Event.Mtu>().mtu else DEFAULT_MTU
        if (!gatt.discoverServices() || !events.next<Event.Services>().ok) return null
        val service = gatt.getService(BleIds.SERVICE) ?: return null
        val requestCharacteristic = service.getCharacteristic(BleIds.SYNC_REQUEST) ?: return null
        val data = service.getCharacteristic(BleIds.SYNC_DATA) ?: return null
        val config = data.getDescriptor(BleIds.CLIENT_CONFIG) ?: return null
        if (!gatt.setCharacteristicNotification(data, true)) return null
        if (!writeDescriptor(gatt, config) || !events.next<Event.Written>().ok) return null
        val frames = Framing.split(request, Framing.frameSize(mtu))
        for ((index, frame) in frames.withIndex()) {
            val confirmed = index == frames.lastIndex
            // Also unconfirmed writes report back once sent, and only one write may be under way at a time.
            if (!writeCharacteristic(gatt, requestCharacteristic, frame, confirmed) || !events.next<Event.Written>().ok) return null
        }
        val reassembler = Framing.Reassembler(maxAnswerBytes)
        while (true) {
            val event = events.receive()
            if (event is Event.Connection && !event.connected) return null
            if (event is Event.Frame) reassembler.add(event.bytes)?.let { return it }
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

    @Suppress("DEPRECATION") // Value-taking overloads exist only from API 33.
    private fun writeDescriptor(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
        } else {
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            gatt.writeDescriptor(descriptor)
        }

    @Suppress("DEPRECATION") // Value-taking overloads exist only from API 33.
    private fun writeCharacteristic(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, confirmed: Boolean): Boolean {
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

    /** The peer went away mid-exchange: an ordinary failed sync, never a cancellation of the caller. */
    private class Disconnected : Exception()

    /** Waits for the next event of type [T]; a disconnect while waiting ends the exchange. */
    private suspend inline fun <reified T : Event> Channel<Event>.next(): T {
        while (true) {
            val event = receive()
            if (event is T) return event
            if (event is Event.Connection && !event.connected) throw Disconnected()
        }
    }

    private companion object {
        const val DEFAULT_MTU = 23
    }
}
