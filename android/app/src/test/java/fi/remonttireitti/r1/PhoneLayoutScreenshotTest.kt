package fi.remonttireitti.r1

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Puhelin- ja tablettiasettelun kuvakaappaukset JVM:llä (Robolectric + Roborazzi).
 *
 * Ajetaan vain, kun ympäristömuuttuja R1_SCREENSHOT_DIR on asetettu:
 *   R1_SCREENSHOT_DIR=/polku ./gradlew :app:testDebugUnitTest --tests '*PhoneLayoutScreenshotTest*'
 * Muuten testit ohitetaan, eikä tavallinen testiajo hidastu.
 */
@OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class PhoneLayoutScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private fun dir(): File {
        val d = System.getProperty("r1.screenshots").orEmpty()
        assumeTrue("R1_SCREENSHOT_DIR puuttuu", d.isNotBlank())
        return File(d).also { it.mkdirs() }
    }

    private fun show(fontScale: Float = 1f, recording: Boolean = false) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                LayoutPreviewContent(recording = recording)
            }
        }
        settle()
    }

    /** Ei odoteta ääretöntä animaatiota (kursori, tallennuskello), vaan edistetään kelloa. */
    private fun settle() {
        rule.mainClock.advanceTimeBy(600)
    }

    private fun shot(name: String) {
        rule.onRoot().captureRoboImage(File(dir(), "$name.png").path)
    }

    private fun openTab(label: String) {
        rule.onAllNodesWithText(label).onLast().performClick()
        settle()
    }

    /** Päänäkymät yhdelle näyttökoolle. */
    private fun allViews(prefix: String, fontScale: Float = 1f, full: Boolean = true) {
        dir()
        show(fontScale)
        shot("$prefix-1-mittaus")
        if (!full) {
            openTab("Asetukset"); shot("$prefix-4-asetukset")
            return
        }
        openTab("Laitteet"); shot("$prefix-2-laitteet")
        openTab("Tulokset"); shot("$prefix-3-tulokset")
        openTab("Asetukset"); shot("$prefix-4-asetukset")
        openTab("MÄÄRÄ"); shot("$prefix-4b-asetukset-maara")
        openTab("RAPORTIT"); shot("$prefix-4c-asetukset-raportit")
        openTab("KÄYTTÄJÄ"); shot("$prefix-4d-asetukset-kayttaja")
    }

    /** Projektin valinta: napautetaan otsikkoa. */
    private fun projectPicker(prefix: String, fontScale: Float = 1f) {
        dir()
        show(fontScale)
        val before = rule.onAllNodesWithText("Esimerkkitie 5", substring = true).fetchSemanticsNodes().size
        rule.onAllNodesWithContentDescription("Valitse mittausprojekti").onFirst().performClick()
        settle()
        // Pudotusvalikon rivi on ilmestynyt (popup-ikkunaa ei kuvata).
        val after = rule.onAllNodesWithText("Esimerkkitie 5", substring = true).fetchSemanticsNodes().size
        check(after > before) { "Projektivalikko ei avautunut: $before -> $after" }
        captureScreenRoboImage(File(dir(), "$prefix-6-projektin-valinta.png").path)
    }

    /** Käsinarvoikkuna: napautetaan matalapainemittaria. */
    private fun dialogView(prefix: String, fontScale: Float = 1f) {
        dir()
        show(fontScale)
        rule.onAllNodesWithText("4,82", substring = true).onFirst().performClick()
        settle()
        captureScreenRoboImage(File(dir(), "$prefix-1b-kasinarvo-ikkuna.png").path)
    }

    private fun recordingView(prefix: String, fontScale: Float = 1f) {
        dir()
        show(fontScale, recording = true)
        shot("$prefix-5-tallennus")
    }

    // --- Puhelin pysty -----------------------------------------------------
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    @Test fun phone320x640() { allViews("phone-320x640") }

    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    @Test fun phone320x640Recording() { recordingView("phone-320x640") }

    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun phone360x800() { allViews("phone-360x800") }

    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun phone360x800Recording() { recordingView("phone-360x800") }

    @Config(qualifiers = "w393dp-h852dp-xhdpi")
    @Test fun phone393x852() { allViews("phone-393x852", full = false) }

    @Config(qualifiers = "w412dp-h915dp-xhdpi")
    @Test fun phone412x915() { allViews("phone-412x915") }

    @Config(qualifiers = "w412dp-h915dp-xhdpi")
    @Test fun phone412x915Recording() { recordingView("phone-412x915") }

    @Config(qualifiers = "w480dp-h1000dp-xhdpi")
    @Test fun phone480x1000() { allViews("phone-480x1000", full = false) }

    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    @Test fun phone320x640Dialog() { dialogView("phone-320x640") }

    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun phone360x800Dialog() { dialogView("phone-360x800") }

    @Config(qualifiers = "w412dp-h915dp-xhdpi")
    @Test fun phone412x915Dialog() { dialogView("phone-412x915") }

    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    @Test fun phone800x360LandDialog() { dialogView("phone-land-800x360") }

    @Config(qualifiers = "w1280dp-h800dp-xhdpi")
    @Test fun tablet1280x800Dialog() { dialogView("tablet-1280x800") }

    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun phone360x800Picker() { projectPicker("phone-360x800") }

    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    @Test fun phone320x640Font13Picker() { projectPicker("phone-320x640-font1.3", 1.3f) }

    // --- Fonttiskaala 1.3 --------------------------------------------------
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    @Test fun phone320x640Font13() { allViews("phone-320x640-font1.3", 1.3f) }

    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    @Test fun phone320x640Font13Recording() { recordingView("phone-320x640-font1.3", 1.3f) }

    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun phone360x800Font13() { allViews("phone-360x800-font1.3", 1.3f) }

    @Config(qualifiers = "w360dp-h800dp-xhdpi")
    @Test fun phone360x800Font13Recording() { recordingView("phone-360x800-font1.3", 1.3f) }

    // --- Puhelin vaaka -----------------------------------------------------
    @Config(qualifiers = "w640dp-h320dp-xhdpi")
    @Test fun phone640x320Land() { allViews("phone-land-640x320", full = false) }

    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    @Test fun phone800x360Land() { allViews("phone-land-800x360", full = false) }

    @Config(qualifiers = "w800dp-h360dp-xhdpi")
    @Test fun phone800x360LandRecording() { recordingView("phone-land-800x360") }

    @Config(qualifiers = "w915dp-h412dp-xhdpi")
    @Test fun phone915x412Land() { allViews("phone-land-915x412", full = false) }

    // --- Tabletti ----------------------------------------------------------
    @Config(qualifiers = "w1280dp-h800dp-xhdpi")
    @Test fun tablet1280x800() { allViews("tablet-1280x800") }

    @Config(qualifiers = "w1280dp-h800dp-xhdpi")
    @Test fun tablet1280x800Recording() { recordingView("tablet-1280x800") }

    @Config(qualifiers = "w800dp-h1280dp-xhdpi")
    @Test fun tablet800x1280Portrait() { allViews("tablet-800x1280-pysty", full = false) }
}
