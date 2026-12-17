package fairylight.sunken.dev.ui.theme

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge

/** Draws behind transparent system bars with light icons, as the app is dark whatever the phone's mode. */
fun ComponentActivity.enableDarkEdgeToEdge() {
    enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
}
