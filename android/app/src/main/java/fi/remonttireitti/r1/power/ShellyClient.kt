package fi.remonttireitti.r1.power

import fi.remonttireitti.r1.measurement.ThreePhaseElectrical
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/**
 * Shelly EM3 / Pro 3EM -mittarin lukemat.
 *
 * Laite voi olla kahden sukupolven oma:
 *  - Gen2 (Shelly Pro 3EM) palauttaa vaiheet RPC-rajapinnassa
 *    (`http://<ip>/rpc/EM.GetStatus?id=0`) ja kentillä `a_`, `b_`, `c_`.
 *  - Gen1 (Shelly EM3) ei tunnista RPC-rajapintaa, vaan palauttaa vaiheet
 *    taulukkona kentässä `emeters` (`http://<ip>/status`).
 *
 * Molemmat muodot luetaan samalla tavalla, joten mittarin lukema ei riipu
 * siitä, kumpi laite on kyseessä. Tämä on sama logiikka kuin
 * mittausaseman (PC) `Shelly.cs`-toteutuksessa.
 *
 * @param name vaiheen nimi: L1, L2 tai L3
 * @param voltageV vaiheen jännite (V)
 * @param currentA vaiheen virta (A)
 * @param powerW vaiheen pätöteho (W)
 * @param apparentPowerVa vaiheen näyttöteho (VA)
 * @param powerFactor vaiheen tehokerroin (0-1)
 */
data class ShellyPhase(
    val name: String,
    val voltageV: Double?,
    val currentA: Double?,
    val powerW: Double?,
    val apparentPowerVa: Double?,
    val powerFactor: Double?,
)

/**
 * Shelly EM3 / Pro 3EM -mittarin lukemat.
 *
 * Vaiheet ovat L1, L2 ja L3. Kokonaisteho ja -virta ovat summat kaikista
 * vaiheista, jolloin ne vastaavat sähkön syöttöä verkkoon.
 *
 * @param totalPowerW kokonaispätöteho (W)
 * @param totalCurrentA kokonaisvirta (A)
 * @param totalApparentPowerVa kokonaisnäyttöteho (VA)
 * @param phases vaiheiden lukemat
 */
data class ShellyData(
    val totalPowerW: Double?,
    val totalCurrentA: Double?,
    val totalApparentPowerVa: Double?,
    val phases: List<ShellyPhase>,
) {

    /**
     * Lukee Shellyn vastauksen.
     *
     * Vastaus voi olla paljas tulos tai JSON-RPC-kääntö, jossa tulos on
     * `result`-kohdassa. Molemmat muodot hyväksytään, koska laite ja
     * emulaattori voivat palauttaa eri muodon. Gen1-laitteen (Shelly EM3)
     * `emeters`-taulukko luetaan samalla tavalla.
     *
     * @param body Shellyn HTTP-vastaus
     */
    companion object {
        /** Vaiheiden nimet Gen1-laitteen `emeters`-taulukossa. */
        private val PHASE_NAMES = listOf("L1", "L2", "L3")

        /** Lukee vastauksen ja palauttaa lukemat. */
        fun parse(body: String): ShellyData {
            val root = Json.parseToJsonElement(body) as? JsonObject
                ?: throw IllegalArgumentException("Shellyn vastaus ei ole JSON-objekti.")
            // JSON-RPC-kääntö: tulos on `result`-kohdassa.
            val data = (root["result"] as? JsonObject) ?: root

            // Gen1 (Shelly EM3): vaiheet taulukkona, kukin omilla kentillään.
            val emeters = data["emeters"] as? JsonArray
            if (emeters != null) {
                val phases = mutableListOf<ShellyPhase>()
                emeters.forEachIndexed { index, element ->
                    if (index >= PHASE_NAMES.size) return@forEachIndexed
                    val item = element as? JsonObject ?: return@forEachIndexed
                    // is_valid = false tarkoittaa, ettei mittari ole mitannut vaihetta.
                    val validFlag = item["is_valid"] as? JsonPrimitive
                    val valid = validFlag == null || validFlag.content != "false"
                    val voltage = num(item, "voltage")
                    val current = num(item, "current")
                    phases += ShellyPhase(
                        name = PHASE_NAMES[index],
                        voltageV = if (valid) voltage else null,
                        currentA = if (valid) current else null,
                        powerW = if (valid) num(item, "power") else null,
                        apparentPowerVa = if (voltage != null && current != null) voltage * current else null,
                        powerFactor = if (valid) num(item, "pf") else null,
                    )
                }
                val totalPower = num(data, "total_power")
                    ?: phases.takeIf { list -> list.any { it.powerW != null } }?.sumOf { it.powerW ?: 0.0 }
                val totalCurrent = phases.takeIf { list -> list.any { it.currentA != null } }
                    ?.sumOf { it.currentA ?: 0.0 }
                val totalApparent = phases.takeIf { list -> list.any { it.apparentPowerVa != null } }
                    ?.sumOf { it.apparentPowerVa ?: 0.0 }
                return ShellyData(totalPower, totalCurrent, totalApparent, phases)
            }

            // Gen2 (Shelly Pro 3EM): vaiheet a_, b_ ja c_.
            fun phase(name: String, prefix: String) = ShellyPhase(
                name = name,
                voltageV = num(data, "${prefix}_voltage"),
                currentA = num(data, "${prefix}_current"),
                powerW = num(data, "${prefix}_act_power") ?: num(data, "${prefix}_active_power"),
                apparentPowerVa = num(data, "${prefix}_aprt_power"),
                powerFactor = num(data, "${prefix}_pf"),
            )
            val phases = listOf(
                phase("L1", "a"),
                phase("L2", "b"),
                phase("L3", "c"),
            )
            // Kokonaisteho summataan vaiheista, jos laite ei ilmoita sitä.
            val total = num(data, "total_act_power") ?: num(data, "total_active_power")
                ?: phases.takeIf { list -> list.any { it.powerW != null } }?.sumOf { it.powerW ?: 0.0 }
            return ShellyData(
                totalPowerW = total,
                totalCurrentA = num(data, "total_current"),
                totalApparentPowerVa = num(data, "total_aprt_power"),
                phases = phases,
            )
        }

        /** Lukee numeerisen kentän; puuttuva tai virheellinen arvo on null. */
        private fun num(obj: JsonObject, key: String): Double? {
            val primitive = obj[key] as? JsonPrimitive ?: return null
            val value = primitive.content.toDoubleOrNull() ?: return null
            return if (value.isFinite()) value else null
        }
    }

    /**
     * Lukemat yhteiseen mittausmuotoon, jota laskenta käyttää.
     *
     * Avaimet ovat samat kuin ESP32-mittasalkussa, joten sähkötehon laskenta
     * ei erota lähteitä: molemmat mittarit mittaavat kaikki kolme vaihetta
     * erikseen.
     */
    fun toElectrical(): ThreePhaseElectrical {
        fun phase(index: Int): ShellyPhase? = phases.getOrNull(index)
        return ThreePhaseElectrical(
            powerKw = (totalPowerW ?: 0.0) / 1000.0,
            totalPowerKw = (totalPowerW ?: 0.0) / 1000.0,
            powerL1Kw = (phase(0)?.powerW ?: 0.0) / 1000.0,
            powerL2Kw = (phase(1)?.powerW ?: 0.0) / 1000.0,
            powerL3Kw = (phase(2)?.powerW ?: 0.0) / 1000.0,
            voltageL1 = phase(0)?.voltageV ?: 0.0,
            voltageL2 = phase(1)?.voltageV ?: 0.0,
            voltageL3 = phase(2)?.voltageV ?: 0.0,
            currentL1 = phase(0)?.currentA ?: 0.0,
            currentL2 = phase(1)?.currentA ?: 0.0,
            currentL3 = phase(2)?.currentA ?: 0.0,
            powerFactorL1 = phase(0)?.powerFactor ?: 0.0,
            powerFactorL2 = phase(1)?.powerFactor ?: 0.0,
            powerFactorL3 = phase(2)?.powerFactor ?: 0.0,
            totalCurrentA = totalCurrentA,
            energyWh = 0.0,
        )
    }
}

/**
 * Hakee Shelly EM3 / Pro 3EM -mittarin lukemat lähiverkosta.
 *
 * Mittari on samassa Wi-Fi-verkossa kuin tabletti. Lukemat haetaan suoraan
 * laitteelta, joten pilvipalvelu ei ole välissä eikä pilvessä tarvita mitään
 * lisäasetusta.
 */
class ShellyClient {

    /**
     * Tarkistaa Shellyn osoitteen.
     *
     * IP-osoitteen on oltava yksityisessä lähiverkossa. Verkkonimi sallitaan,
     * koska laite julkaisee itsensä myös mDNS-nimellä.
     *
     * @param host käyttäjän antama osoite
     * @return tarkistettu osoite
     * @throws IllegalArgumentException jos osoite ei kelpaa
     */
    fun validateHost(host: String?): String {
        val value = (host ?: "").trim()
        require(value.isNotEmpty()) {
            "Anna Shelly EM3:n tai Pro 3EM:n IP-osoite, esimerkiksi 192.168.50.120."
        }
        val address = InetAddress.getByName(value)
        require(address is java.net.Inet4Address) { "Shellyn osoitteen on oltava IPv4-osoite." }
        val bytes = address.address.map { it.toInt() and 0xFF }
        val isPrivate = bytes[0] == 10 ||
            (bytes[0] == 192 && bytes[1] == 168) ||
            (bytes[0] == 172 && bytes[1] in 16..31) ||
            bytes[0] == 127
        require(isPrivate) { "Shellyn osoitteen on oltava yksityisessä lähiverkossa." }
        return value
    }

    /** Shelly Pro 3EM (Gen2) -tilakyselyn osoite. */
    fun statusUrl(host: String): String = "http://${validateHost(host)}/rpc/EM.GetStatus?id=0"

    /** Shelly EM3 (Gen1) -tilakyselyn osoite. */
    fun legacyStatusUrl(host: String): String = "http://${validateHost(host)}/status"

    /**
     * Hakee mittarin hetkelliset lukemat.
     *
     * Ensin kysytään Gen2-rajapintaa. Jos laite vastaa 404 (tapahtuu
     * Shelly EM3:llä, joka tuntee vain Gen1-rajapinnan), luetaan sama laite
     * Gen1:n `/status`-polusta.
     *
     * @param host mittarin osoite
     */
    suspend fun read(host: String): ShellyData = withContext(Dispatchers.IO) {
        val body = fetch(statusUrl(host), timeoutMs = READ_TIMEOUT_MS)
            ?: fetch(legacyStatusUrl(host), timeoutMs = READ_TIMEOUT_MS)
            ?: throw IllegalStateException("Shelly ei vastannut osoitteessa $host.")
        ShellyData.parse(body)
    }

    /**
     * Etsii Shelly EM3 / Pro 3EM -mittarit valitusta yksityisestä /24-verkosta.
     *
     * Haku kysyy jokaiselta osoitteelta ensin Gen2-rajapintaa ja tarvittaessa
     * Gen1-rajapintaa. Vain laite, joka vastaa kelvollisella mittausobjektilla
     * kolmelle vaiheelle, hyväksytään.
     *
     * @param subnet verkon alkuosa, esimerkiksi `192.168.50`
     */
    suspend fun scan(subnet: String): List<String> = withContext(Dispatchers.IO) {
        val prefix = subnet.trim().trimEnd('.').ifEmpty { DEFAULT_SUBNET }
        val gate = Semaphore(SCAN_CONCURRENCY)
        coroutineScope {
            (1..254).map { last ->
                async {
                    val host = "$prefix.$last"
                    gate.withPermit {
                        runCatching { tryRead(host) }
                            .getOrNull()
                            ?.takeIf { it.phases.size == 3 }
                            ?.let { host }
                    }
                }
            }.awaitAll().filterNotNull().sorted()
        }
    }

    /**
     * Lukee mittarin Gen2- tai Gen1-rajapinnasta.
     *
     * @param host mittarin osoite
     */
    private suspend fun tryRead(host: String): ShellyData {
        val body = fetch(statusUrl(host), timeoutMs = SCAN_TIMEOUT_MS)
            ?: fetch(legacyStatusUrl(host), timeoutMs = SCAN_TIMEOUT_MS)
            ?: throw IllegalStateException("Ei vastausta")
        return ShellyData.parse(body)
    }

    /**
     * Hakee HTTP-vastausrungon.
     *
     * @param url osoite
     * @param timeoutMs aikakatkais millisekunteina
     * @return runko tai null, jos laite ei vastannut
     */
    private fun fetch(url: String, timeoutMs: Int): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
                setRequestProperty("Accept", "application/json")
            }
            val code = connection.responseCode
            if (code == 404) {
                null
            } else if (code !in 200..299) {
                null
            } else {
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
        } catch (error: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        /** Lukeman aikakatkais. */
        private const val READ_TIMEOUT_MS = 4000

        /** Skannauksen aikakatkais per osoite. */
        private const val SCAN_TIMEOUT_MS = 900

        /** Skannauksen rinnakkaisuus. */
        private const val SCAN_CONCURRENCY = 24

        /** Oletusverkko, jota skannataan. */
        const val DEFAULT_SUBNET = "192.168.50"
    }
}
