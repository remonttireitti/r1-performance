using System.Reflection;
using System.Text.Json;

namespace R1.Core;
public sealed class Compressor {
    public string Manufacturer {get;set;}="";
    public string Model {get;set;}="";
    public string Refrigerant {get;set;}="R410A";
    public double? DisplacementM3h {get;set;}
    public double VolumetricEfficiency {get;set;}=.72;
    public double[]? MassFlowCoefficients {get;set;}
    public double[]? PowerCoefficients {get;set;}
    public double[]? CapacityCoefficients {get;set;}
}
public sealed class Thermo {
    private readonly JsonDocument tables;
    public Thermo() {
        var asm=typeof(Thermo).Assembly;
        using var stream=asm.GetManifestResourceStream(asm.GetManifestResourceNames().Single(n=>n.EndsWith("refrigerant-tables.json")))!;
        tables=JsonDocument.Parse(stream);
    }
    public string[] Fluids => tables.RootElement.GetProperty("fluids").EnumerateObject().Select(x=>x.Name).ToArray();
    public Dictionary<string,double?> Calculate(string fluid, Dictionary<string,double?> s, double? powerKw, Compressor compressor, out string reason) {
        var result=new Dictionary<string,double?>();
        foreach(var k in new[]{"cooling_capacity_kw","cop","mass_flow_kg_s","superheat_c","subcooling_c","evap_saturation_c","cond_saturation_c"}) result[k]=null;
        reason="";
        if(new[]{"LowPressure","HighPressure","SuctionTemperature","DischargeTemperature","LiquidTemperature"}.Any(k=>s.GetValueOrDefault(k)==null)) { reason="COP puuttuu: kylmäpiirin 2 painetta ja 3 lämpötilaa eivät ole kaikki käytettävissä."; return result; }
        if(!tables.RootElement.GetProperty("fluids").TryGetProperty(fluid,out var t)) {reason="Tuntematon kylmäaine.";return result;}
        var pressures=t.GetProperty("pBarAbs").EnumerateArray().Select(x=>x.GetDouble()).ToArray();
        var pl=s["LowPressure"]!.Value+1.01325;var ph=s["HighPressure"]!.Value+1.01325;
        if(pl<pressures[0] || pl>pressures[^1] || ph<pressures[0] || ph>pressures[^1]) reason="Varoitus: paine on kylmäainetaulukon ulkopuolella (taulukko rajataan kuten Androidissa). ";
        int Index(double p) => Math.Clamp((int)((p-pressures[0])/(pressures[1]-pressures[0])),0,pressures.Length-1);
        var pi=Index(pl); var ci=Index(ph);
        var te=t.GetProperty("dewC")[pi].GetDouble(); var tc=t.GetProperty("bubbleC")[ci].GetDouble();
        var sh=s["SuctionTemperature"]!.Value-te; var sc=tc-s["LiquidTemperature"]!.Value;
        result["superheat_c"]=sh;result["subcooling_c"]=sc;result["evap_saturation_c"]=te;result["cond_saturation_c"]=tc;
        if(sh<0) reason+="Imukaasu ei ole ylikuuma. "; if(sc<0) reason+="Nestelinjassa ei ole alijäähdytystä. ";
        if(string.IsNullOrWhiteSpace(compressor.Manufacturer)) {reason+="Kompressorin valmistaja ja suoritusarvot puuttuvat; massavirtaa/COP:ia ei arvata.";return result;}
        if(compressor.Refrigerant!=fluid) {reason+="Kompressorin kylmäaine ei vastaa mittausta; massavirtaa ei lasketa.";return result;}
        var heats=t.GetProperty("superheatC").EnumerateArray().Select(x=>x.GetDouble()).ToArray();
        int si=heats.Length-1;
        if(sh<=heats[0]) si=0; else for(int i=0;i<heats.Length-1;i++) if(sh<=heats[i+1]) {si=i;break;}
        double Table(string matrix,string fallback) { var cell=t.GetProperty(matrix)[pi][si]; return cell.ValueKind==JsonValueKind.Null ? t.GetProperty(fallback)[pi].GetDouble() : cell.GetDouble(); }
        double? mass=null;
        if(compressor.MassFlowCoefficients is {Length:>=10} mc && compressor.PowerCoefficients is {Length:>=10} && compressor.CapacityCoefficients is {Length:>=10}) {
            var kgH=Polynomial(mc,te,tc); if(kgH>0) {mass=kgH/3600; reason+="Massavirta: valmistajan EN12900-kertoimet. ";}
        }
        if(mass==null && compressor.DisplacementM3h is >0) {
            var eta=Math.Clamp(compressor.VolumetricEfficiency-.04*(ph/pl-3),.30,.98);
            mass=compressor.DisplacementM3h/3600*eta*Table("rhoSuperKgM3","rhoVapKgM3");
            reason+="Massavirta ja kylmäteho ovat pyyhkäisytilavuuteen perustuvia arvioita. ";
        }
        if(mass==null) {reason+="Kompressorin pyyhkäisytilavuus tai EN12900-kertoimet puuttuvat.";return result;}
        var h1=Table("hSuperKjKg","hVapKjKg"); var h4=t.GetProperty("hLiqKjKg")[pi].GetDouble();
        var cooling=mass*(h1-h4);result["mass_flow_kg_s"]=mass;result["cooling_capacity_kw"]=cooling;
        result["cop"]=powerKw is >0 ? cooling/powerKw : null;
        if(powerKw is not >0) reason+="COP puuttuu: sähköteho puuttuu tai on nolla.";
        return result;
    }
    public static double Polynomial(double[] c,double te,double tc) => c[0]+c[1]*te+c[2]*tc+c[3]*te*te+c[4]*te*tc+c[5]*tc*tc+c[6]*te*te*te+c[7]*tc*te*te+c[8]*te*tc*tc+c[9]*tc*tc*tc;
}
public record Input(Channel Channel, string Role, bool Fresh, double? DuctAreaM2=null);
public record Reading(string sample_id, string recorded_at, Dictionary<string,double?> payload, Dictionary<string,double?> calculated);
public record IngestRequest(string hardware_id, string firmware_version, List<Reading> readings);
public sealed class Measurement {
    public const string Version="r1-pc/1.0.3";
    public static readonly Dictionary<string,string> Fields=new() {
        ["LowPressure"]="p_low_barg",["HighPressure"]="p_high_barg",["SuctionTemperature"]="t_suction_c",["DischargeTemperature"]="t_discharge_c",["LiquidTemperature"]="t_liquid_c",["CoilTemperature"]="t_coil_c",
        ["EvapInTemperature"]="evap_in_c",["EvapOutTemperature"]="evap_out_c",["CondInTemperature"]="cond_in_c",["CondOutTemperature"]="cond_out_c",
        ["EvapAirInTemperature"]="evap_air_in_c",["EvapAirOutTemperature"]="evap_air_out_c",["CondAirInTemperature"]="cond_air_in_c",["CondAirOutTemperature"]="cond_air_out_c",
        ["AirVolumeFlow"]="evap_airflow_m3h",["CondAirVolumeFlow"]="cond_airflow_m3h",["Humidity"]="humidity_pct",["DewPoint"]="dew_point_c",
        ["EvapAirInHumidity"]="evap_air_humidity_in_pct",["EvapAirOutHumidity"]="evap_air_humidity_out_pct",["CondAirInHumidity"]="cond_air_humidity_in_pct",["CondAirOutHumidity"]="cond_air_humidity_out_pct",
        ["EvapAirInDewPoint"]="evap_air_dewpoint_in_c",["EvapAirOutDewPoint"]="evap_air_dewpoint_out_c",["CondAirInDewPoint"]="cond_air_dewpoint_in_c",["CondAirOutDewPoint"]="cond_air_dewpoint_out_c"
    };
    private readonly Thermo thermo=new();
    public Reading Build(string hardwareId, IEnumerable<Input> input, PowerData? power, bool threePhase, string fluid, Compressor compressor, DateTimeOffset now, out string hint) {
        var list=input.ToList();var values=new Dictionary<string,double?>();
        foreach(var i in list.Where(x=>x.Fresh && x.Role!="None" && x.Channel.Value!=null)) values[i.Role]=i.Channel.Value;
        foreach(var i in list.Where(x=>x.Fresh && x.DuctAreaM2 is >0 && x.Channel.Value!=null)) {
            if(i.Role=="AirVelocity") values["AirVolumeFlow"]=i.Channel.Value*i.DuctAreaM2*3600;
            if(i.Role=="CondAirVelocity") values["CondAirVolumeFlow"]=i.Channel.Value*i.DuctAreaM2*3600;
        }
        var payload=Fields.ToDictionary(x=>x.Value,x=>values.GetValueOrDefault(x.Key));
        var kw=power?.EffectiveKw(threePhase) ?? (values.GetValueOrDefault("ElectricalPower")/1000);
        payload["electrical_power_w"]=kw*1000;
        double? Capacity(string prefix) {
            var water=values.GetValueOrDefault(prefix=="Evap" ? "WaterFlow" : "CondWaterFlow");
            var tin=values.GetValueOrDefault(prefix+"InTemperature");var tout=values.GetValueOrDefault(prefix+"OutTemperature");
            // Android maps normalized m3/h to its water-role convention with factor 60.
            if(water!=null && tin!=null && tout!=null) return water*60/60*4.18*(tin-tout);
            var flow=values.GetValueOrDefault(prefix=="Evap" ? "AirVolumeFlow" : "CondAirVolumeFlow");
            tin=values.GetValueOrDefault(prefix+"AirInTemperature"); tout=values.GetValueOrDefault(prefix+"AirOutTemperature");
            if(flow==null || tin==null || tout==null) return null;
            var rhi=values.GetValueOrDefault(prefix+"AirInHumidity");var rho=values.GetValueOrDefault(prefix+"AirOutHumidity");
            if(rhi!=null && rho!=null && tin>-273.15) {
                double Ps(double temp)=>temp< -45 ? 0 : 6.112*Math.Exp(17.62*temp/(243.12+temp));
                double W(double temp,double rh) {var p=Math.Clamp(rh/100,0,1)*Ps(temp);return p>=1013.25 ? 0 : .62198*p/(1013.25-p);}
                double H(double temp,double rh)=>1.005*temp+W(temp,rh)*(2501+1.86*temp);
                var pd=101325-Math.Clamp(rhi.Value/100,0,1)*Ps(tin.Value)*100;
                if(pd>0) return pd*flow/3600/(287.05*(tin+273.15))*(H(tin.Value,rhi.Value)-H(tout.Value,rho.Value));
            }
            return flow/3600*1.2*1.005*(tin-tout);
        }
        payload["evap_air_capacity_kw"]=Capacity("Evap");payload["cond_air_capacity_kw"]=Capacity("Cond");
        foreach(var k in new[]{"refrigerant_kg","scale_kg","refrigerant_added_kg","refrigerant_recovered_kg"}) payload[k]=null;
        var groups=new Dictionary<string,string[]> {
            ["pressure"]=new[]{"LowPressure","HighPressure"},["refrigerant_temp"]=new[]{"SuctionTemperature","DischargeTemperature","LiquidTemperature","CoilTemperature"},
            ["water_temp"]=new[]{"EvapInTemperature","EvapOutTemperature","CondInTemperature","CondOutTemperature"},["air_temp"]=new[]{"EvapAirInTemperature","EvapAirOutTemperature","CondAirInTemperature","CondAirOutTemperature"}
        };
        foreach(var g in groups) {var assigned=list.Where(i=>g.Value.Contains(i.Role)).ToList();if(assigned.Count==0)continue;payload["_status_"+g.Key+"_total"]=assigned.Count;payload["_status_"+g.Key+"_connected"]=assigned.Count(i=>i.Fresh && i.Channel.Value!=null);}
        payload["_status_electrical_enabled"]=1;payload["_status_electrical_connected"]=kw!=null ? 1 : 0;
        var calculated=thermo.Calculate(fluid,values,kw,compressor,out var reason);
        var missing=new[]{"LowPressure","HighPressure","SuctionTemperature","DischargeTemperature","LiquidTemperature"}.Where(k=>values.GetValueOrDefault(k)==null).Select(k=>Roles.Find(k).Label).ToArray();
        hint=(missing.Length>0 ? "Osittainen näyte tallennetaan. Puuttuu: "+string.Join(", ",missing)+". " : "Kylmäpiirin anturit käytettävissä. ")+reason;
        Sanitize(payload);Sanitize(calculated);
        var timestamp=now.ToUniversalTime().ToString("O");
        return new(hardwareId+"-"+now.ToUnixTimeMilliseconds()+"-"+Guid.NewGuid().ToString("N")[..6],timestamp,payload,calculated);
    }
    public static void Sanitize(Dictionary<string,double?> values) {
        if(values.Count>64) throw new InvalidOperationException("Mittauspaketissa on yli 64 kenttää.");
        foreach(var k in values.Keys.ToArray()) if(values[k] is {} v && (!double.IsFinite(v) || Math.Abs(v)>1_000_000)) values[k]=null;
    }
}
