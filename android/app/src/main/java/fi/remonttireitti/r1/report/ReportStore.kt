package fi.remonttireitti.r1.report

import android.content.Context
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Palveluraporttien tallennus laitteelle.
 *
 * Raportit tallennetaan JSON-tiedostoina sovelluksen yksityiseen
 * hakemistoon, joten ne säilyvät sovelluksen uudelleenkäynnistyksen yli ja
 * ne voidaan myöhemmin jakaa PDF-muodossa.
 */
class ReportStore(private val context: Context) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Raporttikansio. */
    private fun dir(): File = File(context.filesDir, "reports").apply { mkdirs() }

    /** Tallentaa raportin ja palauttaa onnistuiko. */
    fun save(report: ServiceReport): Boolean = runCatching {
        val file = File(dir(), fileName(report))
        file.writeText(json.encodeToString(ServiceReport.serializer(), report), Charsets.UTF_8)
        true
    }.getOrDefault(false)

    /** Kaikki tallennetut raportit, uusin ensin. */
    fun list(): List<ServiceReport> {
        val files = dir().listFiles { file -> file.extension == "json" } ?: return emptyList()
        return files.mapNotNull { file ->
            runCatching {
                json.decodeFromString(ServiceReport.serializer(), file.readText(Charsets.UTF_8))
            }.getOrNull()
        }.sortedByDescending { it.startedAtMillis }
    }

    /** Hakee raportin tunnuksen perusteella. */
    fun load(id: String): ServiceReport? = list().firstOrNull { it.id == id }

    /** Poistaa raportin. */
    fun delete(id: String): Boolean {
        val file = File(dir(), "$id.json")
        return if (file.exists()) file.delete() else false
    }

    /** Tallennetun raportin tiedostonimi. */
    private fun fileName(report: ServiceReport): String =
        "${report.startedAtMillis}_${report.kind.name}_${report.shortId}.json"
}
