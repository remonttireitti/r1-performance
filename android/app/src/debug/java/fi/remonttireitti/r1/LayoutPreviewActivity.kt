package fi.remonttireitti.r1

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

/**
 * Debug-työkalu: näyttää R1AppScreenin esimerkkitiedoilla ilman kirjautumista.
 *
 * Käynnistys: adb shell am start -n fi.remonttireitti.r1.debug/fi.remonttireitti.r1.LayoutPreviewActivity
 *   --ez recording true --ez dark false
 * Näytön koko ja fontti vaihdetaan `wm size`, `wm density` ja
 * `settings put system font_scale` -komennoilla.
 */
class LayoutPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LayoutPreviewContent(
                recording = intent.getBooleanExtra("recording", false),
                dark = intent.getBooleanExtra("dark", false),
            )
        }
    }
}
