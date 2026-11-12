package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTables
import fi.remonttireitti.r1.data.Timestamps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Näytteen muodostus osittaisilla anturilukemilla.
 *
 * Aiemmin buildSample palautti null, jollei kaikkia viittä perusanturia
 * ollut paikalla, ja lähetys jäi hiljaa tekemättä. Nyt näyte muodostuu
 * aina, ja COP jää pois kun sen syötteet puuttuvat.
 */
class MeasurementEngineSampleTest {

    private fun engine(): MeasurementEngine =
        MeasurementEngine(CopCalculator(RefrigerantProperties(RefrigerantTables())))

    @Test
    fun `sample is built when only some core sensors are present`() {
        val engine = engine()
        engine.updateSensors(
            SensorSnapshot(
                pLowBarG = 3.5,
                pHighBarG = 29.0,
                tSuctionC = 5.0,
            ),
        )

        val sample = engine.buildSample(recordedAtMillis = 1_700_000_000_000L)

        assertEquals(Timestamps.iso(1_700_000_000_000L), sample.recordedAt)
        assertEquals(3.5, sample.refrigerant.pLowBarG!!, 1e-9)
        assertEquals(29.0, sample.refrigerant.pHighBarG!!, 1e-9)
        assertEquals(5.0, sample.refrigerant.tSuctionC!!, 1e-9)
        assertNull(sample.refrigerant.tDischargeC)
        assertNull(sample.refrigerant.tLiquidC)
        assertNull(sample.calculated)
    }

    @Test
    fun `sample is built even when no sensors have values`() {
        val engine = engine()
        val sample = engine.buildSample(recordedAtMillis = 0L)

        assertNotNull(sample)
        assertNull(sample.refrigerant.pLowBarG)
        assertNull(sample.refrigerant.pHighBarG)
        assertNull(sample.calculated)
    }

    @Test
    fun `missing core sensors are listed in Finnish`() {
        val missing = SensorSnapshot(pLowBarG = 3.5).missingCoreSensorLabels
        assertEquals(
            listOf("korkeapaine", "imuputken lämpötila", "kuumakaasun lämpötila", "nestelinjan lämpötila"),
            missing,
        )
        assertEquals(
            "Mittaus lähtee osittaisena. COP-laskentaan puuttuu: korkeapaine, imuputken lämpötila, kuumakaasun lämpötila, nestelinjan lämpötila.",
            SensorSnapshot(pLowBarG = 3.5).partialUploadHint(),
        )
    }

    @Test
    fun `hint explains when no sensor data has arrived yet`() {
        assertEquals(
            "Anturidataa ei ole vielä. Mittaus lähtee, kun arvoja tulee.",
            SensorSnapshot().partialUploadHint(),
        )
        assertNull(
            SensorSnapshot(
                pLowBarG = 3.5,
                pHighBarG = 29.0,
                tSuctionC = 5.0,
                tDischargeC = 45.0,
                tLiquidC = 38.0,
            ).partialUploadHint(),
        )
    }
}
