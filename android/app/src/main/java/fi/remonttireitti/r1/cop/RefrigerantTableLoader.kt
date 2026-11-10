package fi.remonttireitti.r1.cop

import android.content.Context
import kotlinx.serialization.json.Json

/**
 * Taulukkojen lataus sovelluksen resursseista.
 *
 * Taulukot on generoitu CoolPropilla ja pakattu yhteen JSON-tiedostoon
 * (`assets/refrigerant-tables.json`). Sama tiedosto kopioidaan
 * testiresursseihin, jotta yksikkötestit käyttävät samoja lukuja.
 */
object RefrigerantTableLoader {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Lataa taulukot sovelluksen resursseista.
     *
     * @throws IllegalStateException jos taulukkotiedosto puuttuu
     */
    fun load(context: Context): RefrigerantTables {
        val raw = context.assets.open("refrigerant-tables.json")
            .bufferedReader()
            .use { it.readText() }
        return json.decodeFromString(RefrigerantTables.serializer(), raw)
    }
}
