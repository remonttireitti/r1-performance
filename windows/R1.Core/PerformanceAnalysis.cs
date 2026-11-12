using System.Globalization;

namespace R1.Core;

/// <summary>
/// Mittauksen luotettavuuden analyysit.
///
/// Sama logiikka kuin R1 Mittari Android -sovelluksessa ja
/// verkkokäyttöliittymässä:
///
///  1. **Lähestymislämpötila** - kuinka lähellä puolen lähtölämpötila on
///     kylmäaineen kylläislämpötila. Pieni lämpötilaero tekee lämpötehosta
///     erittäin herkän yhden asteen mittausvirheelle.
///  2. **Energiatasapainon ristiintarkistus** - kylmäainepuolen entalpiasta
///     laskettu lämpöteho verrataan liuospuolen lämpötehoon.
///  3. **Kylmäaineen vajaus / ylitäyttö** - tulistuksen ja alijäähdytyksen
///     yhdistelmä kertoo kylmäainemäärän suunnasta.
///
/// Kaikki laskennat tehdään tässä yhdessä paikassa, jotta Windows-, Android-
/// ja web-versio pysyvät samoissa luvuissa.
/// </summary>
public static class PerformanceAnalysis {
    /// <summary>Ilmakehän paine (bar).</summary>
    public const double AtmosphereBar = 1.01325;

    /// <summary>Lähestymislämpötilan raja (K): alle tämän lämpöteho on epäluotettava.</summary>
    public const double ApproachMinK = 3.0;

    /// <summary>Liuospuolen lämpötilaeron raja (K): alle tämän lämpöteho on virheherkkä.</summary>
    public const double FluidDeltaMinK = 3.0;

    /// <summary>Energiatasapainon poikkeama, jonka yli mennessä varoitetaan (%).</summary>
    public const double BalanceWarningPct = 10.0;

    /// <summary>Energiatasapainon poikkeama, jonka yli mennessä huomautetaan (%).</summary>
    public const double BalanceNotePct = 5.0;

    /// <summary>Pienin lämpöteho, jota energiatasapainossa vertailutaan (kW).</summary>
    public const double MinComparableKw = 0.1;

    /// <summary>Tulistus, jonka yli mennessä kylmäainetta voi olla liian vähän (K).</summary>
    public const double UnderchargeSuperheatK = 12.0;

    /// <summary>Alijäähdytyksen raja kylmäaineen vajaudelle (K).</summary>
    public const double UnderchargeSubcoolingK = 2.0;

    /// <summary>Alijäähdytyksen raja kylmäaineen ylitäytölle (K).</summary>
    public const double OverchargeSubcoolingK = 8.0;

    /// <summary>Tulistuksen raja kylmäaineen ylitäytölle (K).</summary>
    public const double OverchargeSuperheatK = 3.0;

    /// <summary>Lähestymislämpötilat (K).</summary>
    public sealed record Approach(double? EvaporatorK = null, double? CondenserK = null) {
        /// <summary>Onko höyrystinpuolen lämpötilaero liian pieni?</summary>
        public bool EvaporatorTooSmall => EvaporatorK is { } v && Math.Abs(v) < ApproachMinK;

        /// <summary>Onko lauhdutinpuolen lämpötilaero liian pieni?</summary>
        public bool CondenserTooSmall => CondenserK is { } v && Math.Abs(v) < ApproachMinK;
    }

    /// <summary>
    /// Liuospuolen lämpötilaerot (K).
    ///
    /// Lämpöteho lasketaan liuospuolelta näiden erojen kautta
    /// (Q = m_dot · cp · ΔT), joten pieni ero tekee lämpötehosta herkän
    /// yhden asteen mittausvirheelle.
    /// </summary>
    public sealed record FluidDelta(double? EvaporatorK = null, double? CondenserK = null) {
        /// <summary>Onko höyrystinpuolen lämpötilaero liian pieni?</summary>
        public bool EvaporatorTooSmall => EvaporatorK is { } v && Math.Abs(v) < FluidDeltaMinK;

        /// <summary>Onko lauhdutinpuolen lämpötilaero liian pieni?</summary>
        public bool CondenserTooSmall => CondenserK is { } v && Math.Abs(v) < FluidDeltaMinK;
    }

    /// <summary>Energiatasapainon vertailu.</summary>
    public sealed record EnergyBalance(double? RefrigerantKw = null, double? FluidKw = null, double? DeviationPct = null, bool HeatingMode = false, string? SkippedReason = null) {
        /// <summary>Onko vertailu tehty ja poikkeama tiedossa?</summary>
        public bool Comparable => DeviationPct != null;
    }

    /// <summary>Kylmäaineen määrän tila.</summary>
    public sealed record ChargeState(bool Undercharged = false, bool Overcharged = false);

    /// <summary>Analyysin tulos.</summary>
    public sealed record Result(Approach Approach, FluidDelta FluidDelta, EnergyBalance Balance, ChargeState Charge);

    /// <summary>
    /// Laskee mittauksen luotettavuuden analyysit.
    /// </summary>
    /// <param name="reading">näyte (anturien ja käsinarvojen lukemat)</param>
    /// <param name="heatingMode">mitataanko lämmitystoimintoa</param>
    /// <param name="fluid">kylmäaine</param>
    public static Result Evaluate(Reading? reading, bool heatingMode, string fluid) {
        if (reading == null) return new Result(new Approach(), new FluidDelta(), new EnergyBalance(), new ChargeState());
        var p = reading.payload;
        var c = reading.calculated;
        var approach = new Approach(
            EvaporatorK: ApproachK(p.GetValueOrDefault("evap_out_c") ?? p.GetValueOrDefault("evap_air_out_c"), c.GetValueOrDefault("evap_saturation_c")),
            CondenserK: ApproachK(p.GetValueOrDefault("cond_out_c") ?? p.GetValueOrDefault("cond_air_out_c"), c.GetValueOrDefault("cond_saturation_c")));
        var fluidDelta = new FluidDelta(
            EvaporatorK: FluidDeltaK(p, "evap"),
            CondenserK: FluidDeltaK(p, "cond"));
        return new Result(approach, fluidDelta, EnergyBalanceOf(reading, heatingMode, fluid), ChargeStateOf(c));
    }

    /// <summary>
    /// Lähestymislämpötila: puolen lähtölämpötila miinus kylläislämpötila.
    /// </summary>
    private static double? ApproachK(double? outletC, double? saturationC) =>
        outletC == null || saturationC == null ? null : outletC - saturationC;

    /// <summary>
    /// Liuospuolen lämpötilaero: lähtölämpötila miinus lopputlämpötila.
    ///
    /// Vesipuolta käytetään ensisijaisesti ja ilmapuolta silloin, kun vettä ei
    /// mitata.
    /// </summary>
    private static double? FluidDeltaK(Dictionary<string, double?> p, string side) =>
        DeltaK(p.GetValueOrDefault($"{side}_in_c"), p.GetValueOrDefault($"{side}_out_c"))
        ?? DeltaK(p.GetValueOrDefault($"{side}_air_in_c"), p.GetValueOrDefault($"{side}_air_out_c"));

    /// <summary>Lämpötilaero kahden lukeman välillä.</summary>
    private static double? DeltaK(double? inC, double? outC) =>
        inC == null || outC == null ? null : inC.Value - outC.Value;

    /// <summary>
    /// Energiatasapainon vertailu.
    ///
    /// Jäähdytyksessä verrataan kylmäainepuolen kylmätehoa höyrystinpuolen
    /// lämpötehoon. Lämmityksessä verrataan lauhdutuspuolta: kylmäainepuolen
    /// lämpöteho lasketaan massavirrasta ja entalpiasta (h₂ - h₁) ja
    /// liuospuolen lämpöteho on lauhdutinpuolen lämpöteho.
    /// </summary>
    private static EnergyBalance EnergyBalanceOf(Reading reading, bool heatingMode, string fluid) {
        var p = reading.payload;
        var c = reading.calculated;
        if (heatingMode) {
            var refrigerantKw = HeatingRefrigerantKw(reading, fluid);
            if (refrigerantKw == null)
                return new EnergyBalance(HeatingMode: true, SkippedReason:
                    "Lämmitystilassa kylmäainepuolen lämpötehoa ei voitu laskea: kuumakaasun entalpia " +
                    "lauhdumispaineessa ei ole saatavilla (puuttuu korkeapaine, kuumakaasun lämpötila tai massavirta).");
            var condKw = p.GetValueOrDefault("cond_air_capacity_kw");
            if (condKw == null)
                return new EnergyBalance(HeatingMode: true, SkippedReason:
                    "Lämmitystilassa lauhdutuspuolen lämpöteho puuttuu, joten energiatasapainoa ei voi tarkistaa.");
            return Compare(refrigerantKw.Value, condKw.Value, true);
        }
        var cooling = c.GetValueOrDefault("cooling_capacity_kw");
        if (cooling == null)
            return new EnergyBalance(SkippedReason:
                "Kylmäainepuolen lämpötehoa ei ole laskettu, joten energiatasapainoa ei voi tarkistaa.");
        var evapKw = p.GetValueOrDefault("evap_air_capacity_kw");
        if (evapKw == null)
            return new EnergyBalance(RefrigerantKw: cooling, SkippedReason:
                "Höyrystinpuolen lämpöteho puuttuu, joten energiatasapainoa ei voi tarkistaa.");
        return Compare(cooling.Value, evapKw.Value, false);
    }

    /// <summary>
    /// Kylmäainepuolen lämpöteho lämmitystilassa (kW).
    ///
    /// Lauhduttimessa kylmäaine luovuttaa lämpöä, joten teho on
    /// Q = m_dot · (h2 - h1), jossa h2 on kuumakaasun entalpia
    /// lauhdumispaineessa ja h1 imupuolen entalpia.
    /// </summary>
    private static double? HeatingRefrigerantKw(Reading reading, string fluid) {
        var p = reading.payload;
        var c = reading.calculated;
        var mass = c.GetValueOrDefault("mass_flow_kg_s");
        if (mass is not > 0) return null;
        var lowPressure = p.GetValueOrDefault("p_low_barg");
        var highPressure = p.GetValueOrDefault("p_high_barg");
        var suction = p.GetValueOrDefault("t_suction_c");
        var discharge = p.GetValueOrDefault("t_discharge_c");
        var evapSaturation = c.GetValueOrDefault("evap_saturation_c");
        var condSaturation = c.GetValueOrDefault("cond_saturation_c");
        if (lowPressure == null || highPressure == null || suction == null || discharge == null) return null;
        if (evapSaturation == null || condSaturation == null) return null;
        var thermo = new Thermo();
        var h1 = thermo.SuperheatedEnthalpy(fluid, lowPressure.Value + AtmosphereBar, suction.Value - evapSaturation.Value);
        var h2 = thermo.SuperheatedEnthalpy(fluid, highPressure.Value + AtmosphereBar, discharge.Value - condSaturation.Value);
        if (h1 == null || h2 == null) return null;
        return mass.Value * (h2.Value - h1.Value);
    }

    /// <summary>
    /// Vertailee kylmäainepuolen ja liuospuolen lämpötehot.
    ///
    /// Vertailu tehdään vain, kun molemmat lämpötehot ovat saatavilla ja
    /// suurempia kuin <see cref="MinComparableKw"/>.
    /// </summary>
    private static EnergyBalance Compare(double refrigerantKw, double fluidKw, bool heatingMode) {
        // Liuospuolen lämpöteho on itseisarvolta negatiivinen, kun lämpöä
        // luovutetaan (lauhdutin). Vertailussa käytetään suuruutta.
        var fluidMagnitude = Math.Abs(fluidKw);
        if (refrigerantKw <= MinComparableKw || fluidMagnitude <= MinComparableKw)
            return new EnergyBalance(RefrigerantKw: refrigerantKw, FluidKw: fluidMagnitude, HeatingMode: heatingMode, SkippedReason:
                $"Lämpötehot ovat liian pieniä vertailuun ({F2(refrigerantKw)} kW / {F2(fluidMagnitude)} kW).");
        var deviation = Math.Abs(refrigerantKw - fluidMagnitude) / Math.Max(refrigerantKw, fluidMagnitude) * 100.0;
        return new EnergyBalance(RefrigerantKw: refrigerantKw, FluidKw: fluidMagnitude, DeviationPct: deviation, HeatingMode: heatingMode);
    }

    /// <summary>
    /// Kylmäaineen vajaus ja ylitäyttö.
    ///
    /// Vajaus: suuri tulistus ja pieni alijäähdytys.
    /// Ylitäyttö: suuri alijäähdytys ja pieni tulistus.
    /// </summary>
    private static ChargeState ChargeStateOf(Dictionary<string, double?> calculated) {
        var superheat = calculated.GetValueOrDefault("superheat_c");
        var subcooling = calculated.GetValueOrDefault("subcooling_c");
        if (superheat == null || subcooling == null) return new ChargeState();
        return new ChargeState(
            Undercharged: superheat.Value > UnderchargeSuperheatK && subcooling.Value < UnderchargeSubcoolingK,
            Overcharged: subcooling.Value > OverchargeSubcoolingK && superheat.Value < OverchargeSuperheatK);
    }

    /// <summary>Muotoilee luvun suomalaisella desimaalipilkulla (1 desimaali).</summary>
    public static string F(double value) => value.ToString("0.0", CultureInfo.GetCultureInfo("fi-FI"));

    /// <summary>Muotoilee luvun suomalaisella desimaalipilkulla (2 desimaalia).</summary>
    public static string F2(double value) => value.ToString("0.00", CultureInfo.GetCultureInfo("fi-FI"));
}
