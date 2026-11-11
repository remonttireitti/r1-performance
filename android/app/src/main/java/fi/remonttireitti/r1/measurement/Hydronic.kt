package fi.remonttireitti.r1.measurement

/**
 * Lämmitys- ja jäähdytyspiirin osat piirikaavioon.
 *
 * Maalämpöpumpulla ja vesi-ilmalämpöpumpulla on lämmityspiiri: lähtö,
 * 3-tie venttiili, käyttöveden varaaja, kiertopumppu, läpivirtausvastus ja
 * nestelasi. Lähtevässä piirissä on kiertopumppu, läpivirtausvastus ja
 * nestelasi.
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
    /** Onko teksti symbolin yläpuolella (paluupiirin säiliöt). */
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
    val symbols: List<HydronicSymbol>,
)

/**
 * Lämmitys- ja lähtevän piirin sijottelu.
 *
 * Sama logiikka kuin verkkokäyttöliittymässä ja PC-sovelluksessa, jotta
 * kaavio näyttää kaikissa sovelluksissa saman.
 */
object Hydronic {
    const val BLOCK_HEIGHT = 190.0
    const val TITLE_Y = 22.0
    const val SUPPLY_Y = 64.0
    const val RETURN_Y = 140.0
    const val LEFT_MARGIN = 26.0
    const val RIGHT_MARGIN = 26.0
    const val GAP = 30.0
    const val PORT_WIDTH = 150.0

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
        HydronicSymbolKind.BUFFER_TANK -> "NESTELASI"
    }

    /**
     * Piirit, jotka näytetään kaavion alalaidassa.
     *
     * @param evapSide höyrystinpuolen väliaine
     * @param condSide lauhdutinpuolen väliaine
     * @param width kaavion leveys
     */
    fun build(evapSide: String, condSide: String, width: Double): List<HydronicCircuit> {
        val specs = mutableListOf<Triple<String, String, String>>()
        if (isLiquid(condSide)) {
            specs.add(Triple("heating", "LÄMMITYSPIIRI", "lämmitysvesi"))
        }
        if (isLiquid(evapSide)) {
            specs.add(
                Triple(
                    "source",
                    if (evapSide == "brine") "KERUUPIIRI" else "LÄHDE- JA JÄÄHDYTYSPIIRI",
                    if (evapSide == "brine") "keruuliuos" else evapSide,
                ),
            )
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
                listOf(HydronicSymbolKind.CIRCULATION_PUMP, HydronicSymbolKind.FLOW_RESISTANCE)
            }
            val sum = supplyKinds.sumOf { size(it).first }
            val startX = LEFT_MARGIN + PORT_WIDTH
            val available = maxOf(240.0, width - startX - RIGHT_MARGIN - 150.0)
            val gap = if (supplyKinds.size > 1) {
                maxOf(18.0, minOf(70.0, (available - sum) / (supplyKinds.size - 1)))
            } else {
                GAP
            }
            var cursor = startX
            val symbols = supplyKinds.map { kind ->
                val (w, h) = size(kind)
                val symbol = HydronicSymbol(kind, label(kind), cursor, top + SUPPLY_Y - h / 2, w, h, false)
                cursor += w + gap
                symbol
            }.toMutableList()
            val supplyEndX = cursor - gap
            val (tankW, tankH) = size(HydronicSymbolKind.BUFFER_TANK)
            symbols.add(
                HydronicSymbol(
                    HydronicSymbolKind.BUFFER_TANK,
                    label(HydronicSymbolKind.BUFFER_TANK),
                    LEFT_MARGIN + 80.0,
                    top + RETURN_Y - tankH / 2,
                    tankW,
                    tankH,
                    true,
                ),
            )
            HydronicCircuit(
                id = id,
                title = title,
                medium = medium,
                supplyLabel = if (id == "heating") "LÄMMITYSPIIRIN LÄHTÖ" else "LÄHDEPUOLEN LÄHTÖ",
                returnLabel = if (id == "heating") "LÄMMITYSPIIRIN PULU" else "LÄHDEPUOLEN PULU",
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
                symbols = symbols,
            )
        }
    }
}
