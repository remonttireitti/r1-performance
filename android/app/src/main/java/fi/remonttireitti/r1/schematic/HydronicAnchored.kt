package fi.remonttireitti.r1.schematic

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Lämmitys- ja keruupiirin valinnat projektista.
 *
 * Sama lähde kuin verkkokäyttöliittymässä: projektin `hydronic`-sarake.
 * Puuttuva arvo pitää kiertopumpun päällä.
 *
 * @param heatingPump onko lämmityspiirissä kiertopumppu
 * @param flowHeater onko lämmityspiirissä läpivirtausvastus
 * @param dhwTank onko käyttöveden varaaja
 * @param dhwMode käyttöveden varaajan tyyppi
 * @param buffer puskurivaraajan tila: none, series tai four_port
 */
data class HydronicOptions(
    val heatingPump: Boolean = true,
    val flowHeater: Boolean = false,
    val dhwTank: Boolean = false,
    val dhwMode: String = "stored_potable",
    val buffer: String = "none",
) {
    /** Onko lämmityspiiri neliporainen puskurivaraaja. */
    val fourPortBuffer: Boolean get() = buffer == "four_port"

    companion object {
        /** Oletukset: kiertopumppu on, muut lisät eivät. */
        val Default = HydronicOptions()
    }
}

/** Piste piirikaavion koordinaateissa. */
data class HydronicPoint(val x: Double, val y: Double)

/** Putken kappale: suora osuus kahden pisteen välillä. */
data class HydronicPipe(
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    /** supply = lämmin lähtö, return = viileä paluu. */
    val tone: String,
)

/** Virtaussuunnan nuoli. */
data class HydronicArrow(val x: Double, val y: Double, val dir: String, val tone: String)

/** Tee: piste, jossa putki haarautuu. */
data class HydronicJoint(val x: Double, val y: Double)

/**
 * Piirin osa omassa koordinaatistossa.
 *
 * @param kind osan laji: circulation_pump, three_way_valve, dhw_tank,
 *   flow_resistance, buffer_tank, heat_emitter tai ground_collector
 * @param role osan tehtävä piirissä
 * @param label osan suomalainen nimi
 * @param labelAnchor tekstin ankkuri: start, middle tai end
 * @param labelLines monirivinen teksti symbolin sisällä tai vieressä
 * @param facing mihin suuntaan osan virtaussuunta kääntyy
 * @param dhwMode käyttöveden varaajan tyyppi
 */
data class AnchoredSymbol(
    val kind: String,
    val role: String,
    val label: String,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val labelX: Double,
    val labelY: Double,
    val labelAnchor: String,
    val labelLines: List<String>? = null,
    val facing: String = "left",
    val dhwMode: String? = null,
)

/** Arvolaatikko: mittauspisteen kuvaus ja arvo. */
data class HydronicBox(
    val key: String,
    val caption: String,
    val unit: String,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
)

/** Vapaa teksti piirikaaviossa. */
data class HydronicText(
    val text: String,
    val x: Double,
    val y: Double,
    val anchor: String,
    val size: Double,
    val weight: Double,
)

/**
 * Lämmitys- ja keruupiirin piirustus kylmäainepiirin koordinaateissa.
 *
 * @param minX vasen reuna
 * @param maxX oikea reuna
 * @param maxY alareuna
 */
data class HydronicDrawing(
    val heating: Boolean,
    val collection: Boolean,
    val pipes: List<HydronicPipe>,
    val symbols: List<AnchoredSymbol>,
    val boxes: List<HydronicBox>,
    val texts: List<HydronicText>,
    val arrows: List<HydronicArrow>,
    val joints: List<HydronicJoint>,
    val minX: Double,
    val maxX: Double,
    val maxY: Double,
)

/** Lämmitys- ja keruupiirin kiinnitys kylmäainepiiriin. */
data class HydronicLayoutInput(
    val heating: Boolean,
    val collection: Boolean,
    val options: HydronicOptions,
    /** Liuos poistuu höyrystimestä (alempi vasen liitos). */
    val evapOut: HydronicPoint,
    /** Liuos palaa höyrystimeen (ylempi vasen liitos). */
    val evapIn: HydronicPoint,
    /** Höyrystimen oikea reuna. */
    val evapFaceX: Double,
    /** Vesi poistuu lauhduttimesta (alempi oikea liitos). */
    val condOut: HydronicPoint,
    /** Vesi palaa lauhduttimeen (ylempi oikea liitos). */
    val condIn: HydronicPoint,
    /** Lauhduttimen vasen reuna. */
    val condFaceX: Double,
    val heatingMedium: String,
    val collectionMedium: String,
)

/**
 * Lämmitys- ja keruupiiri kiinni lauhduttimessa ja höyrystimessä.
 *
 * Portattu verkkokäyttöliittymästä (bc-smartapp: src/lib/r1Hydronic.ts,
 * `layoutAnchoredHydronic`) samaan koordinaatistoon kuin kylmäainepiiri.
 * Lämmitys lähtee lauhduttimen alemmasta vesiputkesta ja palaa ylempään.
 * Käyttövesivaraaja ja lämmityshaara ovat rinnan: tee jakaa menoveden,
 * 3-tieventtiili yhdistää paluut (A lämmitys, B käyttövesi, AB lauhduttimelle).
 * Keruu lähtee höyrystimen alemmasta liitoksesta ja palaa ylempään.
 */
object HydronicAnchored {
    /** Arvolaatikon koko. */
    const val VALUE_W = 126.0
    const val VALUE_H = 35.0

    /**
     * Lämmityspiiri MLP:llä, VILP:llä ja PILP:llä. Keruupiiri vain MLP:llä.
     *
     * @param equipment laitetyyppi
     * @return lämmityspiiri ja keruupiiri
     */
    fun policy(equipment: String?): Pair<Boolean, Boolean> = when (equipment) {
        "ground_source_hp" -> true to true
        // Vanha tallennusarvo "ilma-vesi" on sama laite kuin VILP.
        "air_to_water_hp", "water_to_air_hp", "exhaust_air_hp" -> true to false
        else -> false to false
    }

    /**
     * Piirin valinnat projektin `hydronic`-sarakkeesta.
     *
     * @param options valinnat raakana (esimerkiksi JSON-objektina)
     * @return tulkitut valinnat
     */
    fun parseOptions(options: Any?): HydronicOptions {
        val map = options as? Map<*, *> ?: return HydronicOptions.Default
        fun flag(key: String, fallback: Boolean): Boolean = when (map[key]) {
            true -> true
            false -> false
            else -> fallback
        }
        val buffer = when (map["buffer"]) {
            "series" -> "series"
            "four_port" -> "four_port"
            else -> "none"
        }
        val mode = if (map["dhw_mode"] == "fresh_water_coil") "fresh_water_coil" else "stored_potable"
        return HydronicOptions(
            heatingPump = flag("heating_pump", true),
            flowHeater = flag("flow_heater", false),
            dhwTank = flag("dhw_tank", false),
            dhwMode = mode,
            buffer = buffer,
        )
    }

    /**
     * Piirikaavion lämmitys- ja keruuosuus.
     *
     * @param input kiinnitys kylmäainepiiriin
     * @return piirustus tai null, jos piirejä ei ole
     */
    fun layout(input: HydronicLayoutInput): HydronicDrawing? {
        if (!input.heating && !input.collection) return null
        val opt = input.options
        val pipes = mutableListOf<HydronicPipe>()
        val symbols = mutableListOf<AnchoredSymbol>()
        val boxes = mutableListOf<HydronicBox>()
        val texts = mutableListOf<HydronicText>()
        val arrows = mutableListOf<HydronicArrow>()
        val joints = mutableListOf<HydronicJoint>()
        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var maxY = 0.0

        /** Pyöristys poispäin nollasta, kuten PC-sovelluksessa. */
        fun n(value: Double): Int {
            val rounded = floor(abs(value) + 0.5)
            return (if (value < 0) -rounded else rounded).toInt()
        }

        fun bound(x: Double, y: Double, w: Double = 0.0, h: Double = 0.0) {
            minX = min(minX, x)
            maxX = max(maxX, x + w)
            maxY = max(maxY, y + h)
        }

        fun seg(tone: String, x1: Double, y1: Double, x2: Double, y2: Double) {
            val a = n(x1)
            val b = n(y1)
            val c = n(x2)
            val d = n(y2)
            if (a == c && b == d) return
            pipes.add(HydronicPipe(a.toDouble(), b.toDouble(), c.toDouble(), d.toDouble(), tone))
            bound(min(a, c).toDouble(), min(b, d).toDouble(), abs(c - a).toDouble(), abs(d - b).toDouble())
        }

        fun addText(text: String, x: Double, y: Double, anchor: String, size: Double = 8.5, weight: Double = 400.0) {
            val width = text.length * size * 0.56
            val left = when (anchor) {
                "middle" -> x - width / 2
                "end" -> x - width
                else -> x
            }
            texts.add(HydronicText(text, n(x).toDouble(), n(y).toDouble(), anchor, size, weight))
            bound(left, y - size, width, size + 3)
        }

        fun addBox(key: String, caption: String, unit: String, x: Double, y: Double): HydronicBox {
            val item = HydronicBox(key, caption, unit, n(x).toDouble(), n(y).toDouble(), VALUE_W, VALUE_H)
            boxes.add(item)
            bound(item.x, item.y, item.w, item.h)
            return item
        }

        fun addSymbol(symbol: AnchoredSymbol) {
            symbols.add(symbol)
            bound(symbol.x, symbol.y, symbol.w, symbol.h)
            val lines = symbol.labelLines
            if (!lines.isNullOrEmpty()) {
                val width = lines.maxOf { it.length } * 8 * 0.56
                val left = if (symbol.labelAnchor == "middle") symbol.labelX - width / 2 else symbol.labelX
                bound(left, symbol.labelY - 12, width, lines.size * 11.0)
            } else if (symbol.label.isNotEmpty()) {
                val width = symbol.label.length * 8.5 * 0.56
                val left = when (symbol.labelAnchor) {
                    "middle" -> symbol.labelX - width / 2
                    "end" -> symbol.labelX - width
                    else -> symbol.labelX
                }
                bound(left, symbol.labelY - 9, width, 12.0)
            }
        }

        val outY = max(if (input.heating) input.condOut.y else 0.0, if (input.collection) input.evapOut.y else 0.0)
        val supplyY = n(outY + 230).toDouble()
        val returnY = supplyY + 168

        if (input.heating) {
            val face = input.condFaceX
            val outp = input.condOut
            val inn = input.condIn
            val boxX = outp.x + 14
            addBox("cond_out_c", "ULOS", "°C", boxX, outp.y - VALUE_H / 2)
            addBox("cond_in_c", "SISÄÄN", "°C", boxX, inn.y - VALUE_H / 2)
            addText(input.heatingMedium, boxX + VALUE_W / 2, inn.y - VALUE_H / 2 - 16, "middle", 10.0, 600.0)
            val supplyDropX = boxX + VALUE_W + 18
            val returnRiserX = supplyDropX + 48
            seg("supply", face, outp.y, boxX, outp.y)
            seg("supply", boxX + VALUE_W, outp.y, supplyDropX, outp.y)
            seg("supply", supplyDropX, outp.y, supplyDropX, supplyY)
            seg("return", face, inn.y, boxX, inn.y)
            seg("return", boxX + VALUE_W, inn.y, returnRiserX, inn.y)
            seg("return", returnRiserX, inn.y, returnRiserX, returnY)
            arrows.add(HydronicArrow(face + 16, outp.y, "right", "supply"))
            arrows.add(HydronicArrow(face + 16, inn.y, "left", "return"))

            // Virtaus kulkee pudotuksesta vasemmalle: virtaama, pumppu, vastus, haara.
            var cursor = supplyDropX - 14
            val flowX = cursor - VALUE_W
            addBox("cond_flow", "VIRTAAMA", "l/min", flowX, supplyY - VALUE_H / 2)
            seg("supply", supplyDropX, supplyY, flowX + VALUE_W, supplyY)
            cursor = flowX

            /**
             * Lämmityshaara: lämmityspiiri ja tarvittaessa puskurivaraaja.
             *
             * @param fromX haaran alkukohta
             * @param valveLeft 3-tieventtiilin vasen reuna, jos sellainen on
             * @return paluulinjan liitoskohta
             */
            fun placeHeatingBranch(fromX: Double, valveLeft: Double?): Double {
                if (opt.buffer == "four_port") {
                    val bufW = 58.0
                    val bufH = 112.0
                    val bufX = fromX - 56 - bufW
                    val bufY = supplyY + 22
                    addSymbol(
                        AnchoredSymbol(
                            "buffer_tank", "buffer-four", "Puskurivaraaja",
                            bufX, bufY, bufW, bufH,
                            bufX + bufW / 2, bufY + 36, "middle",
                            listOf("Puskuri", "varaaja"), "right", null,
                        ),
                    )
                    // Ensiö kulkee puskurin oikeisiin portteihin, toisiopiiri vasempiin.
                    val primaryX = bufX + bufW - 12
                    val secondaryX = bufX + 12
                    seg("supply", fromX, supplyY, primaryX, supplyY)
                    seg("supply", primaryX, supplyY, primaryX, bufY)
                    val primaryBottom = bufY + bufH
                    val primaryTarget = valveLeft ?: returnRiserX
                    seg("return", primaryX, primaryBottom, primaryX, returnY)
                    seg("return", primaryX, returnY, primaryTarget, returnY)
                    val pumpW = 36.0
                    val pumpRight = secondaryX - 22
                    val pumpX = pumpRight - pumpW
                    addSymbol(
                        AnchoredSymbol(
                            "circulation_pump", "secondary-pump", "Kiertopumppu",
                            pumpX, supplyY - pumpW / 2, pumpW, pumpW,
                            pumpX + pumpW / 2, supplyY + pumpW / 2 + 14, "middle",
                            null, "left", null,
                        ),
                    )
                    seg("supply", secondaryX, bufY, secondaryX, supplyY)
                    seg("supply", secondaryX, supplyY, pumpX + pumpW, supplyY)
                    val flowLeft = pumpX - 16 - VALUE_W
                    addBox("heat_circuit_flow", "LÄMMITYS", "l/min", flowLeft, supplyY - VALUE_H / 2)
                    seg("supply", pumpX, supplyY, flowLeft + VALUE_W, supplyY)
                    val emitterW = 74.0
                    val emitterH = 36.0
                    val emitterX = flowLeft - 22 - emitterW
                    addSymbol(
                        AnchoredSymbol(
                            "heat_emitter", "emitter", "Lämmityspiiri",
                            emitterX, supplyY - emitterH / 2, emitterW, emitterH,
                            emitterX + emitterW / 2, supplyY - emitterH / 2 - 6, "middle",
                            null, "left", null,
                        ),
                    )
                    seg("supply", flowLeft, supplyY, emitterX + emitterW, supplyY)
                    val drop = emitterX - 16
                    seg("supply", emitterX, supplyY, drop, supplyY)
                    seg("supply", drop, supplyY, drop, returnY)
                    seg("return", drop, returnY, secondaryX, returnY)
                    seg("return", secondaryX, returnY, secondaryX, primaryBottom)
                    return primaryX
                }
                var branch = fromX
                if (opt.buffer == "series") {
                    val bufW = 58.0
                    val bufH = 78.0
                    val bufX = branch - 52 - bufW
                    addSymbol(
                        AnchoredSymbol(
                            "buffer_tank", "buffer-series", "Puskurivaraaja",
                            bufX, supplyY - bufH / 2, bufW, bufH,
                            bufX + bufW / 2, supplyY + bufH / 2 + 16, "middle",
                            listOf("Puskuri", "varaaja"), "left", null,
                        ),
                    )
                    seg("supply", branch, supplyY, bufX + bufW, supplyY)
                    branch = bufX
                }
                val emitterWidth = 74.0
                val emitterHeight = 36.0
                val emitterLeft = branch - 28 - emitterWidth
                addSymbol(
                    AnchoredSymbol(
                        "heat_emitter", "emitter", "Lämmityspiiri",
                        emitterLeft, supplyY - emitterHeight / 2, emitterWidth, emitterHeight,
                        emitterLeft + emitterWidth / 2, supplyY - emitterHeight / 2 - 6, "middle",
                        null, "left", null,
                    ),
                )
                seg("supply", branch, supplyY, emitterLeft + emitterWidth, supplyY)
                val emitterDrop = emitterLeft - 16
                seg("supply", emitterLeft, supplyY, emitterDrop, supplyY)
                seg("supply", emitterDrop, supplyY, emitterDrop, returnY)
                val target = valveLeft ?: returnRiserX
                seg("return", emitterDrop, returnY, target, returnY)
                return emitterDrop
            }

            if (opt.heatingPump) {
                val pumpW = 36.0
                val pumpX = cursor - 18 - pumpW
                addSymbol(
                    AnchoredSymbol(
                        "circulation_pump", "heating-pump", "Kiertopumppu",
                        pumpX, supplyY - pumpW / 2, pumpW, pumpW,
                        pumpX + pumpW / 2, supplyY - pumpW / 2 - 6, "middle",
                        null, "left", null,
                    ),
                )
                seg("supply", cursor, supplyY, pumpX + pumpW, supplyY)
                cursor = pumpX
            }
            if (opt.flowHeater) {
                val heaterW = 64.0
                val heaterH = 28.0
                val heaterX = cursor - 32 - heaterW
                addSymbol(
                    AnchoredSymbol(
                        "flow_resistance", "heater", "Läpivirtausvastus",
                        heaterX, supplyY - heaterH / 2, heaterW, heaterH,
                        heaterX + heaterW / 2, supplyY - heaterH / 2 - 6, "middle",
                        null, "left", null,
                    ),
                )
                seg("supply", cursor, supplyY, heaterX + heaterW, supplyY)
                cursor = heaterX
            }
            if (!opt.dhwTank) {
                placeHeatingBranch(cursor, null)
            } else {
                val teeX = cursor - 32
                seg("supply", cursor, supplyY, teeX, supplyY)
                joints.add(HydronicJoint(teeX, supplyY))
                val tankW = 72.0
                val tankH = 90.0
                val tankX = teeX - tankW / 2
                val tankY = supplyY + 26
                addSymbol(
                    AnchoredSymbol(
                        "dhw_tank", "dhw", "Käyttövesivaraaja",
                        tankX, tankY, tankW, tankH,
                        tankX + tankW / 2, tankY - 9, "middle",
                        null, "right", opt.dhwMode,
                    ),
                )
                val coilX = tankX + 3
                seg("supply", teeX, supplyY, tankX - 12, supplyY)
                seg("supply", tankX - 12, supplyY, tankX - 12, tankY + tankH * 0.58)
                seg("supply", tankX - 12, tankY + tankH * 0.58, coilX, tankY + tankH * 0.58)
                val valveW = 46.0
                val valveH = 32.0
                val valveX = teeX - valveW / 2
                val valveY = returnY - valveH / 2
                addSymbol(
                    AnchoredSymbol(
                        "three_way_valve", "valve", "3-tieventtiili",
                        valveX, valveY, valveW, valveH,
                        teeX, returnY + valveH / 2 + 14, "middle",
                        null, "right", null,
                    ),
                )
                seg("return", coilX, tankY + tankH * 0.82, tankX - 12, tankY + tankH * 0.82)
                seg("return", tankX - 12, tankY + tankH * 0.82, tankX - 12, tankY + tankH + 8)
                seg("return", tankX - 12, tankY + tankH + 8, teeX, tankY + tankH + 8)
                seg("return", teeX, tankY + tankH + 8, teeX, valveY)
                val tapX = tankX + tankW + 48
                val hotY = tankY + 12
                val coldY = tankY + tankH - 12
                seg("supply", tankX + tankW - 3, hotY, tapX, hotY)
                seg("return", tapX, coldY, tankX + tankW - 3, coldY)
                addText("Suihku / lämmin käyttövesi", tapX + 6, hotY + 3, "start", 8.0)
                addText("Kylmä käyttövesi", tapX + 6, coldY + 3, "start", 8.0)
                arrows.add(HydronicArrow(tapX - 8, hotY, "right", "supply"))
                arrows.add(HydronicArrow(tapX - 8, coldY, "left", "return"))
                seg("return", valveX + valveW, returnY, returnRiserX, returnY)
                addText("A", valveX - 6, returnY - 8, "end", 8.0, 600.0)
                addText("B", teeX + 8, valveY - 2, "start", 8.0, 600.0)
                addText("AB", valveX + valveW + 6, returnY - 8, "start", 8.0, 600.0)
                val dhwBoxX = tankX + tankW + 12
                addBox("dhw_supply_c", "KÄYTTÖVESI", "°C", dhwBoxX, tankY + 32)
                placeHeatingBranch(teeX, valveX)
            }
        }

        if (input.collection) {
            val face = input.evapFaceX
            val outp = input.evapOut
            val inn = input.evapIn
            val boxRight = outp.x - 14
            val boxX = boxRight - VALUE_W
            addBox("evap_out_c", "ULOS", "°C", boxX, outp.y - VALUE_H / 2)
            addBox("evap_in_c", "SISÄÄN", "°C", boxX, inn.y - VALUE_H / 2)
            addText(input.collectionMedium, boxX + VALUE_W / 2, inn.y - VALUE_H / 2 - 16, "middle", 10.0, 600.0)
            val supplyDropX = boxX - 18
            val returnRiserX = supplyDropX - 48
            seg("supply", face, outp.y, boxRight, outp.y)
            seg("supply", boxX, outp.y, supplyDropX, outp.y)
            seg("supply", supplyDropX, outp.y, supplyDropX, supplyY)
            seg("return", face, inn.y, boxRight, inn.y)
            seg("return", boxX, inn.y, returnRiserX, inn.y)
            seg("return", returnRiserX, inn.y, returnRiserX, returnY)
            arrows.add(HydronicArrow(face - 16, outp.y, "left", "supply"))
            arrows.add(HydronicArrow(face - 16, inn.y, "right", "return"))

            val flowX = supplyDropX + 16
            addBox("evap_flow", "VIRTAAMA", "l/min", flowX, supplyY - VALUE_H / 2)
            seg("supply", supplyDropX, supplyY, flowX, supplyY)
            val pumpW = 36.0
            val pumpX = flowX + VALUE_W + 18
            addSymbol(
                AnchoredSymbol(
                    "circulation_pump", "brine-pump", "Kiertopumppu",
                    pumpX, supplyY - pumpW / 2, pumpW, pumpW,
                    pumpX + pumpW / 2, supplyY + pumpW / 2 + 12, "middle",
                    null, "right", null,
                ),
            )
            seg("supply", flowX + VALUE_W, supplyY, pumpX, supplyY)
            val groundW = 46.0
            val groundX = pumpX + pumpW + 26
            val groundH = returnY - supplyY
            addSymbol(
                AnchoredSymbol(
                    "ground_collector", "ground", "Keruupiiri",
                    groundX, supplyY, groundW, groundH,
                    groundX + groundW / 2, supplyY - 8, "middle",
                    null, "right", null,
                ),
            )
            seg("supply", pumpX + pumpW, supplyY, groundX + groundW / 2 - 7, supplyY)
            val returnTop = supplyY - 28
            val returnX = groundX + groundW + 18
            seg("return", groundX + groundW / 2 + 7, supplyY, groundX + groundW / 2 + 7, returnTop)
            seg("return", groundX + groundW / 2 + 7, returnTop, returnX, returnTop)
            seg("return", returnX, returnTop, returnX, returnY)
            seg("return", returnX, returnY, returnRiserX, returnY)
        }

        if (!minX.isFinite()) return null
        return HydronicDrawing(
            input.heating,
            input.collection,
            pipes,
            symbols,
            boxes,
            texts,
            arrows,
            joints,
            n(minX - 18).toDouble(),
            n(maxX + 22).toDouble(),
            n(maxY + 16).toDouble(),
        )
    }
}
