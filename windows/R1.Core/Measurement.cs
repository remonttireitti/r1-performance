using System.Reflection;
using System.Text.Json;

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
    }    public string[] Fluids => tables.RootElement.GetProperty("fluids").EnumerateObject().Select(x=>x.Name).ToArray();
    public Dictionary<string,double?> Calculate(string fluid, Dictionary<string,double?> s, double? powerKw, Compressor compressor, out string reason, bool highPressureMeasured=true, double? directCapacityKw=null, double? heatingCapacityKw=null) {
        var result=new Dictionary<string,double?>();
        foreach(var k in new[]{"cooling_capacity_kw","cop","mass_flow_kg_s","superheat_c","subcooling_c","evap_saturation_c","cond_saturation_c"}) result[k]=null;
        reason="";
        // Korkeapainetta ei mitata: lämpöteho mitataan suoraan puolelta
        // (lämpötilojen ja virtauksen avulla), jolloin COP lasketaan siitä.
        // Kylmäaineen tilaa (tulistus, alijäähdytys) ei voi laskea ilman
        // korkeapainetta, joten se jätetään pois.
        if(!highPressureMeasured && directCapacityKw is {} direct) {
            result["cooling_capacity_kw"]=direct;
            result["cop"]=powerKw is >0 ? direct/powerKw : null;
            if(powerKw is not >0) reason+="COP puuttuu: sähköteho puuttuu tai on nolla. ";
            reason+="Korkeapainetta ei mitata, joten kylmäaineen tilaa ei laskettu. ";
            return result;
        }
        if(!tables.RootElement.GetProperty("fluids").TryGetProperty(fluid,out var t)) {reason="Tuntematon kylmäaine.";return result;}
        var pressures=t.GetProperty("pBarAbs").EnumerateArray().Select(x=>x.GetDouble()).ToArray();
        var hasLow=s.GetValueOrDefault("LowPressure")!=null;var hasHigh=s.GetValueOrDefault("HighPressure")!=null;var pl=s.GetValueOrDefault("LowPressure").GetValueOrDefault()+1.01325;var ph=s.GetValueOrDefault("HighPressure").GetValueOrDefault()+1.01325;
        if(hasLow&&(pl<pressures[0]||pl>pressures[^1]) || hasHigh&&(ph<pressures[0]||ph>pressures[^1])) reason="Varoitus: paine on kylmäainetaulukon ulkopuolella. ";
        int Index(double p) => Math.Clamp((int)((p-pressures[0])/(pressures[1]-pressures[0])),0,pressures.Length-1);
        var pi=Index(pl); var ci=Index(ph);
        var teValue=hasLow?SaturationAtGauge(fluid,pl-1.01325,false):null;var tcValue=hasHigh?SaturationAtGauge(fluid,ph-1.01325,true):null;
        var te=teValue??double.NaN;var tc=tcValue??double.NaN;
        var shPartial=s.GetValueOrDefault("SuctionTemperature")-teValue;var scPartial=tcValue-s.GetValueOrDefault("LiquidTemperature");
        result["superheat_c"]=shPartial;result["subcooling_c"]=scPartial;result["evap_saturation_c"]=teValue;result["cond_saturation_c"]=tcValue;
        if(new[]{"LowPressure","HighPressure","SuctionTemperature","DischargeTemperature","LiquidTemperature"}.Any(k=>s.GetValueOrDefault(k)==null)){reason+="COP puuttuu: kylmäpiirin 2 painetta ja 3 lämpötilaa eivät ole kaikki käytettävissä.";return result;}
        if(teValue==null||tcValue==null){reason+="Paine on kylmäainetaulukon ulkopuolella. Laskentaa ei ekstrapoloida.";return result;}
        var sh=shPartial!.Value;var sc=scPartial!.Value;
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
        // Lämpöpumpussa COP lasketaan hyödyllisestä tehosta: lämmitystilassa
        // lämpötehosta (lauhduttimen puolelta mitattuna) ja jäähdytystilassa
        // jäähdytystehosta. Sama sääntö kuin verkkokäyttöliittymässä.
        var useful=heatingCapacityKw is >0 ? heatingCapacityKw.Value : cooling;
        result["cop"]=powerKw is >0 ? useful/powerKw : null;
        if(heatingCapacityKw is >0) reason+="COP on laskettu lämpötehosta (lämmitystoiminto). ";
        if(powerKw is not >0) reason+="COP puuttuu: sähköteho puuttuu tai on nolla.";
        return result;
    }
    public static double Polynomial(double[] c,double te,double tc) => c[0]+c[1]*te+c[2]*tc+c[3]*te*te+c[4]*te*tc+c[5]*tc*tc+c[6]*te*te*te+c[7]*tc*te*te+c[8]*te*tc*tc+c[9]*tc*tc*tc;
}
public record Input(Channel Channel, string Role, bool Fresh, double? DuctAreaM2=null);
public record Reading(string sample_id, string recorded_at, Dictionary<string,double?> payload, Dictionary<string,double?> calculated);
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
    public const string AppVersion="1.0.46";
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
        ["LowPressure"]="p_low_barg",["HighPressure"]="p_high_barg",["SuctionTemperature"]="t_suction_c",["DischargeTemperature"]="t_discharge_c",["LiquidTemperature"]="t_liquid_c",["CoilTemperature"]="t_coil_c",["EvapCoilTemperature"]="evap_coil_c",["CondCoilTemperature"]="cond_coil_c",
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
        ["SuctionTemperature"]="t_suction_c",["DischargeTemperature"]="t_discharge_c",["LiquidTemperature"]="t_liquid_c",["CoilTemperature"]="t_coil_c",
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
    /// Teston mitattu sähköteho (kW), aina yhden vaiheen watteina.
    ///
    /// Ensisijaisesti Teston oma tehokanava. Jos sitä ei ole, teho lasketaan
    /// vaiheen arvoista: P = U · I · cos φ. Jännite ja tehokerroin otetaan
    /// Testolta, ja jos niitä ei ole, käytetään mittarin vaihe 1:n arvoja.
    ///
    /// 3-vaiheprojektissa pihti mittaa vain yhden vaiheen. Tehoa ei kerrota
    /// eikä muunneta kokonaistehoksi: web olettaa vaiheet tasapainoon.
    /// Parametri threePhase pidetään kutsujen takia, mutta se ei muuta tulosta.
    /// </summary>
    public static double? TestoPowerKw(Dictionary<string,double?> values,PowerData? power,bool threePhase) {
        _=threePhase;
        double? phase=values.GetValueOrDefault("ElectricalPower")/1000.0;
        if(phase!=null) return phase;
        var amps=values.GetValueOrDefault("ElectricalCurrent");
        var volts=values.GetValueOrDefault("ElectricalVoltage")??power?.Values.GetValueOrDefault("u1");
        if(amps==null||volts==null) return null;
        var factor=values.GetValueOrDefault("ElectricalPowerFactor")??power?.Values.GetValueOrDefault("pf1")??R1PowerFactorDefault;
        return volts*amps*factor/1000.0;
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
    /// Rakentaa mittauspaketin.
    ///
    /// Monipisteisen kokoonpanon paikkojen arvot lisätään omalla
    /// mittausavaimellaan (esim. t_suction_2_c), jotta web osaa sitoa ne
    /// omaan paikkaan. Paikan arvo on aina klassisen rooliarvon päällä,
    /// koska kokoonpano on webin totuus.
    /// </summary>
    public Reading Build(string hardwareId, IEnumerable<Input> input, PowerData? power, bool threePhase, string fluid, Compressor compressor, DateTimeOffset now, out string hint, bool highPressureMeasured=true, bool heatingMode=false, string? electricalMeter=null, IEnumerable<(SetupSlot Slot,double Value)>? slotValues=null) {
        var list=input.ToList();var values=new Dictionary<string,double?>();
        foreach(var i in list.Where(x=>x.Fresh && x.Role!="None" && x.Channel.Value!=null)) values[i.Role]=i.Channel.Value;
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
            } else if(!threePhase) meterKw=power.Values.GetValueOrDefault("p1")??power.EffectiveKw(false);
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
        var kw=meterReading is >0 ? meterReading : manualKw??meterReading;
        var usedManual=manualKw!=null && meterReading is not >0;
        payload["electrical_power_w"]=kw*1000;
        // Sähkön lähde: 1 = ESP32, 2 = Testo, 3 = käsinsyötetty, 4 = Shelly.
        payload["_status_electrical_source"]=kw==null?0:meterKw!=null&&!usedManual?(shellyMeter?4:1):usedManual?3:testoKw!=null?2:0;
        // Vaihekohtaiset sähkölukemat. Shelly: a→L1, b→L2, c→L3.
        // Yhdestä vaiheesta ei lähetetä kokonaisvirtaa.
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
                var amps=power.Values.GetValueOrDefault("i"+only);
                if(amps!=null)payload["electrical_current_a"]=amps;
            } else {
                var totalCurrent=power.Values.GetValueOrDefault("i_total");
                if(totalCurrent!=null)payload["electrical_total_current_a"]=totalCurrent;
            }
        }
        var singleClamp=threePhase && !usedManual && (singlePhase!=null || (testoMeter && (testoKw!=null || values.ContainsKey("ElectricalCurrent") || values.ContainsKey("ElectricalPower"))));
        if(singleClamp) payload["_status_electrical_phase_estimate"]=1;
        double? Capacity(string prefix) {
            var water=values.GetValueOrDefault(prefix=="Evap" ? "WaterFlow" : "CondWaterFlow");
            var tin=values.GetValueOrDefault(prefix+"InTemperature");var tout=values.GetValueOrDefault(prefix+"OutTemperature");
            // Nestevirtaus on l/min (samoin kuin verkkokäyttöliittymässä ja
            // Android-sovelluksessa): massa on l/min jaettuna 60:lla (kg/s) ja
            // lämpöteho on massa * 4,18 kJ/kgK * lämpötilaero.
            if(water!=null && tin!=null && tout!=null) return water/60*4.18*(tin-tout);
            var flow=values.GetValueOrDefault(prefix=="Evap" ? "AirVolumeFlow" : "CondAirVolumeFlow");
            tin=values.GetValueOrDefault(prefix+"AirInTemperature"); tout=values.GetValueOrDefault(prefix+"AirOutTemperature");
            if(flow==null || tin==null || tout==null) return null;
            var rhi=values.GetValueOrDefault(prefix+"AirInHumidity");var rho=values.GetValueOrDefault(prefix+"AirOutHumidity");
            if(rhi!=null && rho!=null && tin>-273.15) {
                // Psykrometria on yhteinen Mollier-kaavion kanssa, joten
                // ilmapuolen lämpöteho ja kaavion tehot ovat samasta pohjasta.
                var w1=Psychrometrics.HumidityRatio(tin.Value,rhi.Value);
                var w2=Psychrometrics.HumidityRatio(tout.Value,rho.Value);
                var h1=w1==null?null:Psychrometrics.AirEnthalpy(tin.Value,w1.Value);
                var h2=w2==null?null:Psychrometrics.AirEnthalpy(tout.Value,w2.Value);
                var mass=w1==null?null:Psychrometrics.AirMassFlow(flow.Value,tin.Value,w1.Value);
                if(h1!=null&&h2!=null&&mass!=null) return mass.Value*(h1.Value-h2.Value);
            }
            // Ilman kosteutta teho arvioidaan lämpötilaerosta: massa 1,2 kg/m³
            // ja kuivan ilman lämpökapasiteetti 1,005 kJ/(kg·K).
            return flow/3600*1.2*1.005*(tin-tout);
        }
        payload["evap_air_capacity_kw"]=Capacity("Evap");payload["cond_air_capacity_kw"]=Capacity("Cond");
        // Lämpöteho mitataan suoraan valitun toiminnon puolelta: lämmityksessä
        // lauhduttimen puolelta (kuuma kaasu luovuttaa lämpöä lämmityspiiriin),
        // jäähdytyksessä höyrystimen puolelta.
        // Lauhdutuspuolen lämpöteho on itseisarvolta negatiivinen (ilma lämpiää),
        // joten se otetaan itseisarvona.
        var directCapacity=heatingMode?Math.Abs(payload["cond_air_capacity_kw"]??0):Math.Abs(payload["evap_air_capacity_kw"]??0);
        double? measuredCapacity=directCapacity==0?null:directCapacity;
        // Lämmitystilassa hyödyllinen teho on lauhduttimen puolen lämpöteho.
        // Se välitetään laskentaan, jotta COP lasketaan lämmitystehosta eikä
        // höyrystimen puolesta (sama sääntö kuin verkkokäyttöliittymässä).
        double? heatingCapacity=heatingMode&&measuredCapacity is >0?measuredCapacity:null;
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
        var calculated=thermo.Calculate(fluid,values,kw,compressor,out var reason,highPressureMeasured,measuredCapacity,heatingCapacity);
        var missing=new[]{"LowPressure","HighPressure","SuctionTemperature","DischargeTemperature","LiquidTemperature"}.Where(k=>values.GetValueOrDefault(k)==null).Select(k=>Roles.Find(k).Label).ToArray();
        hint=(missing.Length>0 ? "Osittainen näyte tallennetaan. Puuttuu: "+string.Join(", ",missing)+". " : "Kylmäpiirin anturit käytettävissä. ")+reason;
        Sanitize(payload);Sanitize(calculated);
        var timestamp=now.ToUniversalTime().ToString("O");
        return new(hardwareId+"-"+now.ToUnixTimeMilliseconds()+"-"+Guid.NewGuid().ToString("N")[..6],timestamp,payload,calculated);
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
    public static void Sanitize(Dictionary<string,double?> values) {
        if(values.Count>MaxPayloadFields) throw new InvalidOperationException("Mittauspaketissa on yli "+MaxPayloadFields+" kenttää.");
        foreach(var k in values.Keys.ToArray()) if(values[k] is {} v && (!double.IsFinite(v) || Math.Abs(v)>1_000_000)) values[k]=null;
    }
}
