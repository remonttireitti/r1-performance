namespace R1.Core;

/// <summary>
/// Käsinsyötettävä laskennan tulos.
///
/// Anturit mittaavat paineet, lämpötilat ja virtaukset, mutta osa tuloksista on
/// laskettu: jäähdytysteho, lämpöteho, COP, massavirta, tulistus ja alijäähdytys.
/// Nämä voidaan syöttää käsin, kun esimerkiksi sähkömittari ei ole käytettävissä
/// tai laskenta ei on mahdollista. Käsinarvo koskee vain analyysiä: sitä ei
/// lähetetä pilveen eikä se kuulu trendiin.
/// </summary>
public sealed class ManualCalculatedValue {
    public string Key { get; }
    public string Label { get; }
    public string Unit { get; }
    public ManualCalculatedValue(string key, string label, string unit) {
        Key = key; Label = label; Unit = unit;
    }
    public override string ToString() => Label;
}

/// <summary>
/// Käsinsyötettävät laskennan tulokset ja niiden soveltaminen analyysiin.
/// </summary>
public static class ManualCalculated {
    /// <summary> Kaikki käsinsyötettävät laskennan tulokset. </summary>
    public static readonly ManualCalculatedValue[] All = {
        new("cooling_capacity_kw", "Jäähdytysteho", "kW"),
        new("heating_capacity_kw", "Lämpöteho", "kW"),
        new("cop", "COP", ""),
        new("mass_flow_kg_s", "Massavirta", "kg/s"),
        new("superheat_c", "Tulistus", "K"),
        new("subcooling_c", "Alijäähdytys", "K"),
    };

    /// <summary>
    /// Kirjoittaa käsinarvot analyysin laskennan tuloksiin.
    ///
    /// Anturien arvo on aina ensisijainen: käsinarvo täydentää vain sen, mitä
    /// laskenta ei voinut tuottaa. Tyhjä arvo ei tee mitään.
    /// </summary>
    /// <param name="reading"> analyysin lukema, jonka tulokset täydennetään </param>
    /// <param name="values"> käsinarvot avaimen mukaan </param>
    /// <returns> kuinka monta arvoa sovellettiin </returns>
    public static int Apply(Reading reading, IReadOnlyDictionary<string, double?> values) {
        var applied = 0;
        foreach (var (key, value) in values) {
            if (!IsKnown(key)) continue;
            if (value is not { } number || !double.IsFinite(number)) continue;
            reading.calculated[key] = number;
            applied++;
        }
        return applied;
    }

    /// <summary> Onko avain käsinsyötettävä laskennan tulos. </summary>
    public static bool IsKnown(string key) => All.Any(item => item.Key == key);
}
