package fi.remonttireitti.r1.measurement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Märän ilman entalpiapohjaisen tehonlaskennan testit.
 *
 * Ilmapuolen teho lasketaan märän ilman entalpiasta, kun sisään- ja
 * ulospuolen kosteus tunnetaan. Ilman kosteutta käytetään kuivan ilman
 * lämpötilaeroa.
 */
class AirflowCapacityMoistAirTest {

    @Test
    fun `saturation vapour pressure follows Magnus curve`() {
        // 20 °C -> noin 23,4 hPa (kylmäisyyden taulukkoarvo).
        assertEquals(23.4, AirflowCapacity.saturationVapourPressureHpa(20.0), 0.1)
        // 0 °C -> noin 6,1 hPa.
        assertEquals(6.1, AirflowCapacity.saturationVapourPressureHpa(0.0), 0.1)
        // 30 °C -> noin 42,5 hPa.
        assertEquals(42.5, AirflowCapacity.saturationVapourPressureHpa(30.0), 0.2)
    }

    @Test
    fun `saturation vapour pressure is zero in extreme cold`() {
        assertEquals(0.0, AirflowCapacity.saturationVapourPressureHpa(-50.0), 1e-9)
    }

    @Test
    fun `humidity ratio increases with relative humidity`() {
        val dry = AirflowCapacity.humidityRatio(0.0, 20.0)
        val half = AirflowCapacity.humidityRatio(50.0, 20.0)
        val full = AirflowCapacity.humidityRatio(100.0, 20.0)

        assertEquals(0.0, dry, 1e-9)
        assertTrue(half > 0.0)
        assertTrue(full > half)
        // 20 °C ja 50 % -> noin 7,3 g/kg kuivaa ilmaa.
        assertEquals(0.0073, half, 0.0003)
    }

    @Test
    fun `humidity ratio is clamped to the valid range`() {
        assertEquals(0.0, AirflowCapacity.humidityRatio(-10.0, 20.0), 1e-9)
        assertEquals(
            AirflowCapacity.humidityRatio(100.0, 20.0),
            AirflowCapacity.humidityRatio(180.0, 20.0),
            1e-9,
        )
    }

    @Test
    fun `moist air enthalpy grows with temperature and humidity`() {
        val h20 = AirflowCapacity.moistAirEnthalpyKJPerKgDryAir(20.0, 0.007)
        val h30 = AirflowCapacity.moistAirEnthalpyKJPerKgDryAir(30.0, 0.007)
        val h20Wet = AirflowCapacity.moistAirEnthalpyKJPerKgDryAir(20.0, 0.014)

        assertTrue(h30 > h20)
        assertTrue(h20Wet > h20)
        // Kuiva ilma 20 °C: 1,005 * 20 = 20,1 kJ/kg.
        assertEquals(20.1, AirflowCapacity.moistAirEnthalpyKJPerKgDryAir(20.0, 0.0), 1e-9)
    }

    @Test
    fun `enthalpy difference between two air states is positive`() {
        // 20 °C ja 30 °C molemmat 50 % RH: entalpia kasvaa lämpötilan
        // mukana, joten ero on positiivinen.
        val h1 = AirflowCapacity.moistAirEnthalpyKJPerKgDryAir(
            20.0,
            AirflowCapacity.humidityRatio(50.0, 20.0),
        )
        val h2 = AirflowCapacity.moistAirEnthalpyKJPerKgDryAir(
            30.0,
            AirflowCapacity.humidityRatio(50.0, 30.0),
        )
        assertTrue(h2 - h1 > 0.0)
    }

    @Test
    fun `moist air capacity is positive when the air is cooled`() {
        val capacity = AirflowCapacity.moistAirCapacityKw(
            flowM3h = 1000.0,
            tInC = 20.0,
            rhInPct = 50.0,
            tOutC = 8.0,
            rhOutPct = 50.0,
        )
        assertTrue(capacity != null)
        assertTrue(capacity!! > 0.0)
    }

    @Test
    fun `moist air capacity exceeds dry air capacity when air is humid`() {
        val dry = AirflowCapacity.airCapacityKw(1000.0, 12.0)
        val humid = AirflowCapacity.moistAirCapacityKw(
            flowM3h = 1000.0,
            tInC = 20.0,
            rhInPct = 60.0,
            tOutC = 8.0,
            rhOutPct = 60.0,
        )
        val drier = AirflowCapacity.moistAirCapacityKw(
            flowM3h = 1000.0,
            tInC = 20.0,
            rhInPct = 20.0,
            tOutC = 8.0,
            rhOutPct = 20.0,
        )

        assertTrue(humid != null && drier != null)
        assertTrue(humid!! > dry)
        assertTrue(humid > drier!!)
    }

    @Test
    fun `moist air capacity is null without humidity`() {
        assertNull(
            AirflowCapacity.moistAirCapacityKw(
                flowM3h = 1000.0,
                tInC = 20.0,
                rhInPct = null,
                tOutC = 8.0,
                rhOutPct = 50.0,
            ),
        )
        assertNull(
            AirflowCapacity.moistAirCapacityKw(
                flowM3h = 1000.0,
                tInC = 20.0,
                rhInPct = 50.0,
                tOutC = 8.0,
                rhOutPct = null,
            ),
        )
    }

    @Test
    fun `air density falls back to the constant without humidity`() {
        assertEquals(
            AirflowCapacity.AIR_DENSITY_KG_M3,
            AirflowCapacity.dryAirDensityKgM3(20.0, null),
            1e-9,
        )
        // Kostea ilma on kevyempi kuin kuiva samaa lämpötilaa.
        val humid = AirflowCapacity.dryAirDensityKgM3(20.0, 60.0)
        val dry = AirflowCapacity.dryAirDensityKgM3(20.0, 0.0)
        assertTrue(humid > 0.0)
        assertTrue(humid < dry)
    }
}
