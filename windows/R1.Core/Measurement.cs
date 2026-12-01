using System.Reflection;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace R1.Core;
public sealed class Compressor {
    public string Manufacturer {get;set;}="";
    public string Model {get;set;}="";
    public string Refrigerant {get;set;}="R410A";
    /// <summary>Kompressorin tyyppi: rotary, twin-rotary, scroll, reciprocating tai screw.</summary>
    public string Type {get;set;}="";
    public double? DisplacementM3h {get;set;}
    /// <summary>
    /// Volumetrinen hyötysuhde kompressorityypin mukaan.
    ///
    /// Sama jako kuin verkkosovelluksessa: scroll- ja rotaatiokoneille 0,90 ja
    /// mäntä- ja ruuvikoneille 0,80. Jos tyyppiä ei tiedetä, käytetään
    /// varovainen arvio.
    /// </summary>
    public double VolumetricEfficiency=>CompressorTypes.VolumetricEfficiency(Type);
    public double[]? MassFlowCoefficients {get;set;}
    public double[]? PowerCoefficients {get;set;}
    public double[]? CapacityCoefficients {get;set;}
    /// <summary>Nimellisvirta (A), jos katalogi sen kertoo.</summary>
    public double? RatedCurrentA {get;set;}
    /// <summary>Nimellisteho (W). Jos tyhjä, se arvioidaan EN12900-tehokertoimista.</summary>
    public double? RatedPowerW {get;set;}
    /// <summary>Nimellisteho (W): annettu arvo tai tehopolynomi pisteessä 0/45 °C.</summary>
    public double? NominalPowerW() {
        if(RatedPowerW is >0) return RatedPowerW;
        if(PowerCoefficients is {Length:>=10} c) {
            var kw=Thermo.Polynomial(c,0,45);
            if(double.IsFinite(kw)&&kw>0.05) return kw*1000;
        }
        return null;
    }
}
/// <summary>
/// Kompressorityypin mukainen volumetrinen hyötysuhde.
///
/// Sama jaottelu kuin verkkosovelluksessa ja Android-sovelluksessa, jotta
/// massavirta on kaikilla alustoilla sama.
/// </summary>
public static class CompressorTypes {
    /// <summary>Scroll- ja rotaatiokoneiden volumetrinen hyötysuhde.</summary>
    public const double VolumetricEfficiencyScroll=.90;
    /// <summary>Mäntä- ja ruuvikoneiden volumetrinen hyötysuhde.</summary>
    public const double VolumetricEfficiencyPistonScrew=.80;
    /// <summary>Varovainen arvio, kun kompressorityyppiä ei tiedetä.</summary>
    public const double VolumetricEfficiencyUnknown=.72;
    /// <summary>Käyttäjän valinnat PC:n paikallisissa asetuksissa.</summary>
    public static readonly (string Value,string Label)[] Choices={
        ("scroll","Scroll tai rotaatio (hyötysuhde 0,90)"),
        ("reciprocating","Mäntä tai ruuvi (hyötysuhde 0,80)"),
        ("","Ei tiedetä (varovainen arvio 0,72)")};
    /// <summary>Volumetrinen hyötysuhde kompressorityypin mukaan.</summary>
    public static double VolumetricEfficiency(string? type)=>type switch {
        "rotary" or "twin-rotary" or "scroll"=>VolumetricEfficiencyScroll,
        "reciprocating" or "screw"=>VolumetricEfficiencyPistonScrew,
        _=>VolumetricEfficiencyUnknown};
    /// <summary>Kompressorityypin suomenkielinen nimi.</summary>
    public static string Label(string? type)=>type switch {
        "rotary"=>"Rotaatio","twin-rotary"=>"Kaksoisrotaatio","scroll"=>"Scroll",
        "reciprocating"=>"Mäntä","screw"=>"Ruuvi",_=>"ei tiedetä"};
}
public sealed class Thermo {
    private readonly JsonDocument tables;
    public Thermo() {
        var asm=typeof(Thermo).Assembly;
        using var stream=asm.GetManifestResourceStream(asm.GetManifestResourceNames().Single(n=>n.EndsWith("refrigerant-tables.json")))!;
        tables=JsonDocument.Parse(stream);
    }
    public double? SaturationAtGauge(string fluid,double gauge,bool bubble) {
        var code=Refrigerants.Normalize(fluid);
        // bubble=true on lauhtumisen kuplapiste, false höyrystymisen kastepiste.
        if(Refrigerants.IsKnown(code)) return SaturationTables.Has(code)?SaturationTables.Celsius(code,gauge+1.01325,bubble):null;
        if(!tables.RootElement.GetProperty("fluids").TryGetProperty(fluid,out var t))return null;var ps=t.GetProperty("pBarAbs").EnumerateArray().Select(x=>x.GetDouble()).ToArray();var p=gauge+1.01325;if(p<ps[0] || p>ps[^1])return null;var at=(p-ps[0])/(ps[1]-ps[0]);var index=Math.Min((int)at,ps.Length-2);var curve=t.GetProperty(bubble?"bubbleC":"dewC");return curve[index].GetDouble()+(at-index)*(curve[index+1].GetDouble()-curve[index].GetDouble());
    }
    /// <summary>
    /// Ylikuuman kylmäaineen entalpia (kJ/kg) halutussa paineessa ja tulistuksessa.
    ///
    /// Käytetään lämmitystilassa energiatasapainon tarkistukseen, jossa
    /// kylmäainepuolen lämpöteho lasketaan massavirrasta ja entalpiasta
    /// (h2 - h1). Taulukon superheat-akseli on sama kaikille paineille.
    /// </summary>
    public double? SuperheatedEnthalpy(string fluid,double pBarAbs,double superheatC) {
        if(!tables.RootElement.GetProperty("fluids").TryGetProperty(fluid,out var t))return null;
        var ps=t.GetProperty("pBarAbs").EnumerateArray().Select(x=>x.GetDouble()).ToArray();
        if(pBarAbs<ps[0]||pBarAbs>ps[^1])return null;
        int pi=Math.Clamp((int)((pBarAbs-ps[0])/(ps[1]-ps[0])),0,ps.Length-1);
        var heats=t.GetProperty("superheatC").EnumerateArray().Select(x=>x.GetDouble()).ToArray();
        int si=heats.Length-1;
        if(superheatC<=heats[0])si=0;else for(int i=0;i<heats.Length-1;i++) if(superheatC<=heats[i+1]) {si=i;break;}
        var cell=t.GetProperty("hSuperKjKg")[pi][si];
        return cell.ValueKind==JsonValueKind.Null?null:cell.GetDouble();
    }
    public (double Min,double Max,double Step) PressureScale(string fluid,bool high,double? value) {
        double Nice(double n)=>n<=0||!double.IsFinite(n)?2:n<=12?Math.Ceiling(n/2)*2:n<=40?Math.Ceiling(n/5)*5:Math.Ceiling(n/10)*10;
        double min=high?0:-1,max=high?40:16;
        if(tables.RootElement.GetProperty("fluids").TryGetProperty(fluid,out var t)) {
            var ps=t.GetProperty("pBarAbs");var first=ps[0].GetDouble();var last=ps[ps.GetArrayLength()-1].GetDouble();
            if(high)max=Nice(last-1.01325);else {var lo=first;var hi=last;for(var i=0;i<40;i++){var mid=(lo+hi)/2;if(SaturationAtGauge(fluid,mid-1.01325,false)<20)lo=mid;else hi=mid;}max=Math.Max(10,Nice(((lo+hi)/2-1.01325)*1.45));min=Math.Min(-1,Math.Floor(first-1.01325));}
        }
        if(value>max)max=Nice(value.Value*1.12);if(value<min)min=Math.Floor(value.Value)-1;var rough=Math.Max(max-min,1)/8;var mag=Math.Pow(10,Math.Floor(Math.Log10(rough)));var norm=rough/mag;return(min,max,(norm<=1?1:norm<=2?2:norm<=5?5:10)*mag);
    }    public string[] Fluids => Refrigerants.All;
    public Dictionary<string,double?> Calculate(string fluid, Dictionary<string,double?> s, double? powerKw, Compressor compressor, out string reason, bool highPressureMeasured=true) {
        var result=new Dictionary<string,double?>();
        foreach(var k in new[]{"cooling_capacity_kw","compressor_cop","mass_flow_kg_s","superheat_c","subcooling_c","evap_saturation_c","cond_saturation_c"}) result[k]=null;
        reason="";
        var code=Refrigerants.Normalize(fluid);
        if(Refrigerants.IsKnown(code)&&!SaturationTables.Has(code)) {reason=Refrigerants.MissingTable+". ";return result;}
        var hasEnthalpy=tables.RootElement.GetProperty("fluids").TryGetProperty(code,out var t);
        if(!hasEnthalpy&&!SaturationTables.Has(code)) {reason="Tuntematon kylmäaine.";return result;}
        var pressures=hasEnthalpy?t.GetProperty("pBarAbs").EnumerateArray().Select(x=>x.GetDouble()).ToArray():new[]{0.0,1.0};
        var hasLow=s.GetValueOrDefault("LowPressure")!=null;var hasHigh=s.GetValueOrDefault("HighPressure")!=null;var pl=s.GetValueOrDefault("LowPressure").GetValueOrDefault()+1.01325;var ph=s.GetValueOrDefault("HighPressure").GetValueOrDefault()+1.01325;
        if(hasEnthalpy&&(hasLow&&(pl<pressures[0]||pl>pressures[^1]) || hasHigh&&(ph<pressures[0]||ph>pressures[^1]))) reason="Varoitus: paine on kylmäainetaulukon ulkopuolella. ";
        int Index(double p) => Math.Clamp((int)((p-pressures[0])/(pressures[1]-pressures[0])),0,pressures.Length-1);
        var pi=Index(pl); var ci=Index(ph);
        var teValue=hasLow?SaturationAtGauge(code,pl-1.01325,false):null;var tcValue=hasHigh?SaturationAtGauge(code,ph-1.01325,true):null;
        var te=teValue??double.NaN;var tc=tcValue??double.NaN;
        var shPartial=s.GetValueOrDefault("SuctionTemperature")-teValue;var scPartial=tcValue-s.GetValueOrDefault("LiquidTemperature");
        result["superheat_c"]=shPartial;result["subcooling_c"]=scPartial;result["evap_saturation_c"]=teValue;result["cond_saturation_c"]=tcValue;
        if(!hasEnthalpy) {reason+="Kyllästys on laskettu. Entalpiataulukkoa ei ole, joten massavirtaa ei lasketa. ";return result;}
        if(!hasLow||!hasHigh) {
            reason+=!highPressureMeasured
                ? "Korkeapaine ei ole mitattu; näytetään vain käytettävissä olevan painepuolen kyllästyslämpötila ja siitä laskettava tulistus tai alijäähdytys. "
                : "Toinen painetaso puuttuu; massavirtaa ja kylmäainepuolen tehoa ei lasketa. ";
            return result;
        }
        if(new[]{"LowPressure","HighPressure","SuctionTemperature","DischargeTemperature","LiquidTemperature"}.Any(k=>s.GetValueOrDefault(k)==null)){reason+="Kylmäainepuolen laskenta puuttuu: kylmäpiirin 2 painetta ja 3 lämpötilaa eivät ole kaikki käytettävissä.";return result;}
        if(teValue==null||tcValue==null){reason+="Paine on kylmäainetaulukon ulkopuolella. Laskentaa ei ekstrapoloida.";return result;}
        var sh=shPartial!.Value;var sc=scPartial!.Value;
        if(sh<0) reason+="Imukaasu ei ole ylikuuma. "; if(sc<0) reason+="Nestelinjassa ei ole alijäähdytystä. ";
        if(string.IsNullOrWhiteSpace(compressor.Manufacturer)) {reason+="Kompressorin valmistaja ja suoritusarvot puuttuvat; massavirtaa ei arvata.";return result;}
        if(Refrigerants.Normalize(compressor.Refrigerant)!=code) {reason+="Kompressorin kylmäaine ei vastaa mittausta; massavirtaa ei lasketa.";return result;}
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
        // Kylmäainepuolen hyötysuhde on ristiintarkistus: COP lasketaan
        // liuospuolesta (Measurement.Build), joten tätä ei käytetä COP:n
        // lähteenä. Kylmäaineen tila (tulistus, alijäähdytys) säilyy.
        result["compressor_cop"]=powerKw is >0 ? cooling/powerKw : null;
        if(powerKw is not >0) reason+="Kylmäainepuolen hyötysuhde puuttuu: sähköteho puuttuu tai on nolla.";
        return result;
    }
    public static double Polynomial(double[] c,double te,double tc) => c[0]+c[1]*te+c[2]*tc+c[3]*te*te+c[4]*te*tc+c[5]*tc*tc+c[6]*te*te*te+c[7]*tc*te*te+c[8]*te*tc*tc+c[9]*tc*tc*tc;
}
public record Input(Channel Channel, string Role, bool Fresh, double? DuctAreaM2=null);
public record Reading(string sample_id, string recorded_at, Dictionary<string,double?> payload, Dictionary<string,double?> calculated) {
    /// <summary>
    /// Mittausaseman oma laskennan havainnot (säännöt 1–4).
    ///
    /// Havainnot eivät lähde pilveen: pilven analyysi lasketaan verkkosovelluksen
    /// koodilla. Siksi kenttä jätetään JSON-serialisoinnista pois.
    /// </summary>
    [JsonIgnore] public IReadOnlyList<Assessment> Assessments {get;init;}=Array.Empty<Assessment>();
    /// <summary>Onko COP arvio (käsinsyötetty virtaama tai arvioitu/skaalattu sähköteho).</summary>
    [JsonIgnore] public bool CopIsEstimate {get;init;}
    /// <summary>Miksi COP:ta ei laskettu, kun laskennan ehto ei täytynyt.</summary>
    [JsonIgnore] public string? CopBlockReason {get;init;}
}
/// Lähetysjonossa oleva näyte: näyte ja sen projekti tallennushetkellä.
public record PendingSample(string? ProjectId, Reading Reading);
/// Anturin rooli pilvessä: mittausavain, johon anturin arvo tallentuu.
public sealed record ProbeRoleReport(string model, string serial, string role);
public record IngestRequest(string hardware_id, string firmware_version, List<Reading> readings, string? project_id = null, List<ProbeRoleReport>? probe_roles = null, bool live_only = false);
public sealed class Measurement {
    /// <summary>
    /// Sovelluksen versio.
    ///
    /// Yksi totuus: tämä arvo näytetään otsikossa ja lähetetään pilveen
    /// firmware-versiona. R1.Tests varmistaa, että projektin Version-ominaisuus
    /// on sama, joten versio ei voi jäädä jälkeen julkaistusta paketista.
    /// </summary>
    public const string AppVersion="1.0.83";
    /// <summary>Firmware-versio, joka lähetetään pilveen näytteiden mukana.</summary>
    public const string Version="r1-pc/"+AppVersion;
    /// Kolmivaiheisen pätötehon kerroin: P = √3 · U · I · cos φ (pääjännite).
    /// Web käyttää tätä tasapaino-arvioon. PC ei kerro tehoa etukäteen.
    public const double R1ThreePhaseFactor=1.7320508;
    /// Vaihe on aktiivinen, kun virta ylittää tämän (A). Sama raja kuin webissä.
    public const double ActivePhaseCurrentA=0.5;
    /// Vaihe on aktiivinen, kun pätöteho ylittää tämän (W). Sama raja kuin webissä.
    public const double ActivePhasePowerW=50;
    /// Huomautus, kun 3-vaiheprojektissa on mitattu vain yksi vaihe.
    public const string PhaseEstimateNote="Projekti on 3-vaiheinen, mutta mitataan vain yhtä vaihetta. Lähetetty teho on yhden vaiheen watit eikä sitä kerrota. Vaiheet oletetaan tasapainoon, joten kokonaisteho on arvio ja voi olla epätarkka.";
    /// Kolmivaiheisen syötön oletusjännite (V, vaiheiden väli).
    public const double R1VoltageThreePhase=400.0;
    /// Oletustehokerroin (cos φ), kun tehokerointia ei ole mitattu.
    public const double R1PowerFactorDefault=0.85;
    public static readonly Dictionary<string,string> Fields=new() {
        ["LowPressure"]="p_low_barg",["HighPressure"]="p_high_barg",["SuctionTemperature"]="t_suction_c",["DischargeTemperature"]="t_discharge_c",["LiquidTemperature"]="t_liquid_c",["CoilTemperature"]="t_coil_c",["IlpIndoorCoilStartTemperature"]="ilp_t7_indoor_coil_start_c",["IlpIndoorCoilEndTemperature"]="ilp_t8_indoor_coil_end_c",["IlpOutdoorAmbientTemperature"]="ilp_outdoor_ambient_c",["EvapCoilTemperature"]="evap_coil_c",["CondCoilTemperature"]="cond_coil_c",
        ["EvapInTemperature"]="evap_in_c",["EvapOutTemperature"]="evap_out_c",["CondInTemperature"]="cond_in_c",["CondOutTemperature"]="cond_out_c",
        ["EvapAirInTemperature"]="evap_air_in_c",["EvapAirOutTemperature"]="evap_air_out_c",["CondAirInTemperature"]="cond_air_in_c",["CondAirOutTemperature"]="cond_air_out_c",
        ["AirVolumeFlow"]="evap_airflow_m3h",["CondAirVolumeFlow"]="cond_airflow_m3h",["Humidity"]="humidity_pct",["DewPoint"]="dew_point_c",
        ["WaterFlow"]="evap_flow",["CondWaterFlow"]="cond_flow",
        ["HeatSupplyTemperature"]="heat_supply_c",["HeatReturnTemperature"]="heat_return_c",["DhwSupplyTemperature"]="dhw_supply_c",
        ["HeatCircuitFlow"]="heat_circuit_flow",["HeatFlow"]="heat_flow",
        ["ExpansionOutTemperature"]="t_expansion_out_c",
        ["EvapAirInHumidity"]="evap_air_humidity_in_pct",["EvapAirOutHumidity"]="evap_air_humidity_out_pct",["CondAirInHumidity"]="cond_air_humidity_in_pct",["CondAirOutHumidity"]="cond_air_humidity_out_pct",
        ["EvapAirInDewPoint"]="evap_air_dewpoint_in_c",["EvapAirOutDewPoint"]="evap_air_dewpoint_out_c",["CondAirInDewPoint"]="cond_air_dewpoint_in_c",["CondAirOutDewPoint"]="cond_air_dewpoint_out_c",
        ["ElectricalPower"]="electrical_power_w",["ElectricalCurrent"]="electrical_current_a",["ElectricalVoltage"]="electrical_voltage_v",["ElectricalPowerFactor"]="electrical_power_factor"
    };
    private readonly Thermo thermo=new();
    /// Roolin mittausavain pilvi-informaatiota varten.
    /// Vain avaimet, jotka verkkokäyttöliittymä tuntee, jotta rooli näkyy
    /// valikossa sellaisenaan.
    private static readonly Dictionary<string,string> RoleKeys=new() {
        ["LowPressure"]="p_low_barg",["HighPressure"]="p_high_barg",
        ["SuctionTemperature"]="t_suction_c",["DischargeTemperature"]="t_discharge_c",["LiquidTemperature"]="t_liquid_c",["CoilTemperature"]="t_coil_c",["IlpIndoorCoilStartTemperature"]="ilp_t7_indoor_coil_start_c",["IlpIndoorCoilEndTemperature"]="ilp_t8_indoor_coil_end_c",["IlpOutdoorAmbientTemperature"]="ilp_outdoor_ambient_c",
        ["ExpansionOutTemperature"]="t_expansion_out_c",
        ["EvapInTemperature"]="evap_in_c",["EvapOutTemperature"]="evap_out_c",["EvapAirInTemperature"]="evap_air_in_c",["EvapAirOutTemperature"]="evap_air_out_c",
        ["CondInTemperature"]="cond_in_c",["CondOutTemperature"]="cond_out_c",["CondAirInTemperature"]="cond_air_in_c",["CondAirOutTemperature"]="cond_air_out_c",
        ["ElectricalPower"]="electrical_power_w",
        ["ElectricalCurrent"]="electrical_current_a",["ElectricalVoltage"]="electrical_voltage_v",["ElectricalPowerFactor"]="electrical_power_factor"
    };
    /// Roolin mittausavain. Palauttaa null, jos roolilla ei ole omaa avainta.
    public static string? RolePayloadKey(string role) => RoleKeys.GetValueOrDefault(role);
    /// <summary>Rooli mittausavaimen perusteella. Käänteinen RolePayloadKey.</summary>
    public static string? RoleForField(string field) {
        foreach(var field2 in Fields)if(field2.Value==field)return field2.Key;
        return null;
    }
    /// <summary>Mittausavaimen yksikkö roolin perusteella.</summary>
    public static string FieldUnit(string role) => RoleUnits.Unit(role);
    /// Anturit, joiden rooli on mitattu ja jolla on mittausavain.
    /// Yhdelle anturille (malli + sarja) raportoidaan yksi rooli: sama
    /// anturi muistaa roolinsa myös pilvessä.
    ///
    /// Monipisteisessä kokoonpanossa anturin "rooli" on paikan mittausavain
    /// (esim. t_suction_2_c), jotta web osaa sitoa arvon omaan paikkaan.
    public static List<ProbeRoleReport> ProbeRoleReports(IEnumerable<Input> input,IReadOnlyDictionary<string,string>? slotKeys=null) {
        var reports=new List<ProbeRoleReport>();
        var seen=new HashSet<string>();
        foreach(var i in input) {
            string? key=null;
            // Paikkaan sidottu kanava raportoidaan paikan avaimella, muuten
            // klassisella rooliavaimella.
            if(slotKeys!=null&&slotKeys.TryGetValue(SlotStore.ChannelId(i.Channel),out var slotKey))key=slotKey;
            else if(i.Role!="None")key=RolePayloadKey(i.Role);
            if(key==null)continue;
            if(!seen.Add(i.Channel.Model+"|"+i.Channel.Serial))continue;
            reports.Add(new ProbeRoleReport(i.Channel.Model,i.Channel.Serial,key));
        }
        return reports;
    }
    /// <summary>
    /// Kolmivaiheen tehoarvio yhdestä mitatusta vaihevirrasta.
    ///
    /// P = √3 · 400 V · I · cos φ, joka on sama kuin 3 · 230 V · I · cos φ.
    /// Virtaa ei kerrota: I on mitattu vaihevirta.
    /// </summary>
    public static double ThreePhaseEstimateW(double phaseCurrentA,double powerFactor)=>R1ThreePhaseFactor*R1VoltageThreePhase*phaseCurrentA*powerFactor;
    /// <summary>
    /// Teston mitattu sähköteho (kW).
    ///
    /// Yhdellä vaiheella teho on mitattu vaihe tai U · I · cos φ.
    /// Kolmella vaiheella ja yhdellä pihdillä teho arvioidaan kerran:
    /// √3 · 400 V · I · cos φ. Virtaa ei kerrota erikseen, jotta kerroin
    /// ei tule kahdesti.
    /// </summary>
    public static double? TestoPowerKw(Dictionary<string,double?> values,PowerData? power,bool threePhase) {
        var phaseW=values.GetValueOrDefault("ElectricalPower");
        var amps=values.GetValueOrDefault("ElectricalCurrent");
        var pf=values.GetValueOrDefault("ElectricalPowerFactor")??power?.Values.GetValueOrDefault("pf1")??R1PowerFactorDefault;
        if(threePhase && amps!=null) return Math.Abs(amps.Value)<ActivePhaseCurrentA?0:ThreePhaseEstimateW(amps.Value,pf)/1000.0;
        if(phaseW!=null) return threePhase?phaseW*3.0/1000.0:phaseW/1000.0;
        var volts=values.GetValueOrDefault("ElectricalVoltage")??power?.Values.GetValueOrDefault("u1");
        if(amps==null||volts==null) return null;
        return volts*amps*pf/1000.0;
    }
    /// <summary>Onko vaihe käytössä: virta yli 0,5 A tai pätöteho yli 50 W.</summary>
    public static bool PhaseActive(double? currentA,double? powerKw) {
        var watts=(powerKw??0)*1000;
        return currentA is >ActivePhaseCurrentA or < -ActivePhaseCurrentA || Math.Abs(watts)>ActivePhasePowerW;
    }
    /// <summary>Aktiivisten vaiheiden määrä (0–3).</summary>
    public static int ActivePhaseCount(PowerData? power) {
        if(power==null) return 0;
        var count=0;
        for(var phase=1;phase<=3;phase++) if(PhaseActive(power.Values.GetValueOrDefault("i"+phase),power.Values.GetValueOrDefault("p"+phase))) count++;
        return count;
    }
    /// <summary>
    /// Piilottaa sähkömittarin tilakortin.
    ///
    /// `_status_electrical_enabled` 0 piilottaa kortin. Mittausavaimet
    /// poistetaan, jotta puuttuva avain ei lukitse webin käsinsyöttöä.
    /// </summary>
    public static void HideElectricalCard(Dictionary<string,double?> payload) {
        payload["_status_electrical_enabled"]=0;
        payload["_status_electrical_connected"]=0;
        foreach(var key in payload.Keys.Where(k=>k.StartsWith("electrical_",StringComparison.Ordinal)||k is "_status_electrical_phase_estimate" or "_status_electrical_source").ToList()) payload.Remove(key);
    }
    /// <summary>
    /// Sähkömittarin kerroin (1 = ei skaalausta). Virheellinen arvo ohitetaan.
    /// </summary>
    public static double MeterFactor(double? factor)=>factor is {} f&&double.IsFinite(f)&&f>0?f:1.0;
    /// <summary>
    /// Onko näytteen sähköteho käsinsyötetty (_status_electrical_source = 3).
    ///
    /// Käsinsyötetty arvo on käyttäjän antama oikea luku, ei mittarin
    /// virheellisestä CT-asetuksesta johdettu lukema, joten kerrointa ei
    /// siihen sovelleta.
    /// </summary>
    public static bool IsManualElectricalPower(Reading? reading)=>reading?.payload.GetValueOrDefault("_status_electrical_source")==3;
    /// <summary>
    /// Näytettävä sähköteho (W) mittausnäytteen raakasta payload-arvosta.
    ///
    /// Lähetettävä payload sisältää raakan mittaridataa: kerroin sovelletaan
    /// laskennassa ja näytössä, ei tallennettavassa datassa. Näyttö näyttää
    /// saman arvon, jota laskenta käyttää, joten kojelauta, kaavio ja web
    /// täsmäävät toisiinsa.
    /// </summary>
    /// <param name="reading">mittausnäyte (null, kun näytettävää lukemaa ei ole)</param>
    /// <param name="meterFactor">projektin sähkömittarin kerroin</param>
    public static double? DisplayElectricalPowerW(Reading? reading,double? meterFactor) {
        var raw=reading?.payload.GetValueOrDefault("electrical_power_w");
        if(raw==null)return null;
        return IsManualElectricalPower(reading)?raw:raw*MeterFactor(meterFactor);
    }
    /// <summary>
    /// Näytettävä sähkövirta (A) mittausnäytteen raakasta payload-arvosta.
    ///
    /// Sama sääntö kuin teholla: mitattu virta kerrotaan kertoimella,
    /// käsinsyötettyä virtaa ei kerrota.
    /// </summary>
    /// <param name="reading">mittausnäyte (null, kun näytettävää lukemaa ei ole)</param>
    /// <param name="key">payload-avain, esim. electrical_current_a</param>
    /// <param name="meterFactor">projektin sähkömittarin kerroin</param>
    /// <param name="manual">onko arvo käsinsyötetty</param>
    public static double? DisplayElectricalCurrentA(Reading? reading,string key,double? meterFactor,bool manual) {
        var raw=reading?.payload.GetValueOrDefault(key);
        if(raw==null)return null;
        return manual?raw:raw*MeterFactor(meterFactor);
    }
    /// <summary>
    /// Rakentaa mittauspaketin.
    ///
    /// Monipisteisen kokoonpanon paikkojen arvot lisätään omalla
    /// mittausavaimellaan (esim. t_suction_2_c), jotta web osaa sitoa ne
    /// omaan paikkaan. Paikan arvo on aina klassisen rooliarvon päällä,
    /// koska kokoonpano on webin totuus.
    ///
    /// evapMedium ja condMedium ovat puolten väliaineet projektista (null =
    /// väliainetta ei tiedetä). mediumOverrides ovat projektin korjausarvot
    /// ja electricalMeterFactor on sähkömittarin kerroin. Toimintatila
    /// päätellään lämpötilaeroista (sääntö 2), joten heatingMode ei vaikuta
    /// COP-arvoon.
    /// </summary>
    public Reading Build(string hardwareId, IEnumerable<Input> input, PowerData? power, bool threePhase, string fluid, Compressor compressor, DateTimeOffset now, out string hint, bool highPressureMeasured=true, bool heatingMode=false, string? electricalMeter=null, IEnumerable<(SetupSlot Slot,double Value)>? slotValues=null, string? evapMedium=null, string? condMedium=null, MediumOverrides? mediumOverrides=null, double electricalMeterFactor=1.0, int electricalMeterChannel=1) {
        var list=input.ToList();var values=new Dictionary<string,double?>();
        foreach(var i in list.Where(x=>x.Fresh && x.Role!="None" && x.Channel.Value!=null)) {
            // Mitattu anturi voittaa käsinarvon, vaikka käsinarvo tulisi listassa myöhemmin.
            var manual=i.Channel.Serial.StartsWith("MANUAL-",StringComparison.Ordinal)||i.Channel.Serial.StartsWith("PROJEKTI-",StringComparison.Ordinal);
            if(manual&&values.TryGetValue(i.Role,out var measured)&&measured!=null)continue;
            values[i.Role]=i.Channel.Value;
        }
        foreach(var i in list.Where(x=>x.Fresh && x.DuctAreaM2 is >0 && x.Channel.Value!=null)) {
            if(i.Role=="AirVelocity") values["AirVolumeFlow"]=i.Channel.Value*i.DuctAreaM2*3600;
            if(i.Role=="CondAirVelocity") values["CondAirVolumeFlow"]=i.Channel.Value*i.DuctAreaM2*3600;
        }
        var payload=Fields.ToDictionary(x=>x.Value,x=>values.GetValueOrDefault(x.Key));
        // Monipisteisen kokoonpanon paikkojen arvot lähtevät omilla avaimillaan.
        // Kenttärajaa ei ylitetä, joten liika paikka jätetään pois.
        if(slotValues!=null)foreach(var (slot,value) in slotValues) {
            if(string.IsNullOrWhiteSpace(slot.Key)||!double.IsFinite(value))continue;
            if(payload.Count>=MaxPayloadFields)break;
            payload[slot.Key]=value;
        }
        // Käsisyötetty sähköteho on jo kokonaisteho: sitä ei kerrota kolmella.
        // Käsinarvo tulee joko käyttäjältä sovelluksesta tai projektista.
        var manualPower=list.Where(x=>x.Fresh&&x.Role=="ElectricalPower"&&(x.Channel.Serial.StartsWith("MANUAL-",StringComparison.Ordinal)||x.Channel.Serial.StartsWith("PROJEKTI-",StringComparison.Ordinal))).Select(x=>x.Channel.Value).FirstOrDefault();
        // Käsinsyötetyt roolit: niiden arvo on arvio, ei mittaus.
        var manualRoles=list.Where(x=>x.Fresh&&(x.Channel.Serial.StartsWith("MANUAL-",StringComparison.Ordinal)||x.Channel.Serial.StartsWith("PROJEKTI-",StringComparison.Ordinal))).Select(x=>x.Role).ToHashSet();
        // Sähkömittarin kerroin (sääntö 5): mitatut sähköt kerrotaan ennen
        // laskentaa. Jännitteitä ei kerrota. Oletus on 1, joten projekti ilman
        // kerrointa toimii entisesti.
        var meterFactor=electricalMeterFactor>0&&double.IsFinite(electricalMeterFactor)?electricalMeterFactor:1.0;
        // Sähkömittari tulee projektista ja PC kirjoittaa sen. ESP32 ja Shelly
        // mittaavat vaiheet erikseen. Testo mittaa yhden vaiheen: 3-vaiheessa
        // lähetetään vaiheen watit sellaisenaan, web olettaa tasapainon.
        var testoMeter=electricalMeter=="testo";
        var shellyMeter=electricalMeter=="shelly_pro_3em";
        var multiMeter=electricalMeter is "esp32" or "shelly_pro_3em" || (electricalMeter==null && power!=null);
        var publishPhases=power!=null && !testoMeter && multiMeter;
        var activePhases=publishPhases?ActivePhaseCount(power):0;
        int? singlePhase=null;
        double? meterKw=null;
        if(publishPhases && power!=null) {
            if(threePhase && activePhases==1) {
                for(var phase=1;phase<=3;phase++) if(PhaseActive(power.Values.GetValueOrDefault("i"+phase),power.Values.GetValueOrDefault("p"+phase))) {singlePhase=phase;meterKw=power.Values.GetValueOrDefault("p"+phase);break;}
            } else if(!threePhase) {singlePhase=Math.Clamp(electricalMeterChannel,1,3);meterKw=power.Values.GetValueOrDefault("p"+singlePhase);}
            else meterKw=power.EffectiveKw(true);
        }
        var manualKw=manualPower!=null?manualPower/1000.0:(double?)null;
        // Käsinteho ei ole pihtimittarin lukema. Se täydentää vain puuttuvan
        // tai nollassa olevan mittauksen, eikä siitä tule Testo-lähdettä.
        var testoValues=values;
        if(manualPower!=null&&values.GetValueOrDefault("ElectricalPower")==manualPower){testoValues=new Dictionary<string,double?>(values);testoValues["ElectricalPower"]=null;}
        var testoKw=electricalMeter is null or "testo"?TestoPowerKw(testoValues,power,threePhase):null;
        var meterReading=meterKw??testoKw;
        // Mittarin nollalukema ei estä paikallista käsinarvoa analyysissä.
        // Lähetettävä näyte ei sisällä käsinarvoa, joten mittarin 0 jää payloadiin
        // ja lukitsee käsinsyötön webissä. Puuttuva teho ei lukitse.
        // Payload on raakaa mittaridataa: kerrointa ei sovelleta siihen.
        var kw=meterReading is >0 ? meterReading : manualKw??meterReading;
        var usedManual=manualKw!=null && meterReading is not >0;
        payload["electrical_power_w"]=kw*1000;
        // Sähkömittarin kerroin (sääntö 5) sovelletaan täsmälleen kerran:
        // laskennassa ja näytössä. Lähetettävä ja tallennettava mittausdata
        // on raakaa mittaridataa. Perustelut:
        //  1. Kerroin on projektin tulkintaparametri, ei mittauksen ominaisuus.
        //     Kun kerroin myöhemmin korjataan, vanhat luvut lasketaan uudelleen
        //     oikein, mutta vain jos raakadata on tallessa raakana.
        //  2. Android-tabletti lähettää sähkölukemia raakoina eikä tiedä
        //     kerrointa. Jos PC skaalaa ja tabletti ei, sama projekti näyttää
        //     eri lukuja eri laitteilla.
        //  3. Kaikki laskennat (web, PC ja edge-funktio) käyttävät samaa
        //     sääntöä: kerroin kerran laskennassa ja näytössä.
        // Kerroin koskee vain mitattuja arvoja: käsinsyötetty teho on jo
        // käyttäjän antama oikea luku, joten sitä ei kerrota.
        var scaledReading=meterReading is {} mr ? mr*meterFactor : (double?)null;
        var calcKw=scaledReading is >0 ? scaledReading : manualKw??scaledReading;
        // Sähkön lähde: 1 = ESP32, 2 = Testo, 3 = käsinsyötetty, 4 = Shelly.
        payload["_status_electrical_source"]=kw==null?0:meterKw!=null&&!usedManual?(shellyMeter?4:1):usedManual?3:testoKw!=null?2:0;
        // Sähkötehon peruste (sääntö 4): mitattu, arvioitu ampeereista vai
        // käsinsyötetty. Kerroin on jo huomioitu mitatuissa arvoissa.
        var electricalSource=usedManual?ElectricalSource.Manual
            :meterKw!=null?ElectricalSource.Measured
            :testoKw!=null?(testoValues.GetValueOrDefault("ElectricalPower") is {} tp&&tp>0?ElectricalSource.Measured:ElectricalSource.FromCurrent)
            :ElectricalSource.None;
        // Vaihekohtaiset sähkölukemat. Shelly: a→L1, b→L2, c→L3.
        // Yhdestä vaiheesta ei lähetetä kokonaisvirtaa.
        // Payload on raakaa mittaridataa: kerrointa ei sovelleta näihin.
        if(publishPhases && power!=null) {
            for(var phase=1;phase<=3;phase++) {
                var voltage=power.Values.GetValueOrDefault("u"+phase);
                var current=power.Values.GetValueOrDefault("i"+phase);
                var phasePower=power.Values.GetValueOrDefault("p"+phase);
                var factor=power.Values.GetValueOrDefault("pf"+phase);
                if(voltage!=null)payload["electrical_l"+phase+"_voltage_v"]=voltage;
                if(current!=null)payload["electrical_l"+phase+"_current_a"]=current;
                if(phasePower!=null)payload["electrical_l"+phase+"_power_w"]=phasePower*1000;
                if(factor!=null)payload["electrical_l"+phase+"_power_factor"]=factor;
            }
            if(singlePhase is {} only) {
                payload["_status_electrical_channel"]=only;
                if(!threePhase){payload["electrical_voltage_v"]=power.Values.GetValueOrDefault("u"+only);payload["electrical_power_factor"]=power.Values.GetValueOrDefault("pf"+only);}
                var amps=power.Values.GetValueOrDefault("i"+only);
                if(amps!=null)payload["electrical_current_a"]=amps;
            } else {
                var totalCurrent=power.Values.GetValueOrDefault("i_total");
                if(totalCurrent!=null)payload["electrical_total_current_a"]=totalCurrent;
            }
        }
        var singleClamp=threePhase && !usedManual && (singlePhase!=null || (testoMeter && (testoKw!=null || values.ContainsKey("ElectricalCurrent") || values.ContainsKey("ElectricalPower"))));
        if(singleClamp) payload["_status_electrical_phase_estimate"]=1;
        // Pihtimittarin virta on mitattu vaihe. Sitä ei kerrota √3:lla eikä
        // mittarikertoimella: kerroin on jo tehoarviossa tarkalleen kerran.
        if(testoMeter && values.GetValueOrDefault("ElectricalCurrent") is {} phaseAmps) payload["electrical_current_a"]=phaseAmps;
        // Puolen lämpöteho väliaineen mukaan. Taulukko on sama kuin
        // verkkosovelluksessa: vesi 4,186 kJ/(kg·K) ja 998 kg/m³, glykoli ja
        // keruuliuos pitoisuuden mukaan, ilma 1,006 kJ/(kg·K) ja 1,2 kg/m³.
        SideSample? Side(string prefix,string? medium,MediumOverride? o) {
            var evap=prefix=="Evap";
            var side=evap?"evap":"cond";
            var waterFlow=values.GetValueOrDefault(evap?"WaterFlow":"CondWaterFlow");
            var waterIn=values.GetValueOrDefault(prefix+"InTemperature");
            var waterOut=values.GetValueOrDefault(prefix+"OutTemperature");
            var airFlow=values.GetValueOrDefault(evap?"AirVolumeFlow":"CondAirVolumeFlow");
            var airIn=values.GetValueOrDefault(prefix+"AirInTemperature");
            var airOut=values.GetValueOrDefault(prefix+"AirOutTemperature");
            var waterReady=waterFlow!=null&&waterIn!=null&&waterOut!=null;
            var airReady=airFlow!=null&&airIn!=null&&airOut!=null;
            // Ilman väliainetta valitaan ensin neste ja sitten ilma: paikallinen
            // mittaus ilman projektia ei tiedä väliainetta.
            var useAir=medium is null?!waterReady&&airReady:MediumTable.IsAir(medium);
            var mediumName=medium??(useAir?"air":"water");
            var props=MediumTable.For(mediumName,o);
            if(useAir) {
                if(!airReady) return new SideSample(side,mediumName,props,null,FlowSource.None,null,o?.Known??false);
                var delta=airIn!.Value-airOut!.Value;
                double? power=null;
                var rhi=values.GetValueOrDefault(prefix+"AirInHumidity");var rho=values.GetValueOrDefault(prefix+"AirOutHumidity");
                if(rhi!=null && rho!=null && airIn.Value>-273.15) {
                    // Psykrometria on yhteinen Mollier-kaavion kanssa, joten
                    // ilmapuolen lämpöteho ja kaavion tehot ovat samasta pohjasta.
                    var w1=Psychrometrics.HumidityRatio(airIn.Value,rhi.Value);
                    var w2=Psychrometrics.HumidityRatio(airOut.Value,rho.Value);
                    var h1=w1==null?null:Psychrometrics.AirEnthalpy(airIn.Value,w1.Value);
                    var h2=w2==null?null:Psychrometrics.AirEnthalpy(airOut.Value,w2.Value);
                    var mass=w1==null?null:Psychrometrics.AirMassFlow(airFlow!.Value,airIn.Value,w1.Value);
                    if(h1!=null&&h2!=null&&mass!=null) power=mass.Value*(h1.Value-h2.Value);
                }
                // Ilman kosteutta teho arvioidaan lämpötilaerosta: massa
                // 1,2 kg/m³ ja kuivan ilman lämpökapasiteetti 1,006 kJ/(kg·K).
                if(power==null) power=props.Density*(airFlow!.Value/3600)*props.Cp*delta;
                var source=manualRoles.Contains(evap?"AirVolumeFlow":"CondAirVolumeFlow")?FlowSource.Manual:FlowSource.Measured;
                return new SideSample(side,mediumName,props,airFlow,source,delta,o?.Known??false,power);
            }
            if(!waterReady) return new SideSample(side,mediumName,props,null,FlowSource.None,null,o?.Known??false);
            // Nestevirtaus on l/min (samoin kuin verkkokäyttöliittymässä ja
            // Android-sovelluksessa): massa on l/min jaettuna 60:lla (kg/s) ja
            // lämpöteho on massa · cp · lämpötilaero.
            var waterDelta=waterIn!.Value-waterOut!.Value;
            var waterMass=(waterFlow!.Value/60.0)*(props.Density/1000.0);
            var source2=manualRoles.Contains(evap?"WaterFlow":"CondWaterFlow")?FlowSource.Manual:FlowSource.Measured;
            return new SideSample(side,mediumName,props,waterFlow,source2,waterDelta,o?.Known??false,waterMass*props.Cp*waterDelta);
        }
        var evapSide=Side("Evap",evapMedium,mediumOverrides?.For("evap"));
        var condSide=Side("Cond",condMedium,mediumOverrides?.For("cond"));
        // Alle 0,5 K lämpötilaero on kohinaa: lämpötehoa ei lasketa eikä
        // lähetetä. Sama sääntö kuin verkkosovelluksessa.
        double? Capacity(SideSample? side)=>side is {} s&&s.DeltaK is {} d&&Math.Abs(d)>=CopCalculation.MinDeltaK?s.PowerKw:null;
        payload["evap_air_capacity_kw"]=Capacity(evapSide);payload["cond_air_capacity_kw"]=Capacity(condSide);
        foreach(var k in new[]{"refrigerant_kg","scale_kg","refrigerant_added_kg","refrigerant_recovered_kg"}) payload[k]=null;
        var groups=new Dictionary<string,string[]> {
            ["pressure"]=new[]{"LowPressure","HighPressure"},["refrigerant_temp"]=new[]{"SuctionTemperature","DischargeTemperature","LiquidTemperature","CoilTemperature"},
            ["water_temp"]=new[]{"EvapInTemperature","EvapOutTemperature","CondInTemperature","CondOutTemperature"},["air_temp"]=new[]{"EvapAirInTemperature","EvapAirOutTemperature","CondAirInTemperature","CondAirOutTemperature"}
        };
        foreach(var g in groups) {var assigned=list.Where(i=>g.Value.Contains(i.Role)).ToList();if(assigned.Count==0)continue;payload["_status_"+g.Key+"_total"]=assigned.Count;payload["_status_"+g.Key+"_connected"]=assigned.Count(i=>i.Fresh && i.Channel.Value!=null);}
        // Sähkömittarin yhteys perustuu anturiin, ei tehon saatavuuteen: Testo
        // voi antaa vain vaihevirran, jolloin kokonaistehoa ei voi laskea,
        // mutta mittari on silti yhdistetty.
        var electricalConnected=power!=null || list.Any(i => i.Fresh && i.Channel.Value!=null && !i.Channel.Serial.StartsWith("MANUAL-",StringComparison.Ordinal) && (i.Role=="ElectricalPower"||i.Role=="ElectricalCurrent"||i.Role=="ElectricalVoltage"||i.Role=="ElectricalPowerFactor"));
        payload["_status_electrical_enabled"]=1;payload["_status_electrical_connected"]=electricalConnected ? 1 : 0;
        var calculated=thermo.Calculate(fluid,values,calcKw,compressor,out var reason,highPressureMeasured);
        // COP lasketaan liuospuolesta (sääntö 7): sama luku kuin
        // verkkosovelluksessa. Kylmäainepuolen laskenta jää
        // ristiintarkistukseksi (compressor_cop).
        // Sähköteho on laskennassa skaalattu kertoimella, joten COP on arvio.
        var copResult=CopCalculation.Evaluate(new CopInputs(evapSide,condSide,calcKw*1000,electricalSource,meterFactor,singlePhase!=null));
        calculated["cop"]=copResult.Cop;
        var missing=new[]{"LowPressure","HighPressure","SuctionTemperature","DischargeTemperature","LiquidTemperature"}.Where(k=>values.GetValueOrDefault(k)==null).Select(k=>Roles.Find(k).Label).ToArray();
        hint=(missing.Length>0 ? "Osittainen näyte tallennetaan. Puuttuu: "+string.Join(", ",missing)+". " : "Kylmäpiirin anturit käytettävissä. ")+reason+(copResult.BlockReason!=null?" "+copResult.BlockReason:"");
        Sanitize(payload);Sanitize(calculated);
        var timestamp=now.ToUniversalTime().ToString("O");
        return new(hardwareId+"-"+now.ToUnixTimeMilliseconds()+"-"+Guid.NewGuid().ToString("N")[..6],timestamp,payload,calculated) {
            Assessments=copResult.Observations,
            CopIsEstimate=copResult.IsEstimate,
            CopBlockReason=copResult.BlockReason
        };
    }
    /// <summary>
    /// Suurin sallittu kenttämäärä yhdessä mittauspaketissa.
    ///
    /// Perusmittaukset ovat noin 40 kenttää. Sähkömittarin vaihekentät
    /// (jännite, virta, teho ja tehokerroin kolmelle vaiheelle) nostavat
    /// määrän yli 60:een, joten raja pidetään yli 64:n. Sama raja on
    /// pilvipalvelun ingest-funktiossa, joten lähetettävä paketti hyväksytään
    /// molemmissa päissä.
    /// </summary>
    public const int MaxPayloadFields=128;
    /// <summary>
    /// Kopioi käsinarvoja käyttävän laskennan lähetettävään näytteeseen.
    ///
    /// Payload pysyy raakana mittauksena: käsin syötetty paine tai virtaama
    /// ei siirry siihen. Lasketut kentät (tulistus, COP, massavirta) tulevat
    /// analyysistä, jossa käsinarvot on jo otettu mukaan.
    /// </summary>
    public static Reading WithCalculatedFrom(Reading upload,Reading analysis) {
        foreach(var pair in analysis.calculated)upload.calculated[pair.Key]=pair.Value;
        return upload with {Assessments=analysis.Assessments,CopIsEstimate=analysis.CopIsEstimate,CopBlockReason=analysis.CopBlockReason};
    }
    public static void Sanitize(Dictionary<string,double?> values) {
        if(values.Count>MaxPayloadFields) throw new InvalidOperationException("Mittauspaketissa on yli "+MaxPayloadFields+" kenttää.");
        foreach(var k in values.Keys.ToArray()) if(values[k] is {} v && (!double.IsFinite(v) || Math.Abs(v)>1_000_000)) values[k]=null;
    }
}
