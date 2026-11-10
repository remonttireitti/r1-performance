package fi.remonttireitti.r1.report

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tyhjennys- ja tiiveyskoe-raporttien laskennan testit.
 */
class ReportCalculatorTest {

    private val config = ReportConfig(
        targetVacuumMbar = 1.0,
        holdSeconds = 60,
        maxDropBarPerHour = 0.5,
        minDurationSeconds = 300,
        atmosphereBar = 1.01325,
    )

    @Test
    fun `evacuation passes when vacuum is held`() {
        val points = buildList {
            // Tyhjennys 1 bar abs → 0,5 mbar abs ja pidätys 2 minuuttia.
            add(point(0, 1.0))
            add(point(60, 0.1))
            add(point(120, 0.0005))
            add(point(180, 0.0004))
            add(point(240, 0.0004))
        }

        val result = ReportCalculator.evaluateEvacuation(points, config)

        assertEquals(Verdict.Pass, result.verdict)
        assertTrue(result.summary.contains("hyväksyttävissä"))
    }

    @Test
    fun `evacuation fails when target is not reached`() {
        val points = listOf(point(0, 1.0), point(60, 0.5), point(120, 0.4))

        val result = ReportCalculator.evaluateEvacuation(points, config)

        assertEquals(Verdict.Fail, result.verdict)
    }

    @Test
    fun `evacuation is incomplete when hold time is too short`() {
        val points = listOf(point(0, 1.0), point(30, 0.0004), point(60, 0.0004))

        val result = ReportCalculator.evaluateEvacuation(points, config)

        assertEquals(Verdict.Incomplete, result.verdict)
    }

    @Test
    fun `leak test passes when pressure drop is small`() {
        val points = buildList {
            add(point(0, 10.0))
            add(point(600, 9.98))
            add(point(1200, 9.96))
        }

        val result = ReportCalculator.evaluateLeakTest(points, config)

        // Pudotus 0,04 bar / 0,33 h = 0,12 bar/h < 0,5 bar/h.
        assertEquals(Verdict.Pass, result.verdict)
    }

    @Test
    fun `leak test fails when pressure drop is too fast`() {
        val points = buildList {
            add(point(0, 10.0))
            add(point(600, 9.4))
            add(point(1200, 8.8))
        }

        val result = ReportCalculator.evaluateLeakTest(points, config)

        assertEquals(Verdict.Fail, result.verdict)
    }

    @Test
    fun `leak test is incomplete when measurement is too short`() {
        val points = listOf(point(0, 10.0), point(60, 9.99))

        val result = ReportCalculator.evaluateLeakTest(points, config)

        assertEquals(Verdict.Incomplete, result.verdict)
    }

    @Test
    fun `temperature change is compensated`() {
        // Paine laskee lämpötilan nousun vuoksi, ei vuodon vuoksi.
        val points = listOf(
            point(0, 10.0, temperatureC = 20.0),
            point(1200, 10.34, temperatureC = 30.0),
        )

        val result = ReportCalculator.evaluateLeakTest(points, config)

        // Korjattu loppupaine on lähes alkuinen, joten pudotus on pieni.
        val labels = result.metrics.joinToString(", ") { "${it.label}=${it.value}" }
        val drop = result.metrics.firstOrNull { it.label == "Pudutus" }?.value
        assertNotNull("Ei pudotus-mittaria: $labels", drop)
        assertTrue("Pudutus oli $drop bar", drop!! < 0.05)
        assertEquals(Verdict.Pass, result.verdict)
    }

    @Test
    fun `gauge readings are converted to absolute pressure`() {
        val points = listOf(
            ReportPoint(tMillis = 0, pressureBarG = -0.85),
            ReportPoint(tMillis = 60_000, pressureBarG = -0.9),
        )

        val series = ReportCalculator.absoluteSeries(points, config)

        assertEquals(0.16325, series.first().second, 1e-9)
    }

    /** Apumetodi mittauspisteen luomiseen. */
    private fun point(
        seconds: Long,
        pressureBarAbs: Double,
        temperatureC: Double? = null,
    ): ReportPoint = ReportPoint(
        tMillis = seconds * 1000,
        pressureBarG = pressureBarAbs - config.atmosphereBar,
        pressureBarAbs = pressureBarAbs,
        temperatureC = temperatureC,
    )
}
