package fi.remonttireitti.r1.measurement

/**
 * Anturien viimeisin lukema.
 *
 * Kukin kenttä on yksi Testo Smart -kanavan arvo SI-yksikössä. Kentät ovat
 * osioittettu niin, että samaa mittausarvoa voidaan käyttää useampaan
 * laskentaan (esim. matalapaine sekä kylmäpiirin COP-laskennassa että
 * tyhjennysraportissa).
 */
data class SensorSnapshot(
    /** Matalapaine, bar(g). */
    val pLowBarG: Double? = null,
    /** Korkeapaine, bar(g). */
    val pHighBarG: Double? = null,
    /** Alipaine (tyhjennys), bar(g) - negatiivinen arvo. */
    val vacuumBarG: Double? = null,
    /** Imukaasun lämpötila, °C. */
    val tSuctionC: Double? = null,
    /** Kuumakaasun lämpötila, °C. */
    val tDischargeC: Double? = null,
    /** Nestelinjan lämpötila, °C. */
    val tLiquidC: Double? = null,
    /** Kennon lämpötila (CH4), °C. */
    val tCoilC: Double? = null,
    /** Paisuntaventtiilin jälkeen, °C. */
    val tExpansionOutC: Double? = null,
    /** Imuputki ennen kompressoria, °C. */
    val tSuctionLineC: Double? = null,
    /** Höyrystinpuolen kennon lämpötila, °C. */
    val evapCoilC: Double? = null,
    /** Lauhdutinpuolen kennon lämpötila, °C. */
    val condCoilC: Double? = null,
    /** Höyrystin: ilma sisään, °C. */
    val evapAirInC: Double? = null,
    /** Höyrystin: ilma ulos, °C. */
    val evapAirOutC: Double? = null,
    /** Lauhdutin: ilma sisään, °C. */
    val condAirInC: Double? = null,
    /** Lauhdutin: ilma ulos, °C. */
    val condAirOutC: Double? = null,
    /** Höyrystin: vesi sisään, °C. */
    val evapInC: Double? = null,
    /** Höyrystin: vesi ulos, °C. */
    val evapOutC: Double? = null,
    /** Lauhdutin: vesi sisään, °C. */
    val condInC: Double? = null,
    /** Lauhdutin: vesi ulos, °C. */
    val condOutC: Double? = null,
    /** Ilman nopeus höyrystin puolella, m/s (pihtimittari). */
    val evapAirVelocityMs: Double? = null,
    /** Ilman nopeus lauhduttimen puolella, m/s (pihtimittari). */
    val condAirVelocityMs: Double? = null,
    /** Ilman tilavirtaus höyrystin puolella, m³/h. */
    val evapAirFlowM3h: Double? = null,
    /** Ilman tilavirtaus lauhduttimen puolella, m³/h. */
    val condAirFlowM3h: Double? = null,
    /** Höyrystinpuolen nestevirtaus, l/min. */
    val evapWaterFlowLpm: Double? = null,
    /** Lauhdutuspuolen nestevirtaus, l/min. */
    val condWaterFlowLpm: Double? = null,
    /** Suhteellinen kosteus, %. */
    val humidityPct: Double? = null,
    /** Kastepiste, °C. */
    val dewPointC: Double? = null,
    /** Höyrystin: ilman sisään tulo kosteus, %. */
    val evapAirInHumidityPct: Double? = null,
    /** Höyrystin: ilman ulos tulo kosteus, %. */
    val evapAirOutHumidityPct: Double? = null,
    /** Lauhdutin: ilman sisään tulo kosteus, %. */
    val condAirInHumidityPct: Double? = null,
    /** Lauhdutin: ilman ulos tulo kosteus, %. */
    val condAirOutHumidityPct: Double? = null,
    /** Höyrystin: ilman sisään tulo kastepiste, °C. */
    val evapAirInDewPointC: Double? = null,
    /** Höyrystin: ilman ulos tulo kastepiste, °C. */
    val evapAirOutDewPointC: Double? = null,
    /** Lauhdutin: ilman sisään tulo kastepiste, °C. */
    val condAirInDewPointC: Double? = null,
    /** Lauhdutin: ilman ulos tulo kastepiste, °C. */
    val condAirOutDewPointC: Double? = null,
    /** Sähköteho Teston tehokanavasta, kW. */
    val electricalPowerKw: Double? = null,
    /** Sähkövirta Teston AC-pihtimittarista, A. */
    val electricalCurrentA: Double? = null,
    /** Sähköjännite, V. */
    val electricalVoltageV: Double? = null,
    /** Tehokerroin (cos φ). */
    val electricalPowerFactor: Double? = null,
    /** akun taso, %. */
    val batteryPct: Double? = null,
)

/**
 * Onko antureista saatu yhtään lukemaa.
 *
 * Käytetään mm. mittauksen aloituksessa: mittaus käynnistyy myös ilman
 * anturidataa, mutta käyttäjälle kerrotaan, ettei arvoja ole.
 */
val SensorSnapshot.hasData: Boolean
    get() = pLowBarG != null || pHighBarG != null || vacuumBarG != null ||
        tSuctionC != null || tDischargeC != null || tLiquidC != null ||
        evapAirInC != null || evapAirOutC != null ||
        condAirInC != null || condAirOutC != null ||
        evapInC != null || evapOutC != null || condInC != null || condOutC != null ||
        evapAirFlowM3h != null || condAirFlowM3h != null ||
        evapWaterFlowLpm != null || condWaterFlowLpm != null ||
        humidityPct != null || electricalPowerKw != null

/**
 * Kylmäpiirin perusanturit, joita COP-laskenta tarvitsee.
 *
 * Mittaus voidaan silti lähettää ilman näitä: puuttuvat arvot menevät
 * nullina, ja laskenta tehdään vasta kun kaikki ovat paikalla.
 */
val SensorSnapshot.missingCoreSensorLabels: List<String>
    get() = buildList {
        if (pLowBarG == null) add("matalapaine")
        if (pHighBarG == null) add("korkeapaine")
        if (tSuctionC == null) add("imukaasun lämpötila")
        if (tDischargeC == null) add("kuumakaasun lämpötila")
        if (tLiquidC == null) add("nestelinjan lämpötila")
    }

/**
 * Käyttäjälle näytettävä selitys, kun mittaus lähtee vajain tiedoin.
 *
 * Palauttaa null, kun kaikki perusanturit ovat paikalla.
 */
fun SensorSnapshot.partialUploadHint(): String? {
    val missing = missingCoreSensorLabels
    if (missing.isEmpty()) return null
    if (!hasData) {
        return "Anturidataa ei ole vielä. Mittaus lähtee, kun arvoja tulee."
    }
    return "Mittaus lähtee osittaisena. COP-laskentaan puuttuu: ${missing.joinToString(", ")}."
}

