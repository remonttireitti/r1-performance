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
        val required = ProjectRequirements.required(project(equipment = "water_to_air_hp", evap = "air", cond = "water"))

        val roles = required.map { it.role }
        assertTrue(roles.contains(ProbeRole.EvapAirInTemperature))
        assertTrue(roles.contains(ProbeRole.EvapAirOutTemperature))
        assertTrue(roles.contains(ProbeRole.CondInTemperature))
        assertFalse(roles.contains(ProbeRole.EvapInTemperature))
    }

    @Test
    fun `electrical meter is always required`() {
        val roles = ProjectRequirements.required(project(electrical = false)).map { it.role }

        assertTrue(roles.contains(ProbeRole.ElectricalPower))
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

    @Test
    fun `direct side hides medium in and out options`() {
        val evap = fi.remonttireitti.r1.data.R1SideType.Direct
        val cond = fi.remonttireitti.r1.data.R1SideType.Water
        assertFalse(ProjectRequirements.allowsRole(ProbeRole.EvapInTemperature, evap, cond))
        assertFalse(ProjectRequirements.allowsRole(ProbeRole.EvapAirInTemperature, evap, cond))
        assertTrue(ProjectRequirements.allowsRole(ProbeRole.CondInTemperature, evap, cond))
        assertFalse(ProjectRequirements.allowsRole(ProbeRole.CondAirInTemperature, evap, cond))
        assertTrue(ProjectRequirements.allowsRole(ProbeRole.SuctionTemperature, evap, cond))
        val required = ProjectRequirements.required(project(equipment = "cold_room", evap = "direct", cond = "direct"))
        val roles = required.map { it.role }
        assertFalse(roles.contains(ProbeRole.EvapInTemperature))
        assertFalse(roles.contains(ProbeRole.EvapAirInTemperature))
        assertFalse(roles.contains(ProbeRole.CondInTemperature))
        assertFalse(roles.contains(ProbeRole.CondAirInTemperature))
    }

    @Test
    fun `without a project all medium roles stay available`() {
        assertTrue(ProjectRequirements.allowsRole(ProbeRole.EvapInTemperature, null, null))
        assertTrue(ProjectRequirements.allowsRole(ProbeRole.EvapAirInTemperature, null, null))
    }

    @Test
    fun `ilp project measures the physical channels without the indoor coil sensors`() {
        val project = project(equipment = "air_to_air_hp", evap = "air", cond = "air")
        val required = ProjectRequirements.required(project)

        // Sisäkennolla ei ole lämpötila-anturia, joten T7/T8 eivät ole
        // mittauspisteitä.
        assertEquals(
            listOf(
                ProbeRole.LowPressure,
                ProbeRole.SuctionTemperature,
                ProbeRole.ExpansionOutTemperature,
                ProbeRole.LiquidTemperature,
                ProbeRole.DischargeTemperature,
                ProbeRole.EvapAirInTemperature,
                ProbeRole.EvapAirOutTemperature,
                ProbeRole.ElectricalPower,
            ),
            required.map { it.role },
        )
        assertFalse(required.any { it.label.startsWith("T7") || it.label.startsWith("T8") })
    }

    @Test
    fun `ilp hides the indoor coil roles from the role menu`() {
        val evap = fi.remonttireitti.r1.data.R1SideType.Air
        val cond = fi.remonttireitti.r1.data.R1SideType.Air

        // ILP:n sisäkennolla ei ole lämpötila-anturia, joten T7/T8 eivät
        // ole ILP-projektin rooleja.
        assertFalse(
            ProjectRequirements.allowsRole(
                ProbeRole.IlpIndoorCoilStartTemperature,
                evap,
                cond,
                isIlp = true,
            ),
        )
        assertFalse(
            ProjectRequirements.allowsRole(
                ProbeRole.IlpIndoorCoilEndTemperature,
                evap,
                cond,
                isIlp = true,
            ),
        )
        // Muut lämpötilaroolit näkyvät ILP:lle edelleen.
        assertTrue(
            ProjectRequirements.allowsRole(
                ProbeRole.SuctionTemperature,
                evap,
                cond,
                isIlp = true,
            ),
        )
    }

    @Test
    fun `other equipment types keep the indoor coil roles in the role menu`() {
        val evap = fi.remonttireitti.r1.data.R1SideType.Water
        val cond = fi.remonttireitti.r1.data.R1SideType.Water

        assertTrue(
            ProjectRequirements.allowsRole(
                ProbeRole.IlpIndoorCoilStartTemperature,
                evap,
                cond,
                isIlp = false,
            ),
        )
        assertTrue(
            ProjectRequirements.allowsRole(
                ProbeRole.IlpIndoorCoilEndTemperature,
                evap,
                cond,
                isIlp = false,
            ),
        )
    }

    @Test
    fun `ilp project drops a saved indoor coil role`() {
        val ilp = project(equipment = "air_to_air_hp", evap = "air", cond = "air")
        val other = project(equipment = "ground_source_hp", evap = "brine", cond = "water")
        val roles = mapOf(
            "A#0" to ProbeRole.IlpIndoorCoilStartTemperature,
            "A#1" to ProbeRole.SuctionTemperature,
        )

        // ILP:lle kennon T7 ei kuulu, muille laitetyypeille se jää voimaan.
        val ilpRoles = ProjectRequirements.forProject(ilp, roles)
        assertFalse(ilpRoles.containsValue(ProbeRole.IlpIndoorCoilStartTemperature))
        assertTrue(ilpRoles.containsValue(ProbeRole.SuctionTemperature))
        assertEquals(roles, ProjectRequirements.forProject(other, roles))
    }

    @Test
    fun `ilp indoor coil sensors are not required nor missing`() {
        val project = project(equipment = "air_to_air_hp", evap = "air", cond = "air")
        val sensors = SensorSnapshot(
            pLowBarG = 3.5,
            tSuctionC = 5.0,
            tExpansionOutC = 6.0,
            tLiquidC = 38.0,
            tDischargeC = 40.0,
            evapAirInC = 20.0,
            evapAirOutC = 14.0,
            electricalPowerKw = 2.4,
        )

        val missing = ProjectRequirements.missing(project, emptyMap(), sensors)

        // Kaikki ILP:n mittauspisteet antavat arvon, joten mitään ei puutu.
        assertTrue(missing.isEmpty())
        assertTrue(ProjectRequirements.ready(project, emptyMap(), sensors))
    }
}
