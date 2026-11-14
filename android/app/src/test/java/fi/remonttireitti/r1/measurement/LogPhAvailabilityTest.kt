package fi.remonttireitti.r1.measurement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Log p - h -kaavion piirtokelpoisuuden testit.
 *
 * Kaavio näytetään vasta, kun kaikki sen piirtämiseksi tarvittavat
 * mittaukset ovat käytettävissä.
 */
class LogPhAvailabilityTest {

    private val complete = SensorSnapshot(
        pLowBarG = 4.4,
        pHighBarG = 25.0,
        tSuctionC = 12.0,
        tDischargeC = 65.0,
    )

    @Test
    fun kaavioPiirtyyKunMittauksetOvatPaikallaan() {
        assertTrue(LogPhAvailability.canDraw(complete))
        assertTrue(LogPhAvailability.missing(complete).isEmpty())
    }

    @Test
    fun kaavioPiiloutuuKunMittausPuuttuu() {
        val partial = complete.copy(pHighBarG = null)
        assertFalse(LogPhAvailability.canDraw(partial))
        assertEquals(listOf("korkeapaine"), LogPhAvailability.missing(partial))
    }

    @Test
    fun puuttuvatMittauksetLuetellaan() {
        val empty = SensorSnapshot()
        assertFalse(LogPhAvailability.canDraw(empty))
        assertEquals(
            listOf("imupaine", "korkeapaine", "imukaasun lämpötila", "kuumakaasun lämpötila"),
            LogPhAvailability.missing(empty),
        )
    }

    @Test
    fun muutLämpötilatEivatRiitäKaavioon() {
        // Muut lämpötilat eivät riitä: kaavio tarvitsee juuri nämä neljä.
        val other = complete.copy(tLiquidC = 30.0, tCoilC = 40.0)
        assertTrue(LogPhAvailability.canDraw(other))
    }
}
