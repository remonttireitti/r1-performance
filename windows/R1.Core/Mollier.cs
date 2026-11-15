using System.Globalization;
namespace R1.Core;
/// <summary>
/// Ilman psykrometria: yhteinen laskenta ilmapuolen tehoihin ja Mollier-kaavioon.
///
/// Peruste: ASHRAE RP-1485 / Magnus-yhtälö kylläisen vesi höyryn paineelle.
/// Veden jääpisteen alapuolella käytetään jäälle omaa eksponenttia, koska
/// kylmähuoneiden ja pakkahuoneiden höyrystimellä mitataan alle 0 °C ilmaa.
///
/// Ilmanpaine on oletuksena 101,325 kPa (merenpinnan paine).
///
/// Laskenta on portattu verkkosovelluksesta (bc-smartapp: r1Psychrometrics.ts
/// ja r1Mollier.ts), joten molemmat alustat antavat samat luvut ja niillä on
/// omat testit.
/// </summary>
public static class Psychrometrics {
    /// <summary>Ilmanpaine (kPa). Merenpinnan paine.</summary>
    public const double AtmosphericPressureKpa=101.325;
    /// <summary>Kuivan ilman lämpökapasiteetti (kJ/(kg·K)).</summary>
    public const double CpDryAir=1.006;
    /// <summary>Veden höyrystymislämpö (kJ/kg) 0 °C lämpötilassa.</summary>
    public const double HVaporisation0=2501;
    /// <summary>Vesi höyryn lämpökapasiteetti (kJ/(kg·K)).</summary>
    public const double CpVapour=1.86;
    /// <summary>Suhteellisen kosteuden ja kylläisen paineen suhdeluku (0,622).</summary>
    public const double HumidityRatioFactor=0.622;
    /// <summary>
    /// Kylläisen vesi höyryn paine (kPa).
    ///
    /// Yllä veden jääpistettä käytetään veden eksponenttia ja alla jään
    /// eksponenttia, koska kylmähuoneissa mitataan alle 0 °C ilmaa.
    /// </summary>
    public static double SaturationPressureKpa(double tempC)=>double.IsFinite(tempC)?(tempC>=0?0.61094*Math.Exp(17.625*tempC/(tempC+243.04)):0.61115*Math.Exp(22.452*tempC/(272.55+tempC))):double.NaN;
    /// <summary>
    /// Ilman kosteusluku (kg vettä / kg kuivaa ilmaa).
    ///
    /// Suhteellinen kosteus rajataan välille 0–100 %, joten virheellinen
    /// anturin lukema ei anna kosteuslukua, joka on fyysisesti mahdoton.
    /// </summary>
    public static double? HumidityRatio(double tempC,double relativeHumidityPct,double pressureKpa=AtmosphericPressureKpa) {
        if(!double.IsFinite(tempC)||!double.IsFinite(relativeHumidityPct)||!double.IsFinite(pressureKpa))return null;
        var saturation=SaturationPressureKpa(tempC);if(!double.IsFinite(saturation)||saturation<=0)return null;
        var vapour=Math.Min(100,Math.Max(0,relativeHumidityPct))/100*saturation;
        var denominator=pressureKpa-vapour;if(denominator<=0)return null;
        return HumidityRatioFactor*vapour/denominator;
    }
    /// <summary>
    /// Ilman kastepiste (°C) kosteusluvusta.
    ///
    /// Kastepiste on lämpötila, jossa ilma olisi kyllistä kylmäksi höyrystymis-
    /// lämpötilan kohdalla eli suhteellinen kosteus olisi 100 %.
    /// </summary>
    public static double? DewPoint(double humidityRatio,double pressureKpa=AtmosphericPressureKpa) {
        if(!double.IsFinite(humidityRatio)||humidityRatio<=0||!double.IsFinite(pressureKpa))return null;
        var vapour=pressureKpa*humidityRatio/(HumidityRatioFactor+humidityRatio);
        if(!double.IsFinite(vapour)||vapour<=0)return null;
        // Yllä veden jääpistettä käytetään veden eksponenttia, alla jään eksponenttia.
        var above=Math.Log(vapour/0.61094);
        var tAbove=above*243.04/(17.625-above);
        if(double.IsFinite(tAbove)&&tAbove>=0)return tAbove;
        var below=Math.Log(vapour/0.61115);
        var tBelow=below*272.55/(22.452-below);
        return double.IsFinite(tBelow)?tBelow:null;
    }
    /// <summary>Ilman entalpia (kJ/kg kuivaa ilmaa).</summary>
    public static double? AirEnthalpy(double tempC,double humidityRatio) {
        if(!double.IsFinite(tempC)||!double.IsFinite(humidityRatio))return null;
        return CpDryAir*tempC+humidityRatio*(HVaporisation0+CpVapour*tempC);
    }
    /// <summary>Ilman ominaistilavuus (m³/kg kuivaa ilmaa).</summary>
    public static double? AirSpecificVolume(double tempC,double humidityRatio,double pressureKpa=AtmosphericPressureKpa) {
        if(!double.IsFinite(tempC)||!double.IsFinite(humidityRatio)||!double.IsFinite(pressureKpa))return null;
        return 0.287042*(tempC+273.15)*(1+1.607858*humidityRatio)/pressureKpa;
    }
    /// <summary>Ilman massavirta (kg kuivaa ilmaa / s) tilavirtauksesta.</summary>
    public static double? AirMassFlow(double airflowM3h,double tempC,double humidityRatio,double pressureKpa=AtmosphericPressureKpa) {
        if(!double.IsFinite(airflowM3h)||airflowM3h<=0)return null;
        var volume=AirSpecificVolume(tempC,humidityRatio,pressureKpa);
        if(volume==null||volume<=0)return null;
        return airflowM3h/3600/volume;
    }
    /// <summary>
    /// Veden höyrystymislämpö (kJ/kg) lämpötilassa.
    ///
    /// ASHRAE:n lähestymisessä h_fg(T) = 2501 − 2,326·T. Arvio riittää, koska
    /// kondenssiveden määrä lasketaan massavirtauksesta eikä tarkasta
    /// höyrystymislämmöstä.
    /// </summary>
    public static double LatentHeatOfVaporisation(double tempC)=>double.IsFinite(tempC)?HVaporisation0-2.326*tempC:HVaporisation0;
    /// <summary>Ilman kosteusluku grammoina kuivaa ilmaa kohti (g/kg).</summary>
    public static double HumidityRatioGkg(double humidityRatio)=>humidityRatio*1000;
}
/// <summary>Ilmapuoli: höyrystin (jäähdytys) tai lauhdutin (lämmitys).</summary>
public enum MollierSide { Evap, Cond }
/// <summary>Ilman kulkusuunta lämmönsiirtimen läpi.</summary>
public enum MollierDirection { Cooling, Heating }
/// <summary>Kaavion syötteet.</summary>
public sealed class MollierInput {
    /// <summary>Ilmapuoli.</summary>
    public MollierSide Side {get;init;}
    /// <summary>Tuloilman lämpötila (°C).</summary>
    public double? InTempC {get;init;}
    /// <summary>Puhallusilman lämpötila (°C).</summary>
    public double? OutTempC {get;init;}
    /// <summary>Tuloilman suhteellinen kosteus (%).</summary>
    public double? InRhPct {get;init;}
    /// <summary>Puhallusilman suhteellinen kosteus (%).</summary>
    public double? OutRhPct {get;init;}
    /// <summary>Ilman tilavirtaus (m³/h).</summary>
    public double? AirflowM3h {get;init;}
    /// <summary>Ilmanpaine (kPa).</summary>
    public double PressureKpa {get;init;}=Psychrometrics.AtmosphericPressureKpa;
}
/// <summary>Kaavion piste: tuloilma (1) tai puhallusilma (2).</summary>
public sealed record MollierPoint(string Key,string Label,double EnthalpyKJkg,double HumidityRatioGkg,double TempC,double RhPct,double? DewPointC);
/// <summary>Piirtoviiva: x = kosteusluku (g/kg), y = entalpia (kJ/kg).</summary>
public sealed record MollierCurvePoint(double X,double Y);
/// <summary>Suhteellisen kosteuden käyrä.</summary>
public sealed record MollierRhCurve(double RhPct,IReadOnlyList<MollierCurvePoint> Points);
/// <summary>Mollier-kaavion laskennan tulos.</summary>
public sealed class MollierResult {
    /// <summary>Onko kaavio piirrettävissä.</summary>
    public bool Available {get;init;}
    /// <summary>Syy, jos kaaviota ei voi piirtää.</summary>
    public string? Reason {get;init;}
    /// <summary>Ilmapuoli.</summary>
    public MollierSide Side {get;init;}
    /// <summary>Ilman kulkusuunta.</summary>
    public MollierDirection Direction {get;init;}
    /// <summary>Kaavion otsikko.</summary>
    public string Title {get;init;}="";
    /// <summary>Pisteet 1 ja 2.</summary>
    public IReadOnlyList<MollierPoint> Points {get;init;}=Array.Empty<MollierPoint>();
    /// <summary>Kylläinen käyrä (100 % suhteellinen kosteus).</summary>
    public IReadOnlyList<MollierCurvePoint> Saturation {get;init;}=Array.Empty<MollierCurvePoint>();
    /// <summary>Suhteellisen kosteuden käyrät.</summary>
    public IReadOnlyList<MollierRhCurve> RhCurves {get;init;}=Array.Empty<MollierRhCurve>();
    /// <summary>Ilman massavirta (kg kuivaa ilmaa / s).</summary>
    public double? MassFlowKgS {get;init;}
    /// <summary>Kokonaisteho (kW). Positiivinen molemmilla suunnilla.</summary>
    public double? TotalKw {get;init;}
    /// <summary>Tuntuva teho (kW).</summary>
    public double? SensibleKw {get;init;}
    /// <summary>Piilevä eli kuivatusteho (kW).</summary>
    public double? LatentKw {get;init;}
    /// <summary>Kondenssiveden määrä (l/h).</summary>
    public double? CondensateLh {get;init;}
    /// <summary>Tuntuva lämpötehosuhde (0…1).</summary>
    public double? SensibleHeatFactor {get;init;}
    /// <summary>Sanallinen tila-arvio.</summary>
    public string? Verdict {get;init;}
    /// <summary>Varoitukset laskennasta.</summary>
    public IReadOnlyList<string> Notes {get;init;}=Array.Empty<string>();
}
/// <summary>
/// Mollier-kaavio (h, x -diagrammi) kostealle ilmalle.
///
/// Log p, h -kaavio kuvaa kylmäainepiiriä. Mollier-kaavio kuvaa lämmönsiirtimen
/// läpi virtaavan ilman tilamuutosta: vaakakselilla on ilman kosteusluku
/// (g/kg kuivaa ilmaa) ja pystyakselilla entalpia (kJ/kg kuivaa ilmaa).
///
/// Höyrystin (jäähdytys) jäähdyttää ilmaa ja tiivistää siitä kosteutta.
/// Lauhdutin (lämmitys) lämmittää ilmaa, eikä tiivistä siitä kosteutta.
///
/// Kaavion antamat suureet:
///   - kokonaisjäähdytysteho  Q_tot  = ṁ·(h1 − h2)
///   - tuntuva teho           Q_sens = Q_tot − Q_lat
///   - piilevä teho           Q_lat  = ṁ·Δw·h_fg
///   - kondenssivesi           ṁ_w·3600 (l/h)
///   - tuntuva lämpötehosuhde  SHF    = Q_sens / Q_tot
///
/// Pelkkä lämpötilaero aliarvioi tehoa 20–40 %, koska tiivistynyt kosteus vie
/// lämpöä mukanaan. Siksi kaavio vaatii ilman suhteellisen kosteuden sekä
/// tulo- että puhallusilmasta.
/// </summary>
public static class Mollier {
    /// <summary>Suhteellisen kosteuden käyrät kaavioon.</summary>
    public static readonly double[] RhCurves={20,40,60,80};
    /// <summary>Muotoilee luvun suomalaisella desimaalipilkulla.</summary>
    private static string NumberOf(double value,int digits)=>value.ToString("F"+digits,CultureInfo.GetCultureInfo("fi-FI"));
    /// <summary>
    /// Kertoo, tarvitaanko kyseisen luvun kaavioon.
    /// </summary>
    private static bool Present(double? value)=>value is {} number && double.IsFinite(number);
    /// <summary>
    /// Muodostaa Mollier-kaavion syötteen mittausavainten arvoista.
    ///
    /// Avaimet ovat samat kuin verkkosovelluksessa: evap_air_in_c,
    /// evap_air_out_c, evap_air_humidity_in_pct, evap_air_humidity_out_pct ja
    /// evap_airflow_m3h. Lauhdutuspuolella ne ovat cond_-alkuisia.
    /// </summary>
    public static MollierInput InputFromValues(MollierSide side,IReadOnlyDictionary<string,double?> values) {
        var prefix=side==MollierSide.Evap?"evap":"cond";
        double? Value(string key)=>values.TryGetValue(key,out var value)?value:null;
        return new MollierInput {
            Side=side,
            InTempC=Value(prefix+"_air_in_c"),
            OutTempC=Value(prefix+"_air_out_c"),
            InRhPct=Value(prefix+"_air_humidity_in_pct"),
            OutRhPct=Value(prefix+"_air_humidity_out_pct"),
            AirflowM3h=Value(prefix+"_airflow_m3h"),
        };
    }
    /// <summary>
    /// Kertoo, tarvitseeko ilmapuoli mittausarvoja, jotka ovat olemassa.
    /// </summary>
    public static IReadOnlyList<string> MissingValues(MollierSide side,IReadOnlyDictionary<string,double?> values) {
        var prefix=side==MollierSide.Evap?"evap":"cond";
        double? Value(string key)=>values.TryGetValue(key,out var value)?value:null;
        var checks=new (string Label,bool Ok)[] {
            ("tuloilman lämpötila",Present(Value(prefix+"_air_in_c"))),
            ("puhallusilman lämpötila",Present(Value(prefix+"_air_out_c"))),
            ("tuloilman suhteellinen kosteus",Present(Value(prefix+"_air_humidity_in_pct"))),
            ("puhallusilman suhteellinen kosteus",Present(Value(prefix+"_air_humidity_out_pct"))),
            ("ilman tilavirtaus",Present(Value(prefix+"_airflow_m3h"))&&Value(prefix+"_airflow_m3h")>0),
        };
        return checks.Where(check=>!check.Ok).Select(check=>check.Label).ToArray();
    }
    /// <summary>
    /// Laskee Mollier-kaavion pisteet ja tehot.
    /// </summary>
    public static MollierResult Diagram(MollierInput input) {
        var direction=input.Side==MollierSide.Evap?MollierDirection.Cooling:MollierDirection.Heating;
        var title=input.Side==MollierSide.Evap?"Höyrystin: ilman jäähdytys ja kuivatus":"Lauhdutin: ilman lämmitys";
        var notes=new List<string>();
        MollierResult Empty(string? reason)=>new() {
            Available=false,Reason=reason,Side=input.Side,Direction=direction,Title=title,Notes=notes,
        };
        var missing=new List<string>();
        if(!Present(input.InTempC))missing.Add("tuloilman lämpötila");
        if(!Present(input.OutTempC))missing.Add("puhallusilman lämpötila");
        if(!Present(input.InRhPct))missing.Add("tuloilman suhteellinen kosteus");
        if(!Present(input.OutRhPct))missing.Add("puhallusilman suhteellinen kosteus");
        if(!Present(input.AirflowM3h)||input.AirflowM3h<=0)missing.Add("ilman tilavirtaus");
        if(missing.Count>0)return Empty("Mollier-kaavio tarvitsee "+string.Join(", ",missing)+".");

        var pressure=input.PressureKpa>0?input.PressureKpa:Psychrometrics.AtmosphericPressureKpa;
        var inTemp=input.InTempC!.Value;
        var outTemp=input.OutTempC!.Value;
        var inRh=Math.Min(100,Math.Max(0,input.InRhPct!.Value));
        var outRh=Math.Min(100,Math.Max(0,input.OutRhPct!.Value));
        var airflow=input.AirflowM3h!.Value;

        var w1=Psychrometrics.HumidityRatio(inTemp,inRh,pressure);
        var w2=Psychrometrics.HumidityRatio(outTemp,outRh,pressure);
        if(w1==null||w2==null)return Empty("Ilman kosteuslukua ei voitu laskea annetuista arvoista.");
        var h1=Psychrometrics.AirEnthalpy(inTemp,w1.Value);
        var h2=Psychrometrics.AirEnthalpy(outTemp,w2.Value);
        if(h1==null||h2==null)return Empty("Ilman entalpiaa ei voitu laskea annetuista arvoista.");
        var massFlow=Psychrometrics.AirMassFlow(airflow,inTemp,w1.Value,pressure);
        if(massFlow==null)return Empty("Ilman massavirtaa ei voitu laskea tilavirtauksesta.");

        // Kaavion käyrät piirretään lämpötila-alueella, joka kattaa mitatut pisteet
        // ja niiden ympärillä olevan alueen.
        var tMin=Math.Max(-40,Math.Min(inTemp,outTemp)-20);
        var tMax=Math.Min(70,Math.Max(inTemp,outTemp)+20);
        var step=(tMax-tMin)/24;
        var saturation=new List<MollierCurvePoint>();
        var rhCurves=RhCurves.Select(rhPct=>new MollierRhCurve(rhPct,new List<MollierCurvePoint>())).ToList();
        for(var index=0;index<=24;index++) {
            var temp=tMin+step*index;
            var wSat=Psychrometrics.HumidityRatio(temp,100,pressure);
            var hSat=wSat==null?null:Psychrometrics.AirEnthalpy(temp,wSat.Value);
            if(wSat!=null&&hSat!=null)saturation.Add(new(Psychrometrics.HumidityRatioGkg(wSat.Value),hSat.Value));
            foreach(var curve in rhCurves) {
                var w=Psychrometrics.HumidityRatio(temp,curve.RhPct,pressure);
                var h=w==null?null:Psychrometrics.AirEnthalpy(temp,w.Value);
                if(w!=null&&h!=null)((List<MollierCurvePoint>)curve.Points).Add(new(Psychrometrics.HumidityRatioGkg(w.Value),h.Value));
            }
        }

        var dew1=Psychrometrics.DewPoint(w1.Value,pressure);
        var dew2=Psychrometrics.DewPoint(w2.Value,pressure);
        var points=new List<MollierPoint> {
            new("in","1 Tuloilma",h1.Value,Psychrometrics.HumidityRatioGkg(w1.Value),inTemp,inRh,dew1),
            new("out","2 Puhallusilma",h2.Value,Psychrometrics.HumidityRatioGkg(w2.Value),outTemp,outRh,dew2),
        };

        double totalKw,sensibleKw,latentKw;
        double? condensateLh=0;
        string? verdict=null;

        if(direction==MollierDirection.Cooling) {
            // Höyrystin: ilma jäähtyy ja kuivuu. Entalpiakuorma on jäähdytysteho.
            // Massavirta (kg/s) × entalpia (kJ/kg) = kJ/s = kW.
            totalKw=massFlow.Value*(h1.Value-h2.Value);
            var removedWater=Math.Max(0,w1.Value-w2.Value);
            var latentHeat=Psychrometrics.LatentHeatOfVaporisation((inTemp+outTemp)/2);
            latentKw=massFlow.Value*removedWater*latentHeat;
            sensibleKw=totalKw-latentKw;
            // Kondenssiveden määrä: kg/h → litraa tunnissa (vesi on 1 kg/l).
            condensateLh=massFlow.Value*removedWater*3600;
            if(removedWater<=0)notes.Add("Puhallusilman kosteusluku ei ole pienempi kuin tuloilman, joten kennon pinnalle ei tiivistynyt vettä.");
            if(outRh<95&&removedWater>0)notes.Add("Puhallusilma ei ole kyllistä: kenno ei ehkä ehtinyt jäähdyttää ilmaa loppuun asti.");
        } else {
            // Lauhdutin: ilma lämmenee. Lämmin kenno ei tiivistä kosteutta, joten
            // koko teho on tuntuvaa eikä kondenssivettä synny.
            totalKw=massFlow.Value*(h2.Value-h1.Value);
            sensibleKw=totalKw;
            latentKw=0;
            condensateLh=0;
            var moistureDifference=Math.Abs(w2.Value-w1.Value);
            if(totalKw>0&&moistureDifference>0) {
                // Entalpiavirhe, joka kosteusluvun erosta johtuu: sama suuruus kuin
                // olisi kondenssiutunut vettä.
                var errorKw=massFlow.Value*moistureDifference*Psychrometrics.LatentHeatOfVaporisation((inTemp+outTemp)/2);
                var errorPct=errorKw/totalKw*100;
                if(errorPct>5)notes.Add($"Tuloilman ja puhallusilman kosteusluvut eroavat {NumberOf(moistureDifference*1000,1)} g/kg, vaikka lämmin kenno ei tiivistä kosteutta. Ero on mittausepävarmuus: mitatun lämmitystehon virhe on noin {NumberOf(errorPct,0)} %.");
            }
        }

        var sensibleHeatFactor=totalKw>0?sensibleKw/totalKw:(double?)null;

        if(direction==MollierDirection.Cooling&&totalKw>0&&sensibleHeatFactor!=null) {
            if(sensibleHeatFactor<0.65)verdict="Suuri osa tehosta kuluu kosteuden tiivistämiseen. Tarkista sisäyksikön suodattimet, puhallin ja kennon puhtaus: likainen kenno kuivattaa ilmaa liikaa.";
            else if(sensibleHeatFactor>0.95)verdict="Lähes koko teho on tuntuvaa: kenno ei tiivistä ilmaa lainkaan. Tarkista onko kylmäainetta liikaa tai onko kylmäainevuoto ollut käynnissä.";
            else verdict="Ilman jäähdytys toimii normaalisti: tuntuva ja piilevä teho ovat normaalissa suhteessa.";
        }
        if(direction==MollierDirection.Heating&&totalKw>0)verdict="Lauhdutin lämmittää ilmaa: kaikki teho on tuntuvaa, koska lämmin kenno ei tiivistä ilmaa.";

        return new MollierResult {
            Available=true,Reason=null,Side=input.Side,Direction=direction,Title=title,Points=points,Saturation=saturation,RhCurves=rhCurves,
            MassFlowKgS=massFlow.Value,TotalKw=totalKw,SensibleKw=sensibleKw,LatentKw=latentKw,CondensateLh=condensateLh,
            SensibleHeatFactor=sensibleHeatFactor,Verdict=verdict,Notes=notes,
        };
    }
}
