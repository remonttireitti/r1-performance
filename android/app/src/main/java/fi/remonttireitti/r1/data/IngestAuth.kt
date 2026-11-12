package fi.remonttireitti.r1.data

/**
 * Lähetyksen tunnusvaatimukset bc-smartappiin.
 *
 * Palvelin vaatii jokaisessa lähetyksessä käyttäjän tunnuksen. Pelkkä laitteen
 * `device_key` ei riitä, joten sovellusta ei voi muokkaamalla aloittaa datan
 * lähettämistä ilman kirjautumista.
 *
 * Luokka on jaettu molemmille versioille (moderni ja legacy).
 */

/**
 * Lähetyksen otsakkeet.
 *
 * @param anonKey julkinen API-avain
 * @param accessToken kirjautuneen käyttäjän access token
 * @param deviceKey laitteen rekisteröinnissä saatu avain
 */
internal fun ingestHeaders(
    anonKey: String,
    accessToken: String,
    deviceKey: String,
): Map<String, String> = mapOf(
    "apikey" to anonKey,
    "Authorization" to "Bearer $accessToken",
    "x-device-key" to deviceKey,
    "Content-Type" to "application/json; charset=utf-8",
)

/**
 * Kääntää ingest-virheen suomalaiseksi.
 *
 * Virheen laatu erotetaan palvelimen viestin perusteella, jotta istunnon
 * vanheneminen ei kierto laitteen avainta: avain kiertää vain, kun palvelin on
 * aidosti hylännyt sen.
 *
 * @param body palvelimen vastausrunko
 * @param code HTTP-tilakoodi
 */
internal fun ingestError(body: String, code: Int): SupabaseException {
    val message = extractSupabaseMessage(body)
    val session = message.contains("kirjaudu", ignoreCase = true)
    val permission = message.contains("oikeutta", ignoreCase = true)
    return when {
        code == 401 && session ->
            SupabaseException("Kirjaudu uudelleen sisään", code, SupabaseErrorKind.Session)
        code == 401 ->
            SupabaseException("Laitetunnus ei kelpaa. Rekisteröi laite uudelleen.", code, SupabaseErrorKind.DeviceKey)
        code == 403 && permission ->
            SupabaseException("Sinulla ei ole oikeutta lähettää tämän laitteen dataa", code, SupabaseErrorKind.Permission)
        code == 403 ->
            SupabaseException("Laitetunnus ei vastaa rekisteröityä laitetta", code, SupabaseErrorKind.DeviceKey)
        code == 413 ->
            SupabaseException("Lähetettävä data on liian suuri", code)
        else ->
            SupabaseException(message.ifBlank { "Mittausten lähetys epäonnistui ($code)" }, code)
    }
}
