package fi.remonttireitti.r1.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * bc-smartappin R1-mittausprojektit ja asiakkaat.
 *
 * Rakenteen kentät vastaavat bc-smartappin `r1_projects` ja `customers`
 * -tauluja sekä verkkokäyttöliittymän lomakkeita, jotta tabletilla tehty
 * mittaus näkyy web-käyttöliittymässä täsmälleen samassa muodossa.
 */

/** Mittausprojekti bc-smartappissa. */
@Serializable
data class R1Project(
    val id: String,
    @SerialName("company_id") val companyId: String = "",
    @SerialName("customer_id") val customerId: String? = null,
    @SerialName("device_id") val deviceId: String? = null,
    val name: String,
    @SerialName("site_label") val siteLabel: String? = null,
    @SerialName("equipment_type") val equipmentType: String = R1EquipmentType.GroundSourceHp.value,
    val refrigerant: String = "R410A",
    @SerialName("evap_side_type") val evapSideType: String = R1SideType.Brine.value,
    @SerialName("cond_side_type") val condSideType: String = R1SideType.Water.value,
    @SerialName("electrical_enabled") val electricalEnabled: Boolean = true,
    /**
     * Projektiin valittu kompressori katalogista.
     *
     * Valinta tehdään verkkokäyttöliittymässä, jossa katalogi on. Sovellus
     * lukee kompressorin tiedot katalogista ja käyttää niitä kylmäaineen
     * massavirran laskentaan.
     */
    @SerialName("compressor_model_id") val compressorModelId: String? = null,
    /**
     * Mitataanko kylmäaineen korkeapaine.
     *
     * Ilmalämpöpumpuissa korkeapaine jää usein mittaamatta: pienissä
     * laitteissa anturia ei ole lainkaan. null tarkoittaa, ettei valintaa ole
     * tehty ja laite päättää itse laitetyypin mukaan.
     */
    @SerialName("high_pressure_measured") val highPressureMeasured: Boolean? = null,
    @SerialName("evap_flow_l_min") val evapFlowLMin: Double = 18.0,
    @SerialName("cond_flow_l_min") val condFlowLMin: Double = 18.0,
    @SerialName("evap_airflow_m3h") val evapAirflowM3h: Double = 0.0,
    @SerialName("cond_airflow_m3h") val condAirflowM3h: Double = 0.0,
    @SerialName("evap_fluid_cp") val evapFluidCp: Double = 4.186,
    @SerialName("cond_fluid_cp") val condFluidCp: Double = 4.186,
    val status: String = "active",
    val notes: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    /**
     * Projektin käsinsyötetyt mittauspisteet.
     *
     * Arvot täydentävät antureita: arvoa käytetään vain, kun mittarilta ei
     * tule lukemaa. Käyttäjän sovellukseen syöttämä arvo voittaa nämä.
     */
    @SerialName("manual_points")
    @Serializable(with = ManualPointsSerializer::class)
    val manualPoints: Map<String, Double> = emptyMap(),
)

/**
 * Projektin käsinsyötetyt mittauspisteet.
 *
 * Web-käyttöliittymä tallentaa arvot JSON-objektina, jossa avain on
 * mittauspisteen avain ja arvo on luku. Lukemattomat arvot ohitetaan, jotta
 * yksi virheellinen arvo ei kaada koko projektilistan latausta.
 */
object ManualPointsSerializer : KSerializer<Map<String, Double>> {
    private val delegate = MapSerializer(String.serializer(), Double.serializer())

    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun deserialize(decoder: Decoder): Map<String, Double> {
        val jsonDecoder = decoder as? JsonDecoder ?: return emptyMap()
        val obj = jsonDecoder.decodeJsonElement() as? JsonObject ?: return emptyMap()
        return obj.mapNotNull { (key, value) ->
            val number = (value as? JsonPrimitive)?.doubleOrNull
            if (number != null && number.isFinite()) key to number else null
        }.toMap()
    }

    override fun serialize(encoder: Encoder, value: Map<String, Double>) {
        delegate.serialize(encoder, value)
    }
}

/**
 * Mitataanko kylmäaineen korkeapaine tässä projektissa.
 *
 * Projektin valinta ohittaa oletuksen. Ilmalämpöpumpuissa korkeapainetta
 * ei oletuksena mitata, koska se jää usein mittaamatta.
 */
fun R1Project.measuresHighPressure(): Boolean =
    highPressureMeasured ?: (equipmentType != "air_to_water_hp")

/**
 * Onko projekti ilmalämpöpumppu (ILP).
 *
 * Vain ILP:ssä mitataan lämmitystoiminto: lämmityksessä lämpöteho mitataan
 * siseyksikön ilmalta ja kylmäaineen korkeapaine jää usein mittaamatta.
 */
fun R1Project.supportsHeatingMode(): Boolean = equipmentType == "air_to_water_hp"

/** Uuden mittausprojektin tiedot. */data class R1ProjectDraft(
    val name: String,
    val customerId: String? = null,
    val deviceId: String? = null,
    val siteLabel: String? = null,
    val equipmentType: R1EquipmentType = R1EquipmentType.GroundSourceHp,
    val refrigerant: String = "R410A",
    val evapSideType: R1SideType = R1SideType.Brine,
    val condSideType: R1SideType = R1SideType.Water,
    val electricalEnabled: Boolean = true,
    val evapFlowLMin: Double = 15.0,
    val condFlowLMin: Double = 15.0,
    val evapAirflowM3h: Double = 0.0,
    val condAirflowM3h: Double = 0.0,
    val notes: String? = null,
)

/** Asiakas bc-smartappissa. */
@Serializable
data class R1Customer(
    val id: String,
    val name: String,
    val email: String? = null,
    val phone: String? = null,
    val address: String? = null,
    val city: String? = null,
    val notes: String? = null,
)

/** Uuden asiakkaan tiedot. */
data class R1CustomerDraft(
    val name: String,
    val email: String? = null,
    val phone: String? = null,
    val address: String? = null,
    val city: String? = null,
    val notes: String? = null,
)

/**
 * Laitetyyppi eli mittausprojektin laite.
 *
 * Arvot ovat samat kuin bc-smartappin verkkokäyttöliittymässä, jotta
 * molemmissa näkyvät samat valinnat.
 */
enum class R1EquipmentType(
    val value: String,
    val label: String,
    val defaultEvapSide: R1SideType,
    val defaultCondSide: R1SideType,
) {
    AirToWaterHp("air_to_water_hp", "Ilmalämpöpumppu (ILP)", R1SideType.Air, R1SideType.Water),
    WaterToAirHp("water_to_air_hp", "Vesi-ilmalämpöpumppu (VILP)", R1SideType.Water, R1SideType.Air),
    GroundSourceHp("ground_source_hp", "Maalämpöpumppu (MLP)", R1SideType.Brine, R1SideType.Water),
    ExhaustAirHp("exhaust_air_hp", "Poistoilmalämpöpumppu (PILP)", R1SideType.Direct, R1SideType.Water),
    Chiller("chiller", "Vedenjäähdytyskone (VJK)", R1SideType.Water, R1SideType.Water),
    AirConditioner("air_conditioner", "Vakioilmastointikone (VIK)", R1SideType.Direct, R1SideType.Water),
    ColdRoom("cold_room", "Kylmiö", R1SideType.Direct, R1SideType.Direct),
    Freezer("freezer", "Pakastin", R1SideType.Direct, R1SideType.Direct),
    Custom("custom", "Muu laite", R1SideType.Water, R1SideType.Water),
    ;

    companion object {
        fun fromValue(value: String?): R1EquipmentType =
            entries.firstOrNull { it.value == value } ?: GroundSourceHp
    }
}

/** Imu- tai lauhdutuspuolen väliaine. */
enum class R1SideType(val value: String, val label: String) {
    Water("water", "Vesi"),
    Glycol("glycol", "Vesi/glykoli"),
    Brine("brine", "Keruuliuos"),
    Air("air", "Ilma"),
    Direct("direct", "Suora kylmäaine-ilma"),
    ;

    /** Onko väliaine ilma (tällöin tarvitaan ilmamäärä m³/h). */
    val isAir: Boolean get() = this == Air || this == Direct

    /** Välaineen lämpökapasiteetti (kJ/kg·K). */
    val fluidCp: Double
        get() = when (this) {
            Brine -> 3.8
            Glycol -> 3.7
            else -> 4.186
        }

    companion object {
        fun fromValue(value: String?): R1SideType =
            entries.firstOrNull { it.value == value } ?: Water
    }
}

/** Kylmäaineet, joita bc-smartapp tukee. */
val R1_REFRIGERANTS = listOf("R410A", "R32", "R290", "R134a", "R407C")
