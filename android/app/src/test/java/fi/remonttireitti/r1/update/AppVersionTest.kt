package fi.remonttireitti.r1.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Versionvertailun ja manifestin parsinnan testit.
 *
 * Parsinta on erotettu verkkohauusta, joten sitä voi testata ilman verkkoa.
 */
class AppVersionTest {

    // ---------------------------------------------------------- versiovertailu

    @Test
    fun `uudempi osaversionsio havaitaan`() {
        assertTrue(AppVersion.isNewer("1.0.34", "1.0.33"))
    }

    @Test
    fun `sama versio ei ole uudempi`() {
        assertFalse(AppVersion.isNewer("1.0.33", "1.0.33"))
    }

    @Test
    fun `minor versio on uudempi kuin pienempi patch`() {
        assertTrue(AppVersion.isNewer("1.1.0", "1.0.99"))
    }

    @Test
    fun `major versio on uudempi kuin kaikkialla pienempi`() {
        assertTrue(AppVersion.isNewer("2.0.0", "1.9.9"))
    }

    @Test
    fun `vanhempi versio ei ole uudempi`() {
        assertFalse(AppVersion.isNewer("1.0.32", "1.0.33"))
    }

    @Test
    fun `tyhjä arvo ei kaada vertailua`() {
        assertFalse(AppVersion.isNewer("", "1.0.33"))
        assertFalse(AppVersion.isNewer("1.0.33", ""))
    }

    @Test
    fun `virheellinen arvo ei kaada vertailua`() {
        assertFalse(AppVersion.isNewer("virhe", "1.0.33"))
        assertFalse(AppVersion.isNewer("1.0.33", "virhe"))
    }

    @Test
    fun `osat joissa on numeroita vertaillaan numeroina`() {
        // Sanallinen vertailu antaisi väärän tuloksen: "9" > "10".
        assertTrue(AppVersion.isNewer("1.10.0", "1.9.0"))
    }

    // ------------------------------------------------------------- parsinta

    @Test
    fun `manifesti parsitaan oikein`() {
        val json = """
            {
              "versionName": "1.0.34",
              "apkUrl": "/r1-mittari/app-1.0.34.apk",
              "sizeBytes": 1874000,
              "publishedAt": "2026-11-14T09:00:00Z",
              "notes": "Päivityksen pääkohdat"
            }
        """.trimIndent()

        val info = AppUpdateClient.parse(json)

        assertNotNull(info)
        assertEquals("1.0.34", info?.versionName)
        assertEquals("/r1-mittari/app-1.0.34.apk", info?.apkUrl)
        assertEquals(1874000L, info?.sizeBytes)
        assertEquals("2026-11-14T09:00:00Z", info?.publishedAt)
        assertEquals("Päivityksen pääkohdat", info?.notes)
    }

    @Test
    fun `puuttuville kentille kaytetaan turvallista oletusta`() {
        val json = """{"versionName": "1.0.34"}"""

        val info = AppUpdateClient.parse(json)

        assertNotNull(info)
        assertEquals("1.0.34", info?.versionName)
        assertEquals("", info?.apkUrl)
        assertEquals(0L, info?.sizeBytes)
        assertNull(info?.notes)
        assertNull(info?.publishedAt)
    }

    @Test
    fun `virheellinen json palauttaa null eika kaada`() {
        assertNull(AppUpdateClient.parse(""))
        assertNull(AppUpdateClient.parse("{\"versionName\": "))
        assertNull(AppUpdateClient.parse("ei jsonia lainkaan"))
        assertNull(AppUpdateClient.parse("[1, 2, 3]"))
    }

    @Test
    fun `versionumerotunnus puuttuu palauttaa null`() {
        assertNull(AppUpdateClient.parse("""{"apkUrl": "/r1-mittari/app-1.0.34.apk"}"""))
    }

    @Test
    fun `tyhja notes käsitellään puuttuvana`() {
        val json = """{"versionName": "1.0.34", "apkUrl": "/r1-mittari/app-1.0.34.apk", "notes": ""}"""

        val info = AppUpdateClient.parse(json)

        assertNotNull(info)
        assertNull(info?.notes)
    }

    @Test
    fun `tuntematon kentta ei kaada parsintaa`() {
        val json = """
            {
              "versionName": "1.0.34",
              "apkUrl": "/r1-mittari/app-1.0.34.apk",
              "sizeBytes": 1874000,
              "publishedAt": "2026-11-14T09:00:00Z",
              "sha256": "abc123",
              "releaseUrl": "https://github.com/remonttireitti/r1-performance/releases/tag/tabletti-1.0.34",
              "notes": "Päivityksen pääkohdat"
            }
        """.trimIndent()

        val info = AppUpdateClient.parse(json)

        assertNotNull(info)
        assertEquals("1.0.34", info?.versionName)
        assertEquals("Päivityksen pääkohdat", info?.notes)
    }

    // ------------------------------------------------------------ osoitteen yhdistäminen

    @Test
    fun `suhteellinen polku yhdistetaan perusosoitteen kanssa`() {
        assertEquals(
            "https://bestcool.eu/r1-mittari/app-1.0.34.apk",
            AppUpdateClient.resolveApkUrl("https://bestcool.eu", "/r1-mittari/app-1.0.34.apk"),
        )
    }

    @Test
    fun `perusosoitteen loppu slash ei tuplauta polkua`() {
        assertEquals(
            "https://bestcool.eu/r1-mittari/app-1.0.34.apk",
            AppUpdateClient.resolveApkUrl("https://bestcool.eu/", "/r1-mittari/app-1.0.34.apk"),
        )
    }

    @Test
    fun `absoluuttinen osoite kaytetaan sellaisenaan`() {
        assertEquals(
            "https://bestcool.eu/r1-mittari/app-1.0.34.apk",
            AppUpdateClient.resolveApkUrl(
                "https://bestcool.eu",
                "https://bestcool.eu/r1-mittari/app-1.0.34.apk",
            ),
        )
        assertEquals(
            "http://example.com/app.apk",
            AppUpdateClient.resolveApkUrl("https://bestcool.eu", "http://example.com/app.apk"),
        )
    }

    @Test
    fun `tyhja osoite pysyy tyhjana`() {
        assertEquals("", AppUpdateClient.resolveApkUrl("https://bestcool.eu", ""))
        assertEquals("", AppUpdateClient.resolveApkUrl("https://bestcool.eu", "   "))
    }
}
