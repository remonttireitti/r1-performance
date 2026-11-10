package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.compressor.Compressor
import fi.remonttireitti.r1.cop.CopCalculator
import fi.remonttireitti.r1.data.CalculatedSample
import fi.remonttireitti.r1.data.ElectricalSample
import fi.remonttireitti.r1.data.RefrigerantSample
import fi.remonttireitti.r1.data.Sample
import fi.remonttireitti.r1.data.Timestamps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Anturien viimeisin lukema. */
data class SensorSnapshot(
    val pLowBarG: Double? = null,
    val pHighBarG: Double? = null,
    val tSuctionC: Double? = null,
    val tDischargeC: Double? = null,
    val tLiquidC: Double? = null,
    val batteryPct: Double? = null,
)

/** Mittausmoottorin tila. */
data class MeasurementState(
    val running: Boolean = false,
    val refrigerant: String = "R410A",
    /** R1-laitteen tyyppi (ilma-vesi / vesi-vesi). */
    val deviceType: DeviceType = DeviceType.AirToWater,
    /** Kompressorin sähkösyöttö: 1 vaihe tai 3 vaihe. */
    val supplyPhase: SupplyPhase = SupplyPhase.ThreePhase,
    /** Valittu kompressori (EN12900-kertoimilla tai pyyhkäisytilavuudella). */
    val compressor: Compressor? = null,
    /** Yleistilan pyyhkäisytilavuus (m3/h), kun valmistajan tietoja ei käytetä. */
    val genericDisplacementM3h: Double? = null,
    /** Yleistilan volumetrinen hyötysuhde. */
    val genericVolumetricEfficiency: Double = CopCalculator.CompressorSetup.DEFAULT_VOLUMETRIC_EFFICIENCY,
    val sensors: SensorSnapshot = SensorSnapshot(),
    val electrical: ThreePhaseElectrical? = null,
    val cop: CopCalculator.Result? = null,
    val lastSampleAt: Long? = null,
    val pendingUpload: Int = 0,
    val error: String? = null,
)

/**
 * Yhdistää Testo-anturit, sähkömittarin ja COP-laskennan yhdeksi
 * mittausvirraksi.
 *
 * Työnkulku:
 *  1. Testo-antureista luetaan paineet ja lämpötilat.
 *  2. ESP32-mittasalkusta luetaan kolmivaiheteho.
 *  3. Lasketaan COP kylmäpiirin entalpiamuutoksesta.
 *  4. Näyte tallennetaan offline-jonoon ja lähetetään pilveen.
 */
class MeasurementEngine(
    private val calculator: CopCalculator,
) {
    private val _state = MutableStateFlow(MeasurementState())
    val state: StateFlow<MeasurementState> = _state.asStateFlow()

    /**
     * Päivittää anturilukemat ja laskee COP:n.
     *
     * @return laskennan tulos, jos kaikki tarvittavat arvot olivat saatavilla
     */
    fun updateSensors(snapshot: SensorSnapshot): CopCalculator.Result? {
        val current = _state.value
        val result = if (
            snapshot.pLowBarG != null && snapshot.pHighBarG != null &&
            snapshot.tSuctionC != null && snapshot.tDischargeC != null &&
            snapshot.tLiquidC != null
        ) {
            calculator.calculate(
                fluid = current.refrigerant,
                pLowBarG = snapshot.pLowBarG,
                pHighBarG = snapshot.pHighBarG,
                tSuctionC = snapshot.tSuctionC,
                tDischargeC = snapshot.tDischargeC,
                tLiquidC = snapshot.tLiquidC,
                setup = current.compressorSetup(),
                electricalPowerKw = current.electrical?.effectivePowerKw(current.supplyPhase.usesThreeMeters),
            )
        } else {
            null
        }
        _state.value = current.copy(sensors = snapshot, cop = result)
        return result
    }

    /** Päivittää sähkömittarin lukeman ja laskee COP:n uudelleen. */
    fun updateElectrical(electrical: ThreePhaseElectrical) {
        val current = _state.value
        val result = current.cop?.let {
            calculator.calculate(
                fluid = current.refrigerant,
                pLowBarG = current.sensors.pLowBarG ?: return,
                pHighBarG = current.sensors.pHighBarG ?: return,
                tSuctionC = current.sensors.tSuctionC ?: return,
                tDischargeC = current.sensors.tDischargeC ?: return,
                tLiquidC = current.sensors.tLiquidC ?: return,
                setup = current.compressorSetup(),
                electricalPowerKw = electrical.effectivePowerKw(current.supplyPhase.usesThreeMeters),
            )
        }
        _state.value = current.copy(electrical = electrical, cop = result)
    }

    fun setRefrigerant(value: String) {
        _state.value = _state.value.copy(refrigerant = value)
    }

    /** Asettaa R1-laitteen tyypin. */
    fun setDeviceType(value: DeviceType) {
        _state.value = _state.value.copy(deviceType = value)
    }

    /**
     * Asettaa kompressorin sähkösyötön (1 vaihe / 3 vaihe).
     *
     * 1-vaihetilassa mittasalkun kokonaisteho on yhden vaiheen pätöteho.
     * 3-vaihetilassa firmware summaa kolmen vaiheen tehot.
     */
    fun setSupplyPhase(value: SupplyPhase) {
        _state.value = _state.value.copy(supplyPhase = value)
        recalculate()
    }

    /** Asettaa kompressorin (EN12900-kertoimilla tai pyyhkäisytilavuudella). */
    fun setCompressor(compressor: Compressor?) {
        _state.value = _state.value.copy(compressor = compressor)
        recalculate()
    }

    /** Asettaa yleistilan pyyhkäisytilavuuden (m3/h). */
    fun setGenericDisplacement(m3PerHour: Double?) {
        _state.value = _state.value.copy(genericDisplacementM3h = m3PerHour)
        recalculate()
    }

    /** Asettaa yleistilan volumetrisen hyötysuhteen. */
    fun setVolumetricEfficiency(value: Double) {
        _state.value = _state.value.copy(genericVolumetricEfficiency = value.coerceIn(0.3, 0.98))
        recalculate()
    }

    /** Laskee COP:n uudelleen nykyisistä arvoista. */
    fun recalculate() {
        val current = _state.value
        val sensors = current.sensors
        if (sensors.pLowBarG == null || sensors.pHighBarG == null ||
            sensors.tSuctionC == null || sensors.tDischargeC == null || sensors.tLiquidC == null
        ) {
            return
        }
        val result = calculator.calculate(
            fluid = current.refrigerant,
            pLowBarG = sensors.pLowBarG,
            pHighBarG = sensors.pHighBarG,
            tSuctionC = sensors.tSuctionC,
            tDischargeC = sensors.tDischargeC,
            tLiquidC = sensors.tLiquidC,
            setup = current.compressorSetup(),
            electricalPowerKw = current.electrical?.effectivePowerKw(current.supplyPhase.usesThreeMeters),
        )
        _state.value = current.copy(cop = result)
    }

    private fun MeasurementState.compressorSetup() = CopCalculator.CompressorSetup(
        compressor = compressor,
        genericDisplacementM3h = genericDisplacementM3h,
        genericVolumetricEfficiency = genericVolumetricEfficiency,
    )

    fun setRunning(running: Boolean) {
        _state.value = _state.value.copy(running = running)
    }

    fun setError(message: String?) {
        _state.value = _state.value.copy(error = message)
    }

    fun setPendingUpload(count: Int) {
        _state.value = _state.value.copy(pendingUpload = count)
    }

    /**
     * Muodostaa näytteen nykyisistä arvoista.
     *
     * Palauttaa null, jos kylmäpiirin mittaukset eivät ole valmiit.
     */
    fun buildSample(recordedAtMillis: Long = System.currentTimeMillis()): Sample? {
        val current = _state.value
        val sensors = current.sensors
        if (sensors.pLowBarG == null || sensors.pHighBarG == null ||
            sensors.tSuctionC == null || sensors.tDischargeC == null || sensors.tLiquidC == null
        ) {
            return null
        }
        val refrigerant = RefrigerantSample(
            pLowBarG = sensors.pLowBarG,
            pHighBarG = sensors.pHighBarG,
            tSuctionC = sensors.tSuctionC,
            tDischargeC = sensors.tDischargeC,
            tLiquidC = sensors.tLiquidC,
        )
        val electrical = current.electrical?.let {
            ElectricalSample(
                powerKw = it.powerKw,
                voltageL1 = it.voltageL1,
                voltageL2 = it.voltageL2,
                voltageL3 = it.voltageL3,
                currentL1 = it.currentL1,
                currentL2 = it.currentL2,
                currentL3 = it.currentL3,
                powerFactorL1 = it.powerFactorL1,
                powerFactorL2 = it.powerFactorL2,
                powerFactorL3 = it.powerFactorL3,
                totalPowerKw = it.totalPowerKw,
            )
        }
        val calculated = current.cop?.let {
            CalculatedSample(
                coolingCapacityKw = it.coolingCapacityKw,
                cop = it.cop,
                superheatK = it.superheatK,
                subcoolingK = it.subcoolingK,
                massFlowKgS = it.massFlowKgS,
            )
        }
        return Sample(
            recordedAt = Timestamps.iso(recordedAtMillis),
            refrigerant = refrigerant,
            electrical = electrical,
            calculated = calculated,
            flags = buildFlags(current),
        )
    }

    /** Varoitusmerkit välitettäväksi pilveen. */
    private fun buildFlags(state: MeasurementState): List<String> {
        val flags = mutableListOf<String>()
        val cop = state.cop ?: return flags
        cop.warnings.forEach { warning ->
            when {
                warning.contains("ylikuuma") -> flags += "low_superheat"
                warning.contains("alijäähdytystä") -> flags += "no_subcooling"
                warning.contains("taulukon alueen") -> flags += "pressure_out_of_range"
            }
        }
        val copValue = cop.cop
        if (copValue != null && copValue < 2.0) flags += "low_cop"
        return flags.distinct()
    }
}

