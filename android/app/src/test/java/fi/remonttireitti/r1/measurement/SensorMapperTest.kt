package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.testo.ChannelKind
import fi.remonttireitti.r1.testo.TestoChannelKeys
import fi.remonttireitti.r1.testo.TestoLiveParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Anturikanavien roolituksen ja ilmanvirtauksen laskennan testit.
 */
class SensorMapperTest {

    private val probes = TestoLiveParser.parse(
        """
        {
          "1": {"DeviceId":"T549i","Serial":"1","PressureT549i":"12,45bar"},
          "2": {"DeviceId":"T405i","Serial":"2","Velocity":"2,5m/s"},
          "3": {"DeviceId":"T115i","Serial":"3","Temperature":"21,4°C"}
        }
        """.trimIndent(),
    ).probes

    @Test
    fun `pressure channel is mapped to high pressure by default`() {
        val snapshot = SensorMapper.map(probes, emptyMap())

        assertEquals(12.45, snapshot.pHighBarG!!, 1e-9)
        assertNull(snapshot.pLowBarG)
    }

    @Test
    fun `roles are applied per channel`() {
        val roles = mapOf(
            TestoChannelKeys.key("1", "PressureT549i") to ProbeRole.LowPressure,
            TestoChannelKeys.key("3", "Temperature") to ProbeRole.SuctionTemperature,
        )

        val snapshot = SensorMapper.map(probes, roles)

        assertEquals(12.45, snapshot.pLowBarG!!, 1e-9)
        assertNull(snapshot.pHighBarG)
        assertEquals(21.4, snapshot.tSuctionC!!, 1e-9)
    }

    @Test
    fun `velocity plus duct gives volumetric flow`() {
        val roles = mapOf(
            TestoChannelKeys.key("2", "Velocity") to ProbeRole.AirVelocity,
        )
        // Pyöreä aukko Ø 200 mm.
        val ducts = mapOf(
            TestoChannelKeys.key("2", "Velocity") to AirDuct(
                direction = AirFlowDirection.Intake,
                shape = AirFlowShape.Round,
                diameterMm = 200.0,
            ),
        )

        val snapshot = SensorMapper.map(probes, roles, ducts)

        assertEquals(2.5, snapshot.evapAirVelocityMs!!, 1e-9)
        assertNotNull(snapshot.evapAirFlowM3h)
        // A = pi * 0,2²/4 = 0,0314 m² → V = 2,5 * 0,0314 * 3600 = 282,7 m³/h
        assertEquals(282.7, snapshot.evapAirFlowM3h!!, 0.5)
    }

    @Test
    fun `square duct area is calculated from width and height`() {
        val duct = AirDuct(
            shape = AirFlowShape.Square,
            widthMm = 400.0,
            heightMm = 300.0,
        )
        assertEquals(0.12, duct.areaM2!!, 1e-9)
    }

    @Test
    fun `round duct area is calculated from diameter`() {
        val duct = AirDuct(shape = AirFlowShape.Round, diameterMm = 200.0)
        assertEquals(0.0314159, duct.areaM2!!, 1e-6)
    }

    @Test
    fun `roles are limited to the channel type`() {
        // Painekanavalle ei tarjota lämpötilaroolia.
        val pressureRoles = ProbeRole.entries.filter {
            it == ProbeRole.None || it.kind == ChannelKind.Pressure
        }
        assertEquals(false, pressureRoles.contains(ProbeRole.SuctionTemperature))
        assertEquals(true, pressureRoles.contains(ProbeRole.VacuumPressure))

        val temperatureRoles = ProbeRole.entries.filter {
            it == ProbeRole.None || it.kind == ChannelKind.Temperature
        }
        assertEquals(false, temperatureRoles.contains(ProbeRole.LowPressure))
        assertEquals(true, temperatureRoles.contains(ProbeRole.LiquidTemperature))
    }

    @Test
    fun `air capacity uses flow and temperature difference`() {
        // 1000 m³/h ilmaa, 10 K lämpötilaero → noin 3,5 kW.
        val capacity = AirflowCapacity.airCapacityKw(1000.0, 10.0)
        assertEquals(3.35, capacity, 0.05)
    }

    @Test
    fun `water capacity uses flow and temperature difference`() {
        // 10 l/min vettä, 5 K → noin 3,48 kW.
        val capacity = AirflowCapacity.waterCapacityKw(10.0, 5.0)
        assertEquals(3.48, capacity, 0.02)
    }

    @Test
    fun `air side humidity roles are mapped to their own fields`() {
        val humidityProbes = TestoLiveParser.parse(
            """
            {
              "4": {"DeviceId":"T605i","Serial":"4","Humidity":"55%"},
              "5": {"DeviceId":"T605i","Serial":"5","Humidity":"42%"},
              "6": {"DeviceId":"T605i","Serial":"6","Humidity":"60%"},
              "7": {"DeviceId":"T605i","Serial":"7","Humidity":"48%"}
            }
            """.trimIndent(),
        ).probes

        val roles = mapOf(
            TestoChannelKeys.key("4", "Humidity") to ProbeRole.EvapAirInHumidity,
            TestoChannelKeys.key("5", "Humidity") to ProbeRole.EvapAirOutHumidity,
            TestoChannelKeys.key("6", "Humidity") to ProbeRole.CondAirInHumidity,
            TestoChannelKeys.key("7", "Humidity") to ProbeRole.CondAirOutHumidity,
        )

        val snapshot = SensorMapper.map(humidityProbes, roles)

        assertEquals(55.0, snapshot.evapAirInHumidityPct!!, 1e-9)
        assertEquals(42.0, snapshot.evapAirOutHumidityPct!!, 1e-9)
        assertEquals(60.0, snapshot.condAirInHumidityPct!!, 1e-9)
        assertEquals(48.0, snapshot.condAirOutHumidityPct!!, 1e-9)
        // Yleinen kosteusrooli täyttää vain yleisen kentän.
        assertNull(snapshot.humidityPct)
    }

    @Test
    fun `air side dew point roles are mapped to their own fields`() {
        val dewPointProbes = TestoLiveParser.parse(
            """
            {
              "4": {"DeviceId":"T605i","Serial":"4","DewPoint":"9,5°C"},
              "5": {"DeviceId":"T605i","Serial":"5","DewPoint":"3,2°C"},
              "6": {"DeviceId":"T605i","Serial":"6","DewPoint":"12,0°C"},
              "7": {"DeviceId":"T605i","Serial":"7","DewPoint":"18,4°C"}
            }
            """.trimIndent(),
        ).probes

        val roles = mapOf(
            TestoChannelKeys.key("4", "DewPoint") to ProbeRole.EvapAirInDewPoint,
            TestoChannelKeys.key("5", "DewPoint") to ProbeRole.EvapAirOutDewPoint,
            TestoChannelKeys.key("6", "DewPoint") to ProbeRole.CondAirInDewPoint,
            TestoChannelKeys.key("7", "DewPoint") to ProbeRole.CondAirOutDewPoint,
        )

        val snapshot = SensorMapper.map(dewPointProbes, roles)

        assertEquals(9.5, snapshot.evapAirInDewPointC!!, 1e-9)
        assertEquals(3.2, snapshot.evapAirOutDewPointC!!, 1e-9)
        assertEquals(12.0, snapshot.condAirInDewPointC!!, 1e-9)
        assertEquals(18.4, snapshot.condAirOutDewPointC!!, 1e-9)
        assertNull(snapshot.dewPointC)
    }

    @Test
    fun `general humidity role still fills the common field`() {
        val humidityProbes = TestoLiveParser.parse(
            """
            {"4": {"DeviceId":"T605i","Serial":"4","Humidity":"55%"}}
            """.trimIndent(),
        ).probes

        val snapshot = SensorMapper.map(humidityProbes, emptyMap())

        assertEquals(55.0, snapshot.humidityPct!!, 1e-9)
        assertNull(snapshot.evapAirInHumidityPct)
    }

    @Test
    fun `mittauspaikka maarita arvon avaimen`() {
        val multiProbes = TestoLiveParser.parse(
            """
            {
              "3": {"DeviceId":"T115i","Serial":"3","Temperature1":"21,4°C","Temperature2":"30,5°C"}
            }
            """.trimIndent(),
        ).probes
        val plan = parseMeasurementPlan(
            Json.parseToJsonElement(
                """
                {
                  "version": 1,
                  "mode": "rack",
                  "slots": [
                    {"id": "evap_outlet_1", "position": "evap_outlet", "index": 1},
                    {"id": "evap_outlet_2", "position": "evap_outlet", "index": 2}
                  ]
                }
                """.trimIndent(),
            ).jsonObject,
        )
        val slots = mapOf(
            TestoChannelKeys.key("3", "Temperature1") to "evap_outlet_1",
            TestoChannelKeys.key("3", "Temperature2") to "evap_outlet_2",
        )

        val snapshot = SensorMapper.map(multiProbes, emptyMap(), slots = slots, plan = plan)

        // Jokainen paikka lähetetään omalla avaimellaan.
        assertEquals(21.4, snapshot.slotValues["evap_outlet_1_c"]!!, 1e-9)
        assertEquals(30.5, snapshot.slotValues["evap_outlet_2_c"]!!, 1e-9)
        // Keskuskoneikossa on yksi yhteinen imuputki, joten perustason
        // imukaasun arvoa ei täydennetä ulostuloputken arvosta.
        assertNull(snapshot.tSuctionC)
    }

    @Test
    fun `sisakennon roolit mapataan omiin kenttiinsa`() {
        val coilProbes = TestoLiveParser.parse(
            """
            {
              "8": {"DeviceId":"T115i","Serial":"8","Temperature1":"36,5°C","Temperature2":"37,5°C"}
            }
            """.trimIndent(),
        ).probes
        val roles = mapOf(
            TestoChannelKeys.key("8", "Temperature1") to ProbeRole.IlpIndoorCoilStartTemperature,
            TestoChannelKeys.key("8", "Temperature2") to ProbeRole.IlpIndoorCoilEndTemperature,
        )

        val snapshot = SensorMapper.map(coilProbes, roles)

        assertEquals(36.5, snapshot.ilpIndoorCoilStartC!!, 1e-9)
        assertEquals(37.5, snapshot.ilpIndoorCoilEndC!!, 1e-9)
    }

    @Test
    fun `ilman mittausplanaia arvot kertyvat vanhoilla avaimilla`() {
        val multiProbes = TestoLiveParser.parse(
            """
            {
              "3": {"DeviceId":"T115i","Serial":"3","Temperature1":"21,4°C","Temperature2":"30,5°C"}
            }
            """.trimIndent(),
        ).probes
        val roles = mapOf(
            TestoChannelKeys.key("3", "Temperature1") to ProbeRole.SuctionTemperature,
        )

        val snapshot = SensorMapper.map(multiProbes, roles)

        assertEquals(21.4, snapshot.tSuctionC!!, 1e-9)
        assertTrue(snapshot.slotValues.isEmpty())
    }
}
