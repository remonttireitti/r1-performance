package fi.remonttireitti.r1.data

import android.content.Context
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Offline-lähetysjono: näytteet säilyvät levyllä, kun pilvi ei ole tavoitettavissa.
 *
 * Testo Smart on lähiverkossa, mutta internetyhteys voi katkaista kesken
 * mittauksen. Silloin näytteet kirjoitetaan tähän jonoon ja lähetetään
 * palvelimelle heti kun yhteys palautuu. Jono toimii samalla tavalla kuin
 * PC-sovelluksessa, joten molemmissa mittaus ei katoa verkkokatkon aikana.
 *
 * Tiedosto on JSON-rivit (JSONL): uusi näyte lisätään loppuun ja lähetetyt
 * poistetaan käsittelemällä tiedosto uudelleen.
 */
class OfflineReadingQueue(private val file: File) {

    /**
     * Jonko tiedosto laitteen tallennustilassa.
     *
     * @param context sovelluksen konteksti
     */
    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

    /** Väliaikainen tiedosto, jota käytetään uudelleenkirjoituksessa. */
    private val tempFile = File(file.parentFile, "$FILE_NAME.tmp")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    /**
     * Jonossa olevien näytteiden määrä.
     */
    fun count(): Int {
        if (!file.exists()) return 0
        return file.readLines(Charsets.UTF_8).count { it.isNotBlank() }
    }

    /**
     * Lisää näytteen jonoon.
     *
     * @param reading lähetettävä näyte
     */
    fun append(reading: R1Reading) {
        file.appendText(
            json.encodeToString(R1Reading.serializer(), reading) + "\n",
            Charsets.UTF_8,
        )
    }

    /**
     * Lukee jonon ensimmäiset näytteet.
     *
     * @param limit suurin määrä
     * @return näytteet lähetettäväksi
     */
    fun take(limit: Int): List<R1Reading> {
        if (!file.exists() || limit <= 0) return emptyList()
        val result = mutableListOf<R1Reading>()
        for (line in file.readLines(Charsets.UTF_8)) {
            if (line.isBlank()) continue
            val reading = runCatching {
                json.decodeFromString(R1Reading.serializer(), line)
            }.getOrNull() ?: continue
            result += reading
            if (result.size >= limit) break
        }
        return result
    }

    /**
     * Poistaa lähetetyt näytteet jonosta.
     *
     * @param count poistettavien näytteiden määrä
     */
    fun remove(count: Int) {
        if (count <= 0 || !file.exists()) return
        val remaining = file.readLines(Charsets.UTF_8)
            .filter { it.isNotBlank() }
            .drop(count)
        writeAtomically(remaining)
    }

    /** Tyhjentää jonon. */
    fun clear() {
        if (file.exists()) file.delete()
        if (tempFile.exists()) tempFile.delete()
    }

    /**
     * Kirjoittaa rivit tiedostoon niin, ettei keskeneräinen kirjoitus riko jonoa.
     *
     * @param lines rivit
     */
    private fun writeAtomically(lines: List<String>) {
        tempFile.writeText(
            if (lines.isEmpty()) "" else lines.joinToString("\n", postfix = "\n"),
            Charsets.UTF_8,
        )
        if (!tempFile.renameTo(file)) {
            // Nimetys ei onnistunut: uusi sisältö on jo väliaikaisessa
            // tiedostossa, joten se voidaan kirjoittaa suoraan ilman
            // datahävikkiä.
            file.writeText(tempFile.readText(Charsets.UTF_8), Charsets.UTF_8)
            tempFile.delete()
        }
    }

    companion object {
        /** Jonon tiedoston nimi. */
        const val FILE_NAME = "pending-readings.jsonl"

        /** Suurin näytemäärä jonossa (vastaa PC-sovelluksen rajaa). */
        const val MAX_PENDING = 50_000
    }
}
