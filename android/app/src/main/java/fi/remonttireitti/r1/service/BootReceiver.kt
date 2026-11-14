package fi.remonttireitti.r1.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import fi.remonttireitti.r1.MainActivity

/**
 * Käynnistää sovelluksen uudelleen sähkökatkon jälkeen.
 *
 * Laite on kohteessa viikon ilman ylläpitäjää, joten käynnistyksen on
 * tapettava itse itsensä. Vastaanotetaan kaksi intentsiä:
 *  - `BOOT_COMPLETED`: laite käynnistyi sähkökatkon jälkeen,
 *  - `MY_PACKAGE_REPLACED`: sovellus päivitettiin, joten käynnistys on
 *    turvallista tehdä uudelleen.
 *
 * Palvelu käynnistetään ensin, koska etukäteispalvelu antaa oikeuden
 * avata ikkunan taustasta. Sen jälkeen avataan päänäkymä: siellä
 * mittaus palautuu käynnistyksen yhteydessä.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        // Palvelu ensin: se pitää prosessin elossa ja sallii ikkunan avaamisen.
        runCatching { MeasurementKeepAliveService.start(context) }
            .onFailure { error ->
                Log.w(TAG, "Etukäteispalvelun käynnistys epäonnistui: ${error.message}")
            }

        // Päänäkymä: FLAG_ACTIVITY_CLEAR_TOP tuo olemassa olevan ikkunan
        // eteen sen sijaan, että syntyisi uusi.
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
            )
        }.onFailure { error ->
            Log.w(TAG, "Sovelluksen käynnistys epäonnistui: ${error.message}")
        }
    }

    private companion object {
        const val TAG = "R1BootReceiver"
    }
}
