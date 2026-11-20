package fi.remonttireitti.r1.data

/**
 * Päättää, yritetäänkö epäonnistunutta lähetystä heti uudelleen.
 *
 * Istunnon tai laiteavaimen 401-virheessä tunnukset uudistetaan ja lähetys
 * yritetään kerran uudelleen. Verkko-, aikakatkaisu- ja 5xx-virheissä
 * odotetaan seuraavaa lähetysjaksoa, jotta edellinen pyyntö ei jää
 * päällekkäin uuden yrityksen kanssa.
 */
internal object SendRetryPolicy {
    fun shouldRetryImmediately(error: Throwable?): Boolean {
        val exception = error as? SupabaseException ?: return false
        return exception.code == 401
    }
}
