using System.Text.Json;

namespace R1.Core;

/// <summary>
/// ILP:n sisäyksikön ilmamäärän LASKENTA kylmäainepuolen energiataseesta.
/// Portattu verkkosovelluksesta (bc-smartapp src/lib/r1IlpAirflowEstimate.ts), sama laskenta.
///
///   lämmitys: m = P_el · η / (h_kuumakaasu − h_imu), Q = m · (h_kuumakaasu − h_neste),
///             V = Q / (0,34 W/(m³/h·K) · ΔT_ilma)
///   jäähdytys: Q = m · (h_imu − h_neste), V = Q / (kostean ilman entalpiaero 1000 m³/h:lla)
///
/// Mitattu tai käsin syötetty ilmamäärä voittaa tämän aina. Arvio on merkittävä ARVIOKSI.
/// Oletusilmamäärää (700 m³/h) ei käytetä. Vaihteluväli kattaa η 0,60–0,75.
/// </summary>
public static class IlpAirflowEstimate {
    public const double Eta=0.65;
    public const double EtaLow=0.60;
    public const double EtaHigh=0.75;
    /// <summary>Tätä pienempi ilman lämpötilaero on liian kohinainen (K).</summary>
    public const double MinRiseK=3;
    /// <summary>Lauhtumislämpö on kennon (T3) yläpuolella tämän verran, kun korkeapainetta ei mitata (K).</summary>
    public const double CondAboveCoilK=5;
    /// <summary>Höyrystymislämpö on kennon (T3) alapuolella tämän verran, kun imupainetta ei mitata (K).</summary>
    public const double EvapBelowCoilK=5;
    /// <summary>Kuumakaasun arvion isentrooppinen hyötysuhde (jäähdytys).</summary>
    public const double DischargeEta=0.68;
    /// <summary>Ilman tuntuva lämpö W/(m³/h·K), sama kuin verkossa.</summary>
    public const double SensibleWPerM3hK=0.34;
    public const double DefaultRhPct=50;
    /// <summary>Ilmamäärän tasoitus: viimeisen 3 min mediaani.</summary>
    public static readonly TimeSpan SmoothWindow=TimeSpan.FromMinutes(3);
    private const double Atmos=1.01325;
    private const double TableMinSuperheatK=5;

    /// <summary>Laskennan lähtöarvot, jo kohdistettu tilaan (lämmitys/jäähdytys).</summary>
    public sealed record Input(
        bool Heating,
        string? Refrigerant,
        double? ElectricalW,
        bool Running,
        bool Defrost,
        /// <summary>Imupaine (bar g), mitattu. Lämmityksessä toinen anturi (P2).</summary>
        double? LowBarg,
        /// <summary>Korkeapaine (bar g), mitattu. Lämmityksessä huoltoyhde (P1).</summary>
        double? HighBarg,
        /// <summary>T1: lämmityksessä kuumakaasu, jäähdytyksessä imukaasu.</summary>
        double? ThickPipeC,
        /// <summary>T2: nestelinja (sisäyksikköön tai sieltä).</summary>
        double? ThinPipeC,
        /// <summary>T3: ulkoyksikön kenno.</summary>
        double? OutdoorCoilC,
        double? AirInC,double? AirOutC,
        double? RhInPct=null,double? RhOutPct=null);

    public sealed record Result(
        bool Heating,double Value,double Low,double High,
        double HeatKw,double HeatKwLow,double HeatKwHigh,double MassFlowKgS,
        bool SuctionPressureEstimated,bool HighPressureEstimated,bool HumidityEstimated);

    /// <summary>Tulos tai lyhyt syy, miksi arviota ei voi laskea.</summary>
    public sealed record Outcome(Result? Ok,string? Reason);

    public static Outcome Calculate(Input input)=>input.Heating?HeatingAirflow(input):CoolingAirflow(input);

    private static Outcome Fail(string reason)=>new(null,reason);

    private static (string? Code,string? Reason) Gate(Input input) {
        var code=Refrigerants.Normalize(input.Refrigerant);
        if(code==""||!SaturationTables.Has(code)||!Enthalpy.Has(code))return (null,"kylmäaineen taulukko puuttuu");
        if(input.Defrost)return (null,"sulatus");
        if(!input.Running)return (null,"kone ei käy");
        if(input.ElectricalW is not >0)return (null,"sähköteho puuttuu");
        return (code,null);
    }

    private static Outcome Finish(double electricalW,double h1,double h2,double heatEnthalpy,Func<double,double?> airflowForKw,bool heating,bool suctionEstimated,bool highEstimated,bool humidityEstimated) {
        (double Mass,double Heat,double? Air) For(double eta) {
            var mass=electricalW/1000*eta/(h2-h1);
            var heat=mass*heatEnthalpy;
            return (mass,heat,airflowForKw(heat));
        }
        var b=For(Eta);var lo=For(EtaLow);var hi=For(EtaHigh);
        if(b.Air is not {} air||lo.Air is not {} low||hi.Air is not {} high||!(air>0)||!double.IsFinite(air))return Fail("laskenta ei onnistu");
        return new(new Result(heating,air,low,high,b.Heat,lo.Heat,hi.Heat,b.Mass,suctionEstimated,highEstimated,humidityEstimated),null);
    }

    private static double? VapourEnthalpyAt(string code,double pAbs,double superheat) {
        if(superheat>=TableMinSuperheatK)return Enthalpy.Superheated(code,pAbs,superheat);
        var saturated=Enthalpy.Vapour(code,pAbs);
        var warm=Enthalpy.Superheated(code,pAbs,TableMinSuperheatK);
        if(saturated==null||warm==null)return null;
        return saturated+(warm.Value-saturated.Value)*(Math.Max(0,superheat)/TableMinSuperheatK);
    }

    /// <summary>Paine (bar abs), jolla kylläisen nesteen lämpötila on annettu.</summary>
    public static double? BubblePressureBarAbs(string code,double tempC)=>PressureForSaturation(code,tempC,true);
    /// <summary>Paine (bar abs), jolla kylläisen höyryn lämpötila on annettu.</summary>
    public static double? DewPressureBarAbs(string code,double tempC)=>PressureForSaturation(code,tempC,false);

    private static double? PressureForSaturation(string code,double tempC,bool condensing) {
        // Kyllästyskäyrä kasvaa paineen mukana. Etsitään taulukon ylin paine askeltamalla.
        double lo=0.8,hi=lo;
        if(SaturationTables.Celsius(code,lo,condensing) is not {} tLow||tempC<tLow)return null;
        while(SaturationTables.Celsius(code,hi+0.25,condensing)!=null&&hi<200)hi+=0.25;
        if(SaturationTables.Celsius(code,hi,condensing) is not {} tHigh||tempC>tHigh)return null;
        for(var i=0;i<60;i++) {
            var mid=(lo+hi)/2;
            if(SaturationTables.Celsius(code,mid,condensing) is {} t&&t<tempC)lo=mid;else hi=mid;
        }
        return (lo+hi)/2;
    }

    /// <summary>Imupaineen ARVIO (bar g): höyrystymislämpö on kennon (T3) 5 K alapuolella.</summary>
    public static double? EstimatedSuctionBarg(string? refrigerant,double? coilC,bool defrost) {
        if(defrost||coilC is not {} coil)return null;
        var code=Refrigerants.Normalize(refrigerant);
        if(!SaturationTables.Has(code))return null;
        return DewPressureBarAbs(code,coil-EvapBelowCoilK)-Atmos;
    }

    private static Outcome HeatingAirflow(Input input) {
        var (code,reason)=Gate(input);
        if(code==null)return Fail(reason!);
        if(input.HighBarg is not {} highBarg)return Fail("korkeapaine puuttuu");
        if(input.ThickPipeC is not {} dischargeC)return Fail("kuumakaasu-T (T1) puuttuu");
        if(input.ThinPipeC is not {} liquidC)return Fail("nestelinjan T (T2) puuttuu");
        if(input.AirInC is not {} airIn||input.AirOutC is not {} airOut)return Fail("ilman lämpötila puuttuu");
        var rise=airOut-airIn;
        if(!(rise>=MinRiseK))return Fail("ilman ΔT alle 3 K");
        var highAbs=highBarg+Atmos;
        var lowBarg=input.LowBarg;var suctionEstimated=false;
        if(lowBarg==null) {
            lowBarg=EstimatedSuctionBarg(code,input.OutdoorCoilC,input.Defrost);
            suctionEstimated=true;
        }
        if(lowBarg==null)return Fail("ulkoyksikön kennon T (T3) puuttuu");
        var lowAbs=lowBarg.Value+Atmos;
        if(!(highAbs>lowAbs))return Fail("paineet ristiriitaiset");
        var h1=Enthalpy.Vapour(code,lowAbs);
        var satHighC=SaturationTables.Celsius(code,highAbs,false);
        if(h1==null||satHighC==null)return Fail("paine taulukon ulkopuolella");
        var superheat=dischargeC-satHighC.Value;
        if(!(superheat>0))return Fail("kuumakaasu-T (T1) kylläisen alapuolella");
        var h2=VapourEnthalpyAt(code,highAbs,superheat);
        var bubbleHighC=SaturationTables.Celsius(code,highAbs,true);
        if(h2==null||bubbleHighC==null)return Fail("paine taulukon ulkopuolella");
        var liquidPressure=BubblePressureBarAbs(code,Math.Min(liquidC,bubbleHighC.Value));
        var h3=liquidPressure==null?null:Enthalpy.Liquid(code,liquidPressure.Value);
        if(h3==null||!(h2>h1)||!(h2>h3))return Fail("laskenta ei onnistu");
        return Finish(input.ElectricalW!.Value,h1.Value,h2.Value,h2.Value-h3.Value,kw=>kw*1000/(SensibleWPerM3hK*rise),true,suctionEstimated,false,false);
    }

    private static Outcome CoolingAirflow(Input input) {
        var (code,reason)=Gate(input);
        if(code==null)return Fail(reason!);
        if(input.LowBarg is not {} lowBarg)return Fail("imupaine puuttuu");
        if(input.ThickPipeC is not {} suctionC)return Fail("imukaasu-T (T1) puuttuu");
        if(input.ThinPipeC is not {} liquidC)return Fail("nestelinjan T (T2) puuttuu");
        if(input.AirInC is not {} airIn||input.AirOutC is not {} airOut)return Fail("ilman lämpötila puuttuu");
        if(!(airIn-airOut>=MinRiseK))return Fail("ilman ΔT alle 3 K");
        var lowAbs=lowBarg+Atmos;
        double? highAbs;var highEstimated=false;
        if(input.HighBarg is {} measuredHigh)highAbs=measuredHigh+Atmos;
        else {
            if(input.OutdoorCoilC is not {} coil)return Fail("korkeapaine ja kennon T (T3) puuttuvat");
            highAbs=BubblePressureBarAbs(code,coil+CondAboveCoilK);
            highEstimated=true;
        }
        if(highAbs==null)return Fail("paine taulukon ulkopuolella");
        if(!(highAbs>lowAbs))return Fail("paineet ristiriitaiset");
        var dewLowC=SaturationTables.Celsius(code,lowAbs,false);
        var condBubbleC=SaturationTables.Celsius(code,highAbs.Value,true);
        if(dewLowC==null||condBubbleC==null)return Fail("paine taulukon ulkopuolella");
        var suctionSuperheat=suctionC-dewLowC.Value;
        if(suctionSuperheat<0)return Fail("imukaasu-T (T1) kylläisen alapuolella");
        var h1=VapourEnthalpyAt(code,lowAbs,suctionSuperheat);
        // Kuumakaasua ei mitata jäähdytyksessä (ILP): isentrooppinen arvio η = 0,68.
        var dischargeC=EstimateDischargeC(code,lowBarg,highAbs.Value-Atmos,Math.Max(suctionC,dewLowC.Value+TableMinSuperheatK),condBubbleC.Value);
        if(dischargeC==null||h1==null)return Fail("laskenta ei onnistu");
        var h2=VapourEnthalpyAt(code,highAbs.Value,dischargeC.Value-condBubbleC.Value);
        var liquidPressure=BubblePressureBarAbs(code,Math.Min(liquidC,condBubbleC.Value));
        var h3=liquidPressure==null?null:Enthalpy.Liquid(code,liquidPressure.Value);
        if(h2==null||h3==null||!(h2>h1)||!(h1>h3))return Fail("laskenta ei onnistu");
        var rhEstimated=input.RhInPct==null||input.RhOutPct==null;
        var rhIn=input.RhInPct??DefaultRhPct;var rhOut=input.RhOutPct??DefaultRhPct;
        var w1=Psychrometrics.HumidityRatio(airIn,rhIn);var w2=Psychrometrics.HumidityRatio(airOut,rhOut);
        var ha=w1==null?null:Psychrometrics.AirEnthalpy(airIn,w1.Value);var hb=w2==null?null:Psychrometrics.AirEnthalpy(airOut,w2.Value);
        var mass1000=w1==null?null:Psychrometrics.AirMassFlow(1000,airIn,w1.Value);
        if(ha==null||hb==null||mass1000==null)return Fail("ilman entalpiaero ei laskettavissa");
        var perThousand=mass1000.Value*(ha.Value-hb.Value);
        if(!(perThousand>0))return Fail("ilman entalpiaero ei laskettavissa");
        return Finish(input.ElectricalW!.Value,h1.Value,h2.Value,h1.Value-h3.Value,kw=>kw*1000/perThousand,false,false,highEstimated,rhEstimated);
    }

    private static readonly Dictionary<string,double> IsentropicExponent=new(){["R410A"]=1.115,["R32"]=1.127,["R407C"]=1.118,["R134a"]=1.121,["R290"]=1.132};

    /// <summary>Kuumakaasun lämpötila isentrooppisesta puristuksesta (sama kuin r1EstimateDischargeC).</summary>
    public static double? EstimateDischargeC(string code,double lowBarg,double highBarg,double suctionC,double? condSaturationC) {
        var pLow=lowBarg+Atmos;var pHigh=highBarg+Atmos;
        if(!(pLow>0&&pHigh>pLow))return null;
        var exponent=IsentropicExponent.GetValueOrDefault(code,1.12);
        var t1=suctionC+273.15;
        var t2s=t1*Math.Pow(pHigh/pLow,(exponent-1)/exponent);
        var dew=SaturationTables.Celsius(code,pLow,false);
        var suctionSuperheat=dew==null?10:Math.Max(0,suctionC-dew.Value);
        double? EnthalpyAt(double p,double sh)=>Enthalpy.Superheated(code,p,Math.Max(0,sh));
        var h1=EnthalpyAt(pLow,suctionSuperheat);var h1Hot=EnthalpyAt(pLow,suctionSuperheat+10);
        var condSat=condSaturationC??SaturationTables.Celsius(code,pHigh,true);
        if(h1==null||h1Hot==null||condSat==null)return suctionC+(t2s-t1)/DischargeEta-273.15;
        var cp=(h1Hot.Value-h1.Value)/10;
        if(!(cp>0))return suctionC+(t2s-t1)/DischargeEta-273.15;
        var h2=h1.Value+cp*(t2s-t1)/DischargeEta;
        var dischargeSuperheat=SuperheatForEnthalpy(code,pHigh,h2);
        var capped=Math.Min(dischargeSuperheat??(t2s-t1)/DischargeEta,45);
        return condSat.Value+Math.Max(5,capped);
    }

    private static double? SuperheatForEnthalpy(string code,double pAbs,double target) {
        double low=0,high=80;
        var atLow=Enthalpy.Superheated(code,pAbs,Math.Max(0,low));var atHigh=Enthalpy.Superheated(code,pAbs,high);
        if(atLow==null||atHigh==null||target<atLow)return null;
        if(target>atHigh)return high;
        for(var step=0;step<24;step++) {
            var mid=(low+high)/2;
            var h=Enthalpy.Superheated(code,pAbs,mid);
            if(h==null)return null;
            if(h<target)low=mid;else high=mid;
        }
        return (low+high)/2;
    }

    /// <summary>Lukemakohtaiset arviot ikkunassa, mediaaniksi tasoitettuna (kuten verkossa).</summary>
    public sealed class Smoother {
        private readonly List<(DateTimeOffset At,Result? Value)> samples=new();
        public Result? Add(DateTimeOffset now,Result? current) {
            samples.Add((now,current));
            samples.RemoveAll(s=>now-s.At>SmoothWindow);
            if(current==null)return null;
            var items=samples.Where(s=>s.Value!=null).Select(s=>s.Value!).ToList();
            double Median(IEnumerable<double> values){var sorted=values.OrderBy(v=>v).ToList();var mid=sorted.Count/2;return sorted.Count%2==1?sorted[mid]:(sorted[mid-1]+sorted[mid])/2;}
            var value=Median(items.Select(i=>i.Value));
            var scale=current.Value>0?value/current.Value:1;
            return current with {
                Value=value,Low=items.Min(i=>i.Low),High=items.Max(i=>i.High),
                // Teho seuraa tasoitettua ilmamäärää samassa suhteessa.
                HeatKw=current.HeatKw*scale,HeatKwLow=items.Min(i=>i.HeatKwLow),HeatKwHigh=items.Max(i=>i.HeatKwHigh)};
        }
        public void Clear()=>samples.Clear();
    }

    /// <summary>Kylmäaineen entalpiataulukot (refrigerant-tables.json), sama taulukko ja interpolointi kuin verkossa.</summary>
    internal static class Enthalpy {
        private sealed record Table(double[] P,double[] HLiq,double[] HVap,double[] Heats,double?[][] HSuper);
        private static readonly Lazy<Dictionary<string,Table>> Tables=new(Load);
        public static bool Has(string code)=>Tables.Value.ContainsKey(code);
        private static Dictionary<string,Table> Load() {
            var asm=typeof(IlpAirflowEstimate).Assembly;
            using var stream=asm.GetManifestResourceStream(asm.GetManifestResourceNames().Single(n=>n.EndsWith("refrigerant-tables.json")))!;
            using var doc=JsonDocument.Parse(stream);
            var result=new Dictionary<string,Table>();
            foreach(var fluid in doc.RootElement.GetProperty("fluids").EnumerateObject()) {
                var t=fluid.Value;
                double[] Arr(string name)=>t.GetProperty(name).EnumerateArray().Select(x=>x.GetDouble()).ToArray();
                var rows=t.GetProperty("hSuperKjKg").EnumerateArray().Select(row=>row.EnumerateArray().Select(c=>c.ValueKind==JsonValueKind.Null?(double?)null:c.GetDouble()).ToArray()).ToArray();
                result[fluid.Name]=new(Arr("pBarAbs"),Arr("hLiqKjKg"),Arr("hVapKjKg"),Arr("superheatC"),rows);
            }
            return result;
        }
        private static (Table T,int Index,double Fraction)? Find(string code,double p) {
            if(!Tables.Value.TryGetValue(code,out var t)||t.P.Length<2)return null;
            if(p<t.P[0]||p>t.P[^1])return null;
            var position=(p-t.P[0])/(t.P[1]-t.P[0]);
            var index=Math.Min((int)Math.Floor(position),t.P.Length-2);
            return (t,index,position-index);
        }
        private static double Lerp(double[] v,int i,double f){var lo=v[i];var hi=i+1<v.Length?v[i+1]:lo;return lo+(hi-lo)*f;}
        public static double? Liquid(string code,double p)=>Find(code,p) is {} f?Lerp(f.T.HLiq,f.Index,f.Fraction):null;
        public static double? Vapour(string code,double p)=>Find(code,p) is {} f?Lerp(f.T.HVap,f.Index,f.Fraction):null;
        public static double? Superheated(string code,double p,double superheat) {
            if(Find(code,p) is not {} f)return null;
            var t=f.T;var heats=t.Heats;
            double? Cell(double?[] row,int i)=>i<row.Length?(row[i]??row[^1]):row[^1];
            if(superheat<=heats[0])return t.HSuper[f.Index].Length>0?t.HSuper[f.Index][0]:null;
            var index=0;
            for(var i=0;i<heats.Length-1;i++) {
                if(superheat<=heats[i+1]){index=i;break;}
                index=i;
            }
            var span=(index+1<heats.Length?heats[index+1]:heats[index])-heats[index];
            var fraction=(superheat-heats[index])/(span==0?1:span);
            double? Interp(double?[] row) {
                var lower=Cell(row,index);
                if(lower==null)return null;
                var upper=index+1<row.Length?(row[index+1]??lower):lower;
                return lower+(upper.Value-lower.Value)*fraction;
            }
            var value=Interp(t.HSuper[f.Index]);
            if(value==null)return null;
            if(f.Index+1>=t.HSuper.Length)return value;
            var next=Interp(t.HSuper[f.Index+1]);
            if(next==null)return value;
            return value+(next.Value-value.Value)*f.Fraction;
        }
    }
}
