package fi.remonttireitti.r1.measurement

/**
 * Mittausantureiden luotettavuus analysaattorin tulokseen.
 *
 * R1 Mittarissa lämpötilat mitataan Testo-antureilla, joten analysaattorin
 * tuloksen luotettavuus on yli 80 %. Laatukamaversiossa on omat
 * PT1000-lämpötilamittarit, jolloin luotettavuus on markkinointiväitteitä
 * vastaavalla tasolla.
 */
object ReliabilityNotice {

    /** Ilmoitus analysaattorin tuloksen luotettavuudesta Testo-antureilla. */
    const val TESTO = "Testo-lämpötila-antureilla analysaatorin tuloksen luotettavuus on yli 80 %."

    /** Kaikki lämpötila-antureiden roolit. */
    private val temperatureRoles: List<ProbeRole> =
        SensorStatus.refrigerantTempRoles + SensorStatus.waterTempRoles + SensorStatus.airTempRoles

    /**
     * Onko lämpötila-anturi yhdistetty.
     *
     * R1-laitteen lämpötila-anturit ovat Testo-antureita, joten yhdistynyt
     * lämpötila-anturi tarkoittaa Testo-anturin olevan käytössä.
     *
     * @param channelRoles kanavakohtaiset roolit (avain: `sarja#kanava`)
     * @param sensors viimeisin anturilukema
     * @return true, kun ainakin yksi lämpötila-anturi on yhdistetty
     */
    fun testoTemperatureConnected(
        channelRoles: Map<String, ProbeRole>,
        sensors: SensorSnapshot,
    ): Boolean {
        val assigned = channelRoles.values.toSet()
        return temperatureRoles.any { role ->
            role in assigned && SensorStatus.valueOf(role, sensors) != null
        }
    }
}
