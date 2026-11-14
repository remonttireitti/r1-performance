package fi.remonttireitti.r1.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import fi.remonttireitti.r1.MainActivity
import fi.remonttireitti.r1.R

/**
 * Etukäteispalvelu, joka pitää mittauksen käynnissä taustalla.
 *
 * Laite jää kohteeseen vioksi ilman ylläpitäjää, joten:
 *  - prosessia ei saa tappaa taustassa (etukäteispalvelu),
 *  - laite ei saatua nukkua kokonaan mittauksen ajaksi (osittainen
 *    wakelock), ja
 *  - käyttäjän näyttöön tulee ilmoitus tilan näyttämiseksi.
 *
 * Palvelu ei itse mittaa: mittauksen aja ViewModel, joka lähettää tähän
 * vain tilan (yhteys pilveen, jonossa olevien näytteiden määrä).
 */
class MeasurementKeepAliveService : Service() {

    /** Osittainen wakelock: CPU ei nuku kokonaan mittauksen ajaksi. */
    private var wakeLock: PowerManager.WakeLock? = null

    /** Vartijan ajoitus: päänäkymä käynnistetään uudelleen tarvittaessa. */
    private val handler = Handler(Looper.getMainLooper())

    /**
     * Vartijan tehtävä.
     *
     * Mittauksen logiikka asuu ViewModelissa, joten päänäkymän kaatuminen
     * pysäyttäisi mittauksen. Palvelu tarkistaa minuutin välein, onko mittaus
     * yhä elossa, ja käynnistää päänäkymän uudelleen jos se ei ole.
     */
    private val watchdog = object : Runnable {
        override fun run() {
            ensureMeasurementRunning()
            handler.postDelayed(this, KeepAliveWatchdog.CHECK_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        handler.postDelayed(watchdog, KeepAliveWatchdog.CHECK_INTERVAL_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android vaatii startForeground()-kutsun viiden sekunnin kuluessa,
        // joten se tehdään heti.
        startInForeground()
        acquireWakeLock()
        running = true
        notifyStatus(this)
        // Palvelu käynnistetään uudelleen, jos järjestelmä sen tappaa.
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        releaseWakeLock()
        handler.removeCallbacks(watchdog)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Siirtää palvelun etualalle ja näyttää jatkuvan ilmoituksen.
     *
     * Jos etualalle siirtyminen epäonnistuu (esimerkiksi kun sovellus
     * ei saa aloittaa taustapalvelua), palvelu pysäytetään, jotta se ei
     * jää turhaan pyörimään.
     */
    private fun startInForeground() {
        val notification = buildNotification(this, status)
        runCatching {
            // Tyyppi on specialUse: Android 15 rajoittaa dataSync-palvelun
            // kuuteen tuntiin vuorokaudessa, mutta mittaus kestää viikon.
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        }.onFailure { error ->
            Log.w(TAG, "Etualalle siirtyminen epäonnistui: ${error.message}")
            stopSelf()
        }
    }

    /**
     * Luo ilmoituskanavan.
     *
     * Kanavan merkitys on matala: ilmoitus näkyy, mutta ei soi eikä
     * häiritse mittauksen aikana.
     */
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            KeepAliveStatusText.TITLE,
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Kertoo, että R1 Mittari mittaa ja toimii taustalla."
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * Ottaa osittaisen wakelockin, jotta laite ei nuku kokonaan.
     */
    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val power = getSystemService(PowerManager::class.java) ?: return
        wakeLock = power.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "$packageName:measurement",
        ).apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    /** Vapauttaa wakelockin mittauksen loputtua. */
    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    /**
     * Varmistaa, että mittaus on edelleen käynnissä.
     *
     * Jos mittauksen merkkiä ei ole tullut hetkeen, päänäkymä on kaatunut
     * tai suljettu. Se käynnistetään uudelleen, jotta mittaus jatkuu
     * katkaisematta ilman ylläpitäjää.
     */
    private fun ensureMeasurementRunning() {
        val needsRestart = KeepAliveWatchdog.needsRestart(
            status = status,
            lastHeartbeatAt = lastHeartbeatAt,
            now = System.currentTimeMillis(),
        )
        if (!needsRestart) return
        Log.w(TAG, "Mittaus näyttää keskeytyneeltä - käynnistetään päänäkymä uudelleen.")
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
            )
        }.onFailure { error ->
            Log.w(TAG, "Päänäkymän käynnistys epäonnistui: ${error.message}")
        }
    }

    companion object {
        private const val TAG = "R1KeepAlive"

        /** Ilmoituskanavan tunnus. */
        const val CHANNEL_ID = "r1_measurement"

        /** Ilmoituksen tunnus. */
        private const val NOTIFICATION_ID = 4101

        /** Palvelun viimeisin tila ViewModelista. */
        @Volatile
        private var status = KeepAliveStatus()

        /** Milloin mittaus viimeksi ilmoitti itsestään (epoch-ms). */
        @Volatile
        private var lastHeartbeatAt = 0L

        /** Onko palvelu käynnissä. */
        @Volatile
        private var running = false

        /**
         * Käynnistää etukäteispalvelun.
         *
         * @param context konteksti
         */
        fun start(context: Context) {
            // Palvelu on jo käynnissä: ei käynnistetä uudelleen, jotta
            // taustakäynnistystä ei yritetä turhaan.
            if (running) return
            val intent = Intent(context, MeasurementKeepAliveService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }.onFailure { error ->
                Log.w(TAG, "Etukäteispalvelun käynnistys epäonnistui: ${error.message}")
            }
        }

        /**
         * Lopettaa etukäteispalvelun.
         *
         * @param context konteksti
         */
        fun stop(context: Context) {
            runCatching {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, MeasurementKeepAliveService::class.java),
                )
            }.onFailure { error ->
                Log.w(TAG, "Etukäteispalvelun lopetus epäonnistui: ${error.message}")
            }
            running = false
        }

        /**
         * Synkronoi palvelun mittauksen tilaan.
         *
         * @param context konteksti
         * @param measuring onko mittaus käynnissä
         */
        fun sync(context: Context, measuring: Boolean) {
            if (measuring) start(context) else stop(context)
        }

        /**
         * Päivittää palvelun tilan ViewModelista.
         *
         * @param context konteksti
         * @param status uusi tila
         */
        fun updateStatus(context: Context, status: KeepAliveStatus) {
            this.status = status
            if (!running) return
            notifyStatus(context.applicationContext)
        }

        /**
         * Päivittää näkyvissä olevan ilmoituksen.
         *
         * @param context konteksti
         */
        private fun notifyStatus(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            runCatching { manager.notify(NOTIFICATION_ID, buildNotification(context, status)) }
        }

        /**
         * Ilmoittaa, että mittaus on edelleen käynnissä.
         *
         * Palvelun vartija käynnistää päänäkymän uudelleen, jos merkkiä
         * ei ole tullut [KeepAliveWatchdog.DEFAULT_TIMEOUT_MS] aikana.
         *
         * @param context konteksti
         */
        fun reportHeartbeat(context: Context) {
            lastHeartbeatAt = System.currentTimeMillis()
            val manager = context.applicationContext
                .getSystemService(NotificationManager::class.java) ?: return
            if (!running) return
            runCatching { manager.notify(NOTIFICATION_ID, buildNotification(context, status)) }
        }

        /**
         * Rakentaa jatkuvan ilmoituksen.
         *
         * @param context konteksti
         * @param status palvelun tila
         * @return ilmoitus
         */
        private fun buildNotification(context: Context, status: KeepAliveStatus): Notification {
            val contentIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle(KeepAliveStatusText.TITLE)
                .setContentText(KeepAliveStatusText.status(status))
                .setSmallIcon(R.drawable.ic_stat_r1)
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setShowWhen(false)
                .build()
        }
    }
}
