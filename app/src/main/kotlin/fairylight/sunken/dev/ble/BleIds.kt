package fairylight.sunken.dev.ble

import android.os.ParcelUuid
import java.util.UUID

/** Fairylight's own Bluetooth identifiers (plan 3 Global Constraints). */
object BleIds {
    val SERVICE: UUID = UUID.fromString("000af91a-92d2-4a14-ad5f-2d17890c6904")
    val SYNC_REQUEST: UUID = UUID.fromString("eae0d399-335c-4aa6-9ec9-abd5ebc74b50")
    val SYNC_DATA: UUID = UUID.fromString("6c5cd186-a888-4a05-a5d0-fab87cb42b32")
    val CLIENT_CONFIG: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    val SERVICE_PARCEL = ParcelUuid(SERVICE)
}
