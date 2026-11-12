package fi.remonttireitti.r1.measurement

/**
 * Lämmitys- ja jäähdytyspiirin osat piirikaavioon.
 *
 * Maalämpöpumpulla ja vesi-ilmalämpöpumpulla on lämmityspiiri: lähtö,
 * 3-tie venttiili, käyttöveden varaaja, kiertopumppu, läpivirtausvastus ja
 * paisuntunesäiliö. Lähtevässä piirissä (keruupiiri tai jäähdytys) on vain
 * kiertopumppu: nestelasi kuuluu kylmäaineputkeen, eikä lähtevään piiriin
 * asenneta läpivirtausvastusta.
 */

/** Piirin osan laji. */
enum class HydronicSymbolKind {
    THREE_WAY_VALVE,
    DHW_TANK,
    CIRCULATION_PUMP,
    FLOW_RESISTANCE,
    BUFFER_TANK,
}

/** Piirin osa kaavion koordinaateissa. */
data class HydronicSymbol(
    val kind: HydronicSymbolKind,
    val label: String,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    /** Onko osa lähtölinjalla vai paluulinjalla. */
    val line: String,
    /** Onko teksti symbolin yläpuolella. */
    val labelAbove: Boolean,
)

/** Lämmityspiiri tai lähtevä piiri. */
data class HydronicCircuit(
    val id: String,
    val title: String,
    val medium: String,
    val supplyLabel: String,
    val returnLabel: String,
    val top: Double,
    val titleX: Double,
    val supplyY: Double,
    val returnY: Double,
    val supplyStartX: Double,
    val supplyEndX: Double,
    val returnStartX: Double,
    val returnEndX: Double,
    val endLabel: String,
    val endLabelX: Double,
    /** Kaavion leveys (taustavyöhykettä varten). */
    val width: Double,
    val bandTop: Double,
    val bandHeight: Double,
    val symbols: List<HydronicSymbol>,
)

/**
 * Lämmitys- ja lähtevän piirin sijottelu.
 *
 * Sama logiikka kuin verkkokäyttöliittymässä ja PC-sovelluksessa, jotta
 * kaavio näyttää kaikissa sovelluksissa saman.
 */
object Hydronic {
    const val BLOCK_HEIGHT = 210.0
    const val TITLE_Y = 22.0
    const val SUPPLY_Y = 70.0
    const val RETURN_Y = 146.0
    const val LEFT_MARGIN = 26.0
    const val RIGHT_MARGIN = 26.0
    const val GAP = 30.0
    const val PORT_WIDTH = 150.0

    /** Paisuntunesäiliön paikka paluulinjalla: portin otsikon jälkeen. */
    const val TANK_X = LEFT_MARGIN + 120.0

    /** Onko puolella nestettä (vesi, glykoli tai keruuliuos). */
    fun isLiquid(side: String): Boolean = side == "water" || side == "glycol" || side == "brine"

    /** Symbolin koko omassa koordinaatistossa. */
    fun size(kind: HydronicSymbolKind): Pair<Double, Double> = when (kind) {
        HydronicSymbolKind.THREE_WAY_VALVE -> 48.0 to 30.0
        HydronicSymbolKind.DHW_TANK -> 54.0 to 80.0
        HydronicSymbolKind.CIRCULATION_PUMP -> 38.0 to 38.0
        HydronicSymbolKind.FLOW_RESISTANCE -> 48.0 to 30.0
        HydronicSymbolKind.BUFFER_TANK -> 54.0 to 80.0
    }

    /** Symbolin suomalainen nimi. */
    fun label(kind: HydronicSymbolKind): String = when (kind) {
        HydronicSymbolKind.THREE_WAY_VALVE -> "3-TIE VENTTIILI"
        HydronicSymbolKind.DHW_TANK -> "KÄYTTÖVEDEN VARAJA"
        HydronicSymbolKind.CIRCULATION_PUMP -> "KIERTOPUMPPU"
        HydronicSymbolKind.FLOW_RESISTANCE -> "LÄPIVIRTAUSVASTUS"
        HydronicSymbolKind.BUFFER_TANK -> "PAISUNTUNESÄILIÖ"
    }

    /**
     * Piirit päätetään laitetyypistä samalla tavalla kuin verkkokäyttöliittymässä.
     *
     * Maalämpöpumpulla on lämmitys- ja keruupiiri, ilma- ja poistoilmalämpöpumpulla
     * vain lämmityspiiri. Jos laitetyyppi ei ole tiedossa, piirit päätetään
     * puolten väliaineen mukaan.
     *
     * @param equipment laitetyyppi
     * @return lämmityspiiri ja keruupiiri
     */
    fun policy(equipment: String?): Pair<Boolean, Boolean> = when (equipment) {
        "ground_source_hp" -> true to true
        "air_to_water_hp", "exhaust_air_hp" -> true to false
        else -> false to false
    }

    /**
     * Piirit, jotka näytetään kaavion alalaidassa.
     *
     * @param equipment laitetyyppi
     * @param evapSide höyrystinpuolen väliaine
     * @param condSide lauhdutinpuolen väliaine
     * @param width kaavion leveys
     */
    fun build(
        equipment: String?,
        evapSide: String,
        condSide: String,
        width: Double,
    ): List<HydronicCircuit> {
        val specs = mutableListOf<Triple<String, String, String>>()
        val known = !equipment.isNullOrBlank()
        val (policyHeating, policyCollection) = policy(equipment)
        val heating = if (known) policyHeating else isLiquid(condSide)
        val collection = if (known) policyCollection else (isLiquid(evapSide) && evapSide == "brine")
        if (heating) {
            specs.add(Triple("heating", "LÄMMITYSPIIRI", "lämmitysvesi"))
        }
        if (collection) {
            specs.add(Triple("source", "KERUUPIIRI", "keruuliuos"))
        }
        return specs.mapIndexed { index, spec ->
            val (id, title, medium) = spec
            val top = index * BLOCK_HEIGHT
            val supplyKinds = if (id == "heating") {
                listOf(
                    HydronicSymbolKind.THREE_WAY_VALVE,
                    HydronicSymbolKind.DHW_TANK,
                    HydronicSymbolKind.CIRCULATION_PUMP,
                    HydronicSymbolKind.FLOW_RESISTANCE,
                )
            } else {
                // Lähtevässä piirissä on vain kiertopumppu.
                listOf(HydronicSymbolKind.CIRCULATION_PUMP)
            }
            val returnKinds = if (id == "heating") {
                listOf(HydronicSymbolKind.BUFFER_TANK)
            } else {
                emptyList()
            }
            val sum = supplyKinds.sumOf { size(it).first }
            val startX = LEFT_MARGIN + PORT_WIDTH
            val available = maxOf(240.0, width - startX - RIGHT_MARGIN - 150.0)
            val gap = if (supplyKinds.size > 1) {
                maxOf(18.0, minOf(70.0, (available - sum) / (supplyKinds.size - 1)))
            } else {
                GAP
            }
            // Yksi osa piirin keskelle: tyhjä putki näyttää liian lyhyeltä.
            var cursor = if (supplyKinds.size == 1) {
                startX + maxOf(0.0, (available - sum) / 2)
            } else {
                startX
            }
            val symbols = supplyKinds.map { kind ->
                val (w, h) = size(kind)
                val symbol = HydronicSymbol(kind, label(kind), cursor, top + SUPPLY_Y - h / 2, w, h, "supply", false)
                cursor += w + gap
                symbol
            }.toMutableList()
            val supplyEndX = cursor - gap
            for (kind in returnKinds) {
                val (w, h) = size(kind)
                symbols.add(
                    HydronicSymbol(
                        kind,
                        label(kind),
                        TANK_X,
                        top + RETURN_Y - h / 2,
                        w,
                        h,
                        "return",
                        false,
                    ),
                )
            }
            HydronicCircuit(
                id = id,
                title = title,
                medium = medium,
                supplyLabel = if (id == "heating") "LÄMMITYSPIRIN LÄHTÖ" else "LÄHDEPUOLEN LÄHTÖ",
                returnLabel = if (id == "heating") "LÄMMITYSPIRIN PULU" else "LÄHDEPUOLEN PULU",
                top = top + TITLE_Y,
                titleX = LEFT_MARGIN,
                supplyY = top + SUPPLY_Y,
                returnY = top + RETURN_Y,
                supplyStartX = LEFT_MARGIN,
                supplyEndX = supplyEndX,
                returnStartX = LEFT_MARGIN,
                returnEndX = supplyEndX,
                endLabel = if (id == "heating") "LÄMMITYSPIRI" else "KERUUPIIRI",
                endLabelX = supplyEndX + 16.0,
                width = width,
                bandTop = top + 6.0,
                bandHeight = BLOCK_HEIGHT - 16.0,
                symbols = symbols,
            )
        }
    }

    /**
     * Putken kappaleet: osien väliin jäävat osuudet.
     */
    fun pipeSegments(start: Double, end: Double, symbols: List<HydronicSymbol>): List<Pair<Double, Double>> {
        val segments = mutableListOf<Pair<Double, Double>>()
        var cursor = start
        for (symbol in symbols.sortedBy { it.x }) {
            val x1 = maxOf(cursor, symbol.x)
            val x2 = minOf(end, symbol.x + symbol.w)
            if (x2 <= x1) continue
            if (x1 > cursor) segments.add(cursor to x1)
            cursor = maxOf(cursor, x2)
        }
        if (end > cursor) segments.add(cursor to end)
        return segments
    }
}
