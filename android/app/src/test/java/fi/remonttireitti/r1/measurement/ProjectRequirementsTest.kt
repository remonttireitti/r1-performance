package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.data.R1Project
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mittausprojektin anturivaatimusten testit.
 *
 * Vaatimukset määritellään web-käyttöliittymässä, mutta sama logiikka on
 * tabletilla: mittausta ei tallenneta ennen kuin projektin anturit ovat
 * paikallaan.
 */
class ProjectRequirementsTest {

    private fun project(
        equipment: String = "ground_source_hp",
        evap: String = "brine",
        cond: String = "water",
        electrical: Boolean = false,
    ) = R1Project(
        id = "project-1",
        name = "Maalämpöpumpun toiminta testaus",
        equipmentType = equipment,
        evapSideType = evap,
        condSideType = cond,
        electricalEnabled = electrical,
    )

    private fun assignedRoles(vararg pairs: Pair<ProbeRole, Double>): Map<String, ProbeRole> =
        pairs.mapIndexed { index, (role, _) -> "A#$index" to role }.toMap()

    @Test
    fun `core sensors are always required`() {
        val required = ProjectRequirements.required(project())

        val roles = required.map { it.role }
        assertTrue(roles.contains(ProbeRole.LowPressure))
        assertTrue(roles.contains(ProbeRole.HighPressure))
        assertTrue(roles.contains(ProbeRole.SuctionTemperature))
        assertTrue(roles.contains(ProbeRole.DischargeTemperature))
        assertTrue(roles.contains(ProbeRole.LiquidTemperature))
    }

    @Test
    fun `liquid sides require liquid temperatures`() {
        val required = ProjectRequirements.required(project(evap = "brine", cond = "water"))

        val roles = required.map { it.role }
        assertTrue(roles.contains(ProbeRole.EvapInTemperature))
        assertTrue(roles.contains(ProbeRole.EvapOutTemperature))
        assertTrue(roles.contains(ProbeRole.CondInTemperature))
        assertTrue(roles.contains(ProbeRole.CondOutTemperature))
        assertFalse(roles.contains(ProbeRole.EvapAirInTemperature))
    }

    @Test
    fun `air side requires air temperatures`() {
        val required = ProjectRequirements.required(project(equipment = "air_to_water_hp", evap = "air", cond = "water"))

        val roles = required.map { it.role }
        assertTrue(roles.contains(ProbeRole.EvapAirInTemperature))
        assertTrue(roles.contains(ProbeRole.EvapAirOutTemperature))
        assertTrue(roles.contains(ProbeRole.CondInTemperature))
        assertFalse(roles.contains(ProbeRole.EvapInTemperature))
    }

    @Test
    fun `electrical meter is required only when electrical measurement is on`() {
        val without = ProjectRequirements.required(project(electrical = false))
        val with = ProjectRequirements.required(project(electrical = true))

        assertFalse(without.map { it.role }.contains(ProbeRole.ElectricalPower))
        assertTrue(with.map { it.role }.contains(ProbeRole.ElectricalPower))
    }

    @Test
    fun `missing sensors are reported until every sensor gives a value`() {
        val project = project(electrical = true)
        val required = ProjectRequirements.required(project)

        // Yksi kanava on olemassa, mutta ilman arvoa.
        val sensors = SensorSnapshot(pLowBarG = 3.5)
        val assigned = assignedRoles(
            ProbeRole.LowPressure to 3.5,
            ProbeRole.HighPressure to 12.0,
            ProbeRole.SuctionTemperature to 5.0,
            ProbeRole.DischargeTemperature to 40.0,
            ProbeRole.LiquidTemperature to 30.0,
            ProbeRole.EvapInTemperature to 8.0,
            ProbeRole.EvapOutTemperature to 4.0,
            ProbeRole.CondInTemperature to 30.0,
            ProbeRole.CondOutTemperature to 35.0,
        )

        val missing = ProjectRequirements.missing(project, assigned, sensors)
        assertTrue(missing.any { it.role == ProbeRole.ElectricalPower })
        assertTrue(missing.any { it.role == ProbeRole.HighPressure })
        assertFalse(ProjectRequirements.ready(project, assigned, sensors))

        // Kaikki arvot paikallaan: sähkömittari mukaan lukien.
        val complete = SensorSnapshot(
            pLowBarG = 3.5,
            pHighBarG = 12.0,
            tSuctionC = 5.0,
            tDischargeC = 40.0,
            tLiquidC = 30.0,
            evapInC = 8.0,
            evapOutC = 4.0,
            condInC = 30.0,
            condOutC = 35.0,
            electricalPowerKw = 2.4,
        )
        val completeRoles = assigned + mapOf("B#1" to ProbeRole.ElectricalPower)

        assertTrue(ProjectRequirements.missing(project, completeRoles, complete).isEmpty())
        assertTrue(ProjectRequirements.ready(project, completeRoles, complete))
    }

    @Test
    fun `sensor without a role counts as missing`() {
        val project = project()
        val sensors = SensorSnapshot(pLowBarG = 3.5, pHighBarG = 12.0)

        val missing = ProjectRequirements.missing(project, emptyMap(), sensors)

        assertTrue(missing.any { it.role == ProbeRole.LowPressure })
    }
}
