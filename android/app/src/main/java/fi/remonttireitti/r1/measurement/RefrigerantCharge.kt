package fi.remonttireitti.r1.measurement

/**
 * Kylmäaineen lisäys ja talteenotto.
 *
 * Vaakaa käytetään kylmäaineen määrän seuraamiseen: järjestelmän paino
 * luetaan vaa'alta, nollapiste asetetaan tyhjälle järjestelmälle ja
 * lisäykset sekä talteenotot kirjataan ylös. Mittaus (COP, kylmäteho)
 * jatkuu samaan aikaan, ja raporttiin liitetään kylmäaineen määrä.
 */
data class ChargeEntry(
    /** Aika millisekunteina epochista. */
    val tMillis: Long,
    /** Lisätäänkö vai otetaanko talteen. */
    val action: ChargeAction,
    /** Määrä (kg). */
    val kg: Double,
    /** Vapaa muistiinpanot. */
    val note: String? = null,
)

/** Kylmäaineen käsittely. */
enum class ChargeAction(val label: String) {
    /** Kylmäainetta lisätään järjestelmään. */
    Added("Lisätty"),

    /** Kylmäainetta otetaan talteen järjestelmästä. */
    Recovered("Talteenotettu"),
}

/**
 * Vaa'an ja kylmäaineen tilannetiedot.
 *
 * @param weightKg vaaalta luettu paino (kg)
 * @param zeroKg nollapiste (kg) - tyhjän järjestelmän paino
 * @param entries lisäys- ja talteenottomerkinnät
 */
data class ScaleState(
    /** Vaakan lukema (kg). */
    val weightKg: Double? = null,
    /** Nollapiste (kg). */
    val zeroKg: Double? = null,
    /** Merkinnät. */
    val entries: List<ChargeEntry> = emptyList(),
) {
    /** Järjestelmässä oleva kylmäaine (kg) = paino − nollapiste. */
    val netKg: Double?
        get() {
            val weight = weightKg ?: return null
            val zero = zeroKg ?: return null
            return weight - zero
        }

    /** Lisätty kylmäaine (kg). */
    val addedKg: Double
        get() = entries.filter { it.action == ChargeAction.Added }.sumOf { it.kg }

    /** Talteenotettu kylmäaine (kg). */
    val recoveredKg: Double
        get() = entries.filter { it.action == ChargeAction.Recovered }.sumOf { it.kg }

    /** Lisäysten ja talteenottojen netto (kg). */
    val netChangeKg: Double
        get() = addedKg - recoveredKg

    /** Onko mittauksen kannalta riittävät tiedot. */
    val hasData: Boolean
        get() = weightKg != null || entries.isNotEmpty()
}
