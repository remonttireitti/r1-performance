package fi.remonttireitti.r1.cop

import kotlinx.serialization.Serializable

/**
 * Kylmäaineen kylläisyys- ja ylikuumen taulukot (CoolPropista generoitu).
 *
 * Taulukot on pakattu yhteen JSON-tiedostoon, jotta sovellus ei tarvitse
 * ajonaikaista termodynamiikkakirjaston riippuvuutta. Samaa tiedostoa käyttää
 * pilvipalvelu, joten molemmat raporttoivat samat luvut.
 */
@Serializable
data class RefrigerantTables(
    val generatedBy: String = "",
    val fluids: Map<String, FluidTable> = emptyMap(),
)

@Serializable
data class FluidTable(
    val name: String,
    val pBarAbs: List<Double>,
    val bubbleC: List<Double>,
    val dewC: List<Double>,
    val hVapKjKg: List<Double>,
    val hLiqKjKg: List<Double>,
    val rhoVapKgM3: List<Double>,
    val superheatC: List<Double>,
    /** [paineindeksi][superheatindeksi] */
    val hSuperKjKg: List<List<Double?>>,
    val rhoSuperKgM3: List<List<Double?>>,
)
