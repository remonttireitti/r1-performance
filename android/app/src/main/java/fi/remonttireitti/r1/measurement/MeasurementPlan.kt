package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.testo.ChannelKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Mittauspaikka: tehtävä, sen järjestysnumero ja käyttäjän antama nimi.
 *
 * Paikka on mittauskokoonpanon yksikkö: yksi imuputki, yksi kuumakaasu tai
 * yksi kenno. Keskuskoneikossa sama tehtävä toistuu usealla kompressorilla ja
 * usealla höyrystimellä, joten paikalle kuuluu myös järjestysnumero.
 *
 * @param id paikan tunnus (tehtävä ja järjestysnumero, esim. `suction_line_2`)
 * @param position tehtävä (esim. `suction_line`)
 * @param index järjestysnumero tehtävän sisällä (1 = ensimmäinen)
 * @param label käyttäjän antama nimi (esim. "Höyrystin 2 imu")
 * @param key mittausavain, jolla arvo lähetetään (esim. `t_suction_2_c`)
 */
data class MeasurementSlot(
    val id: String,
    val position: String,
    val index: Int,
    val label: String,
    val key: String,
)

/**
 * Mittauskokoonpano: projektin mittauspaikat ja piirin rakenne.
 *
 * Kokoonpano määritellään BC Smartapp -verkkokäyttöliittymässä ja se
 * tallennetaan projektin `measurement_setup`-sarakkeeseen. Tabletti hakee
 * saman tiedon ja käyttää sitä kahdella tavalla:
 *   - käyttäjä valitsee anturikanavalle mittauspaikan,
 *   - kunkin paikan arvo lähetetään omalla mittausavaimellaan.
 *
 * @param mode piirin tila (`single` tai `rack`)
 * @param compressors kompressorien määrä piirissä
 * @param evaporators höyrystimien määrä piirissä
 * @param slots mittauspaikat
 */
data class MeasurementPlan(
    val mode: String,
    val compressors: Int,
    val evaporators: Int,
    val slots: List<MeasurementSlot>,
) {
    /** Paikka tunnuksella. */
    fun slotById(id: String): MeasurementSlot? = slots.firstOrNull { it.id == id }

    /** Paikat tehtävän mukaan (järjestysnumeren mukaan). */
    fun slotsOf(position: String): List<MeasurementSlot> =
        slots.filter { it.position == position }.sortedBy { it.index }
}

/**
 * Mittauspaikkojen tehtävät ja niiden mittausavaimet.
 *
 * Avaimet ovat samat Windowsilla, Androidilla ja webissä, joten sama arvo
 * löytyy molemmilta aloilta. Ensimmäinen instanssi käyttää vanhaa avainta
 * (`t_suction_c`), joten yksipiiriset projektit jatkavat ennallaan.
 */
object MeasurementPositions {

    /** Tehtävän tiedot. */
    data class Meta(
        /** Tehtävän tunnus. */
        val id: String,
        /** Nimi suomeksi (käytetään, kun käyttäjä ei ole antanut omaa). */
        val label: String,
        /** Mittayksikkö. */
        val unit: String,
        /** Kuinka monta kertaa tehtävä voi toistua. */
        val max: Int,
        /** Vastaava anturinrooli (null, kun tehtävällä ei ole omaa roolia). */
        val role: ProbeRole?,
        /** Anturikanavan tyyppi, jolle tehtävä sopii. */
        val kind: ChannelKind,
    )

    /** Kaikki tehtävät. */
    val ALL: List<Meta> = listOf(
        Meta("pressure_low", "Matalapaine (imukollektori)", "bar(g)", 1, ProbeRole.LowPressure, ChannelKind.Pressure),
        Meta("pressure_high", "Korkeapaine (lauhdutin)", "bar(g)", 1, ProbeRole.HighPressure, ChannelKind.Pressure),
        Meta("suction_header", "Yhteinen imuputki (konehuone)", "°C", 1, ProbeRole.SuctionTemperature, ChannelKind.Temperature),
        Meta("suction_line", "Höyrystimen imuputki", "°C", 6, ProbeRole.SuctionTemperature, ChannelKind.Temperature),
        Meta("discharge_line", "Kompressorin kuumakaasu", "°C", 4, ProbeRole.DischargeTemperature, ChannelKind.Temperature),
        Meta("liquid_line", "Nestelinja", "°C", 1, ProbeRole.LiquidTemperature, ChannelKind.Temperature),
        Meta("evap_outlet", "Höyrystimen ulostuloputki", "°C", 6, null, ChannelKind.Temperature),
        Meta("evap_coil", "Höyrystimen kenno", "°C", 6, ProbeRole.EvapCoilTemperature, ChannelKind.Temperature),
        Meta("cond_coil", "Lauhduttimen kenno", "°C", 4, ProbeRole.CondCoilTemperature, ChannelKind.Temperature),
        Meta("evap_in", "Höyrystimen ilma tai vesi sisään", "°C", 1, ProbeRole.EvapInTemperature, ChannelKind.Temperature),
        Meta("evap_out", "Höyrystimen ilma tai vesi ulos", "°C", 1, ProbeRole.EvapOutTemperature, ChannelKind.Temperature),
    )

    /** Tehtävät, jotka sopivat anturikanavan tyyppiin. */
    fun ofKind(kind: ChannelKind): List<Meta> = ALL.filter { it.kind == kind }

    /** Tehtävän tiedot tunnuksella. */
    fun meta(position: String): Meta? = ALL.firstOrNull { it.id == position }

    /** Tehtävän nimi (käyttäjän antamaa nimeä ei käytetä tässä). */
    fun label(position: String): String = meta(position)?.label ?: position

    /** Tehtävän mittayksikkö. */
    fun unit(position: String): String = meta(position)?.unit ?: ""

    /** Tehtävän vastaava anturinrooli. */
    fun role(position: String): ProbeRole? = meta(position)?.role

    /**
     * Mittausavain tehtävälle ja järjestysnumerolle.
     *
     * Ensimmäinen instanssi käyttää vanhaa avainta, jotta yksipiiriset
     * projektit ja raportit toimivat muuttumatta. Myöhemmät instanssit saavat
     * järjenumeron avaimen perään.
     *
     * @param position tehtävä
     * @param index järjestysnumero (1 = ensimmäinen)
     * @return mittausavain tai null, jos tehtävä on tuntematon
     */
    fun key(position: String, index: Int): String? {
        val safeIndex = if (index < 1) 1 else index
        return when (position) {
            "pressure_low" -> "p_low_barg"
            "pressure_high" -> "p_high_barg"
            "suction_header" -> "t_suction_header_c"
            "suction_line" -> tempKey("t_suction", safeIndex)
            "discharge_line" -> tempKey("t_discharge", safeIndex)
            "liquid_line" -> "t_liquid_c"
            // Ulostuloputki on aina oma avain, vaikka se olisi ensimmäinen.
            "evap_outlet" -> "evap_outlet_${safeIndex}_c"
            "evap_coil" -> tempKey("evap_coil", safeIndex)
            "cond_coil" -> tempKey("cond_coil", safeIndex)
            "evap_in" -> "evap_in_c"
            "evap_out" -> "evap_out_c"
            else -> null
        }
    }

    /** Lämpötilan avain: ensimmäinen instanssi käyttää vanhaa avainta. */
    private fun tempKey(base: String, index: Int): String =
        if (index <= 1) "${base}_c" else "${base}_${index}_c"
}

/**
 * Mittauspaikan arvo viimeisestä mittauksesta.
 *
 * Paikoilla on omat avaimet, joten arvo löytyy niiden avulla. Ensimmäisen
 * instanssin avain on sama kuin vanhan kokoonpanon avain, joten siinä
 * voidaan käyttää myös perusarvoa.
 *
 * @param slot mittauspaikka
 * @param sensors viimeisin anturilukema
 * @return arvo tai null, jos paikassa ei ole arvoa
 */
fun slotValue(slot: MeasurementSlot, sensors: SensorSnapshot): Double? {
    sensors.slotValues[slot.key]?.let { return it }
    if (slot.index != 1) return null
    return when (slot.position) {
        "pressure_low" -> sensors.pLowBarG
        "pressure_high" -> sensors.pHighBarG
        "suction_line" -> sensors.tSuctionC
        "discharge_line" -> sensors.tDischargeC
        "liquid_line" -> sensors.tLiquidC
        "evap_coil" -> sensors.evapCoilC
        "cond_coil" -> sensors.condCoilC
        "evap_in" -> sensors.evapInC
        "evap_out" -> sensors.evapOutC
        else -> null
    }
}

/**
 * Lukee projektin mittauskokoonpanon.
 *
 * Tyhjä tai puuttuva sarake tarkoittaa, ettei kokoonpanoa ole määritelty:
 * tabletti toimii silloin vanhalla tavalla. Tuntematon tehtävä ohitetaan,
 * joten yksi virheellinen paikka ei kaada koko kokoonpanoa.
 *
 * @param raw projektin `measurement_setup`-sarake
 * @return mittausplani tai null, jos kokoonpanoa ei ole
 */
fun parseMeasurementPlan(raw: JsonObject?): MeasurementPlan? {
    if (raw == null) return null
    val rows = raw["slots"] as? JsonArray ?: return null
    if (rows.isEmpty()) return null

    val mode = (raw["mode"] as? JsonPrimitive)?.contentOrNull?.trim()
        ?.takeIf { it == "rack" } ?: "single"
    val compressors = (raw["compressors"] as? JsonPrimitive)?.intOrNull?.coerceAtLeast(1) ?: 1
    val evaporators = (raw["evaporators"] as? JsonPrimitive)?.intOrNull?.coerceAtLeast(1) ?: 1

    val slots = mutableListOf<MeasurementSlot>()
    val seen = mutableSetOf<String>()
    for (row in rows) {
        val item = row as? JsonObject ?: continue
        val position = (item["position"] as? JsonPrimitive)?.contentOrNull?.trim() ?: continue
        val meta = MeasurementPositions.meta(position) ?: continue
        // Keskuskoneikossa on yksi yhteinen imuputki, joten höyrystimen omat
        // imuputket pudotetaan. Sama sääntö kuin webissä ja Windowsilla.
        if (mode == "rack" && meta.id == "suction_line") continue
        val index = ((item["index"] as? JsonPrimitive)?.intOrNull ?: 1)
            .coerceIn(1, meta.max)
        val id = "${meta.id}_$index"
        if (!seen.add(id)) continue
        val label = (item["label"] as? JsonPrimitive)?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() } ?: meta.label
        val key = MeasurementPositions.key(meta.id, index) ?: continue
        slots.add(MeasurementSlot(id = id, position = meta.id, index = index, label = label, key = key))
    }
    if (slots.isEmpty()) return null
    return MeasurementPlan(
        mode = mode,
        compressors = compressors,
        evaporators = evaporators,
        slots = slots,
    )
}
