package fi.remonttireitti.r1

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import fi.remonttireitti.r1.update.ApkDownloadResult
import fi.remonttireitti.r1.update.ApkDownloader
import kotlinx.coroutines.launch
import fi.remonttireitti.r1.service.MeasurementKeepAliveService
import fi.remonttireitti.r1.ui.MeasurementViewModel
import fi.remonttireitti.r1.ui.R1AppScreen
import fi.remonttireitti.r1.ui.theme.R1Theme
import java.io.File

/**
 * Sovelluksen ainoa Activity.
 *
 * Tabletilla sovellus on vaakanäytöllä, ja sen tehtävänä on:
 *  1. lukea Testo Smart -sovelluksen anturitiedot (WiFi/HTTP),
 *  2. lukea ESP32-mittasalkun sähkömittaus (UDP),
 *  3. laskea COP ja synkronoida tulokset bc-smartappiin,
 *  4. tehdä tyhjennys- ja tiiveyskoe-raportit.
 *
 * Laite on kohteessa ilman ylläpitäjää, joten Activity pitää huolta
 * myös sähkökatkon kestävyydestä: näyttö ei sammu mittauksen ajan ja
 * etukäteispalvelu käynnistetään mittauksen mukaan.
 */
class MainActivity : ComponentActivity() {

    /**
     * Mittauksen ViewModel.
     *
     * Activityn omana, jotta se on käytettävissä myös `onStart` ja
     * `onStop` -kutsuissa, joissa etukäteispalvelu synkronoidaan.
     */
    private val viewModel: MeasurementViewModel by lazy {
        val app = application as R1Application
        ViewModelProvider(
            this,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    MeasurementViewModel(
                        context = app.applicationContext,
                        deviceStore = app.deviceStore,
                        supabase = app.supabaseClient,
                        deviceIdentity = app.deviceIdentity,
                    ) as T
            },
        ).get(MeasurementViewModel::class.java)
    }

    /**
     * Ilmoitusoikeuden pyyntö.
     *
     * Käyttäjä saa kieltää ilmoitukset: tällöin mittaus jatkuu, mutta
     * tilaa ei näytetä ilmoituspalkissa.
     */
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        // Ei toimenpiteitä: lupa on vain tiedotus, mittaus ei riipu siitä.
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Näyttö pysyy päällä, jotta tabletin näyttö ei sammu kesken
        // mittauksen. Lukitusnäytöllä sovellus näkyy suoraan.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }

        requestNotificationPermission()

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()

            R1Theme(dark = state.themeMode.isDark) {
                R1AppScreen(
                    state = state,
                    onLogin = viewModel::login,
                    onLogout = viewModel::logout,
                    onStartMeasurement = viewModel::startMeasurement,
                    onStopMeasurement = viewModel::stopMeasurement,
                    onSelectProject = viewModel::selectProject,
                    onRefreshProjects = viewModel::refreshProjectsForPicker,
                    onHeatingModeChange = viewModel::setHeatingMode,
                    onStartRecording = viewModel::startRecording,
                    onStopRecording = viewModel::stopRecording,
                    onChannelRoleChange = viewModel::setChannelRole,
                    onChannelSlotChange = viewModel::setChannelSlot,
                    onAirDuctChange = viewModel::setAirDuct,
                    onRefrigerantChange = viewModel::setRefrigerant,
                    onSaveRefrigerant = viewModel::saveRefrigerant,
                    onElectricalSourceChange = viewModel::setElectricalSource,
                    onShellyHostChange = viewModel::setShellyHost,
                    onShellySubnetChange = viewModel::setShellySubnet,
                    onScanShelly = viewModel::scanShelly,
                    onSaveElectricalMeter = viewModel::saveElectricalMeter,
                    onManualElectricalChange = viewModel::setManualElectrical,
                    onManualSensorChange = viewModel::setManualSensor,
                    onReferenceCopChange = viewModel::setReferenceCop,
                    onScaleWeightChange = viewModel::setScaleWeight,
                    onScaleZeroChange = viewModel::setScaleZero,
                    onChargeChange = viewModel::addCharge,
                    onTestoHostChange = viewModel::setTestoHost,
                    onTestoScan = viewModel::scanTesto,
                    onTestoCandidateSelect = viewModel::selectTestoCandidate,
                    onThemeModeChange = viewModel::setThemeMode,
                    onReportKindChange = viewModel::setReportKind,
                    onReportConfigChange = viewModel::setReportConfig,
                    onStartReport = viewModel::startReport,
                    onStopReport = viewModel::stopReport,
                    onSaveReport = viewModel::saveReport,
                    onDeleteReport = viewModel::deleteReport,
                    onExportReport = { report -> shareReport(viewModel.exportReportPdf(report)) },
                    onCheckUpdate = viewModel::checkForUpdate,
                    onOpenUpdate = { url -> openUpdate(url) },
                    onPressureSourceChange = viewModel::setPressureSource,
                    onZeroEspPressure = viewModel::zeroEspPressure,
                    onSetTestPressureChannels = viewModel::setTestPressureChannels,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.setAppForeground(true)
        MeasurementKeepAliveService.sync(this, viewModel.state.value.measuring)
    }

    override fun onStop() {
        viewModel.setAppForeground(false)
        super.onStop()
        // Palvelu jää käyntiin, jos mittaus jatkuu: laite on kohteessa
        // ilman ylläpitäjää, joten prosessi ei saa tukehtua.
        MeasurementKeepAliveService.sync(this, viewModel.state.value.measuring)
    }

    /**
     * Pyytää ilmoitusoikeuden Android 13 ja uudemmissa.
     *
     * Lupa ei estä mittausta: jos käyttäjä kieltää, mittaus jatkuu
     * ilman ilmoitusta.
     */
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) return
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** Päivityksen lataus on käynnissä: toista latausta ei aloiteta. */
    private var updateDownloading = false

    /**
     * Lataa uusimman version sovelluksen sisällä, tarkistaa sen SHA-256-summan
     * ja avaa Androidin oman asentajan, joka kysyy käyttäjältä vahvistuksen.
     *
     * Ensimmäisellä kerralla Android vaatii luvan asentaa tästä sovelluksesta:
     * avataan asetus, ja käyttäjä painaa päivitystä uudelleen luvan jälkeen.
     * Väärä tai puuttuva tarkistussumma estää asennuksen.
     *
     * @param url APK-tiedoston osoite
     */
    private fun openUpdate(url: String) {
        if (url.isBlank() || updateDownloading) return
        val info = viewModel.state.value.updateAvailable?.takeIf { it.apkUrl == url } ?: return
        if (!packageManager.canRequestPackageInstalls()) {
            toast("Salli asennus tästä sovelluksesta ja paina päivitystä uudelleen.")
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")),
                )
            }
            return
        }
        updateDownloading = true
        toast("Ladataan päivitystä ${info.versionName}…")
        lifecycleScope.launch {
            val result = ApkDownloader.download(info, File(cacheDir, "updates"))
            updateDownloading = false
            when (result) {
                is ApkDownloadResult.Failed -> toast(result.message)
                is ApkDownloadResult.Ready -> runCatching {
                    val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.fileprovider", result.file)
                    startActivity(
                        Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "application/vnd.android.package-archive")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        },
                    )
                }.onFailure { toast("Asentajan avaus epäonnistui: ${it.message}") }
            }
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    /**
     * Jakaa valmiin PDF-raportin käyttäjän valitsemalle sovellukselle.
     *
     * @param file raportin PDF-tiedosto
     */
    private fun shareReport(file: File) {
        if (!file.exists()) return
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "Jaa raportti"))
    }
}
