using System.Globalization;

namespace R1.Core;

/// <summary>Virtaaman lähde: mitattu vai käsinsyötetty.</summary>
public enum FlowSource { None=0, Measured=1, Manual=2 }

/// <summary>Sähkötehon lähde.</summary>
public enum ElectricalSource { None=0, Measured=1, FromCurrent=2, Manual=3 }

/// <summary>
/// Puolen liuospuolen mittaus: väliaine, virtaama, lämpötilaero ja teho.
///
/// Lämpöteho lasketaan liuospuolelta (Q = m·cp·ΔT), ei kylmäainepuolelta.
/// </summary>
public sealed record SideSample(
    string Side,
    string Medium,
    MediumProperties Props,
    double? Flow,
    FlowSource FlowSource,
    double? DeltaK,
    bool CpKnown,
    double? PowerKw=null) {
    /// <summary>Onko puolen lämpöteho laskettavissa (lämpötilaero ylittää kohinarajan).</summary>
    public bool Measurable=>DeltaK is {} d&&Math.Abs(d)>=CopCalculation.MinDeltaK;
    /// <summary>Onko virtaama käsinsyötetty (teho on silloin arvio).</summary>
    public bool FlowManual=>FlowSource==FlowSource.Manual;
}

/// <summary>COP-laskennan lähtöarvot.</summary>
public sealed record CopInputs(
    SideSample? Evap,
    SideSample? Cond,
    double? ElectricalW,
    ElectricalSource ElectricalSource,
    double MeterFactor=1.0,
    bool ElectricalPhaseEstimate=false);

/// <summary>COP-laskennan tulos, sen perusteet ja havainnot.</summary>
public sealed record CopResult(
    double? EvapKw,
    double? CondKw,
    double? UsefulKw,
    double? Cop,
    string Mode,
    /// <summary>Mitattujen lämpötehojen erotus (kW).</summary>
    double? DifferenceKw,
    /// <summary>Odotettu erotus: mitattu sähköteho (kW).</summary>
    double? ExpectedKw,
    /// <summary>Virhe: erotuksen ja sähkötehon erotus (kW).</summary>
    double? ErrorKw,
    /// <summary>Sallittu virhe (kW).</summary>
    double? ToleranceKw,
    bool Balanced,
    /// <summary>Yhden puolen tarkistuksen mitattu lämpöteho (kW).</summary>
    double? SingleMeasuredKw,
    /// <summary>Yhden puolen tarkistuksen sallittu virhe (kW).</summary>
    double? SingleToleranceKw,
    /// <summary>Täsmääkö yhden puolen energiatasapaino.</summary>
    bool SingleBalanced,
    bool IsEstimate,
    string? BlockReason,
    IReadOnlyList<Assessment> Observations);

/// <summary>
/// COP- ja lämpöteholaskenta liuospuolesta.
///
/// Sama logiikka kuin verkkosovelluksessa ja sopimuksessa
/// "R1 COP- ja teholaskennan sopimus":
///
///  1. Lämpöteho lasketaan vain, jos lämpötilaero ylittää 0,5 K.
///  2. Hyödyllinen teho valitaan toimintatilan mukaan.
///  3. Energiatasapaino: lämpöpumpussa lauhduttimenpuolen teho on aina
///     höyrystinpuolen tehoa sähkötehon verran suurempi, joten tehoja ei
///     verrata toisiinsa vaan verrataan niiden erotusta mitattuun sähkötehoon.
///  4. Peruste (mitattu vai arvio) kerrotaan näkyviin.
///  5. Sähkömittarin kerroin on huomioitu laskennan sähkötehossa: laskennassa
///     käytetään kertoimella skaalattua arvoa, joten skaalattu sähköteho tekee
///     COP:sta arvion. Käsinsyötettyä tehoa ei skaalata, koska se on jo
///     käyttäjän antama oikea luku.
///  7. COP lasketaan liuospuolesta: hyödyllinen teho (kW) × 1000 / sähköteho (W).
/// </summary>
/// <summary>
/// R1:n "imupuoli" (evap) ja "lauhdutuspuoli" (cond) ovat kaksi mittauspaikkaa,
/// eivät automaattisesti höyrystin ja lauhdutin. Käyttäjä sitoo roolit
/// (EvapAirInTemperature / CondAirInTemperature, EvapInTemperature /
/// CondInTemperature) mittauspaikkoihin ja laite määrää, mitkä puolet ovat
/// käytössä:
///
///  - ILP (air_to_air_hp): molemmat puolet ilmaa. Jäähdytyksessä sisäyksikkö
///    on höyrystin ja ulkoyksikkö lauhdutin. Lämmityksessä 4-tieventtiili
///    kääntää kylmäaineen suunnan: sisäyksikkö on lauhdutin ja ulkoyksikkö
///    höyrystin. Siksi lämmitystilassa lämpöteho mitataan lauhduttimen puolelta
///    (PC:n Lämmitystoiminto-valinta, joka on vain ILP:llä).
///  - VILP (water_to_air_hp): oletus höyrystin vedestä, lauhdutin ilmaan.
///    Sama laite voidaan mitata myös niin, että lämpö siirtyy ilmasta veteen.
///  - MLP (ground_source_hp): höyrystin keruuliuoksessa, lauhdutin
///    lämmitysvedessä. Keruupiiri on lämmön lähde, lämmitysvesi lämmön saaja.
///  - PILP (exhaust_air_hp): höyrystin poistoilmaan, lauhdutin lämmitysveteen.
///  - Kylmiö, pakastin, VJK ja VIK: höyrystin palvelee jäähdytettävää.
///
/// Toimintatila päätellään lämpötilaeroista (sääntö 2), ei valikosta, joten
/// HeatingMode ei vaikuta COP-arvoon. Energiatasapainon tarkistus ei riipu
/// siitä, kumpi puoli on kummassakin tilassa höyrystin.
/// </summary>
public static class CopCalculation {
    /// <summary>Lämpötehon kohinaraja (K). Sama kuin verkkosovelluksessa.</summary>
    public const double MinDeltaK=0.5;
    /// <summary>Pienin sähköteho, jonka ylittäessä COP lasketaan (W).</summary>
    public const double MinElectricalW=50;
    /// <summary>Tätä pienempi COP on epäuskottava, mutta se näytetään silti.</summary>
    public const double ImplausibleCopBelow=0.8;
    /// <summary>Tätä suurempi COP on epäuskottava, mutta se näytetään silti.</summary>
    public const double ImplausibleCopAbove=12;
    /// <summary>Huomautus, kun luku ei vastaa sähkötehoa.</summary>
    public const string ImplausibleCopText="virtaama tai lämpötilaero todennäköisesti väärä";
    /// <summary>Virtaaman osuus toleranssissa (%).</summary>
    public const double ToleranceFlowPct=2;
    /// <summary>Suurin sallittu poikkeama (%).</summary>
    public const double ToleranceMaxPct=60;
    /// <summary>Mitattu sähkötehon epävarmuus energiatasapainossa (%).</summary>
    public const double ElectricalToleranceMeasuredPct=5;
    /// <summary>Arvioidun sähkötehon epävarmuus energiatasapainossa (%).</summary>
    public const double ElectricalToleranceEstimatedPct=15;

    private static readonly CultureInfo Fi=CultureInfo.GetCultureInfo("fi-FI");
    private static string F1(double value)=>value.ToString("0.0",Fi);
    private static string F2(double value)=>value.ToString("0.00",Fi);

    /// <summary>
    /// Energiatasapainon sallittu poikkeama (%).
    ///
    /// Sallinta koostuu virtaaman, väliaineen lämmökapasiteetin ja
    /// lämpötilaeron epävarmuudesta. Sama kaava kuin verkkosovelluksessa
    /// (r1EnergyBalanceTolerance).
    /// </summary>
    /// <param name="medium">puolen väliaine</param>
    /// <param name="cpKnown">onko pitoisuus tai lämmökapasiteetti tiedossa</param>
    /// <param name="deltaK">puolen lämpötilaero (K)</param>
    public static double Tolerance(string? medium,bool cpKnown,double? deltaK) {
        var cp=cpKnown?3.0:(medium=="water"?1.0:10.0);
        var delta=deltaK is {} d&&Math.Abs(d)>0.1?Math.Min(30.0,0.3/Math.Abs(d)*100):10.0;
        return Math.Min(ToleranceMaxPct,ToleranceFlowPct+cp+delta);
    }

    /// <summary>
    /// Energiatasapainon sallinta kW-muodossa.
    ///
    /// Vertailtava suure on kahden lämpötehon erotus, joten sallinta lasketaan
    /// suoraan kW-muodossa eikä prosenttina: kahden suuren luvun erotuksen
    /// epävarmuus ei ole sama asia kuin kummankaan luvun suhteellinen virhe.
    ///
    /// Kummakin liuospuolen suhteellinen mittausepävarmuus muunnetaan tehon
    /// kautta (Q × osuus) ja sähkötehon epävarmuus lisätään samalla tavalla.
    /// Epävarmuudet lasketaan yhteen eikä neliöjuurella, koska virheet voivat
    /// kertyä samaan suuntaan.
    ///
    /// Mitattu sähköteho on tarkka (mittari ja kerroin tiedossa), arvioitu
    /// sähköteho sisältää oletuksia jänniteestä ja tehokerrosta.
    /// </summary>
    /// <param name="evapKw">höyrystinpuolen lämpöteho (kW)</param>
    /// <param name="condKw">lauhdutuspuolen lämpöteho (kW)</param>
    /// <param name="electricalKw">mitattu sähköteho (kW)</param>
    /// <param name="evapTolerancePct">höyrystinpuolen suhteellinen epävarmuus (%)</param>
    /// <param name="condTolerancePct">lauhdutuspuolen suhteellinen epävarmuus (%)</param>
    /// <param name="electricalEstimated">onko sähköteho arvioitu</param>
    public static double ToleranceKw(
        double evapKw,
        double condKw,
        double electricalKw,
        double evapTolerancePct,
        double condTolerancePct,
        bool electricalEstimated) {
        var electricalPct=electricalEstimated?ElectricalToleranceEstimatedPct:ElectricalToleranceMeasuredPct;
        return evapKw*evapTolerancePct/100.0
            +condKw*condTolerancePct/100.0
            +electricalKw*electricalPct/100.0;
    }

    /// <summary>
    /// Laskee COP:n liuospuolesta ja kertoo laskelman perusteet.
    /// </summary>
    public static CopResult Evaluate(CopInputs input) {
        var observations=new List<Assessment>();
        var evapKw=SidePower(input.Evap,observations);
        var condKw=SidePower(input.Cond,observations);
        var evapDelta=input.Evap?.DeltaK;var condDelta=input.Cond?.DeltaK;
        // Toimintatila päätellään lämpötilaeron suunnasta (sääntö 2), sama
        // kuin verkkosovelluksessa: viilennevä puoli tarkoittaa jäähdytystä ja
        // lämpenevä lämmitystä. Kun vain yksi puoli on mitattu, tila päätellään
        // siltä puolelta. Kun molemmat puolet on mitattu, tilaa ei voi päätellä
        // yksittäiseltä puolelta, jolloin käytetään lauhdutuspuolen tehoa.
        var evapMeasured=evapDelta is {} ed&&Math.Abs(ed)>MinDeltaK;
        var condMeasured=condDelta is {} cd&&Math.Abs(cd)>MinDeltaK;
        var mode=!condMeasured&&evapMeasured?(evapDelta>MinDeltaK?"jäähdytys":"lämmitys")
            :!evapMeasured&&condMeasured?(condDelta<-MinDeltaK?"lämmitys":"jäähdytys")
            :"ei voitu päätellä";
        // Hyödyllinen teho: jäähdytyksessä jäähdytysteho, lämmityksessä
        // lämpöteho. Jos tilaa ei voitu päätellä, käytetään lämmitystehoa vain
        // jos se on laskettu.
        var useful=mode=="jäähdytys"?evapKw:condKw;
        // Puolten energiatasapaino: lämpöpumpussa lauhduttimenpuolen teho on
        // aina höyrystinpuolen tehoa sähkötehon verran suurempi, joten tehoja
        // ei verrata toisiinsa vaan verrataan niiden erotusta mitattuun
        // sähkötehoon. Tarkistus toimii kaikilla laitetyypeillä ja
        // toimintatiloilla, eikä se vaadi tietää kumpi puoli on höyrystin.
        double? difference=null;double? expected=null;double? error=null;double? tolerance=null;
        var balanced=true;string? block=null;
        if(evapKw is {} a&&condKw is {} b&&input.ElectricalW is {} measuredWatts&&measuredWatts>MinElectricalW&&a>0&&b>0) {
            difference=Math.Abs(Math.Abs(a)-Math.Abs(b));
            expected=measuredWatts/1000.0;
            error=Math.Abs(difference.Value-expected.Value);
            var balanceElectricalEstimated=input.ElectricalSource==ElectricalSource.FromCurrent||input.ElectricalPhaseEstimate;
            tolerance=ToleranceKw(
                Math.Abs(a),
                Math.Abs(b),
                expected.Value,
                Tolerance(input.Evap?.Medium,input.Evap?.CpKnown??false,evapDelta),
                Tolerance(input.Cond?.Medium,input.Cond?.CpKnown??false,condDelta),
                balanceElectricalEstimated);
            balanced=error.Value<=tolerance.Value;
        }
        var factor=input.MeterFactor>0&&double.IsFinite(input.MeterFactor)?input.MeterFactor:1.0;
        var electrical=input.ElectricalW;
        double? cop=null;
        if(electrical is {} watts&&watts>MinElectricalW&&useful is {} u) cop=u*1000/watts;
        // Yhden puolen energiatasapaino: kun vain kuuma puoli on mitattavissa,
        // sen tehon on oltava vähintään sähköteho (Q_kuuma = Q_kylmä + W).
        // Muuten mitattu lämpöteho on väärä eikä COP:ta lasketa.
        double? singleMeasured=null;double? singleTolerance=null;var singleBalanced=true;
        var evapOk=evapKw is {} ev&&ev>0;
        var condOk=condKw is {} cv&&cv>0;
        if(input.ElectricalW is {} singleWatts&&singleWatts>MinElectricalW&&(evapOk||condOk)&&!(evapOk&&condOk)) {
            var side=condOk?"cond":"evap";
            var measured=condOk?condKw!.Value:evapKw!.Value;
            var delta=side=="cond"?condDelta:evapDelta;
            // Kuuma puoli: väliaine lämpiää puolella. Lämpötilaero on muodossa
            // (sisään tulo − ulos tulo), joten kuuma puoli on negatiivinen.
            if(delta is {} dk&&dk<0) {
                var electricalKw=singleWatts/1000.0;
                var sideTolerance=side=="cond"
                    ?Tolerance(input.Cond?.Medium,input.Cond?.CpKnown??false,condDelta)
                    :Tolerance(input.Evap?.Medium,input.Evap?.CpKnown??false,evapDelta);
                var singleEstimated=input.ElectricalSource==ElectricalSource.FromCurrent||input.ElectricalPhaseEstimate;
                singleMeasured=measured;
                singleTolerance=ToleranceKw(
                    side=="cond"?0:measured,
                    side=="cond"?measured:0,
                    electricalKw,
                    side=="cond"?0:sideTolerance,
                    side=="cond"?sideTolerance:0,
                    singleEstimated);
                var missing=electricalKw-measured;
                singleBalanced=missing<=singleTolerance.Value;
                var sideName=side=="cond"?"lauhdutuspuolen":"imupuolen";
                if(!singleBalanced) {
                    observations.Add(new(AssessmentLevel.Warning,"Lämmön tuotanto ei vastaa sähkötehoa",
                        "Energiatasapaino ei täsmää: vain "+sideName+" lämpöteho "+F2(measured)+" kW on mitattavissa, mutta sähköteho on "
                        +F2(electricalKw)+" kW. Kuuma puoli ei voi tuottaa vähemmän lämpöä kuin kuluttaa sähköä (Q = W + Q_kylmä), joten ero "
                        +F2(Math.Max(0,missing))+" kW on sallintaa "+F2(singleTolerance.Value)+" kW suurempi. "+ImplausibleCopText
                        +ActionSingle,
                        "measurement","Viitearvot: kuuman puolen lämpöteho saa olla vähintään sähkötehon suuruinen (sallintana puolen ja sähkötehon mittausepävarmuus)."));
                } else {
                    observations.Add(new(AssessmentLevel.Note,"Lämmön tuotanto vastaa sähkötehoa",
                        "Energiatasapaino täsmää: mitattu "+sideName+" lämpöteho "+F2(measured)+" kW on vähintään sähkötehon "
                        +F2(electricalKw)+" kW suuruinen, kuten energiatasapaino vaatii (sallinta "+F2(singleTolerance.Value)+" kW). Toisen puolen lämpötehoa ei ollut mitattavissa, joten tehojen erotusta ei voitu verrata sähkötehoon."));
                }
            }
        }
        var usefulSide=mode=="jäähdytys"?input.Evap:input.Cond;
        var otherSide=mode=="jäähdytys"?input.Cond:input.Evap;
        // Peruste: virtaaman ja sähkötehon lähde. Arvioitu COP merkitään näkyviin.
        // Käsinsyötetty virtaama tekee sekä tehosta että tasapainon vertailusta
        // arvion, olipa se hyödyllisen tehon puolella tai toisella puolella.
        var flowManual=(usefulSide?.FlowManual??false)||(otherSide?.FlowManual??false);
        var electricalManual=input.ElectricalSource==ElectricalSource.Manual;
        var electricalEstimated=input.ElectricalSource==ElectricalSource.FromCurrent||input.ElectricalPhaseEstimate;
        var scaled=Math.Abs(factor-1.0)>1e-9;
        var isEstimate=flowManual||electricalManual||electricalEstimated||scaled;
        if(factor!=1.0) observations.Add(new(AssessmentLevel.Note,"Sähköteho on skaalattu kertoimella "+F2(factor),
            "Mitatut sähköt on kerrottu kertoimella "+F2(factor)+" ennen laskentaa. Sähköteho on arvio: "+F2((electrical??0)/1000)+" kW."));
        if(difference is {} dev&&expected is {} exp&&error is {} err&&tolerance is {} allow) {
            if(!balanced) {
                var text="Energiatasapaino ei täsmää: höyrystinpuoli "+F2(Math.Abs(evapKw??0))+" kW ja lauhduttimen puoli "+F2(Math.Abs(condKw??0))
                    +" kW, sähköteho "+F2(exp)+" kW. Tehojen erotus on "+F2(dev)+" kW, mutta erotuksen pitää olla sähkötehon suuruinen: virhe "
                    +F2(err)+" kW, sallinta "+F2(allow)+" kW.";
                observations.Add(new(AssessmentLevel.Warning,"Puolten energiatasapaino ei täsmää",text+" "+ImplausibleCopText+ActionBalance,
                    "measurement","Viitearvot: virhe saa olla enintään "+F2(allow)+" kW (liuospuolten ja sähkötehon mittausepävarmuus)."));
            } else {
                observations.Add(new(AssessmentLevel.Note,"Puolten energiatasapaino täsmää",
                    "Energiatasapaino täsmää: höyrystinpuoli "+F2(Math.Abs(evapKw??0))+" kW ja lauhduttimen puoli "+F2(Math.Abs(condKw??0))
                    +" kW, sähköteho "+F2(exp)+" kW. Tehojen erotus on "+F2(dev)+" kW eli sähkötehon suuruinen: virhe "+F2(err)+" kW, sallinta "+F2(allow)+" kW."));
            }
        }
        if(cop is {} value&&isEstimate) {
            var flowText=usefulSide is {} side
                ?side.FlowManual
                    ?"virtaama käsinsyötetty ("+F1(side.Flow??0)+(MediumTable.IsAir(side.Medium)?" m³/h":" l/min")+") → teho on arvio"
                    :(otherSide?.FlowManual==true?"toisen puolen virtaama käsinsyötetty → tasapainon vertailu on arvio":"virtaama mitattu")
                :"virtaama mitattu";
            var electricalText=electricalManual?"sähköteho käsinsyötetty"
                :electricalEstimated?(input.ElectricalSource==ElectricalSource.FromCurrent?"sähköteho arvioitu ampeereista":"sähköteho arvioitu vaiheista")
                :scaled?"sähköteho skaalattu kertoimella "+F2(factor)
                :"sähköteho mitattu";
            var sideName=mode=="jäähdytys"?"höyrystinpuoli":"lauhduttimen puoli";
            observations.Add(new(AssessmentLevel.Note,"Laskennan peruste",
                "Peruste: "+flowText+" ("+sideName+"), "+electricalText+". COP ("+F2(value)+") on arvio."));
        }
        // Epäuskottava COP näytetään silti. Koneen seisonta (alle 0,5 K tai
        // alle 50 W) jättää cop-arvon tyhjäksi, eikä tätä huomautusta tule.
        if(cop is {} shown&&(shown<ImplausibleCopBelow||shown>ImplausibleCopAbove)
            &&!observations.Any(a=>(a.Explanation??"").Contains(ImplausibleCopText,StringComparison.Ordinal)))
            observations.Add(new(AssessmentLevel.Warning,"COP on epäuskottava",
                "Vesipuolen teho "+F2(useful??0)+" kW ja sähköteho "+F2((electrical??0)/1000)+" kW antavat COP:n "+F2(shown)+". "+ImplausibleCopText));
        return new(evapKw,condKw,useful,cop,mode,difference,expected,error,tolerance,balanced,singleMeasured,singleTolerance,singleBalanced,isEstimate,block,observations);
    }

    /// <summary>
    /// Puolen lämpöteho (kW). Alle 0,5 K lämpötilaero on kohinaa: tehoa ei
    /// lasketa, vaikka se olisi laskettavissa.
    /// </summary>
    private static double? SidePower(SideSample? side,List<Assessment> observations) {
        if(side==null) return null;
        if(side.DeltaK is not {} delta) return null;
        if(Math.Abs(delta)<MinDeltaK) {
            observations.Add(new(AssessmentLevel.Limitation,"Lämpötehoa ei voitu laskea",
                "Lämpötehoa ei voitu laskea: lämpötilaero alle 0,5 K (kone ei käy tai mittaus on kohinaa)."));
            return null;
        }
        if(side.PowerKw is {} power) return Math.Abs(power);
        if(side.Flow is not {} flow||flow<=0) return null;
        var mass=MediumTable.IsAir(side.Medium)
            ?side.Props.Density*(flow/3600.0)
            :(flow/60.0)*(side.Props.Density/1000.0);
        if(mass<=0) return null;
        return mass*side.Props.Cp*Math.Abs(delta);
    }

    /// <summary>Korjausehdotus, kun energiatasapaino ei täsmää.</summary>
    private const string ActionBalance=
        " Korjaus: tarkista liuospuolten virtaamat (putkisto, sulkuventtiilit, pumppu), "
        +"liuoksen pitoisuus ja lämmökapasiteetti sekä lämpötila-antureiden sijainti. "
        +"Tehojen erotus ei vastaa sähkötehoa, joten lasketuista tehoista ainakin "
        +"toinen on väärin.";

    /// <summary>Korjausehdotus, kun vain kuuma puoli on mitattavissa eikä se vastaa sähkötehoa.</summary>
    private const string ActionSingle=
        " Korjaus: tarkista lämpötila-antureiden sijainti ja liuospuolen virtaama. "
        +"Mitattu lämpöteho on pienempi kuin sähköteho, mikä ei ole mahdollista, "
        +"joten mittaus on väärä.";
}
