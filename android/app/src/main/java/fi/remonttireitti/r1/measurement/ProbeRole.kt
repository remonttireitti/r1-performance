package fi.remonttireitti.r1.measurement

import fi.remonttireitti.r1.testo.ChannelKind

/**
 * Anturin kanavan rooli mittauksessa.
 *
 * Roolit ovat jaettu molemmille sovellusversioille (moderni Compose-versio
 * ja Galaxy Tab 3 -legacyversio), jotta molemmat raporttoivat samat luvut.
 *
 * Rooli määrää, mihin mittaukseen kanavan arvo käytetään:
 *  - kylmäpiirin paineet ja lämpötilat COP-laskentaan
 *  - ilman nopeus/virtaus (pihtimittari) höyrystin ja lauhduttimen tehon
 *    mittaukseen
 *  - alipaine (tyhjennys) ja paine (tiiveyskoe) palveluraportteihin
 */
enum class ProbeRole(val label: String, val kind: ChannelKind) {
    /** Ei roolia - kanavaa ei käytetä. */
    None("Ei roolia", ChannelKind.Unknown),

    /** Matalapaine (bar g). */
    LowPressure("Matalapaine", ChannelKind.Pressure),

    /** Korkeapaine (bar g). */
    HighPressure("Korkeapaine", ChannelKind.Pressure),

    /** Alipaine eli tyhjennyspaine (bar g, negatiivinen). */
    VacuumPressure("Alipaine (tyhjennys)", ChannelKind.Pressure),

    /**
     * Imuputken lämpötila (mitataan putkesta).
     *
     * Anturi asennetaan imuputkeen mieluitin lähelle höyrystintä: mitä
     * lähempänä höyrystintä lämpötila mitataan, sitä tarkempi on tulistus.
     * Kylmäaineen lämpötila paineesta lasketaan erikseen.
     */
    SuctionTemperature("Imuputki (ennen kompressoria)", ChannelKind.Temperature),

    /** Kuumakaasun lämpötila. */
    DischargeTemperature("Kuumakaasu", ChannelKind.Temperature),

    /** Nestelinjan lämpötila. */
    LiquidTemperature("Nestelinja", ChannelKind.Temperature),

    /** Kennon lämpötila (CH4). */
    CoilTemperature("Kento (CH4)", ChannelKind.Temperature),

    /** ILP:n sisäkennon alkupään anturi (T7). */
    IlpIndoorCoilStartTemperature("ILP: sisäkennon alkupää (T7)", ChannelKind.Temperature),

    /** ILP:n sisäkennon loppupään anturi (T8). */
    IlpIndoorCoilEndTemperature("ILP: sisäkennon loppupää (T8)", ChannelKind.Temperature),

    /** ILP:n ulkoilman lämpötila, vain käsin syötettävä eikä anturirooli. */
    IlpOutdoorAmbientTemperature("ILP: ulkoilma (käsin)", ChannelKind.Temperature),

    /** Paisuntaventtiilin jälkeen (nestelinja ennen höyrystintä). */
    ExpansionOutTemperature("Paisuntaventtiilin jälkeen", ChannelKind.Temperature),

    /** Höyrystinpuolen kennon lämpötila. */
    EvapCoilTemperature("Höyrystin: kennon lämpötila", ChannelKind.Temperature),

    /** Lauhdutinpuolen kennon lämpötila. */
    CondCoilTemperature("Lauhdutin: kennon lämpötila", ChannelKind.Temperature),

    /** Höyrystin: ilma sisään. */
    EvapAirInTemperature("Höyrystin: ilma sisään", ChannelKind.Temperature),

    /** Höyrystin: ilma ulos. */
    EvapAirOutTemperature("Höyrystin: ilma ulos", ChannelKind.Temperature),

    /** Lauhdutin: ilma sisään. */
    CondAirInTemperature("Lauhdutin: ilma sisään", ChannelKind.Temperature),

    /** Lauhdutin: ilma ulos. */
    CondAirOutTemperature("Lauhdutin: ilma ulos", ChannelKind.Temperature),

    /** Höyrystin: vesi sisään. */
    EvapInTemperature("Höyrystin: vesi sisään", ChannelKind.Temperature),

    /** Höyrystin: vesi ulos. */
    EvapOutTemperature("Höyrystin: vesi ulos", ChannelKind.Temperature),

    /** Lauhdutin: vesi sisään. */
    CondInTemperature("Lauhdutin: vesi sisään", ChannelKind.Temperature),

    /** Lauhdutin: vesi ulos. */
    CondOutTemperature("Lauhdutin: vesi ulos", ChannelKind.Temperature),

    /** Ilman nopeus höyrystin puolella (pihtimittari). */
    AirVelocity("Ilman nopeus (höyrystin)", ChannelKind.Velocity),

    /** Ilman nopeus lauhduttimen puolella (pihtimittari). */
    CondAirVelocity("Ilman nopeus (lauhdutin)", ChannelKind.Velocity),

    /** Ilman tilavirtaus höyrystin puolella (m³/h). */
    AirVolumeFlow("Ilman virtaus (höyrystin)", ChannelKind.VolumeFlow),

    /** Ilman tilavirtaus lauhduttimen puolella (m³/h). */
    CondAirVolumeFlow("Ilman virtaus (lauhdutin)", ChannelKind.VolumeFlow),

    /** Höyrystinpuolen nestevirtaus (l/min). */
    WaterFlow("Nestevirtaus (höyrystin)", ChannelKind.VolumeFlow),

    /** Lauhdutuspuolen nestevirtaus (l/min). */
    CondWaterFlow("Nestevirtaus (lauhdutin)", ChannelKind.VolumeFlow),

    /** Suhteellinen kosteus (%). */
    Humidity("Kosteus", ChannelKind.Humidity),

    /** Kastepiste (°C). */
    DewPoint("Kastepiste", ChannelKind.DewPoint),

    /** Höyrystin: ilma sisään - kosteus (%). */
    EvapAirInHumidity("Höyrystin: ilma sisään (kosteus)", ChannelKind.Humidity),

    /** Höyrystin: ilma ulos - kosteus (%). */
    EvapAirOutHumidity("Höyrystin: ilma ulos (kosteus)", ChannelKind.Humidity),

    /** Lauhdutin: ilma sisään - kosteus (%). */
    CondAirInHumidity("Lauhdutin: ilma sisään (kosteus)", ChannelKind.Humidity),

    /** Lauhdutin: ilma ulos - kosteus (%). */
    CondAirOutHumidity("Lauhdutin: ilma ulos (kosteus)", ChannelKind.Humidity),

    /** Höyrystin: ilma sisään - kastepiste (°C). */
    EvapAirInDewPoint("Höyrystin: ilma sisään (kastepiste)", ChannelKind.DewPoint),

    /** Höyrystin: ilma ulos - kastepiste (°C). */
    EvapAirOutDewPoint("Höyrystin: ilma ulos (kastepiste)", ChannelKind.DewPoint),

    /** Lauhdutin: ilma sisään - kastepiste (°C). */
    CondAirInDewPoint("Lauhdutin: ilma sisään (kastepiste)", ChannelKind.DewPoint),

    /** Lauhdutin: ilma ulos - kastepiste (°C). */
    CondAirOutDewPoint("Lauhdutin: ilma ulos (kastepiste)", ChannelKind.DewPoint),

    /** Sähköteho (W) - esimerkiksi Teston tehokanava. */
    ElectricalPower("Sähköteho", ChannelKind.Power),

    /** Sähkövirta (A) - Teston AC-pihtimittari. */
    ElectricalCurrent("Sähkövirta (AC)", ChannelKind.Current),

    /** Sähköjännite (V). */
    ElectricalVoltage("Sähköjännite", ChannelKind.Voltage),

    /** Tehokerroin (cos φ). */
    ElectricalPowerFactor("Tehokerroin", ChannelKind.PowerFactor),
    ;

    /** Voiko tähän rooliin antaa kanavan arvon. */
    fun accepts(kind: ChannelKind): Boolean = this == None || this.kind == kind

    companion object {
        /** Palauttaa roolin nimen perusteella. */
        fun fromName(value: String?): ProbeRole =
            entries.firstOrNull { it.name == value } ?: None
    }
}
