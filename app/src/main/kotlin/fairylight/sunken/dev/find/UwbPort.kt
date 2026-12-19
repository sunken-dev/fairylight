package fairylight.sunken.dev.find

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.uwb.RangingParameters
import androidx.core.uwb.RangingResult
import androidx.core.uwb.UwbAddress
import androidx.core.uwb.UwbClientSessionScope
import androidx.core.uwb.UwbComplexChannel
import androidx.core.uwb.UwbControleeSessionScope
import androidx.core.uwb.UwbControllerSessionScope
import androidx.core.uwb.UwbDevice
import androidx.core.uwb.UwbManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.transformWhile

/** One UWB measurement of the peer: metres and the angle of arrival, each null when not measured. */
data class UwbReading(val metres: Float?, val azimuthDegrees: Float?)

/** What both phones of a ranging session agree on in the handshake; [peerAddress] is the other phone's UWB address. */
class UwbRangingParams(
    val sessionId: Int,
    val sessionKey: ByteArray,
    val channel: Int,
    val preambleIndex: Int,
    val peerAddress: ByteArray,
)

/** This phone's UWB, as finding a guest needs it. */
interface UwbPort {
    /** A new controlee session, or null while UWB cannot range (switched off, permission missing). */
    suspend fun controlee(): UwbControlee?

    /** A new controller session, or null while UWB cannot range (switched off, permission missing). */
    suspend fun controller(): UwbController?
}

/** A controlee session: its [address] goes to the controller, then [range] measures while collected. */
interface UwbControlee {
    val address: ByteArray

    /** Readings while collected; ends when the controller leaves or the session fails. */
    fun range(params: UwbRangingParams): Flow<UwbReading>
}

/**
 * A controller session: its [address], [channel] and [preambleIndex] go to the controlee, then
 * [range] measures while collected. [azimuthSupported] tells whether this phone measures the angle of arrival.
 */
interface UwbController {
    val address: ByteArray
    val channel: Int
    val preambleIndex: Int
    val azimuthSupported: Boolean

    /** Readings while collected; ends when the controlee leaves or the session fails. */
    fun range(params: UwbRangingParams): Flow<UwbReading>
}

/** This phone's UWB on Android 12 and later phones with UWB hardware; null on all others, where androidx.core.uwb cannot range. */
fun androidUwbPort(context: Context, log: (String) -> Unit): UwbPort? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && context.packageManager.hasSystemFeature(PackageManager.FEATURE_UWB)) {
        AndroidUwbPort(context.applicationContext, log)
    } else {
        null
    }

/** UWB through androidx.core.uwb; each session call checks the UWB_RANGING permission, which may be granted at any time. */
@RequiresApi(Build.VERSION_CODES.S)
private class AndroidUwbPort(private val context: Context, private val log: (String) -> Unit) : UwbPort {
    private val manager: UwbManager by lazy { UwbManager.createInstance(context) }

    override suspend fun controlee(): UwbControlee? = session { Controlee(manager.controleeSessionScope()) }

    override suspend fun controller(): UwbController? = session { Controller(manager.controllerSessionScope()) }

    private suspend fun <T> session(open: suspend () -> T): T? {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.UWB_RANGING) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        return try {
            open()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // UwbApiException (UWB switched off, no hardware) is a checked exception; the backend also throws runtime ones.
            log("uwb session unavailable: ${e.javaClass.simpleName}")
            null
        }
    }

    private inner class Controlee(private val session: UwbControleeSessionScope) : UwbControlee {
        override val address: ByteArray = session.localAddress.address

        override fun range(params: UwbRangingParams): Flow<UwbReading> = readings(session, params)
    }

    private inner class Controller(private val session: UwbControllerSessionScope) : UwbController {
        override val address: ByteArray = session.localAddress.address
        override val channel: Int = session.uwbComplexChannel.channel
        override val preambleIndex: Int = session.uwbComplexChannel.preambleIndex
        override val azimuthSupported: Boolean = session.rangingCapabilities.isAzimuthalAngleSupported

        override fun range(params: UwbRangingParams): Flow<UwbReading> = readings(session, params)
    }

    /** Positions as readings; the peer leaving, a failure or an exception ends them. */
    private fun readings(session: UwbClientSessionScope, params: UwbRangingParams): Flow<UwbReading> =
        session.prepareSession(params.toRangingParameters())
            .transformWhile { result ->
                when (result) {
                    is RangingResult.RangingResultPosition -> {
                        emit(UwbReading(result.position.distance?.value, result.position.azimuth?.value))
                        true
                    }
                    is RangingResult.RangingResultPeerDisconnected, is RangingResult.RangingResultFailure -> false
                    else -> true
                }
            }
            .catch { e ->
                if (e !is Exception) throw e
                log("uwb ranging failed: ${e.javaClass.simpleName}")
            }
}

private fun UwbRangingParams.toRangingParameters() = RangingParameters(
    uwbConfigType = RangingParameters.CONFIG_UNICAST_DS_TWR,
    sessionId = sessionId,
    subSessionId = 0,
    sessionKeyInfo = sessionKey,
    subSessionKeyInfo = null,
    complexChannel = UwbComplexChannel(channel, preambleIndex),
    peerDevices = listOf(UwbDevice(UwbAddress(peerAddress))),
    updateRateType = RangingParameters.RANGING_UPDATE_RATE_FREQUENT,
)
