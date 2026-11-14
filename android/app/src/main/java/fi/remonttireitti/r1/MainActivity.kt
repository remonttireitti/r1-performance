package fi.remonttireitti.r1

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as R1Application

        setContent {
            val viewModel: MeasurementViewModel = viewModel(
                factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T =
                        MeasurementViewModel(
                            context = applicationContext,
                            deviceStore = app.deviceStore,
                            supabase = app.supabaseClient,
                            deviceIdentity = app.deviceIdentity,
                        ) as T
                },
            )
            val state by viewModel.state.collectAsStateWithLifecycle()

            R1Theme(dark = state.themeMode.isDark) {
                R1AppScreen(
                    state = state,
                    onLogin = viewModel::login,
                    onLogout = viewModel::logout,
                    onStartMeasurement = viewModel::startMeasurement,
                    onStopMeasurement = viewModel::stopMeasurement,
                    onSelectProject = viewModel::selectProject,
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
                )
            }
        }
    }

    /**
     * Avaa uusin sovellusversio selaimessa, jotta APK voidaan ladata ja
     * asentaa.
     *
     * Tyhjä tai virheellinen osoite jätetään huomiotta: päivitys on
     * vapaaehtoinen eikä sen puuttuminen saa kaataa sovellusta.
     *
     * @param url APK-tiedoston osoite
     */
    private fun openUpdate(url: String) {
        if (url.isBlank()) return
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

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
