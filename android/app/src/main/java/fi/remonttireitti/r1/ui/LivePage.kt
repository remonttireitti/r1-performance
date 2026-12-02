package fi.remonttireitti.r1.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fi.remonttireitti.r1.measurement.ElectricalSource
import fi.remonttireitti.r1.cop.RefrigerantProperties
import fi.remonttireitti.r1.cop.RefrigerantTableLoader
import fi.remonttireitti.r1.measurement.IlpOperatingMode
import fi.remonttireitti.r1.measurement.IlpSuctionEstimate
import fi.remonttireitti.r1.measurement.ManualSensorKey
import fi.remonttireitti.r1.measurement.mergeMissing
import fi.remonttireitti.r1.measurement.MeasurementPositions
import fi.remonttireitti.r1.measurement.MeasurementSlot
import fi.remonttireitti.r1.measurement.ProbeRole
import fi.remonttireitti.r1.measurement.ProjectRequirements
import fi.remonttireitti.r1.measurement.SensorSnapshot
import fi.remonttireitti.r1.measurement.clampCheck
import fi.remonttireitti.r1.measurement.slotValue
import fi.remonttireitti.r1.data.R1SideType
import fi.remonttireitti.r1.testo.ChannelKind
import fi.remonttireitti.r1.ui.theme.R1Colors
import androidx.compose.ui.platform.LocalContext
import fi.remonttireitti.r1.measurement.LogPhAvailability
import fi.remonttireitti.r1.store.TileLayoutStore
import fi.remonttireitti.r1.ui.tiles.COP_SOURCE
import fi.remonttireitti.r1.ui.tiles.ProjectLayout
import fi.remonttireitti.r1.ui.tiles.TileConfig
import fi.remonttireitti.r1.ui.tiles.TileEditBar
import fi.remonttireitti.r1.ui.tiles.TileGrid
import fi.remonttireitti.r1.ui.tiles.TileLayouts
import fi.remonttireitti.r1.ui.tiles.TileType
import java.time.Duration
import java.time.Instant
import kotlin.math.cos
import kotlin.math.sin

/**
 * Tablet-sovelluksen etusivu.
 *
 * Etusivu on mittaussovellusten tapaan live-näkymä: paineet ympyrämittareina
 * ja lämpötilat sekä muut mittauspisteet numeroina, kuten Testo Smart
 * -sovelluksessa. Sen lisäksi näytetään projektin omat mittauspisteet, joten
 * sama sovellus näyttää aina juuri kohteen mittauspisteet.
 *
 * Näkymä koostuu ruuduista (ui/tiles): oletuksena painemittarit,
 * mittauspisteet, valmius, käsinsyöttö ja tulokset. Käyttäjä voi
 * muokkaustilassa lisätä, poistaa, järjestää ja muuttaa ruutujen kokoa
 * (myös arvo-, trendi- ja log p-h -ruudut). Tallennusjakso aloitetaan ja lopetetaan sivun
 * alareunan napista.
 *
 * @param state sovelluksen tila
 * @param onOpenProject mittausprojektin valinta
 * @param onOpenDevice laitekortti, joka korjaa valmiusrivin
 * @param onManualSensorChange käsinarvo puuttuvalle pisteelle
 */
@Composable
fun LivePage(
    state: AppState,
    onOpenProject: () -> Unit,
    onOpenDevice: (DeviceTarget) -> Unit,
    onManualSensorChange: (ManualSensorKey, Double?) -> Unit,
) {
    val project = state.projects.firstOrNull { it.id == state.projectId }
    val requirements = project?.let { ProjectRequirements.required(it) }.orEmpty()
    val appContext = LocalContext.current
    val refrigerantProperties = remember {
        RefrigerantProperties(RefrigerantTableLoader.load(appContext))
    }
    val ratedPowerW = IlpSuctionEstimate.recentPeakElectricalW(state.history)
    val runStatus = liveRunStatus(
        heatingMode = state.heatingMode,
        defrosting = state.defrosting,
        electricalKw = state.effectivePowerKw,
        ratedPowerW = ratedPowerW,
        evapCapacityKw = state.evapCapacityKw,
        condCapacityKw = state.condCapacityKw,
        circuitCop = state.cop?.cop,
        sideCop = state.sideCop,
        condSideCop = state.condSideCop,
    )

    // Mittauspisteet: projektin vaatimukset, ja ilman projektia perusjoukko.
    val isIlp = project?.equipmentType == "air_to_air_hp"
    val roles: List<ProbeRole> = if (requirements.isNotEmpty()) {
        val requiredRoles = requirements.map { it.role }
        val activeIlpRoles = if (isIlp) {
            // ILP-kaavion paine- ja putkitunnukset seuraavat fyysisiä
            // mittauspisteitä. Kummassakin käyttötilassa näytetään vain
            // kyseisen tilan kaksi aktiivista putkilämpötilaa.
            // Sama järjestys kuin web-kaaviossa: imupaine vasemmalla, korkeapaine oikealla.
            val pressureRoles = listOf(ProbeRole.LowPressure, ProbeRole.HighPressure)
            val indoorAirRoles = setOf(
                ProbeRole.EvapAirInTemperature,
                ProbeRole.EvapAirOutTemperature,
                ProbeRole.CondAirInTemperature,
                ProbeRole.CondAirOutTemperature,
            )
            val activeIndoorAirRoles = if (state.heatingMode) {
                listOf(ProbeRole.CondAirInTemperature, ProbeRole.CondAirOutTemperature)
            } else {
                listOf(ProbeRole.EvapAirInTemperature, ProbeRole.EvapAirOutTemperature)
            }
            val operatingRoles = requiredRoles.filterNot { it in indoorAirRoles } +
                if (requiredRoles.any { it in indoorAirRoles }) activeIndoorAirRoles else emptyList()
            operatingRoles.filterNot { it == ProbeRole.LowPressure || it == ProbeRole.HighPressure } + pressureRoles
        } else requiredRoles
        activeIlpRoles + if (isIlp) listOf(ProbeRole.IlpOutdoorAmbientTemperature) else emptyList()
    } else {
        listOf(
            ProbeRole.LowPressure,
            ProbeRole.HighPressure,
            ProbeRole.SuctionTemperature,
            ProbeRole.DischargeTemperature,
            ProbeRole.ExpansionOutTemperature,
            ProbeRole.LiquidTemperature,
            ProbeRole.ElectricalPower,
        )
    }

    // ILP:n näkyvät tunnukset ja mittauspaikat pysyvät fyysisinä myös
    // lämmityksessä. Laskentaa varten käännetty näkymä ei saa tyhjentää T1/T5/T6-lukemia.
    val sensors = if (project?.equipmentType == "air_to_air_hp") state.sensors else state.effectiveSensors
    fun displayRoleValue(role: ProbeRole): Double? = when {
        isIlp && state.heatingMode && role == ProbeRole.HighPressure -> sensors.pLowBarG // service port P1
        isIlp && state.heatingMode && role == ProbeRole.LowPressure -> sensors.pHighBarG // second sensor P2
        else -> liveRoleValue(role, sensors, state.effectivePowerKw)
    }

    // Ilmapuolen ilmamäärä ja kosteus näytetään erillisinä pisteinä: ne ovat
    // lämpötehon laskennan lähteitä, eivät pakollisia antureita. Säännöt ovat
    // samat kuin verkkokäyttöliittymän piirikaaviossa. ILP:n näkymä näyttää
    // fyysiset mittauspisteet, joten käsinarvot ja projektin arvot täydentävät
    // anturiarvoja mutta eivät käännä rooleja.
    val evapAirSide = project?.evapSideType == R1SideType.Air.value
    val condAirSide = project?.condSideType == R1SideType.Air.value
    val sideSensors = if (isIlp) {
        state.sensors.mergeMissing(state.manualSensors).mergeMissing(state.projectSensors)
    } else {
        state.effectiveSensors
    }
    val extraRoles = IlpOperatingMode.airflowRoles(
        ilp = isIlp,
        heating = state.heatingMode,
        evapAir = evapAirSide,
        condAir = condAirSide,
    ) + IlpOperatingMode.humidityRoles(
        ilp = isIlp,
        heating = state.heatingMode,
        evapInPct = sideSensors.evapAirInHumidityPct,
        evapOutPct = sideSensors.evapAirOutHumidityPct,
        condInPct = sideSensors.condAirInHumidityPct,
        condOutPct = sideSensors.condAirOutHumidityPct,
    )
    val extraPoints = extraRoles.map { role ->
        LivePoint(
            role = role,
            label = role.label,
            value = liveRoleValue(role, sideSensors, state.effectivePowerKw),
            unit = unitFor(role),
            channel = channelLabel(state, role),
        )
    }

    // ILP:n sisäyksikön kennon lämpötila johdetaan puhallusilman lämpötilasta:
    // sisäkennolla ei ole luotettavaa lämpötila-anturia. Kun käyttötila on
    // epäselvä (auto ilman varmistusta), arvoa ei näytetä lainkaan.
    val ilpCoilPoint = if (isIlp) {
        val heating = when {
            state.ilpManualMode != null -> state.ilpManualMode
            state.ilpModeConfirmed -> state.heatingMode
            else -> null
        }
        val outlet = IlpOperatingMode.indoorOutletAirC(
            sideSensors.evapAirInC,
            sideSensors.evapAirOutC,
            sideSensors.condAirInC,
            sideSensors.condAirOutC,
        )
        IlpOperatingMode.indoorCoilTemperature(heating, outlet)?.let { coil ->
            LivePoint(
                role = null,
                label = "KENNON LÄMPÖTILA",
                value = coil,
                unit = "°C",
                channel = "",
                source = "ARVIO",
            )
        }
    } else {
        null
    }

    // Mittauskokoonpano on kokonaisuuden totuus: kun verkkokäyttöliittymä on
    // määritellyt paikat, ne näytetään sellaisinaan käyttäjän nimineen.
    // ILP:llä verkkoprojektin yleiset mittauspaikat (esim. Nestelinja,
    // Höyrystimen kenno) eivät kuvaa laitteen fyysisiä T1–T6-antureita.
    // Käytä siksi ILP:n roolilistaa myös silloin, kun projektilla on plan.
    val plan = state.measurementPlan.takeUnless { project?.equipmentType == "air_to_air_hp" }
    val measured = if (plan != null) {
        val planPoints = plan.slots.map { slot ->
            val role = MeasurementPositions.role(slot.position)
            LivePoint(
                role = role,
                label = slot.label,
                value = if (role == ProbeRole.ElectricalPower) {
                    displayRoleValue(role)
                } else {
                    slotValue(slot, sensors)
                },
                unit = MeasurementPositions.unit(slot.position),
                channel = sourceChannel(state, role).ifBlank { channelLabelForSlot(state, slot) },
            )
        }
        val outdoorAmbient = if (project?.equipmentType == "air_to_air_hp") {
            listOf(
                LivePoint(
                    role = ProbeRole.IlpOutdoorAmbientTemperature,
                    label = "Ulkoilma · käsin",
                    value = liveRoleValue(ProbeRole.IlpOutdoorAmbientTemperature, sensors, state.effectivePowerKw),
                    unit = "°C",
                    channel = "käsin",
                ),
            )
        } else {
            emptyList()
        }
        planPoints + outdoorAmbient + extraPoints
    } else {
        val suctionEstimate = if (isIlp && state.heatingMode) {
            IlpSuctionEstimate.estimatedSuctionBarG(
                heating = true,
                defrosting = state.defrosting,
                powerKw = state.effectivePowerKw,
                ratedPowerW = ratedPowerW,
                measuredSecondBarG = sensors.pHighBarG,
                coilC = sensors.tLiquidC ?: sensors.tCoilC,
                refrigerant = project?.refrigerant,
                properties = refrigerantProperties,
            )
        } else {
            null
        }
        val rolePoints = roles.map { role ->
            val estimatedSuction = isIlp && state.heatingMode && role == ProbeRole.LowPressure && suctionEstimate != null
            LivePoint(
                role = role,
                label = ilpPointLabel(project?.equipmentType == "air_to_air_hp", state, role, requirements.firstOrNull { it.role == role }?.label ?: role.label),
                value = if (estimatedSuction) suctionEstimate else displayRoleValue(role),
                unit = unitFor(role),
                channel = sourceChannel(state, role).ifBlank { channelLabel(state, role) },
                source = if (estimatedSuction) "ARVIO" else null,
            )
        }
        // ILP:n kennon lämpötila näytetään heti sisäyksikön ilmapisteiden jälkeen.
        val coilAt = roles.indexOfLast {
            it == ProbeRole.EvapAirOutTemperature || it == ProbeRole.CondAirOutTemperature
        }.let { if (it >= 0) it + 1 else rolePoints.size }
        val points = rolePoints.toMutableList()
        ilpCoilPoint?.let { points.add(coilAt.coerceIn(0, points.size), it) }
        points + extraPoints
    }
    // Sähköteho näytetään aina, kun projekti käyttää sähköä. Kokoonpanon
    // paikoissa ei ole sähkömittaria, mutta Shellyn tai ESP32:n teho on
    // silti se, mitä juuri nyt mitataan.
    val showElectrical = project?.electricalEnabled != false
    val points = measured.map { point ->
        if (point.role == ProbeRole.ElectricalPower) point.asElectrical(state) else point
    }.let { list ->
        if (showElectrical && list.none { it.role == ProbeRole.ElectricalPower }) {
            list + LivePoint(
                role = ProbeRole.ElectricalPower,
                label = ProbeRole.ElectricalPower.label,
                value = liveRoleValue(ProbeRole.ElectricalPower, sensors, state.effectivePowerKw),
                unit = "kW",
                channel = electricalChannel(state),
            )
        } else {
            list
        }
    }
    val gauges = points.filter { it.range() != null }
    val numbers = points.filter { it.range() == null }
        .sortedBy { if (it.role == ProbeRole.ElectricalPower) 0 else 1 }
    var editing by remember { mutableStateOf<LivePoint?>(null) }
    var readinessOpen by remember { mutableStateOf(false) }
    var clampOpen by remember { mutableStateOf(false) }
    val rows = state.readinessRows()
    val clamp = if (state.electricalSource.measuresPhases) {
        state.electrical?.let { clampCheck(it, state.supplyPhase.usesThreeMeters) }
    } else {
        null
    }

    editing?.let { point ->
        val key = manualKeyFor(point.role)
        ManualPointDialog(
            label = point.label,
            unit = point.unit,
            shownValue = point.value?.let { fiNumber(it, 2) },
            manualKey = key,
            initialText = key?.read(state.manualSensors)?.toString().orEmpty(),
            onDismiss = { editing = null },
            onSave = onManualSensorChange,
        )
    }
    // Mittausnäkymä on järjestetty lista ruutuja (Molaplanin periaate).
    // Asettelu tallennetaan projektikohtaisesti tabletille; oletusnäkymä on
    // aiempi etusivu sellaisenaan.
    val context = LocalContext.current
    val layoutStore = remember { TileLayoutStore(context) }
    var layout by remember(state.projectId) { mutableStateOf(layoutStore.load(state.projectId)) }
    var editingLayout by remember { mutableStateOf(false) }
    fun changeLayout(next: ProjectLayout) {
        layout = next
        layoutStore.save(state.projectId, next)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (isCompactWidth()) 10.dp else 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LiveRunStatusRow(status = runStatus)

        TileEditBar(
            editing = editingLayout,
            onToggle = { editingLayout = !editingLayout },
            onAdd = { type, source -> changeLayout(TileLayouts.add(layout, type, source)) },
            onReset = {
                layoutStore.reset(state.projectId)
                layout = TileLayouts.default()
            },
        )

        TileGrid(
            layout = layout,
            editing = editingLayout,
            onLayoutChange = { changeLayout(it) },
        ) { tile ->
            when (tile.type) {
                TileType.Gauges -> if (gauges.isNotEmpty()) {
                    WebCard {
                        WebSectionHead(
                            kicker = "Testo Smart",
                            title = "Painemittarit",
                            subtitle = "Napauta mittaria, jos haluat täydentää puuttuvan lukeman käsin",
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        GaugeGrid(points = gauges, onEdit = { editing = it })
                    }
                } else if (editingLayout) {
                    EmptyTile("Ei painemittareita tässä projektissa")
                }

                TileType.Readings -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (numbers.isNotEmpty()) {
                        WebCard {
                            WebSectionHead(
                                kicker = "Välitettävät lukemat",
                                title = project?.name ?: "Mittauspisteet",
                                subtitle = "Lukemat tulevat mittareilta. Napauta pistettä, jos anturi puuttuu.",
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            NumberGrid(
                                points = numbers,
                                clampSummary = clamp?.summary,
                                clampOk = clamp?.ok == true,
                                clampOpen = clampOpen,
                                onEdit = { editing = it },
                                onToggleClamp = { clampOpen = !clampOpen },
                            )
                        }
                    } else if (editingLayout) {
                        EmptyTile("Ei mittauspisteitä")
                    }

                    if (clampOpen) {
                        WebCard {
                            ClampCheckPanel(
                                electrical = state.electrical,
                                threePhase = state.supplyPhase.usesThreeMeters,
                                measuresPhases = state.electricalSource.measuresPhases,
                            )
                        }
                    }
                }

                TileType.Readiness -> ReadinessStrip(
                    rows = rows,
                    expanded = readinessOpen,
                    onToggle = { readinessOpen = !readinessOpen },
                    onRow = { row ->
                        when (row.id) {
                            ReadyId.Project -> onOpenProject()
                            ReadyId.Testo -> onOpenDevice(DeviceTarget.Testo)
                            ReadyId.Electrical -> onOpenDevice(DeviceTarget.Electrical)
                            ReadyId.Cloud -> onOpenDevice(DeviceTarget.Cloud)
                        }
                    },
                )

                TileType.ManualInput -> { }

                // Tulokset: vain rivit, joilla on lukema.
                TileType.Results -> ResultsPanel(state = state)

                TileType.Value -> ValueTile(
                    tile = tile,
                    state = state,
                    points = points,
                    clampSummary = clamp?.summary,
                    clampOk = clamp?.ok == true,
                    clampOpen = clampOpen,
                    onEdit = { editing = it },
                    onToggleClamp = { clampOpen = !clampOpen },
                )

                TileType.Trend -> TrendCombinedChartCard(history = state.history)

                // Log p-h piirretään vasta, kun kaikki sen lukemat ovat olemassa.
                TileType.LogPh -> if (LogPhAvailability.canDraw(state.effectiveSensors)) {
                    LogPhPage(state = state)
                } else {
                    EmptyTile("Log p-h -kaavio näkyy, kun kaikki sen tarvitsemat lukemat ovat olemassa")
                }
            }
        }

        FriendlyErrorBlock(raw = state.recordingError, place = ErrorPlace.Cloud)
    }
}

/**
 * ILP:n mittauspisteiden otsikot.
 *
 * Otsikot ovat lyhyet, jotta ne mahtuvat mittarilaatikon sisään. Putken
 * anturit ovat fyysisiä lämpötilakanavia, joiden kylmäainerooli vaihtuu
 * käyttötilan mukaan, joten niitä ei nimetata roolin mukaan. T3 ja T4 kuuluvat
 * ulkoyksikköön, eivät kylmäaineputkille.
 */
private fun ilpPointLabel(isIlp: Boolean, state: AppState, role: ProbeRole, fallback: String): String {
    if (!isIlp) return fallback
    return when (role) {
        ProbeRole.LowPressure -> if (state.heatingMode) "P2 · imupaine" else "P1 · imupaine"
        ProbeRole.HighPressure -> if (state.heatingMode) "P1 · korkeapaine" else "P2 · korkeapaine"
        ProbeRole.SuctionTemperature -> "PAKSU PUTKI"
        ProbeRole.ExpansionOutTemperature -> "OHUT PUTKI"
        ProbeRole.LiquidTemperature -> "T3 · KENNO"
        ProbeRole.DischargeTemperature -> "T4 · PUHALLUS · ULKO"
        ProbeRole.EvapAirInTemperature, ProbeRole.CondAirInTemperature -> "T5 · IMU"
        ProbeRole.EvapAirOutTemperature, ProbeRole.CondAirOutTemperature -> "T6 · PUHALLUS"
        ProbeRole.IlpOutdoorAmbientTemperature -> "Ulkoilma · käsin"
        else -> fallback
    }
}

/**
 * Yksittäisen arvon ruutu.
 *
 * Paineet näytetään ympyrämittarina ja muut numerokorttina, kuten
 * mittauspisteiden ruudukossa. COP luetaan laskennan tuloksesta.
 */
@Composable
private fun ValueTile(
    tile: TileConfig,
    state: AppState,
    points: List<LivePoint>,
    clampSummary: String?,
    clampOk: Boolean,
    clampOpen: Boolean,
    onEdit: (LivePoint) -> Unit,
    onToggleClamp: () -> Unit,
) {
    if (tile.source == COP_SOURCE) {
        NumberCard(
            point = LivePoint(null, "COP", state.cop?.cop, "", ""),
            onEdit = {},
        )
        return
    }
    val role = runCatching { ProbeRole.valueOf(tile.source.orEmpty()) }.getOrNull() ?: run {
        EmptyTile("Tuntematon arvo")
        return
    }
    val point = points.firstOrNull { it.role == role } ?: LivePoint(
        role = role,
        label = role.label,
        value = liveRoleValue(role, state.effectiveSensors, state.effectivePowerKw),
        unit = unitFor(role),
        channel = sourceChannel(state, role).ifBlank { channelLabel(state, role) },
    ).let { if (role == ProbeRole.ElectricalPower) it.asElectrical(state) else it }
    val electrical = role == ProbeRole.ElectricalPower
    if (point.range() != null) {
        GaugeCard(point = point, onEdit = { onEdit(point) })
    } else {
        NumberCard(
            point = point,
            onEdit = { if (electrical) onToggleClamp() else onEdit(point) },
            footer = if (electrical) clampSummary else null,
            footerOk = clampOk,
            hint = if (electrical) {
                if (clampOpen) "Sulje pihtitarkistus" else "Pihtien tarkistus"
            } else {
                null
            },
        )
    }
}

/** Tyhjän ruudun paikkamerkki muokkaustilassa. */
@Composable
private fun EmptyTile(text: String) {
    WebCard {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = R1Colors.TextMuted)
    }
}

/**
 * Mittaus-näkymän yläreunan tilarivi: käynti, sähköteho, lämpö- tai
 * jäähdytysteho ja COP. Puuttuva teho tai COP näkyy "—".
 */
@Composable
private fun LiveRunStatusRow(status: LiveRunStatus) {
    val compact = isCompactWidth()
    WebCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        ) {
            Text(
                text = status.modeText,
                style = MaterialTheme.typography.titleLarge,
                color = R1Colors.PrimaryText,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp),
            ) {
                StatusMetric(label = "Sähköteho", value = liveRunStatusValue(status.electricalKw), modifier = Modifier.weight(1f))
                StatusMetric(label = status.powerLabel, value = liveRunStatusValue(status.powerKw), modifier = Modifier.weight(1f))
                StatusMetric(label = "COP", value = liveRunStatusValue(status.cop, unit = ""), modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatusMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = R1Colors.Text,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Painemittareiden ruudukka.
 *
 * Sarakkeiden määrä määräytyy käytettävissä olevan leveyden mukaan, joten
 * mittarit täyttävät tilan systemaattisesti eivätkä jää harvoiksi.
 *
 * @param points näytettävät painepisteet
 */
@Composable
private fun GaugeGrid(points: List<LivePoint>, onEdit: (LivePoint) -> Unit) {
    // Puhelimella (compact) vähintään kaksi saraketta: matala- ja korkeapaine
    // ovat vierekkäin, kumpikin puolet leveydestä. Tabletilla sarakkeet
    // määräytyvät leveyden mukaan kuten ennen.
    val compact = isCompactWidth()
    WebResponsiveGrid(
        items = points,
        minColumnWidth = if (compact) 120.dp else 158.dp,
        gap = if (compact) 8.dp else 10.dp,
        minColumns = if (compact) 2 else 1,
    ) { point ->
        GaugeCard(point = point, onEdit = { onEdit(point) }, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * Mittarin koko.
 *
 * Mittari täyttää kortin leveysasemansa, mutta ei kasva liian suureksi:
 * kaikki mittarit näyttävät samankokoisilta samalla ruudukolla.
 */
private val GaugeSizeMin = 104.dp
private val GaugeSizeMinCompact = 72.dp
private val GaugeSizeMax = 168.dp
private val GaugeSizeMaxLow = 112.dp

/**
 * Yksi painemittari.
 *
 * Kaari on 270 asteen ympyränkaari, joka piirtyy neliön sisään. Aiemmin
 * kaari piirtyi 1,25-laatuiseen ruutuun neliön korkuisella canvaksella,
 * jolloin se leikkasi otsikon päälle.
 *
 * @param point näytettävä piste
 * @param modifier asettelu
 */
@Composable
private fun GaugeCard(point: LivePoint, onEdit: () -> Unit, modifier: Modifier = Modifier) {
    val range = point.range() ?: return
    val fraction = if (range.second > range.first) {
        ((point.value ?: range.first) - range.first) / (range.second - range.first)
    } else {
        0.0
    }
    val shown = fraction.coerceIn(0.0, 1.0).toFloat()
    val accent = when (point.role) {
        ProbeRole.HighPressure -> R1Colors.Discharge
        ProbeRole.VacuumPressure -> R1Colors.Limitation
        else -> R1Colors.Suction
    }
    val hasValue = point.value != null

    // Piirrosvärit nostetaan ennen canvasia: piirroslohko ei ole @Composable.
    val trackColor = R1Colors.BorderStrong
    val knobFill = R1Colors.BgSurface

    BoxWithConstraints(modifier = modifier) {
        // Mittari täyttää kortin leveysasemansa, mutta pysyy koossa. Puhelimella
        // kaksi mittaria on vierekkäin, joten pienin koko on pienempi.
        val compact = isCompactWidth()
        val gaugeSize = (maxWidth - 26.dp)
            .coerceAtMost(if (isCompactHeight()) GaugeSizeMaxLow else GaugeSizeMax)
            .coerceAtLeast(if (compact) GaugeSizeMinCompact else GaugeSizeMin)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(WebCardShape)
                .background(R1Colors.BgSurface)
                .border(1.dp, R1Colors.Border, WebCardShape)
                .clickable(onClick = onEdit)
                .padding(if (compact) 8.dp else 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = point.label,
                style = MaterialTheme.typography.titleSmall,
                color = R1Colors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            // Anturin tunniste varataan aina, jotta mittarit ovat saman
            // korkuisia vaikka jollain pisteellä ei olisi tunnistetta.
            Text(
                text = point.channel.ifBlank { " " },
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.TextSubtle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier.size(gaugeSize),
                contentAlignment = Alignment.Center,
            ) {
                if (!hasValue) {
                    Text(
                        text = "Odottaa anturia",
                        style = MaterialTheme.typography.titleSmall,
                        color = R1Colors.TextMuted,
                        textAlign = TextAlign.Center,
                    )
                }
                if (hasValue) Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = 12.dp.toPx()
                    val inset = stroke / 2f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = arcSize.width / 2f

                    // Kisko: 135° -> 405°, eli 270 asteen kaari, jonka ala aukko
                    // on suorakulmion alapuolella.
                    drawArc(
                        color = trackColor,
                        startAngle = 135f,
                        sweepAngle = 270f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    if (shown > 0.002f) {
                        drawArc(
                            color = accent,
                            startAngle = 135f,
                            sweepAngle = 270f * shown,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                        // Nappi osoittaa arvon kohdan kaaressa.
                        val angle = Math.toRadians((135f + 270f * shown).toDouble())
                        val knob = Offset(
                            x = center.x + radius * cos(angle).toFloat(),
                            y = center.y + radius * sin(angle).toFloat(),
                        )
                        drawCircle(color = knobFill, radius = stroke * 0.62f, center = knob)
                        drawCircle(color = accent, radius = stroke * 0.36f, center = knob)
                    }
                }
                if (hasValue) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = fiNumber(point.value!!, 2),
                        style = if (compact) {
                            MaterialTheme.typography.titleLarge
                        } else {
                            MaterialTheme.typography.headlineSmall
                        },
                        color = R1Colors.Text,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                    )
                    if (point.unit.isNotBlank()) {
                        Text(
                            text = point.unit,
                            style = MaterialTheme.typography.labelSmall,
                            color = R1Colors.TextMuted,
                        )
                    }
                    if (point.source != null) {
                        Text(
                            text = point.source,
                            style = MaterialTheme.typography.labelSmall,
                            color = R1Colors.Limitation,
                        )
                    }
                }
            }
            if (hasValue) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = fiNumber(range.first, 0),
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextMuted,
                    maxLines = 1,
                )
                Text(
                    text = fiNumber(range.second, 0),
                    style = MaterialTheme.typography.labelSmall,
                    color = R1Colors.TextMuted,
                    maxLines = 1,
                    textAlign = TextAlign.End,
                )
            }
            }
        }
    }
}

/**
 * Muiden mittauspisteiden ruudukka: lämpötilat, virtaukset ja sähkö.
 *
 * @param points näytettävät pisteet
 */
@Composable
private fun NumberGrid(
    points: List<LivePoint>,
    clampSummary: String?,
    clampOk: Boolean,
    clampOpen: Boolean,
    onEdit: (LivePoint) -> Unit,
    onToggleClamp: () -> Unit,
) {
    val compact = isCompactWidth()
    WebResponsiveGrid(
        items = points,
        minColumnWidth = if (compact) 120.dp else 132.dp,
        gap = if (compact) 8.dp else 10.dp,
        minColumns = if (compact) 2 else 1,
    ) { point ->
        val electrical = point.role == ProbeRole.ElectricalPower
        NumberCard(
            modifier = Modifier.fillMaxWidth(),
            point = point,
            onEdit = { if (electrical) onToggleClamp() else onEdit(point) },
            footer = if (electrical) clampSummary else null,
            footerOk = clampOk,
            hint = if (electrical) {
                if (clampOpen) "Sulje pihtitarkistus" else "Pihtien tarkistus"
            } else {
                null
            },
        )
    }
}

/**
 * Yksi arvokortti.
 *
 * @param point näytettävä piste
 * @param modifier asettelu
 */
@Composable
private fun NumberCard(
    point: LivePoint,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    footer: String? = null,
    footerOk: Boolean = false,
    hint: String? = null,
) {
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(WebCardShape)
            .background(R1Colors.BgSurface)
            .border(1.dp, R1Colors.Border, WebCardShape)
            .clickable(onClick = onEdit)
            .padding(12.dp),
    ) {
        Text(
            point.label,
            style = MaterialTheme.typography.bodyMedium,
            color = R1Colors.Text,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            // Otsikko pysyy kortin leveydellä, joten se katkeaa tilanteessa,
            // jossa se ei mahdu kahteen riviin.
            modifier = Modifier.fillMaxWidth(),
        )
        // Anturin tunniste varataan aina, jotta kortit ovat saman
        // korkuisia vaikka jollain pisteellä ei olisi tunnistetta.
        Text(
            point.channel.ifBlank { " " },
            style = MaterialTheme.typography.labelSmall,
            color = R1Colors.TextSubtle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            // Puuttuvan arvon korvike on pienempi, jotta yksikkö ei jää
            // irtolukuisesti arvon alle.
            Text(
                point.value?.let { fiNumber(it, 2) } ?: "Odottaa anturia",
                style = if (point.value == null) {
                    MaterialTheme.typography.titleSmall
                } else {
                    MaterialTheme.typography.headlineSmall
                },
                color = if (point.value == null) R1Colors.TextMuted else R1Colors.Text,
                fontFamily = if (point.value == null) FontFamily.Default else FontFamily.Monospace,
            )
            if (point.value != null && point.unit.isNotBlank()) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(point.unit, style = MaterialTheme.typography.labelSmall, color = R1Colors.TextMuted)
            }
        }
        // Lähdemerkintä on omalla rivillään arvon vieressä: johdettu arvo ei
        // ole mitattu, eikä se saa näyttää mittarin tunnusta.
        if (point.source != null && point.value != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                point.source,
                style = MaterialTheme.typography.labelSmall,
                color = R1Colors.Limitation,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (footer != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                footer,
                style = MaterialTheme.typography.bodySmall,
                color = if (footerOk) R1Colors.Success else R1Colors.Warning,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (hint != null) {
            Text(
                hint,
                style = MaterialTheme.typography.labelLarge,
                color = R1Colors.PrimaryText,
            )
        }
    }
}

/**
 * Etusivun mittauspiste.
 *
 * @param role anturin rooli (null, kun tehtävällä ei ole omaa roolia)
 * @param label mittauspisteen nimi
 * @param value mitattu arvo
 * @param unit yksikkö
 * @param channel anturin tunniste
 * @param source lähdemerkintä (esim. "ARVIO"), kun arvo on johdettu
 */
private data class LivePoint(
    val role: ProbeRole?,
    val label: String,
    val value: Double?,
    val unit: String,
    val channel: String,
    val source: String? = null,
) {
    /**
     * Mittarin ala- ja yläraja.
     *
     * Paineille näytetään ympyrämittari, muille pelkkä luku.
     */
    fun range(): Pair<Double, Double>? = when (role) {
        ProbeRole.LowPressure -> 0.0 to 15.0
        ProbeRole.HighPressure -> 0.0 to 40.0
        ProbeRole.VacuumPressure -> -1.0 to 0.0
        else -> null
    }
}

/**
 * Käsin täydennettävä piste, jos tabletilla on sille oma kenttä.
 *
 * Muut pisteet tulevat mittarilta tai web-projektin käsinarvoista.
 */
private fun manualKeyFor(role: ProbeRole?): ManualSensorKey? = when (role) {
    ProbeRole.LowPressure -> ManualSensorKey.LowPressure
    ProbeRole.HighPressure -> ManualSensorKey.HighPressure
    ProbeRole.SuctionTemperature -> ManualSensorKey.Suction
    ProbeRole.DischargeTemperature -> ManualSensorKey.Discharge
    ProbeRole.LiquidTemperature -> ManualSensorKey.Liquid
    ProbeRole.ExpansionOutTemperature -> ManualSensorKey.ExpansionOut
    ProbeRole.IlpOutdoorAmbientTemperature -> ManualSensorKey.IlpOutdoorAmbient
    ProbeRole.AirVolumeFlow -> ManualSensorKey.EvapAirFlow
    ProbeRole.CondAirVolumeFlow -> ManualSensorKey.CondAirFlow
    ProbeRole.WaterFlow -> ManualSensorKey.EvapWaterFlow
    ProbeRole.CondWaterFlow -> ManualSensorKey.CondWaterFlow
    else -> null
}

/**
 * Mittauspisteen yksikkö.
 *
 * @param role anturin rooli
 */
private fun unitFor(role: ProbeRole): String = when (role) {
    ProbeRole.AirVolumeFlow, ProbeRole.CondAirVolumeFlow -> "m³/h"
    ProbeRole.WaterFlow, ProbeRole.CondWaterFlow -> "l/min"
    ProbeRole.AirVelocity, ProbeRole.CondAirVelocity -> "m/s"
    ProbeRole.ElectricalPower -> "kW"
    ProbeRole.ElectricalCurrent -> "A"
    ProbeRole.ElectricalVoltage -> "V"
    ProbeRole.ElectricalPowerFactor -> ""
    else -> when (role.kind) {
        ChannelKind.Pressure -> "bar"
        ChannelKind.Temperature -> "°C"
        ChannelKind.Velocity -> "m/s"
        ChannelKind.VolumeFlow -> "m³/h"
        ChannelKind.Humidity -> "%"
        ChannelKind.DewPoint -> "°C"
        ChannelKind.Power -> "kW"
        ChannelKind.Current -> "A"
        ChannelKind.Voltage -> "V"
        ChannelKind.PowerFactor -> ""
        else -> ""
    }
}

/**
 * Anturin tunniste mittauspisteen otsikon alle.
 *
 * @param state sovelluksen tila
 * @param role anturin rooli
 */
/**
 * Painemittarin lähde, samaan tapaan kuin Sähköteho-laatan ESP32 tai Testo.
 *
 * Tyhjä merkkijono jättää Testo-kanavan nimen näkyviin.
 */
private fun sourceChannel(state: AppState, role: ProbeRole?): String = when (role) {
    ProbeRole.LowPressure -> state.lowPressureSource
    ProbeRole.HighPressure -> state.highPressureSource
    ProbeRole.SuctionTemperature -> state.suctionTempSource
    ProbeRole.DischargeTemperature -> state.dischargeTempSource
    ProbeRole.ExpansionOutTemperature -> state.expansionTempSource
    ProbeRole.LiquidTemperature -> state.liquidTempSource
    ProbeRole.EvapInTemperature, ProbeRole.EvapAirInTemperature -> state.evapInTempSource
    ProbeRole.EvapOutTemperature, ProbeRole.EvapAirOutTemperature -> state.evapOutTempSource
    ProbeRole.CondInTemperature, ProbeRole.CondAirInTemperature -> state.condInTempSource
    ProbeRole.CondOutTemperature, ProbeRole.CondAirOutTemperature -> state.condOutTempSource
    else -> ""
}

/** Sähköteho-laatta käyttää mittarin lähdettä, ei Testo-kanavaa. */
private fun LivePoint.asElectrical(state: AppState): LivePoint = copy(
    label = ProbeRole.ElectricalPower.label,
    value = liveRoleValue(ProbeRole.ElectricalPower, state.effectiveSensors, state.effectivePowerKw),
    unit = "kW",
    channel = electricalChannel(state),
)

/** Mistä sähköteho luetaan. Sama lähde kuin muualla näytöllä. */
private fun electricalChannel(state: AppState): String = when {
    state.powerConnected -> "ESP32"
    state.shellyConnected -> "Shelly"
    else -> sourceName(state.electricalSource)
}

/** Projektin sähkölähteen nimi, kun mittari ei ole yhteydessä. */
private fun sourceName(source: ElectricalSource): String = when (source) {
    ElectricalSource.Shelly -> "Shelly"
    ElectricalSource.Esp32 -> "ESP32"
    ElectricalSource.Testo -> "Testo"
    ElectricalSource.Manual -> "Käsilukema"
    ElectricalSource.AirflowEstimate -> "Arvio"
}

private fun channelLabel(state: AppState, role: ProbeRole): String {
    val key = state.channelRoles.entries.firstOrNull { it.value == role }?.key ?: return ""
    return channelLabelFor(state, key)
}

/**
 * Anturin tunniste mittauspaikan otsikon alle.
 *
 * @param state sovelluksen tila
 * @param slot mittauspaikka
 */
private fun channelLabelForSlot(state: AppState, slot: MeasurementSlot): String {
    val key = state.channelSlots.entries.firstOrNull { it.value == slot.id }?.key ?: return ""
    return channelLabelFor(state, key)
}

/**
 * Anturin tunniste kanavan avaimesta.
 *
 * @param state sovelluksen tila
 * @param key kanavan avain (`sarja#kanava`)
 */
private fun channelLabelFor(state: AppState, key: String): String {
    val serial = key.substringBefore('#')
    val channel = key.substringAfter('#')
    val model = state.testoProbes.firstOrNull { it.serial == serial }?.model
    return if (model.isNullOrBlank()) channel else "$model · $channel"
}

/**
 * Tallennuksen kulunut aika.
 *
 * @param started aloitusaika
 */
fun elapsedText(started: Instant?): String {
    if (started == null) return "00:00:00"
    val seconds = Duration.between(started, Instant.now()).seconds.coerceAtLeast(0)
    return "%02d:%02d:%02d".format(seconds / 3600, (seconds % 3600) / 60, seconds % 60)
}
