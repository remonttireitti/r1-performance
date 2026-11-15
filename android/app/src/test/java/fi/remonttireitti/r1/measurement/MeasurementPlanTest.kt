package fi.remonttireitti.r1.measurement

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Mittauskokoonpanon jäsennyksen testit.
 *
 * Kokoonpano määritellään verkkokäyttöliittymässä ja se tallennetaan
 * projektin `measurement_setup`-sarakkeeseen. Avaimet ovat samat
 * Windowsilla, Androidilla ja webissä, joten testit lukitsevat myös
 * mittausavainten nimet.
 */
class MeasurementPlanTest {

    private fun json(raw: String) = Json.parseToJsonElement(raw).jsonObject

    @Test
    fun `kellollinen kokoonpano luetaan`() {
        val plan = parseMeasurementPlan(
            json(
                """
                {
                  "version": 1,
                  "mode": "rack",
                  "compressors": 2,
                  "evaporators": 2,
                  "slots": [
                    {"id": "suction_line_1", "position": "suction_line", "index": 1, "label": "Höyrystin 1 imu"},
                    {"id": "suction_line_2", "position": "suction_line", "index": 2, "label": "Höyrystin 2 imu"},
                    {"id": "evap_outlet_2", "position": "evap_outlet", "index": 2, "label": "Höyrystin 2 ulostulo"},
                    {"id": "discharge_line_1", "position": "discharge_line", "index": 1, "label": "Kompressori 1 kuumakaasu"},
                    {"id": "pressure_low", "position": "pressure_low", "index": 1, "label": "Matalapaine"}
                  ]
                }
                """.trimIndent(),
            ),
        )

        assertNotNull(plan)
        plan!!
        assertEquals("rack", plan.mode)
        assertEquals(2, plan.compressors)
        assertEquals(2, plan.evaporators)
        // Keskuskoneikossa on yksi yhteinen imuputki, joten höyrystimen omat
        // imuputket pudotetaan.
        assertEquals(3, plan.slots.size)
        assertEquals("Höyrystin 2 ulostulo", plan.slots[0].label)
        assertEquals("evap_outlet_2", plan.slots[0].id)
        assertEquals(2, plan.slots[0].index)
        assertEquals(plan.slots.none { it.position == "suction_line" }, true)
    }

    @Test
    fun `puuttuva sarake tarkoittaa ettei kokoonpanoa ole`() {
        assertNull(parseMeasurementPlan(null))
    }

    @Test
    fun `tyhja kokoonpano tarkoittaa ettei kokoonpanoa ole`() {
        assertNull(parseMeasurementPlan(json("{}")))
    }

    @Test
    fun `paikattomuus tarkoittaa ettei kokoonpanoa ole`() {
        assertNull(parseMeasurementPlan(json("""{"version": 1, "mode": "rack"}""")))
    }

    @Test
    fun `tuntemat tehtavat ohitetaan`() {
        val plan = parseMeasurementPlan(
            json(
                """
                {
                  "version": 1,
                  "mode": "single",
                  "slots": [
                    {"id": "x", "position": "unknown_task", "index": 1, "label": "mitätön"},
                    {"id": "liquid_line_1", "position": "liquid_line", "index": 1, "label": "Nestelinja"}
                  ]
                }
                """.trimIndent(),
            ),
        )

        assertNotNull(plan)
        assertEquals(1, plan!!.slots.size)
        assertEquals("liquid_line_1", plan.slots[0].id)
    }

    @Test
    fun `usean instanssin avaimet ovat omia avaimiaan`() {
        val plan = parseMeasurementPlan(
            json(
                """
                {
                  "version": 1,
                  "mode": "rack",
                  "slots": [
                    {"id": "suction_line_1", "position": "suction_line", "index": 1},
                    {"id": "suction_line_2", "position": "suction_line", "index": 2},
                    {"id": "suction_line_3", "position": "suction_line", "index": 3},
                    {"id": "discharge_line_2", "position": "discharge_line", "index": 2},
                    {"id": "evap_coil_2", "position": "evap_coil", "index": 2},
                    {"id": "cond_coil_2", "position": "cond_coil", "index": 2},
                    {"id": "evap_outlet_1", "position": "evap_outlet", "index": 1},
                    {"id": "evap_outlet_2", "position": "evap_outlet", "index": 2},
                    {"id": "suction_header_1", "position": "suction_header", "index": 1}
                  ]
                }
                """.trimIndent(),
            ),
        )

        assertNotNull(plan)
        val keys = plan!!.slots.map { it.key }
        // Keskuskoneikon omat imuputket pudotetaan: koneikossa on yksi yhteinen
        // imuputki ja tulistus mitataan ulostuloputkesta.
        assertEquals(6, keys.size)
        assertEquals("t_discharge_2_c", keys[0])
        assertEquals("evap_coil_2_c", keys[1])
        assertEquals("cond_coil_2_c", keys[2])
        // Ulostuloputki on aina oma avain, vaikka se olisi ensimmäinen.
        assertEquals("evap_outlet_1_c", keys[3])
        assertEquals("evap_outlet_2_c", keys[4])
        assertEquals("t_suction_header_c", keys[5])
    }

    @Test
    fun `jarjenumero rajataan tehtavan sallimaan maksimiin`() {
        val plan = parseMeasurementPlan(
            json(
                """
                {
                  "version": 1,
                  "mode": "rack",
                  "slots": [
                    {"id": "evap_outlet_9", "position": "evap_outlet", "index": 9},
                    {"id": "pressure_low_4", "position": "pressure_low", "index": 4},
                    {"id": "evap_outlet_0", "position": "evap_outlet", "index": 0}
                  ]
                }
                """.trimIndent(),
            ),
        )

        assertNotNull(plan)
        assertEquals(6, plan!!.slots[0].index)
        // Paineella on vain yksi instanssi.
        assertEquals(1, plan.slots[1].index)
        assertEquals(1, plan.slots[2].index)
    }

    @Test
    fun `mittausavaimet ovat samat kuin verkkokayttoliittymassa`() {
        assertEquals("p_low_barg", MeasurementPositions.key("pressure_low", 1))
        assertEquals("p_high_barg", MeasurementPositions.key("pressure_high", 1))
        assertEquals("t_suction_header_c", MeasurementPositions.key("suction_header", 1))
        assertEquals("t_suction_c", MeasurementPositions.key("suction_line", 1))
        assertEquals("t_suction_2_c", MeasurementPositions.key("suction_line", 2))
        assertEquals("t_discharge_c", MeasurementPositions.key("discharge_line", 1))
        assertEquals("t_discharge_2_c", MeasurementPositions.key("discharge_line", 2))
        assertEquals("t_liquid_c", MeasurementPositions.key("liquid_line", 1))
        assertEquals("evap_outlet_1_c", MeasurementPositions.key("evap_outlet", 1))
        assertEquals("evap_coil_c", MeasurementPositions.key("evap_coil", 1))
        assertEquals("evap_coil_2_c", MeasurementPositions.key("evap_coil", 2))
        assertEquals("cond_coil_c", MeasurementPositions.key("cond_coil", 1))
        assertEquals("cond_coil_2_c", MeasurementPositions.key("cond_coil", 2))
        assertEquals("evap_in_c", MeasurementPositions.key("evap_in", 1))
        assertEquals("evap_out_c", MeasurementPositions.key("evap_out", 1))
        assertNull(MeasurementPositions.key("tuntematon", 1))
    }
}
