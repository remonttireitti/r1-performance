package fi.remonttireitti.r1.ui

import fi.remonttireitti.r1.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Käyttöliittymän lukujen ja teeman testit.
 *
 * Mittareiden skaalarajat näytetään nollalla desimaalilla, ja aiemmin
 * muotoilu tuotti "0." ja "15." -muodon, joka näytti katkenneelta.
 */
class UiFormattingTest {

    /** Suomalainen miinusmerkki (U+2212), jota JDK:n CLDR-data käyttää. */
    private val minus = "\u2212"

    @Test
    fun `nolla desimaalia ei tuota desimaalipilkua`() {
        assertEquals("0", fiNumber(0.0, 0))
        assertEquals("15", fiNumber(15.0, 0))
        assertEquals("40", fiNumber(40.0, 0))
        assertEquals("$minus" + "1", fiNumber(-1.0, 0))
    }

    @Test
    fun `desimaalit erotetaan pilkulla`() {
        assertEquals("3,60", fiNumber(3.6, 2))
        assertEquals("29,00", fiNumber(29.0, 2))
        assertEquals("$minus" + "4,00", fiNumber(-4.0, 2))
    }

    @Test
    fun `teema luetaan tallennetusta arvosta`() {
        assertEquals(ThemeMode.DARK, ThemeMode.fromName("DARK"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromName("dark"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromName("LIGHT"))
    }

    @Test
    fun `tuntematon teema tulkitaan vaaleana`() {
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromName(null))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromName(""))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromName("keltainen"))
    }

    @Test
    fun `tummuus tunnistetaan teemasta`() {
        assertTrue(ThemeMode.DARK.isDark)
        assertFalse(ThemeMode.LIGHT.isDark)
    }
}
