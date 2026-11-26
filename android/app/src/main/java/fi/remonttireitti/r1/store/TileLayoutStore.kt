package fi.remonttireitti.r1.store

import android.content.Context
import fi.remonttireitti.r1.ui.tiles.ProjectLayout
import fi.remonttireitti.r1.ui.tiles.TileLayouts

/**
 * Mittausnäkymän ruutuasettelu projektikohtaisesti.
 *
 * Asettelu tallennetaan JSONina tabletin omiin asetuksiin
 * (SharedPreferences "r1_tile_layouts"), avaimena projektin tunniste.
 * Ilman projektia käytetään avainta "none". Pilveen ei lähetetä mitään.
 */
class TileLayoutStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("r1_tile_layouts", Context.MODE_PRIVATE)

    fun load(projectId: String?): ProjectLayout = TileLayouts.decode(prefs.getString(key(projectId), null))

    fun save(projectId: String?, layout: ProjectLayout) {
        prefs.edit().putString(key(projectId), TileLayouts.encode(layout)).apply()
    }

    fun reset(projectId: String?) {
        prefs.edit().remove(key(projectId)).apply()
    }

    private fun key(projectId: String?) = "layout_" + (projectId?.takeIf { it.isNotBlank() } ?: "none")
}
