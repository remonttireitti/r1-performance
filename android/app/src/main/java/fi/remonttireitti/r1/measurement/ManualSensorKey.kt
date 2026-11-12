package fi.remonttireitti.r1.measurement

/**
 * Käsin syötettävä mittauspiste.
 *
 * Käsinarvo täydentää anturin: arvoa käytetään vain, kun anturi ei lähetä
 * lukemaa. Anturin arvo on aina ensisijainen. Käsinarvo koskee vain tätä
 * analyysiä: sitä ei lähetetä pilveen eikä se kuulu trendiin.
 *
 * @param label mittauspisteen nimi
 * @param unit yksikkö
 * @param read lukee arvon tilan kentästä
 * @param apply asettaa arvon tilan kenttään
 */
enum class ManualSensorKey(
    val label: String,
    val unit: String,
    val read: (SensorSnapshot) -> Double?,
    val apply: (SensorSnapshot, Double?) -> SensorSnapshot,
) {
    LowPressure(
        "Matalapaine", "bar(g)",
        { it.pLowBarG },
        { s, v -> s.copy(pLowBarG = v) },
    ),
    HighPressure(
        "Korkeapaine", "bar(g)",
        { it.pHighBarG },
        { s, v -> s.copy(pHighBarG = v) },
    ),
    Suction(
        "Imukaasu", "°C",
        { it.tSuctionC },
        { s, v -> s.copy(tSuctionC = v) },
    ),
    Discharge(
        "Kuumakaasu", "°C",
        { it.tDischargeC },
        { s, v -> s.copy(tDischargeC = v) },
    ),
    Liquid(
        "Nestelinja", "°C",
        { it.tLiquidC },
        { s, v -> s.copy(tLiquidC = v) },
    ),
    SuctionLine(
        "Imuputki", "°C",
        { it.tSuctionLineC },
        { s, v -> s.copy(tSuctionLineC = v) },
    ),
    ExpansionOut(
        "TXV jälkeen", "°C",
        { it.tExpansionOutC },
        { s, v -> s.copy(tExpansionOutC = v) },
    ),
    ;

    /**
     * Yhdistää mitatut ja käsin syötetyt arvot.
     *
     * Anturin arvo voittaa: käsinarvo täydentää vain sen, mitä anturi ei
     * lähetä.
     *
     * @param measured antureista saadut arvot
     * @param manual käsin syötetyt arvot
     * @return yhdistelmä
     */
    companion object {
        fun merge(measured: SensorSnapshot, manual: SensorSnapshot): SensorSnapshot = measured.copy(
            pLowBarG = measured.pLowBarG ?: manual.pLowBarG,
            pHighBarG = measured.pHighBarG ?: manual.pHighBarG,
            tSuctionC = measured.tSuctionC ?: manual.tSuctionC,
            tDischargeC = measured.tDischargeC ?: manual.tDischargeC,
            tLiquidC = measured.tLiquidC ?: manual.tLiquidC,
            tSuctionLineC = measured.tSuctionLineC ?: manual.tSuctionLineC,
            tExpansionOutC = measured.tExpansionOutC ?: manual.tExpansionOutC,
        )
    }
}
