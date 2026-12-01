package fi.remonttireitti.r1.data

import fi.remonttireitti.r1.compressor.COMPRESSOR_NOMINAL_RPM_50HZ
import fi.remonttireitti.r1.compressor.Compressor
import fi.remonttireitti.r1.device.DeviceIdentity
import fi.remonttireitti.r1.measurement.ProbeRoleReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.builtins.ListSerializer
import java.net.HttpURLConnection
import java.net.URL

/**
 * Asiakas bc-smartappin Supabase-rajapintaan.
 *
 * Vastaa kolmeen tehtävään:
 *  1. Kirjautuminen (email + salasana) → access token.
 *  2. Laitteen rekisteröinti → laitteen `device_key`.
 *  3. Mittausten lähettäminen → `r1_device_readings`.
 *
 * ## Turvallisuus
 *
 * Laitteen `device_key` on palvelimen generoima salainen avain, jota
 * käytetään ingest-headerina. Sitä ei lähetettävä mitään muuta kuin
 * oman yrityksen dataa, eikä sitä näytetä käyttöliittymässä.
 */
class SupabaseClient(
    private val baseUrl: String,
    private val anonKey: String,
    private val deviceIdentity: DeviceIdentity,
) {

    private val jsonMediaType = "application/json; charset=utf-8"

    /** Vakio-otsakkeet käyttäjän tunnuksille. */
    private fun authHeaders(accessToken: String): Map<String, String> = mapOf(
        "apikey" to anonKey,
        "Authorization" to "Bearer $accessToken",
    )

    /** HTTP-vastaus: tilakoodi ja runko. */
    private class HttpResult(val code: Int, val body: String)

    /**
     * Tekee HTTP-pyynnön.
     *
     * Käytetään HttpURLConnectionia OkHttpin sijaan, jotta sama koodi toimii
     * myös Android 4.4 -laitteilla (OkHttp vaatii API 21).
     */
    private fun request(
        method: String,
        path: String,
        headers: Map<String, String>,
        body: String? = null,
    ): HttpResult {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                headers.forEach { (name, value) -> setRequestProperty(name, value) }
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpResult(code, text)
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Kirjautuu käyttäjänä.
     *
     * @return kirjautumistiedot tai virheilmoitus selkokielisenä
     */
    suspend fun signIn(email: String, password: String): Result<SupabaseAuthResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = buildJsonObject {
                    put("email", email.trim())
                    put("password", password)
                }.toString()

                val response = request(
                    method = "POST",
                    path = "/auth/v1/token?grant_type=password",
                    headers = mapOf(
                        "apikey" to anonKey,
                        "Content-Type" to "application/json",
                    ),
                    body = body,
                )

                if (response.code !in 200..299) {
                    throw SupabaseException(translateAuthError(response.body, response.code))
                }
                supabaseJson.decodeFromString(SupabaseAuthResponse.serializer(), response.body)
            }
        }

    /**
     * Uusii istunnon vanhentuneen access tokenin korvaamiseksi.
     *
     * Supasen access token vanhenee tunnin kuluttua. Ilman tätä tabletti
     * vaatisi kirjautumista uudelleen joka tunti - käyttäjän ei tarvitse
     * tehdä mitään, kun vain refresh token on tallessa.
     *
     * @param refreshToken kirjautumisen yhteydessä saatu refresh token
     */
    suspend fun refreshSession(refreshToken: String): Result<SupabaseAuthResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = buildJsonObject {
                    put("refresh_token", refreshToken)
                }.toString()

                val response = request(
                    method = "POST",
                    path = "/auth/v1/token?grant_type=refresh_token",
                    headers = mapOf(
                        "apikey" to anonKey,
                        "Content-Type" to jsonMediaType,
                    ),
                    body = body,
                )

                if (response.code !in 200..299) {
                    throw SupabaseException(
                        "Istunnon uusiminen epäonnistui (${response.code}). " +
                            "Kirjaudu uudelleen sisään.",
                        response.code,
                    )
                }
                supabaseJson.decodeFromString(SupabaseAuthResponse.serializer(), response.body)
            }
        }

    /**
     * Hakee kirjautuneen käyttäjän profiilin ja yrityksen.
     */
    suspend fun fetchProfile(accessToken: String): Result<SupabaseProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = request(
                    method = "GET",
                    path = "/rest/v1/profiles?select=id,company_id,full_name,role&limit=1",
                    headers = authHeaders(accessToken),
                )

                if (response.code !in 200..299) {
                    throw SupabaseException("Profiilin lataus epäonnistui (${response.code})")
                }
                val array = supabaseJson.decodeFromString(
                    kotlinx.serialization.builtins.ListSerializer(SupabaseProfile.serializer()),
                    response.body,
                )
                array.firstOrNull() ?: throw SupabaseException("Käyttäjäprofiilia ei löytynyt")
            }
        }

    /**
     * Varmistaa, että tabletti on rekisteröity bc-smartappin
     * `r1_devices`-rekisteriin, ja palauttaa laitteen `device_key`:n.
     *
     * **Laite voi olla käyttäjäkohtainen.** Uusi `r1_register_device`-RPC
     * rekisteröi laitteen käyttäjän omaksi (yritys on valinnainen). Jos
     * migraatiota ei ole vielä ajettu, käytetään vanhaa yrityspohjaista
     * polkua.
     *
     * @param accessToken käyttäjän access token
     * @param companyId käyttäjän yrityksen id (valinninen)
     * @param name laitteen nimi
     */
    suspend fun ensureDeviceRegistered(
        accessToken: String,
        companyId: String?,
        name: String,
    ): Result<DeviceRegistration> = withContext(Dispatchers.IO) {
        runCatching {
            // 1) Uusi käyttäjäkohtainen rekisteröinti.
            val rpc = registerDeviceRpc(accessToken, name)
            if (rpc != null) return@runCatching rpc

            // 2) Vanha yrityspohjainen rekisteröinti (varmuusvaihtoehto).
            val company = companyId
                ?: throw SupabaseException(
                    "Laitteen rekisteröinti vaatii yrityksen. " +
                        "Aja bc-smartappin migraatio 20261110000000_r1_user_scoped_devices_and_customers.sql.",
                )
            val existing = findDevice(accessToken, deviceIdentity.hardwareId)

            if (existing != null) {
                // Laite on jo rekisteröity. device_key-saraketta ei voi lukea,
                // joten pyydetään uusi avain olemassa olevalla RPC:llä.
                val newKey = rotateDeviceKey(accessToken, existing.id)
                DeviceRegistration(
                    deviceId = existing.id,
                    hardwareId = deviceIdentity.hardwareId,
                    deviceKey = newKey,
                    name = existing.name ?: name,
                )
            } else {
                // Uusi laite: generoidaan avain ja rekisteröidään.
                val deviceKey = generateDeviceKey()
                val body = buildJsonObject {
                    put("company_id", company)
                    put("hardware_id", deviceIdentity.hardwareId)
                    put("device_key", deviceKey)
                    put("name", name)
                    put("firmware_version", deviceIdentity.firmwareVersion)
                }.toString()

                val response = request(
                    method = "POST",
                    path = "/rest/v1/r1_devices",
                    headers = authHeaders(accessToken) + mapOf(
                        "Content-Type" to jsonMediaType,
                        "Prefer" to "return=representation",
                    ),
                    body = body,
                )

                if (response.code !in 200..299) {
                    throw SupabaseException(translateRegisterError(response.body, response.code))
                }
                DeviceRegistration(
                    deviceId = extractId(response.body),
                    hardwareId = deviceIdentity.hardwareId,
                    deviceKey = deviceKey,
                    name = name,
                )
            }
        }
    }

    /**
     * Rekisteröi laitteen käyttäjäkohtaisesti `r1_register_device`-RPC:llä.
     *
     * @return rekisteröinti tai null, jos RPC:ää ei ole vielä olemassa
     */
    private fun registerDeviceRpc(accessToken: String, name: String): DeviceRegistration? {
        val body = buildJsonObject {
            put("p_hardware_id", deviceIdentity.hardwareId)
            put("p_name", name)
            put("p_firmware_version", deviceIdentity.firmwareVersion)
        }.toString()

        val response = request(
            method = "POST",
            path = "/rest/v1/rpc/r1_register_device",
            headers = authHeaders(accessToken) + mapOf("Content-Type" to jsonMediaType),
            body = body,
        )

        // 404 = RPC:ää ei ole olemassa -> vanha yrityspohjainen polku.
        if (response.code == 404) return null
        if (response.code !in 200..299) {
            throw SupabaseException(
                translateRegisterError(response.body, response.code),
                response.code,
            )
        }

        return runCatching {
            val obj = supabaseJson.parseToJsonElement(response.body).jsonObject
            val deviceKey = obj["device_key"]?.toString()?.trim('"').orEmpty()
            if (deviceKey.isBlank() || deviceKey == "null") {
                throw SupabaseException("Laitteen rekisteröinti epäonnistui: avain puuttuu")
            }
            DeviceRegistration(
                deviceId = obj["device_id"].toString().trim('"'),
                hardwareId = obj["hardware_id"]?.toString()?.trim('"')
                    ?: deviceIdentity.hardwareId,
                deviceKey = deviceKey,
                name = obj["name"]?.toString()?.trim('"') ?: name,
            )
        }.getOrElse { throw it }
    }

    /**
     * Hakee asiakkaat, joille käyttäjä voi kirjoittaa raportteja.
     *
     * Synkronointi noudattaa käyttäjän oikeuksia: yrityskäyttäjä saa oman
     * yrityksen asiakkaat (ja kumppaniyrityksen asiakkaat, jos oikeus on),
     * asiakaskäyttäjä oman asiakasrivinsä.
     *
     * @param accessToken käyttäjän access token
     */
    suspend fun fetchReportableCustomers(accessToken: String): Result<List<R1Customer>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = request(
                    method = "GET",
                    path = "/rest/v1/rpc/r1_reportable_customers",
                    headers = authHeaders(accessToken),
                )
                if (response.code !in 200..299) {
                    throw SupabaseException("Asiakassynkki epäonnistui (${response.code})")
                }
                supabaseJson.decodeFromString(
                    kotlinx.serialization.builtins.ListSerializer(R1Customer.serializer()),
                    response.body,
                )
            }
        }

    /** Etsii laitteen `hardware_id`:n perusteella. */
    private fun findDevice(accessToken: String, hardwareId: String): DeviceRow? {
        val response = request(
            method = "GET",
            path = "/rest/v1/r1_devices?hardware_id=eq.$hardwareId&select=id,name",
            headers = authHeaders(accessToken),
        )

        if (response.code !in 200..299) return null
        val rows = supabaseJson.decodeFromString(
            kotlinx.serialization.builtins.ListSerializer(DeviceRow.serializer()),
            response.body,
        )
        return rows.firstOrNull()
    }

    /** Kutsuu olemassa olevaa `rotate_r1_device_key`-RPC:ää. */
    private fun rotateDeviceKey(accessToken: String, deviceId: String): String {
        val body = buildJsonObject {
            put("p_device_id", deviceId)
        }.toString()

        val response = request(
            method = "POST",
            path = "/rest/v1/rpc/rotate_r1_device_key",
            headers = authHeaders(accessToken) + mapOf("Content-Type" to jsonMediaType),
            body = body,
        )

        if (response.code !in 200..299) {
            throw SupabaseException(
                "Laitteen avaimen vaihto epäonnistui (${response.code}). " +
                    "Tarkista että olet kirjautunut asentajan tunnuksella.",
            )
        }
        return response.body.trim().trim('"')
    }

    /**
     * Aloittaa tallennusjakson.
     *
     * Jakson aikana laitteen lukemat tallennetaan projektin historiaan.
     * Ennen jaksoa mittaus näkyy vain livenä.
     *
     * @param accessToken käyttäjän access token
     * @param projectId projekti, johon jakso kuuluu
     * @return jakson tunnus
     */
    suspend fun startRecordingSession(
        accessToken: String,
        projectId: String,
        deviceId: String? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            // Avoin jakso otetaan käyttöön, uutta ei avata. Näin vanhentunut
            // jakso ei lukitse uutta tallennusta, ja sähkökatkon jälkeen
            // mittaus jatkuu samaan jaksoon.
            val existing = findOpenRecordingSession(accessToken, projectId).getOrNull()
            if (existing != null) {
                if (RecordingSessionGuard.isForeign(existing.deviceId, deviceId)) {
                    throw SupabaseException(RecordingSessionGuard.message(deviceLabel(accessToken, existing.deviceId)))
                }
                return@runCatching existing.id
            }

            val body = buildJsonObject {
                put("project_id", projectId)
                if (!deviceId.isNullOrBlank()) put("device_id", deviceId)
                put("started_at", Timestamps.nowIso())
            }.toString()
            val inserted = request(
                method = "POST",
                path = "/rest/v1/r1_recording_sessions",
                headers = authHeaders(accessToken) + mapOf("Content-Type" to jsonMediaType),
                body = body,
            )
            if (inserted.code !in 200..299) {
                // Jakso on voinut avautua samalla hetkellä toisella laitteella.
                // Omaa jaksoa jatketaan. Toisen laitteen jaksoa ei oteta käyttöön.
                val concurrent = findOpenRecordingSession(accessToken, projectId).getOrNull()
                if (concurrent != null) {
                    if (RecordingSessionGuard.isForeign(concurrent.deviceId, deviceId)) {
                        throw SupabaseException(RecordingSessionGuard.message(deviceLabel(accessToken, concurrent.deviceId)))
                    }
                    return@runCatching concurrent.id
                }
                throw SupabaseException("Tallennusjakson aloitus epäonnistui (${inserted.code}).")
            }
            val created = findOpenRecordingSession(accessToken, projectId).getOrNull()
            if (created != null && RecordingSessionGuard.isForeign(created.deviceId, deviceId)) {
                throw SupabaseException(RecordingSessionGuard.message(deviceLabel(accessToken, created.deviceId)))
            }
            val id = created?.id
            if (id.isNullOrBlank()) throw SupabaseException("Tallennusjaksoa ei löytynyt.")
            id
        }
    }

    /**
     * Laitteen nimi tallennusviestiin.
     *
     * Haku käyttää käyttäjän tunnusta. Jos nimeä ei saada, viesti kertoo
     * vain että tallennus on toisella laitteella.
     */
    suspend fun deviceLabel(accessToken: String, deviceId: String?): String = withContext(Dispatchers.IO) {
        deviceLabelNow(accessToken, deviceId)
    }

    private fun deviceLabelNow(accessToken: String, deviceId: String?): String {
        if (deviceId.isNullOrBlank()) return "toinen laite"
        val response = request(
            method = "GET",
            path = "/rest/v1/r1_devices?id=eq.${java.net.URLEncoder.encode(deviceId, "UTF-8")}" +
                "&select=name,hardware_id&limit=1",
            headers = authHeaders(accessToken),
        )
        if (response.code !in 200..299) return "toinen laite"
        return DeviceLabelParser.parse(response.body) ?: "toinen laite"
    }

    /**
     * Lopettaa käynnissä olevan tallennusjakson.
     *
     * @param accessToken käyttäjän access token
     * @param sessionId jakson tunnus
     */
    suspend fun stopRecordingSession(accessToken: String, sessionId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = buildJsonObject { put("ended_at", Timestamps.nowIso()) }.toString()
                val response = request(
                    method = "PATCH",
                    path = "/rest/v1/r1_recording_sessions?id=eq.$sessionId",
                    headers = authHeaders(accessToken) + mapOf("Content-Type" to jsonMediaType),
                    body = body,
                )
                if (response.code !in 200..299) {
                    throw SupabaseException("Tallennusjakson lopetus epäonnistui (${response.code}).")
                }
            }
        }

    /**
     * Etsii projektin käynnissä olevan tallennusjakson.
     *
     * Sähkökatkon jälkeen tallennusjakso on ainoa varma tieto siitä, onko
     * mittaus ollut käynnissä: jakso on palvelimella auki, vaikka laite
     * käynnistyi uudelleen.
     *
     * @param accessToken käyttäjän access token
     * @param projectId projekti, jonka jakso haetaan
     * @return käynnissä oleva jakso tai null, jos jaksoa ei ole auki
     */
    suspend fun findOpenRecordingSession(
        accessToken: String,
        projectId: String,
    ): Result<OpenRecordingSession?> = withContext(Dispatchers.IO) {
        runCatching {
            val response = request(
                method = "GET",
                path = "/rest/v1/r1_recording_sessions?project_id=eq.$projectId" +
                    "&ended_at=is.null&select=id,started_at,device_id&order=started_at.desc",
                headers = authHeaders(accessToken),
            )
            if (response.code !in 200..299) {
                throw SupabaseException("Tallennusjakson tarkistus epäonnistui (${response.code}).")
            }
            OpenRecordingSessionParser.parse(response.body)
        }
    }

    /** Generoi laitteen `device_key`:n (64 heksamerkkiä). */
    private fun generateDeviceKey(): String {
        val bytes = ByteArray(32)
        java.security.SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** Poimii id:n insertin palauttamasta JSON:sta. */
    private fun extractId(body: String): String {
        return runCatching {
            val element = supabaseJson.parseToJsonElement(body)
            val array = element as? kotlinx.serialization.json.JsonArray
            array?.firstOrNull()?.jsonObject?.get("id")?.toString()?.trim('"')
                ?: error("id puuttuu")
        }.getOrElse { throw SupabaseException("Laitteen rekisteröinti epäonnistui") }
    }

    /**
     * Lähettää mittausnäytteet bc-smartappiin.
     *
     * @param accessToken käyttäjän access token
     * @param deviceKey laitteen rekisteröinnissä saatu avain
     * @param readings lähetettävät näytteet
     * @param probeRoles anturien roolit: pilvi näyttää saman roolin verkko-UI:ssa
     * @param projectId mittausprojekti, johon näytteet tallennetaan
     */
    suspend fun ingest(
        accessToken: String,
        deviceKey: String,
        readings: List<R1Reading>,
        probeRoles: List<ProbeRoleReport> = emptyList(),
        projectId: String? = null,
        liveOnly: Boolean = false,
    ): Result<IngestResponse> = withContext(Dispatchers.IO) {
        runCatching {
            if (readings.isEmpty()) {
                throw SupabaseException("Ei lähetettäviä näytteitä")
            }
            val payload = IngestRequest(
                hardwareId = deviceIdentity.hardwareId,
                firmwareVersion = deviceIdentity.firmwareVersion,
                readings = readings,
                probeRoles = probeRoles,
                projectId = projectId,
                liveOnly = liveOnly,
            )

            val response = postIngest(accessToken, deviceKey, payload)

            if (response.code !in 200..299) {
                throw ingestError(response.body, response.code)
            }
            supabaseJson.decodeFromString(IngestResponse.serializer(), response.body)
        }
    }

    /**
     * Hakee käyttäjän aktiiviset mittausprojektit.
     *
     * Projektit luodaan web-käyttöliittymässä, jossa määritellään myös
     * kokoonpano (laite, asiakas, sähkömittaus ja vaiheet). Tabletilla valitaan
     * vain se, mihin projektiin mittaus tallennetaan.
     *
     * @param accessToken käyttäjän access token
     */
    suspend fun listProjects(accessToken: String): Result<List<R1Project>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val filter = "&status=eq.active&order=updated_at.desc"
                // Sarake voi puuttua vanhasta tietokannasta. Silloin haetaan
                // ilman sitä, jotta projektit näkyvät silti.
                var response = request(
                    method = "GET",
                    path = "/rest/v1/r1_projects" + projectSelect(includeTest = true) + filter,
                    headers = authHeaders(accessToken),
                )
                if (response.code !in 200..299 && missingColumn(response.body)) {
                    response = request(
                        method = "GET",
                        path = "/rest/v1/r1_projects" + projectSelect(includeTest = false) + filter,
                        headers = authHeaders(accessToken),
                    )
                }
                if (response.code !in 200..299 && missingColumn(response.body)) {
                    response = request(
                        method = "GET",
                        path = "/rest/v1/r1_projects" + projectSelect(includeTest = false, optional = false) + filter,
                        headers = authHeaders(accessToken),
                    )
                }

                if (response.code !in 200..299) {
                    throw SupabaseException("Projektien haku epäonnistui", response.code)
                }
                supabaseJson.decodeFromString(
                    ListSerializer(R1Project.serializer()),
                    response.body,
                )
            }
        }

    /**
     * Tallentaa projektin sähköasetukset.
     *
     * Mittarin valinta ja Shellyn IP-osoite kirjoitetaan mittausprojektiin,
     * jotta verkkokäyttöliittymä näyttää saman mittarin kaikissa sovelluksissa.
     * Verkkokäyttöliittymä ei itse valitse mittaria, koska se ei ole
     * lähiverkossa.
     *
     * @param accessToken käyttäjän access token
     * @param projectId projektin tunnus
     * @param meter mittarin koodi (`esp32`, `testo` tai `shelly_pro_3em`)
     * @param host mittarin osoite lähiverkossa (Shelly) tai null
     */
    suspend fun saveElectricalMeter(
        accessToken: String,
        projectId: String,
        meter: String?,
        host: String?,
    ): Result<Unit> = updateProject(accessToken, projectId, mapOf(
        "electrical_meter" to meter,
        "electrical_meter_host" to host,
    ))

    /**
     * Tallentaa projektin kylmäaineen.
     *
     * Kylmäaine valitaan R1-sovelluksessa, mutta se tallennetaan projektiin,
     * jotta verkkokäyttöliittymä näyttää saman kylmäaineen.
     *
     * @param accessToken käyttäjän access token
     * @param projectId projektin tunnus
     * @param refrigerant kylmäaineen tunnus, esimerkiksi `R410A`
     */
    suspend fun saveRefrigerant(
        accessToken: String,
        projectId: String,
        refrigerant: String,
    ): Result<Unit> = updateProject(accessToken, projectId, mapOf("refrigerant" to refrigerant))

    /**
     * Päivittää projektin kentät.
     *
     * @param accessToken käyttäjän access token
     * @param projectId projektin tunnus
     * @param fields päivitettävät kentät (null tyhjentää kentän)
     */
    suspend fun updateProject(
        accessToken: String,
        projectId: String,
        fields: Map<String, String?>,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = buildString {
                    append("{")
                    fields.entries.forEachIndexed { index, (key, value) ->
                        if (index > 0) append(",")
                        append("\"$key\":")
                        append(value?.let { "\"$it\"" } ?: "null")
                    }
                    append("}")
                }
                val response = request(
                    method = "PATCH",
                    path = "/rest/v1/r1_projects?id=eq.${java.net.URLEncoder.encode(projectId, "UTF-8")}",
                    headers = authHeaders(accessToken),
                    body = body,
                )
                if (response.code !in 200..299) {
                    throw SupabaseException("Asetusten tallennus epäonnistui", response.code)
                }
            }
        }

    /**
     * Hakee projektien käsinsyötetyt mittauspisteet.
     *
     * Arvot täydentävät antureita: arvoa käytetään vain, kun mittarilta ei
     * tule lukemaa. Jos sarake ei ole vielä tietokannassa, tyhjä lista
     * palautetaan ilman virhettä: mittaus toimii silti.
     *
     * @param accessToken käyttäjän access token
     * @return projektitunnus -> mittauspisteen arvo
     */
    suspend fun listProjectManualPoints(
        accessToken: String,
    ): Result<Map<String, Map<String, Double>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = request(
                    method = "GET",
                    path = "/rest/v1/r1_projects?select=id,manual_points&status=eq.active",
                    headers = authHeaders(accessToken),
                )
                // Sarake voi puuttua vanhasta tietokannasta. Siinä tapauksessa
                // käsinarvoja ei ole, mutta mittaus toimii muuten.
                if (response.code !in 200..299) {
                    return@runCatching emptyMap<String, Map<String, Double>>()
                }
                val rows = supabaseJson.parseToJsonElement(response.body) as? JsonArray
                    ?: return@runCatching emptyMap<String, Map<String, Double>>()
                rows.mapNotNull { row ->
                    val obj = row as? JsonObject ?: return@mapNotNull null
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val points = obj["manual_points"] as? JsonObject
                        ?: return@mapNotNull id to emptyMap()
                    id to points.mapNotNull { (key, value) ->
                        val number = (value as? kotlinx.serialization.json.JsonPrimitive)?.doubleOrNull
                        if (number != null && number.isFinite()) key to number else null
                    }.toMap()
                }.toMap()
            }
        }

    /**
     * Hakee kompressorikatalogin laskentatiedot.
     *
     * Katalogi on verkkokäyttöliittymän tietokannassa ja valinta tehdään
     * siellä. Sovellus ei valitse kompressoria itse, vaan käyttää projektin
     * valitsemaa mallia: iskutilavuutta ja EN12900-kertoimia.
     *
     * Katalogin puuttuminen ei estä mittausta: silloin kylmäaineen
     * massavirta jää arvioimatta.
     *
     * @param accessToken käyttäjän access token
     * @return mallin tunnus -> kompressorin tiedot
     */
    suspend fun loadCompressorCatalogue(
        accessToken: String,
    ): Result<Map<String, Compressor>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = request(
                    method = "GET",
                    path = "/rest/v1/compressor_models" +
                        "?select=id,model,refrigerants,displacement_m3h_50hz,displacement_cm3_rev," +
                        "rating_evap_c,rating_cond_c,polynomials,compressor_type," +
                        "compressor_manufacturers(name)" +
                        "&order=model",
                    headers = authHeaders(accessToken),
                )
                if (response.code !in 200..299) return@runCatching emptyMap()
                val rows = supabaseJson.parseToJsonElement(response.body) as? JsonArray
                    ?: return@runCatching emptyMap()
                rows.mapNotNull { row ->
                    val obj = row as? JsonObject ?: return@mapNotNull null
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val model = obj["model"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val manufacturer = (obj["compressor_manufacturers"] as? JsonObject)
                        ?.get("name")?.jsonPrimitive?.contentOrNull ?: ""
                    val refrigerants = (obj["refrigerants"] as? JsonArray)
                        ?.mapNotNull { item -> (item as? JsonPrimitive)?.contentOrNull }
                        ?: emptyList()
                    id to Compressor(
                        id = id,
                        manufacturer = manufacturer,
                        model = model,
                        refrigerant = refrigerants.firstOrNull() ?: "R410A",
                        compressorType = obj["compressor_type"]?.jsonPrimitive?.contentOrNull,
                        displacementM3h = obj["displacement_m3h_50hz"]?.jsonPrimitive?.doubleOrNull
                            ?: obj["displacement_cm3_rev"]?.jsonPrimitive?.doubleOrNull
                                ?.let { it * COMPRESSOR_NOMINAL_RPM_50HZ * 60.0 / 1_000_000.0 },
                        ratedTeC = obj["rating_evap_c"]?.jsonPrimitive?.doubleOrNull,
                        ratedTcC = obj["rating_cond_c"]?.jsonPrimitive?.doubleOrNull,
                        powerCoefficients = polynomialCoefficients(obj["polynomials"], "power"),
                        capacityCoefficients = polynomialCoefficients(obj["polynomials"], "capacity"),
                        massFlowCoefficients = polynomialCoefficients(obj["polynomials"], "mass_flow"),
                    )
                }.toMap()
            }
        }

    /**
     * Yhden polynomisarjan kertoimet katalogista.
     *
     * Massavirta on kg/h ja tehot kW: katalogin W-arvot jaetaan tuhannella,
     * jotta ne eivät olisi sata kertaa liian suuria.
     *
     * @param polynomials katalogin polynomilista
     * @param quantity haluttu sarja (mass_flow, power tai capacity)
     * @return kymmenen kerrointa tai null, jos sarjaa ei ole
     */
    private fun polynomialCoefficients(
        polynomials: JsonElement?,
        quantity: String,
    ): List<Double>? {
        val row = (polynomials as? JsonArray)
            ?.mapNotNull { item -> item as? JsonObject }
            ?.firstOrNull { it["quantity"]?.jsonPrimitive?.contentOrNull == quantity }
            ?: return null
        val coefficients = (row["coefficients"] as? JsonArray)
            ?.mapNotNull { item -> (item as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() }
            ?: return null
        if (coefficients.size < 10 || coefficients.any { !it.isFinite() }) return null
        val unit = row["unit"]?.jsonPrimitive?.contentOrNull
        return when (quantity) {
            "mass_flow" -> coefficients
            "power", "capacity" -> when (unit) {
                "kW" -> coefficients
                "W" -> coefficients.map { it / 1000.0 }
                else -> null
            }
            else -> null
        }
    }

    /**
     * Lähettää sydämentyksen: laite on käynnissä, mutta ei mittaa.
     *
     * Sydäntyksessä päivittyy vain laitteen "viimeisin yhteys" - mittauksia ei
     * tallenneta lainkaan. Näin laite näkyy verkko-UI:ssa yhdistettynä myös
     * silloin, kun mittausta ei ole käynnissä, ja käyttäjä näkee trendit
     * suoraan live-antureista.
     *
     * @param accessToken käyttäjän access token
     * @param deviceKey laitteen rekisteröinnissä saatu avain
     */
    suspend fun sendHeartbeat(
        accessToken: String,
        deviceKey: String,
        probeRoles: List<ProbeRoleReport> = emptyList(),
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = IngestRequest(
                hardwareId = deviceIdentity.hardwareId,
                firmwareVersion = deviceIdentity.firmwareVersion,
                readings = emptyList(),
                probeRoles = probeRoles,
            )

            val response = postIngest(accessToken, deviceKey, payload)

            if (response.code !in 200..299) {
                throw ingestError(response.body, response.code)
            }
        }
    }

    /**
     * Hakee mittauksen analyysin palvelimelta.
     *
     * Analyysi lasketaan palvelimella samalla koodilla kuin
     * verkkokäyttöliittymässä (kompressorikatalogi ja kylmäaineen fyysiset
     * ominaisuudet mukaan lukien). Näin tabletti näyttää saman havainnon
     * kuin raportti, eikä sovellus ylläpidä omaa kopiota laskennasta.
     *
     * @param accessToken käyttäjän access token
     * @param deviceKey laitteen rekisteröinnissä saatu avain
     * @param projectId mittausprojekti
     */
    suspend fun fetchAssessment(
        accessToken: String,
        deviceKey: String,
        projectId: String,
    ): Result<R1AssessmentResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = AssessRequest(
                projectId = projectId,
                hardwareId = deviceIdentity.hardwareId,
            )
            val response = request(
                method = "POST",
                path = "/functions/v1/r1-monitor-assess",
                headers = ingestHeaders(anonKey, accessToken, deviceKey),
                body = supabaseJson.encodeToString(AssessRequest.serializer(), payload),
            )
            if (response.code !in 200..299) {
                throw SupabaseException(
                    extractSupabaseMessage(response.body).ifBlank {
                        "Analyysin haku epäonnistui (${response.code})"
                    },
                    response.code,
                )
            }
            supabaseJson.decodeFromString(R1AssessmentResponse.serializer(), response.body)
        }
    }

    /** Lähettää ingest-pyynnön bc-smartapin reunatoimintoon. */
    private fun projectSelect(includeTest: Boolean, optional: Boolean = true): String {
        val base = "?select=id,company_id,customer_id,device_id,name,site_label,equipment_type," +
            "refrigerant,evap_side_type,cond_side_type,electrical_enabled,electrical_meter," +
            "electrical_meter_host,supply_phase,compressor_model_id,high_pressure_measured," +
            "measurement_setup,status,updated_at"
        // ILP:n toimintila ja sähkömittarin mittauskanava ovat uusia sarakkeita:
        // vanha tietokanta ei välttämättä sisällä niitä.
        val optionalColumns = if (optional) ",operating_mode,electrical_meter_channel" else ""
        val testColumns = if (includeTest) {
            ",project_kind,test_baseline,test_sensor_labels,test_pressure_channels"
        } else {
            ""
        }
        return base + optionalColumns + testColumns
    }

    private fun missingColumn(body: String): Boolean =
        body.contains("does not exist", ignoreCase = true) || body.contains("schema cache", ignoreCase = true)

    /**
     * Päivittää projektin JSON-kentät (lähtöpiste, anturitunnisteet).
     *
     * Puuttuva sarake ei kaada mittausta: virhe palautetaan, jotta näkymä
     * voi kertoa tarvittavasta migraatiosta.
     */
    suspend fun patchProjectJson(
        accessToken: String,
        projectId: String,
        body: String,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = request(
                    method = "PATCH",
                    path = "/rest/v1/r1_projects?id=eq.${java.net.URLEncoder.encode(projectId, "UTF-8")}",
                    headers = authHeaders(accessToken) + mapOf("Content-Type" to jsonMediaType),
                    body = body,
                )
                if (response.code !in 200..299) {
                    if (missingColumn(response.body)) {
                        throw SupabaseException("Asetus vaatii tietokantamigraation 20261120183000", response.code)
                    }
                    throw SupabaseException("Asetusten tallennus epäonnistui", response.code)
                }
            }
        }

        private fun postIngest(accessToken: String, deviceKey: String, payload: IngestRequest): HttpResult {
        val body = supabaseJson.encodeToString(IngestRequest.serializer(), payload)
        return request(
            method = "POST",
            path = "/functions/v1/r1-monitor-ingest",
            headers = ingestHeaders(anonKey, accessToken, deviceKey),
            body = body,
        )
    }

    /** Kääntää Supabase-virheen suomalaiseksi. */
    private fun translateAuthError(body: String, code: Int): String {
        val message = extractMessage(body)
        return when {
            code == 400 && message.contains("Invalid login", ignoreCase = true) ->
                "Väärä sähköpostiosoite tai salasana"
            code == 400 && message.contains("Email not confirmed", ignoreCase = true) ->
                "Sähköpostiosoitetta ei ole vahvistettu"
            code == 429 -> "Liian monta kirjautumisyritystä. Yritä hetken kuluttua uudelleen."
            else -> message.ifBlank { "Kirjautuminen epäonnistui ($code)" }
        }
    }

    /** Kääntää rekisteröintivirheen suomalaiseksi. */
    private fun translateRegisterError(body: String, code: Int): String {
        val message = extractMessage(body)
        return when {
            code == 401 -> "Kirjautuminen vanhentui. Kirjaudu uudelleen sisään."
            code == 403 -> "Tunnuksella ei ole yritystä tai oikeutta rekisteröidä laitetta"
            code == 409 -> "Laitetunnus on jo käytössä toisella yrityksellä"
            code == 425 -> "Laitteen rekisteröinti ei ole käytettävissä. Yritä hetken kuluttua uudelleen."
            else -> message.ifBlank { "Laitteen rekisteröinti epäonnistui ($code)" }
        }
    }

    /** Poimii virheviestin JSON-rakenteesta. */
    private fun extractMessage(body: String): String = extractSupabaseMessage(body)

    private companion object {
        /** Yhteydenottoaika (ms). */
        const val CONNECT_TIMEOUT_MS = 10_000

        /** Vastauksen lukuaika (ms). */
        const val READ_TIMEOUT_MS = 20_000
    }
}

/**
 * Yksilöllinen virhe, jonka viesti näytetään käyttäjälle sellaisenaan.
 *
 * @param code HTTP-tilakoodi, jos virhe syntyi palvelinvastausta
 * @param kind virheen laatu: erottaa istunnon vanhenemisen laitteen avaimen
 *   hylkäyksestä, jotta laiteavainta ei kierretä turhaan
 */
class SupabaseException(
    message: String,
    val code: Int? = null,
    val kind: SupabaseErrorKind? = null,
) : Exception(message)

/** Palvelinvirheen laatu. */
enum class SupabaseErrorKind {
    /** Käyttäjän istunto puuttuu tai on vanhentunut (401). */
    Session,

    /** Laitteen avain hylättiin tai laite ei vastaa rekisteröityä (401/403). */
    DeviceKey,

    /** Käyttäjällä ei ole oikeutta laitteeseen (403). */
    Permission,
}

/**
 * Poimii virheviestin palvelimen JSON-rakenteesta.
 *
 * Jaettu sekä kirjautumis- että lähetysvirheille, jotta molemmissa
 * luetaan sama viesti samalla tavalla.
 */
internal fun extractSupabaseMessage(body: String): String {
    if (body.isBlank()) return ""
    return runCatching {
        val element = supabaseJson.parseToJsonElement(body)
        when (element) {
            is JsonObject ->
                element["error"]?.toString()?.trim('"')
                    ?: element["message"]?.toString()?.trim('"')
                    ?: element["msg"]?.toString()?.trim('"')
                    ?: ""
            else -> body.take(200)
        }
    }.getOrDefault(body.take(200))
}
