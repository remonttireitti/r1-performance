package fi.remonttireitti.r1.service

/**
 * Käynnistyksen jälkeinen tilanne.
 *
 * Kohteessa laite on yksin ilman ylläpitäjää, joten sähkökatkon
 * jälkeen sovellus käynnistyy itsestään ja mittauksen on jatkuttava
 * katkaisematta. Tämä rakenne kuvaa tilanteen, jossa päätös tehdään.
 *
 * @param hasAccessToken onko käyttäjä kirjautunut ja token saatavilla
 * @param hasProject onko mittausprojekti valittuna
 * @param measurementWasRunning oliko mittaus käynnissä ennen sähkökatkoa
 * @param openRecordingSessionId palvelimelta löytynyt avoin tallennusjakso
 * @param currentRecordingSessionId tilan puolessa jo käytössä oleva jakso
 */
data class StartupSituation(
    val hasAccessToken: Boolean,
    val hasProject: Boolean,
    val measurementWasRunning: Boolean,
    val openRecordingSessionId: String? = null,
    val currentRecordingSessionId: String? = null,
)

/**
 * Käynnistyksen jälkeinen päätös.
 *
 * @param resumeMeasurement aloitetaanko mittaus uudelleen
 * @param recordingSessionId palautettavan tallennusjakson tunnus
 * @param needsManualStart onko käyttäjän aloitettava käsin
 * @param reason perustelut käyttäjän näytettäväksi
 */
data class StartupDecision(
    val resumeMeasurement: Boolean,
    val recordingSessionId: String?,
    val needsManualStart: Boolean,
    val reason: String,
)

/**
 * Päätös siitä, mitä käynnistyksen jälkeen tehdään.
 *
 * Päätös on tarkoituksella pelkkä funktio, jotta se voidaan testata
 * ilman Androidia. Sähkökatkon jälkeen vain yksi asia on varma: palvelimella
 * oleva avoin tallennusjakso. Jos se löytyy, tallennus jatkuu samaan
 * jaksoon - uutta jaksoa ei luoda, jottei mittauksen historia katkea.
 *
 * Jos tunnus tai projekti puuttuu, mitään ei aloiteta: käyttäjä aloittaa
 * mittauksen käsin eikä sovellus kaadu.
 */
object StartupRecovery {

    /**
     * Päättää käynnistyksen jälkeisen toiminnon.
     *
     * @param situation käynnistyksen jälkeinen tilanne
     * @return päätös toiminnasta
     */
    fun decide(situation: StartupSituation): StartupDecision {
        if (!situation.hasAccessToken) {
            return StartupDecision(
                resumeMeasurement = false,
                recordingSessionId = null,
                needsManualStart = true,
                reason = "Kirjautuminen puuttuu - käyttäjä aloittaa mittauksen käsin.",
            )
        }

        val open = situation.openRecordingSessionId?.trim().orEmpty()
        if (open.isNotEmpty()) {
            // Sama jakso on jo käytössä: sitä ei luoda uudelleen.
            val alreadyActive = open == situation.currentRecordingSessionId
            return StartupDecision(
                resumeMeasurement = true,
                recordingSessionId = open,
                needsManualStart = false,
                reason = if (alreadyActive) {
                    "Tallennusjakso on jo käynnissä - jatketaan samaa jaksoa."
                } else {
                    "Tallennusjakso palautettiin sähkökatkon jälkeen."
                },
            )
        }

        if (situation.measurementWasRunning) {
            return StartupDecision(
                resumeMeasurement = true,
                recordingSessionId = null,
                needsManualStart = false,
                reason = "Mittaus jatkuu ilman tallennusjaksoa.",
            )
        }

        return StartupDecision(
            resumeMeasurement = false,
            recordingSessionId = null,
            needsManualStart = true,
            reason = if (situation.hasProject) {
                "Ei käynnissä olevaa tallennusjaksoa."
            } else {
                "Ei valittua mittausprojektia."
            },
        )
    }
}
