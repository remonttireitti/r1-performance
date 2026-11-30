using System.Globalization;

namespace R1.Core;

/// <summary>
/// Sähkölaatikon yhtenäinen lähde.
///
/// Teho ja virta näytetään samasta mittarista. Jos jokin toinen mittari on
/// yhteydessä, sen lukema näytetään erillään ja merkitään, jottei synny
/// ristiriitaa kuten "4,23 kW" ja "0,0 A" samasta kohtaja.
/// </summary>
/// <param name="Meter">Tehon lähde: "esp32", "testo", "manual" tai "" (ei mittaria).</param>
/// <param name="PowerKw">Kokonaisteho kW (null, kun tehoa ei ole).</param>
/// <param name="CurrentA">Tehon lähteestä tuleva virta A (null, jos lähteellä ei ole yhtä virran arvoa).</param>
/// <param name="OtherCurrentA">Toisen mittarin virta A (null, jos muuta mittaria ei ole).</param>
/// <param name="Estimated">Onko kokonaisteho arvioitu yhdestä mitatusta vaiheesta.</param>
/// <param name="Warning">Ristiriidasta kertova varoitus (null, jos ei ole).</param>
public sealed record R1ElectricalSource(
    string Meter,
    double? PowerKw,
    double? CurrentA,
    double? OtherCurrentA,
    bool Estimated,
    string? Warning) {

    /// <summary>Lähteen kuvaus käyttöliittymää varten.</summary>
    public string Label=>Meter switch {
        "esp32" => "ESP32-mittari",
        "testo" => "Testo (1 vaihe)",
        "shelly_pro_3em" => "Shelly EM3 / Pro 3EM (3 vaihetta)",
        "manual" => "käsinsyötetty arvo",
        _ => "sähkömittaria ei ole yhteydessä" };

    /// <summary>
    /// Ratkaisee sähkön lähteen mittareista ja lasketusta lukemasta.
    ///
    /// Teho otetaan analyysin lukemasta, joka on sama luku, jota COP laskenta
    /// käyttää. Lähde on projektin mittarivalinta, ja ilman sitä se mittari,
    /// josta lukema tuli.
    /// </summary>
    /// <param name="projectMeter">Projektin sähkömittari: "esp32", "testo" tai null.</param>
    /// <param name="measuredPowerW">Lasketun lukeman sähköteho W (null, kun tehoa ei ole).</param>
    /// <param name="phaseEstimate">Onko kokonaisteho arvioitu yhdestä vaiheesta.</param>
    /// <param name="clampCurrentA">Pihtiamperimittarin virta A (null, kun sitä ei ole).</param>
    /// <param name="power">ESP32-mittasalkun vaihekohtaiset lukemat.</param>
    /// <param name="threePhase">Onko syöttö kolmivaiheinen.</param>
    /// <param name="sourceCode">Laskennan mukaan käytetty lähte: 1 = ESP32, 2 = Testo, 3 = käsinsyötetty.</param>
    public static R1ElectricalSource Resolve(
        string? projectMeter,
        double? measuredPowerW,
        bool phaseEstimate,
        double? clampCurrentA,
        PowerData? power,
        bool threePhase,
        int? sourceCode = null) {
        var powerKw=measuredPowerW is {} watts?watts/1000.0:(double?)null;
        // Laskennan kirjaama lähde on tarkin: se kertoo, mistä näytettävä
        // teho on oikeasti tullut.
        var meter=sourceCode switch {
            1 => "esp32",
            2 => "testo",
            3 => "manual",
            4 => "shelly_pro_3em",
            _ => projectMeter switch {
                "testo" => "testo",
                "esp32" => "esp32",
                "shelly_pro_3em" => "shelly_pro_3em",
                _ => power!=null?"esp32":clampCurrentA!=null?"testo":powerKw!=null?"manual":"" } };
        // Virta näytetään tehon lähteestä. Kolmivaiheessa ESP32 antaa virran
        // vaihekohtaisesti, jolloin se näytetään vaiheriveillä. Shelly antaa
        // myös kokonaisvirran, joka on sama lähde kuin teho.
        var current=meter switch {
            "esp32" => threePhase?null:power?.Values.GetValueOrDefault("i1"),
            "shelly_pro_3em" => !threePhase ? clampCurrentA : power?.Values.GetValueOrDefault("i_total"),
            "testo" => clampCurrentA,
            _ => null };
        var other=threePhase && (meter is "esp32" or "shelly_pro_3em")?clampCurrentA:null;
        string? warning=null;
        if((meter=="esp32"||meter=="shelly_pro_3em")&&clampCurrentA is {} clamp&&clamp<0.5&&powerKw is > 0.1)
            warning="Pihtiamperimittari näyttää "+clamp.ToString("0.0",CultureInfo.GetCultureInfo("fi-FI"))+" A vaikka "+(meter=="shelly_pro_3em"?"Shelly":"ESP32")+" mittaa tehoa: tarkista mittarin asennus tai rooli";
        return new R1ElectricalSource(meter,powerKw,current,other,phaseEstimate,warning);
    }
}
