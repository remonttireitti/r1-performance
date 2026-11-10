package fi.remonttireitti.r1.measurement

/**
 * Ilmanvirtauksen mittauskohta.
 *
 * Pihtimittarilla mitataan ilman **nopeus**, jotta ilman määrä voidaan
 * laskea, tarvitaan lisäksi mittauskohtaan liittyvät tiedot:
 *
 *  - suunta: onko ilma **imu-** vai **ulospuhallus**-puolella
 *  - muoto: onko aukko **pyöreä** vai **ruutukko**
 *  - aukon mitat: halkaisija (pyöreä) tai leveys × korkeus (ruutukko)
 *
 * Pinta-ala lasketaan näistä ja ilman määrä:
 *
 *   V̇ = v · A        (m³/h = m/s · m² · 3600)
 */
data class AirDuct(
    /** Mittauspaikka: imu vai ulospuhallus. */
    val direction: AirFlowDirection = AirFlowDirection.Intake,
    /** Aukon muoto. */
    val shape: AirFlowShape = AirFlowShape.Round,
    /** Pyöreän aukon halkaisija (mm). */
    val diameterMm: Double? = null,
    /** Suorakulmaisen aukon leveys (mm). */
    val widthMm: Double? = null,
    /** Suorakulmaisen aukon korkeus (mm). */
    val heightMm: Double? = null,
) {
    /** Aukon pinta-ala (m²). */
    val areaM2: Double?
        get() = when (shape) {
            AirFlowShape.Round -> diameterMm
                ?.takeIf { it > 0.0 }
                ?.let { Math.PI * it * it / 4.0 / 1_000_000.0 }
            AirFlowShape.Square -> {
                val w = widthMm?.takeIf { it > 0.0 }
                val h = heightMm?.takeIf { it > 0.0 }
                if (w != null && h != null) w * h / 1_000_000.0 else null
            }
        }

    /** Kuvaus käyttöliittymää varten. */
    val description: String
        get() {
            val size = when (shape) {
                AirFlowShape.Round -> diameterMm?.let { "⌀ ${"%.0f".format(it)} mm" } ?: "halkaisija puuttuu"
                AirFlowShape.Square -> {
                    val w = widthMm?.let { "%.0f".format(it) } ?: "?"
                    val h = heightMm?.let { "%.0f".format(it) } ?: "?"
                    "$w × $h mm"
                }
            }
            return "${direction.label}, ${shape.label}, $size"
        }
}

/** Ilmanvirtauksen mittauspaikan suunta. */
enum class AirFlowDirection(val label: String) {
    /** Ilma imetään mittauskohtaan (esim. höyrystimen puhallin). */
    Intake("Imu"),

    /** Ilma puhalletaan ulos mittauskohtasta (esim. lauhdutin). */
    Exhaust("Ulospuhallus"),
}

/** Mittauskohtaan aukon muoto. */
enum class AirFlowShape(val label: String) {
    /** Pyöreä putki tai aukko. */
    Round("Pyöreä"),

    /** Suorakulmainen aukko. */
    Square("Ruutukko"),
}
