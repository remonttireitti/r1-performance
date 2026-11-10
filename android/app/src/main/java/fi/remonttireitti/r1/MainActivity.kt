package fi.remonttireitti.r1

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import fi.remonttireitti.r1.ui.MeasurementViewModel
import fi.remonttireitti.r1.ui.R1AppScreen
import fi.remonttireitti.r1.ui.theme.R1Theme

/**
 * Sovelluksen ainoa Activity.
 *
 * Tabletilla sovellus on vaakanäytöllä, ja sen tehtävänä on:
 *  1. lukea iPhone 16:n Testo Smart -sovelluksen anturitiedot (WiFi/HTTP),
 *  2. lukea ESP32-mittasalkun sähkömittaus (UDP),
 *  3. laskea COP ja synkronoida tulokset bc-smartappiin.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as R1Application

        setContent {
            R1Theme {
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

                R1AppScreen(
                    state = state,
                    onLogin = viewModel::login,
                    onLogout = viewModel::logout,
                    onStartMeasurement = viewModel::startMeasurement,
                    onStopMeasurement = viewModel::stopMeasurement,
                    onProbeRoleChange = viewModel::setProbeRole,
                    onRefrigerantChange = viewModel::setRefrigerant,
                    onDeviceTypeChange = viewModel::setDeviceType,
                    onSupplyPhaseChange = viewModel::setSupplyPhase,
                    onTestoHostChange = viewModel::setTestoHost,
                )
            }
        }
    }
}
