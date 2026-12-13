package fairylight.sunken.dev.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.staticCompositionLocalOf

/** True when the user switched animations off ("Remove animations"). */
val LocalReducedMotion = staticCompositionLocalOf { false }

internal fun Context.animationsDisabled(): Boolean =
    Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
