package fi.remonttireitti.r1.data

import fi.remonttireitti.r1.measurement.ProbeRoleReport
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * bc-smartappin (Supabase) kirjautumisen ja datan muotoilut.
 *
 * Tablet-sovellus ei käytä omaa pilvipalvelinta, vaan lähettää datan
 * suoraan bc-smartappiin, jossa sama yritys näkee mittaukset.
 */

/** Supabase-kirjautumisen vastaus. */
@Serializable
data class SupabaseAuthResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long,
    @SerialName("token_type") val tokenType: String = "bearer",
    val user: SupabaseUser? = null,
)

/** Kirjautuneen käyttäjän perustiedot. */
@Serializable
data class SupabaseUser(
    val id: String,
    val email: String? = null,
)

/** Käyttäjän yritys. */
@Serializable
data class SupabaseProfile(
    val id: String,
    @SerialName("company_id") val companyId: String? = null,
    /** Asiakasportaalissa käyttäjä on sidottu yhteen asiakkaaseen. */
    @SerialName("customer_id") val customerId: String? = null,
    val full_name: String? = null,
    val role: String? = null,
)

/**
 * Yksi mittausbc-smartappiin lähetettävä näyte.
 *
 * Kentät vastaavat bc-smartappin `r1_device_readings`-taulua:
 * `sample_id`, `recorded_at`, `payload`, `calculated`.
 */
@Serializable
data class R1Reading(
    @SerialName("sample_id") val sampleId: String,
    @SerialName("recorded_at") val recordedAt: String,
    val payload: Map<String, Double?> = emptyMap(),
    val calculated: Map<String, Double?> = emptyMap(),
)

/** Laiterekisterin rivi (bc-smartappin `r1_devices`). */
@Serializable
data class DeviceRow(
    val id: String,
    val name: String? = null,
    @SerialName("hardware_id") val hardwareId: String? = null,
)

/** Laiterekisteröinnin vastaus. */
@Serializable
data class DeviceRegistration(
    @SerialName("device_id") val deviceId: String,
    @SerialName("hardware_id") val hardwareId: String,
    @SerialName("device_key") val deviceKey: String,
    val name: String? = null,
)

/** Lähetyspyynnön runko. */
@Serializable
data class IngestRequest(
    @SerialName("hardware_id") val hardwareId: String,
    @SerialName("firmware_version") val firmwareVersion: String? = null,
    val readings: List<R1Reading> = emptyList(),
    @SerialName("probe_roles") val probeRoles: List<ProbeRoleReport> = emptyList(),
    /** Mittausprojekti, johon näytteet tallennetaan. */
    @SerialName("project_id") val projectId: String? = null,
    /**
     * Live-lähetys: lukemat näkyvät pilvessä, mutta niitä ei tallenneta
     * projektiin. Historia syntyy vasta tallennusjakson aikana.
     */
    @SerialName("live_only") val liveOnly: Boolean = false,
)

/** Ingestin vastaus. */
@Serializable
data class IngestResponse(
    val accepted: Int = 0,
    @SerialName("hardware_id") val hardwareId: String? = null,
)

/**
 * Palvelimen laskeman analyysin yksi havainto.
 *
 * Analyysi lasketaan palvelimella samalla koodilla kuin
 * verkkokäyttöliittymässä, jossa on kompressorikatalogi ja kylmäaineen
 * fyysiset ominaisuudet. Tasot ovat samat kuin verkkokäyttöliittymässä.
 *
 * @param level tarkkuusaste: warning, note tai limitation
 * @param title otsikko
 * @param explanation selitys
 */
@Serializable
data class R1AssessmentItem(
    val level: String = "note",
    val title: String = "",
    val explanation: String = "",
    /** Ongelman luonne: measurement, functional tai tyhjä. */
    val kind: String? = null,
    /** Viitearvo: mitä mitattujen arvojen pitäisi olla. */
    val reference: String? = null,
    /** Korjausehdotus: mitä on tehtävä, jotta ongelma poistuu. */
    val action: String? = null,
)

/**
 * Palvelimen analyysivastaus.
 *
 * @param ok onko laskenta onnistunut
 * @param recordedAt viimeisimmän lukeman ajankohta
 * @param source mistä lukema otettiin: laite tai projekti
 * @param assessment analyysin havainnot
 */
@Serializable
data class R1AssessmentResponse(
    val ok: Boolean = false,
    @SerialName("recorded_at") val recordedAt: String? = null,
    val source: String? = null,
    val assessment: List<R1AssessmentItem> = emptyList(),
)

/**
 * Analyysipyynnön runko.
 *
 * @param projectId mittausprojekti
 * @param hardwareId laitteen tunnus
 */
@Serializable
data class AssessRequest(
    @SerialName("project_id") val projectId: String,
    @SerialName("hardware_id") val hardwareId: String,
)

/** Json-instanssi bc-smartapp-yhteyksiin. */
val supabaseJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}
