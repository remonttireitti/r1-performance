using System.Globalization;

namespace R1.Core;

/// <summary>
/// Alimitoitettu höyrystin kylmiö- ja pakastinkoneikossa.
///
/// Ilmahöyrystimellä ilma kulkee suoraan kylmäaineen läpi, joten ilman ja
/// höyrystymislämpötilan ero kertoo suoraan lämmönsiirron tehokkuudesta.
/// Yli 12 K eron kohdella höyrystin ei jaksa jäähdyttää ilmaa kompressorin
/// pumppaustehon vaatimalla tasolla.
///
/// Vian laatu erotetaan imutulistuksen ja alijäähdytyksen avulla:
///
/// 1. **Heikentynyt lämmönsiirto** – suuri lähestymislämpö ja matala
///    imutulistus: lämpö ei siirry ilmapuolelta kylmäaineelle (jäinen kenno
///    tai puhallinvika).
/// 2. **Kylmäainevajaus tai tukos** – suuri lähestymislämpö ja suuri
///    imutulistus: kylmäaineen syöttö ei riitä tai se on tukossa.
/// 3. **Mitoitusvirhe** – suuri lähestymislämpö ja normaali imutulistus:
///    höyrystin on liian pieni kompressoriin nähden.
///
/// Sama logiikka on verkkokäyttöliittymässä ja tablettisovelluksessa.
/// </summary>
public static class EvaporatorSizing {
    /// <summary>Raja-arvo ilmahöyrystimen suurelle lähestymislämpötilalle (K).</summary>
    public const double HighApproachK = 12.0;

    /// <summary>Imutulistuksen raja (K): sen alapuolella lämpö ei siirry ilmapuolelta kylmäaineelle.</summary>
    public const double LowSuperheatK = 3.5;

    /// <summary>Normaalin imutulistuksen raja kylmiökoneikossa (K).</summary>
    public const double MaxSuperheatK = 12.0;

    /// <summary>
    /// Normaalin imutulistuksen raja pakastekoneikossa (K).
    ///
    /// Pakastekoneikossa imu- ja nestelinja jäätyvät ja lämenevät, joten
    /// konehuoneesta mitattu 20–30 K on siellä normaali tilanne.
    /// </summary>
    public const double FreezerMaxSuperheatK = 30.0;

    /// <summary>Alimitoitettu höyrystin -diagnoosin tulos.</summary>
    /// <param name="State">vian laatu: undersized, weak_transfer, undercharge tai blocked.</param>
    /// <param name="Title">Otsikko.</param>
    /// <param name="Explanation">Selitys.</param>
    /// <param name="Reference">Viitearvo.</param>
    /// <param name="Action">Korjausehdotus.</param>
    public sealed record Diagnosis(string State, string Title, string Explanation, string Reference, string Action);

    /// <summary>
    /// Tunnistaa alimitoitetun höyrystimen tai ilmapuolen häiriön.
    /// </summary>
    /// <param name="airOutC">ilman lähtölämpötila höyrystimen jälkeen (°C)</param>
    /// <param name="evapSatC">kylmäaineen höyrystymislämpötila (°C)</param>
    /// <param name="superheatK">imutulistus (K)</param>
    /// <param name="subcoolingK">alijäähdytys (K)</param>
    /// <param name="isFreezer">onko kohde pakastin</param>
    /// <param name="frostedLines">onko imu- ja nestelinja jäätynyt</param>
    /// <returns>havainto tai null, kun lähestymislämpö on normaali</returns>
    public static Diagnosis? Evaluate(double? airOutC, double? evapSatC, double? superheatK, double? subcoolingK, bool isFreezer = false, bool frostedLines = false) {
        if (airOutC == null || evapSatC == null || superheatK == null) return null;
        if (double.IsNaN(airOutC.Value) || double.IsNaN(evapSatC.Value) || double.IsNaN(superheatK.Value)) return null;
        if (double.IsInfinity(airOutC.Value) || double.IsInfinity(evapSatC.Value) || double.IsInfinity(superheatK.Value)) return null;

        var approachK = airOutC.Value - evapSatC.Value;
        if (approachK < HighApproachK) return null;

        var shownApproach = DeltaText(RoundedDelta(approachK));
        var shownSh = DeltaText(RoundedDelta(superheatK.Value));
        var maxNormalSh = isFreezer ? FreezerMaxSuperheatK : MaxSuperheatK;
        // Jäätyvissä putkistoissa konehuoneen mittaus ei ole höyrystimen oma mittaus.
        var frostNote = frostedLines
            ? " Kylmähuoneen putkisto jäätyy, joten konehuoneesta mitattu imutulistus ei "
              + "välttämättä ole höyrystimen oma imutulistus."
            : "";
        var freezerNote = isFreezer
            ? " Pakastekoneikossa konehuoneesta mitattu imutulistus voi olla 20–30 K, "
              + "joten sitä ei sekoiteta kylmäainevajaukseen."
            : "";

        // 1. Suuri lähestymislämpö ja matala imutulistus: lämmönsiirto heikentynyt.
        if (superheatK.Value < LowSuperheatK) {
            return new Diagnosis(
                "weak_transfer",
                "Höyrystimen lämmönsiirto on heikentynyt (jäinen kenno tai puhallinvika)",
                "Ilman ja höyrystymislämpötilan ero on suuri (" + shownApproach + " K), "
                    + "ja imutulistus on jäänyt matalaksi (" + shownSh + " K). Lämpö ei siirry ilmasta "
                    + "kylmäaineeseen: tarkista höyrystimen huurtuminen, sulatuksen toiminta ja puhaltimet."
                    + frostNote,
                "Viitearvot: ilmahöyrystimen lähestymislämpö on normaalisti 6–10 K ja "
                    + "imutulistus 4–12 K. Yli 12 K lähestymislämpö yhdessä alle 3,5 K imutulistuksen "
                    + "kanssa tarkoittaa, ettei lämpö siirry ilmapuolelta kylmäaineelle.",
                "Korjaus: toiminnallinen vika – tarkista kennojen sulatus, puhaltimet ja "
                    + "ilmanvaihto sekä ilman lämpötilan mittauspaikka.");
        }

        // 2. Suuri lähestymislämpö ja suuri imutulistus: kylmäainevajaus tai tukos.
        if (superheatK.Value > maxNormalSh) {
            var lowSubcooling = subcoolingK != null && subcoolingK.Value < 2.0;
            return new Diagnosis(
                lowSubcooling ? "undercharge" : "blocked",
                lowSubcooling
                    ? "Höyrystin käy vajaena (viittaa kylmäainevajaukseen)"
                    : "Höyrystin käy vajaena (viittaa paisuntaventtiilin tai kuivaimen tukokseen)",
                "Ilman ja höyrystymislämpötilan ero on suuri (" + shownApproach + " K) "
                    + "ja imutulistus on korkea (" + shownSh + " K). Höyrystimen pinta-ala ei ole kokonaan "
                    + "käytössä liian pienen kylmäainesyötön vuoksi." + frostNote + freezerNote,
                "Viitearvot: imutulistus 4–12 K ja alijäähdytys 3–7 K. Pieni alijäähdytys "
                    + "yhdessä suuren imutulistuksen kanssa on kylmäainevajauden kuva; normaali "
                    + "alijäähdytys yhdessä suuren imutulistuksen kanssa viittaa paisuntaventtiilin "
                    + "tai kuivaimen tukokseen.",
                lowSubcooling
                    ? "Korjaus: toiminnallinen vika – tee vuotoselvittely ennen täyttöä. Täyttö ja "
                      + "tyhjennys vain valmistajan ohjeen mukaan: täyttöpaino, täyttömenetelmä ja "
                      + "kylmäaineen määrä ovat laitekohtaisia."
                    : "Korjaus: toiminnallinen vika – tarkista paisuntaventtiili, kuivain ja suodatin "
                      + "sekä kylmäaineen määrä.");
        }

        // 3. Suuri lähestymislämpö ja normaali imutulistus: mitoitusvirhe.
        return new Diagnosis(
            "undersized",
            "Höyrystin on alimitoitettu suhteessa kompressoriin",
            "Ilman ja höyrystymislämpötilan ero on poikkeuksellisen suuri (" + shownApproach + " K), "
                + "vaikka imutulistus (" + shownSh + " K) pysyy normaalilla säätöalueella. "
                + "Paisuntaventtiili syöttää kylmäainetta oikein, mutta höyrystimen lämmönsiirtopinta-ala "
                + "on liian pieni kompressorin pumppaustehoon nähden, mikä pakottaa imupaineen liian alas."
                + frostNote,
            "Viitearvot: ilmahöyrystimen lähestymislämpö on normaalisti 6–10 K. "
                + "Yli 12 K tarkoittaa, ettei höyrystin jaksa jäähdyttää ilmaa kompressorin "
                + "pumppaustehon vaatimalla tasolla.",
            "Korjaus: mitoitusvirhe – tarkista höyrystimen valinta ja pinta-ala suhteessa "
                + "kompressorin kapasiteettiin. Vika ei korjaudu säätöllä, vaan vaatii oikean "
                + "kokoisen höyrystimen tai pienemmän kompressorin.");
    }

    /// <summary>
    /// Pyöristetty lämpötilaero, jota käytetään suhteiden laskennassa.
    /// </summary>
    private static double RoundedDelta(double magnitude) {
        var value = Math.Abs(magnitude);
        return value < 1 ? Math.Floor(value * 100.0 + 0.5) / 100.0 : Math.Floor(value * 10.0 + 0.5) / 10.0;
    }

    /// <summary>
    /// Muotoilee lämpötilaeron suomalaisella desimaalipilkulla.
    /// </summary>
    private static string DeltaText(double magnitude) =>
        magnitude < 1
            ? magnitude.ToString("0.00", CultureInfo.GetCultureInfo("fi-FI"))
            : magnitude.ToString("0.0", CultureInfo.GetCultureInfo("fi-FI"));
}
