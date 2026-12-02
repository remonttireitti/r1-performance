namespace R1.Core;

/// <summary>
/// Ulkoilman lämpötilan arvio ulkoyksikön kennon imupuolen lukemasta.
///
/// Kennon anturi on kosketuksessa kennoon imupuolella, joten ulkoilma vaikuttaa
/// siihen voimakkaasti. Lukema EI ole kennon todellinen haihtumis- tai
/// lauhtumislämpötila, vaan tyypillisesti sama tai 0–2 K kylmempi kuin ulkoilma.
/// Siksi lukemaa käytetään vain ulkoilman arvion tukena, merkittynä ARVIO.
///
/// Sääntö (Enn voi hienosäätää vakioita):
/// 1. Sulatuksessa kennon lukemaa ei käytetä, koska kenno voi olla silloin
///    selvästi eri kuin ulkoilma.
/// 2. Kun ulkoilma on mitattu tai käsin syötetty ja se täsmää kennon kanssa
///    (|ulkoilma − (kenno + 1 K)| ≤ 3 K), mitattu tai käsinarvo voittaa.
/// 3. Kun ulkoilma puuttuu tai poikkeaa kennosta enemmän, käytetään
///    kenno + 1 K (0–2 K:n välin keskiarvo), merkittynä ARVIO.
/// </summary>
public static class OutdoorAirEstimate {
    /// <summary>Kennon lukemaan lisättävä siirros (K): 0–2 K:n välin keskiarvo.</summary>
    public const double CoilOffsetK=1.0;
    /// <summary>Suurin sallittu ero ulkoilman ja (kenno + siirros) välillä, jotta arvot täsmäävät (K).</summary>
    public const double AgreeMaxK=3.0;

    /// <summary>Ulkoilman arvon lähde.</summary>
    public enum Source { None=0, Measured=1, Manual=2, EstimatedFromCoil=3 }

    /// <summary>Valittu ulkoilman arvo ja sen lähde.</summary>
    public sealed record Result(double Value,Source Source) {
        /// <summary>Onko arvo kennosta johdettu arvio.</summary>
        public bool Estimated=>Source==Source.EstimatedFromCoil;
        /// <summary>Onko arvo käsin syötetty.</summary>
        public bool Manual=>Source==Source.Manual;
        /// <summary>Onko arvo mitattu.</summary>
        public bool Measured=>Source==Source.Measured;
    }

    /// <summary>Ulkoilman arvio kennon imupuolen lukemasta: kenno + 1 K.</summary>
    public static double? FromCoil(double? coilC) {
        if(coilC is not {} coil||!double.IsFinite(coil))return null;
        return coil+CoilOffsetK;
    }

    /// <summary>
    /// Ulkoilman lämpötila laskentaan ja arviointiin.
    /// </summary>
    /// <param name="outdoorC">Mitattu tai käsin syötetty ulkoilma (pieni bulb, voi olla epätarkka).</param>
    /// <param name="outdoorMeasured">Onko ulkoilma anturin mittaus (ei käsinarvo).</param>
    /// <param name="coilC">Ulkoyksikön kennon imupuolen lukema (T3), ei todellinen haihtumislämpötila.</param>
    /// <param name="defrost">Sulatuksessa kennon lukemaa ei käytetä.</param>
    public static Result? Resolve(double? outdoorC,bool outdoorMeasured,double? coilC,bool defrost) {
        var outdoor=outdoorC is {} air&&double.IsFinite(air)?air:(double?)null;
        var estimate=defrost?null:FromCoil(coilC);
        if(outdoor is {} value) {
            if(estimate is {} est&&Math.Abs(value-est)<=AgreeMaxK)
                return new(value,outdoorMeasured?Source.Measured:Source.Manual);
            if(estimate!=null)return new(estimate.Value,Source.EstimatedFromCoil);
            return new(value,outdoorMeasured?Source.Measured:Source.Manual);
        }
        return estimate is {} e?new(e,Source.EstimatedFromCoil):null;
    }
}
