package fi.remonttireitti.r1.data

import fi.remonttireitti.r1.device.DeviceIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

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

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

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

                val request = Request.Builder()
                    .url("$baseUrl/auth/v1/token?grant_type=password")
                    .header("apikey", anonKey)
                    .header("Content-Type", "application/json")
                    .post(body.toRequestBody(jsonMediaType))
                    .build()

                http.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw SupabaseException(translateAuthError(text, response.code))
                    }
                    supabaseJson.decodeFromString(SupabaseAuthResponse.serializer(), text)
                }
            }.recoverCatching { error ->
                throw error
            }
        }

    /**
     * Hakee kirjautuneen käyttäjän profiilin ja yrityksen.
     */
    suspend fun fetchProfile(accessToken: String): Result<SupabaseProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("$baseUrl/rest/v1/profiles?select=id,company_id,full_name,role&limit=1")
                    .header("apikey", anonKey)
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()

                http.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw SupabaseException("Profiilin lataus epäonnistui (${response.code})")
                    }
                    val array = supabaseJson.decodeFromString(
                        kotlinx.serialization.builtins.ListSerializer(SupabaseProfile.serializer()),
                        text,
                    )
                    array.firstOrNull() ?: throw SupabaseException("Käyttäjäprofiilia ei löytynyt")
                }
            }
        }

    /**
     * Varmistaa, että tabletti on rekisteröity bc-smartappin
     * `r1_devices`-rekisteriin, ja palauttaa laitteen `device_key`:n.
     *
     * **Käytetään olemassa olevaa rakennetta** – ei uusia tauluja:
     *  1. Jos laite on jo rekisteröity, kutsutaan olemassa olevaa
     *     `rotate_r1_device_key`-RPC:ää, joka palauttaa uuden avaimen.
     *     (`device_key`-saraketta ei voi lukea RLS:n vuoksi, joten avain
     *     on saatavissa vain tällä tavalla.)
     *  2. Jos laitetta ei ole, rekisteröidään se itse `r1_devices`-tauluun
     *     käyttäjän tunnuksilla. RLS sallii insertin omaan yritykseen.
     *
     * @param accessToken käyttäjän access token
     * @param companyId käyttäjän yrityksen id
     * @param name laitteen nimi
     */
    suspend fun ensureDeviceRegistered(
        accessToken: String,
        companyId: String,
        name: String,
    ): Result<DeviceRegistration> = withContext(Dispatchers.IO) {
        runCatching {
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
                    put("company_id", companyId)
                    put("hardware_id", deviceIdentity.hardwareId)
                    put("device_key", deviceKey)
                    put("name", name)
                    put("firmware_version", deviceIdentity.firmwareVersion)
                }.toString()

                val request = Request.Builder()
                    .url("$baseUrl/rest/v1/r1_devices")
                    .header("apikey", anonKey)
                    .header("Authorization", "Bearer $accessToken")
                    .header("Content-Type", "application/json")
                    .header("Prefer", "return=representation")
                    .post(body.toRequestBody(jsonMediaType))
                    .build()

                http.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        throw SupabaseException(translateRegisterError(text, response.code))
                    }
                    DeviceRegistration(
                        deviceId = extractId(text),
                        hardwareId = deviceIdentity.hardwareId,
                        deviceKey = deviceKey,
                        name = name,
                    )
                }
            }
        }
    }

    /** Etsii laitteen `hardware_id`:n perusteella. */
    private fun findDevice(accessToken: String, hardwareId: String): DeviceRow? {
        val request = Request.Builder()
            .url("$baseUrl/rest/v1/r1_devices?hardware_id=eq.$hardwareId&select=id,name")
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        return http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val text = response.body?.string().orEmpty()
            val rows = supabaseJson.decodeFromString(
                kotlinx.serialization.builtins.ListSerializer(DeviceRow.serializer()),
                text,
            )
            rows.firstOrNull()
        }
    }

    /** Kutsuu olemassa olevaa `rotate_r1_device_key`-RPC:ää. */
    private fun rotateDeviceKey(accessToken: String, deviceId: String): String {
        val body = buildJsonObject {
            put("p_device_id", deviceId)
        }.toString()

        val request = Request.Builder()
            .url("$baseUrl/rest/v1/rpc/rotate_r1_device_key")
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $accessToken")
            .header("Content-Type", "application/json")
            .post(body.toRequestBody(jsonMediaType))
            .build()

        http.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw SupabaseException(
                    "Laitteen avaimen vaihto epäonnistui (${response.code}). " +
                        "Tarkista että olet kirjautunut asentajan tunnuksella.",
                )
            }
            return text.trim().trim('"')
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
     * @param deviceKey laitteen rekisteröinnissä saatu avain
     * @param readings lähetettävät näytteet
     */
    suspend fun ingest(
        deviceKey: String,
        readings: List<R1Reading>,
    ): Result<IngestResponse> = withContext(Dispatchers.IO) {
        runCatching {
            if (readings.isEmpty()) {
                throw SupabaseException("Ei lähetettäviä näytteitä")
            }
            val payload = IngestRequest(
                hardwareId = deviceIdentity.hardwareId,
                firmwareVersion = deviceIdentity.firmwareVersion,
                readings = readings,
            )
            val body = supabaseJson.encodeToString(IngestRequest.serializer(), payload)

            val request = Request.Builder()
                .url("$baseUrl/functions/v1/r1-monitor-ingest")
                .header("apikey", anonKey)
                .header("x-device-key", deviceKey)
                .header("Content-Type", "application/json")
                .post(body.toRequestBody(jsonMediaType))
                .build()

            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw SupabaseException(translateIngestError(text, response.code))
                }
                supabaseJson.decodeFromString(IngestResponse.serializer(), text)
            }
        }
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

    /** Kääntää ingest-virheen suomalaiseksi. */
    private fun translateIngestError(body: String, code: Int): String {
        val message = extractMessage(body)
        return when {
            code == 401 -> "Laitetunnus ei kelpaa. Rekisteröi laite uudelleen."
            code == 403 -> "Laitetunnus ei vastaa rekisteröityä laitetta"
            code == 413 -> "Lähetettävä data on liian suuri"
            else -> message.ifBlank { "Mittausten lähetys epäonnistui ($code)" }
        }
    }

    /** Poimii virheviestin JSON-rakenteesta. */
    private fun extractMessage(body: String): String {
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
}

/** Yksilöllinen virhe, jonka viesti näytetään käyttäjälle sellaisenaan. */
class SupabaseException(message: String) : Exception(message)
