using System.Text.Json;
namespace R1.Core;
public sealed record CircuitNode(string Id,string Kind,string Leg,double Order,string? Variant=null);
public static class CircuitDocument {
    public static List<CircuitNode> Defaults()=>new(){new("evap","evaporator","evaporator",0),new("comp","compressor","suction",50),new("cond","condenser","condenser",0),new("valve","expansion_valve","liquid",40,"txv")};
    public static List<CircuitNode> Parse(JsonElement root) {
        if(root.ValueKind!=JsonValueKind.Object || !root.TryGetProperty("nodes",out var nodes) || nodes.ValueKind!=JsonValueKind.Array || nodes.GetArrayLength()==0)return Defaults();
        var result=new List<CircuitNode>();var kinds=new[]{"compressor","evaporator","condenser","expansion_valve","solenoid","receiver","filter_drier","suction_filter"};
        foreach(var item in nodes.EnumerateArray()) {
            if(item.ValueKind!=JsonValueKind.Object)continue;
            string S(string key)=>item.TryGetProperty(key,out var x) ? x.ToString() : "";
            var kind=S("kind");var leg=S("leg");if(!kinds.Contains(kind) || !new[]{"suction","discharge","liquid","evaporator","condenser"}.Contains(leg))continue;
            var id=S("id");var validOrder=double.TryParse(S("order"),System.Globalization.NumberStyles.Float,System.Globalization.CultureInfo.InvariantCulture,out var number)&&double.IsFinite(number);result.Add(new(string.IsNullOrWhiteSpace(id)?kind+"-"+result.Count:id,kind,leg,validOrder?number:result.Count,kind=="expansion_valve"&&S("variant")!="eev"?"txv":S("variant")));
        }
        foreach(var n in Defaults())if(!result.Any(x=>x.Kind==n.Kind))result.Add(n);return result;
    }
    /// <summary>
    /// Piiridokumentti mittauskokoonpanon mukaan (sama kuin webissä).
    ///
    /// Keskuskoneikossa dokumenttiin tulee yksi solmu jokaiselle kompressorille ja
    /// höyrystinelle sekä paisuntaventtiili jokaiselle höyrystinelle. Lisäksi
    /// mukaan tulee yhteinen kuivain ja jokaiselle höyrystinelle oma
    /// magneettiventtiili, jotta höyrystimet voi sulkea erikseen.
    /// </summary>
    public static List<CircuitNode> ForSetup(MeasurementSetup setup){
        if(!setup.IsMulti)return Defaults();
        var result=new List<CircuitNode>();
        var evaps=Math.Clamp(setup.Evaporators,1,MeasurementSetup.MaxEvaporators);
        var comps=Math.Clamp(setup.Compressors,1,MeasurementSetup.MaxCompressors);
        for(var index=1;index<=evaps;index++)result.Add(new($"evap-{index}","evaporator","evaporator",index));
        for(var index=1;index<=comps;index++)result.Add(new($"comp-{index}","compressor","suction",50+index));
        result.Add(new("cond","condenser","condenser",0));
        // Kuivain on yhteinen: se istuu yhteisellä nestelinjalla.
        result.Add(new("drier","filter_drier","liquid",20));
        for(var index=1;index<=evaps;index++){
            // Magneettiventtiili on jokaisella höyrystimmellä oma.
            result.Add(new($"solenoid-{index}","solenoid","liquid",30+index));
            result.Add(new($"valve-{index}","expansion_valve","liquid",40+index,"txv"));
        }
        return result;
    }
}
public sealed class ProjectConfiguration {
    public string Id {get;init;}="";public string Name {get;init;}="";public string Fluid {get;init;}="";public string Equipment {get;init;}="";public string? OperatingMode {get;init;}
    public string EvapSide {get;init;}="air";public string CondSide {get;init;}="water";public bool ElectricalEnabled {get;init;}=true;
    /// <summary>
    /// Projektiin valittu kompressori katalogista (uuid).
    ///
    /// Valinta tehdään verkkokäyttöliittymässä. Mittausasema lukee
    /// kompressorin tiedot katalogista ja käyttää niitä massavirran laskentaan.
    /// </summary>
    public string? CompressorModelId {get;init;}
    /// <summary>
    /// Kompressorin laskentatiedot.
    ///
    /// Täytetään katalogista projektin `compressor_model_id` -tunnisteen
    /// perusteella. Tyhjä valmistaja tarkoittaa, ettei kompressoria ole.
    /// </summary>
    public Compressor Compressor {get;set;}=new();
    public int? SupplyPhase {get;init;}
    /// <summary>
    /// Projektin sähkömittari: "esp32", "testo" tai "shelly_pro_3em"
    /// (null, jos ei ole asetettu).
    ///
    /// Valinta tehdään PC-sovelluksessa, koska web ei ole lähiverkossa.
    /// PC kirjoittaa kentät electrical_meter ja electrical_meter_host.
    /// Syöttövaihe (supply_phase) tulee webistä ja PC vain lukee sen.
    /// ESP32 ja Shelly mittaavat vaiheet erikseen. Testo mittaa yhden vaiheen.
    /// </summary>
    public string? ElectricalMeter {get;init;}
    /// <summary>
    /// Sähkömittarin osoite lähiverkossa (Shelly Pro 3EM:n IP-osoite).
    ///
    /// Tyhjä arvo tarkoittaa, ettei mittarille ole osoitetta: silloin
    /// mittausasema ei voi lukea Shellyn lukemia.
    /// </summary>
    public string? ElectricalMeterHost {get;init;}
    public int ElectricalMeterChannel {get;init;}=1;
    /// <summary>
    /// Sähkömittarin kerroin (sääntö 5).
    ///
    /// Kerroin kertoo, minkä verralla mitatut sähköt suurennetaan. Mitatut
    /// tehot ja virrat kerrotaan ennen laskentaa; jännitteitä ei kerrota.
    /// Oletus on 1. Puuttuva sarake ei kaata projektin lukea.
    /// </summary>
    public double ElectricalMeterFactor {get;init;}=1;
    /// <summary>
    /// Väliaineen korjausarvot projektista (medium_overrides).
    ///
    /// Korjausarvot ylittävät väliaineen oletusarvot: cp, tiheys ja
    /// glykoliseoksen pitoisuus. Puuttuva sarake ei kaata projektin lukea.
    /// </summary>
    public MediumOverrides MediumOverrides {get;init;}=MediumOverrides.Default;
    /// <summary>PC:n mittarivalinnat. null = ei mittaria.</summary>
    public static readonly (string? Code,string Label)[] ElectricalMeterChoices=new (string?,string)[]{(null,"Ei mittaria"),("esp32","ESP32-mittasalkku"),("testo","Testo (1 vaihe)"),("shelly_pro_3em","Shelly EM3 / Pro 3EM")};
    public static string? ElectricalMeterCode(string? label){foreach(var choice in ElectricalMeterChoices)if(choice.Label==label)return choice.Code;return null;}
    public static string ElectricalMeterChoiceLabel(string? code){foreach(var choice in ElectricalMeterChoices)if(choice.Code==code)return choice.Label;return "Ei mittaria";}
    /// <summary>Sähkömittarin kuvaus käyttöliittymää varten.</summary>
    public string ElectricalMeterLabel=>ElectricalMeter switch {
        "esp32"=>"ESP32-mittasalkku (mittaa kaikki kolme vaihetta)",
        "testo"=>"Teston pihtiamperimittari (mittaa yhden vaiheen)",
        "shelly_pro_3em"=>"Shelly EM3 / Pro 3EM (mittaa kaikki kolme vaihetta)",
        _=>"mittaria ei ole asetettu"
    };
    /// Mitataanko kylmäaineen korkeapaine. null = ei asetettu.
    public bool? HighPressureMeasured {get;init;}
    /// <summary>
    /// Onko Mollier-kaavio lisätty projektiin. null = ei asetettu.
    ///
    /// Valinta tehdään verkkokäyttöliittymässä projektin asetuksista, koska
    /// kaavion käyttöönotto on projektin päätös eikä mittausaseman asetus.
    /// Puuttuva sarake ei kaata projektin lukea, joten arvo jää nulliksi.
    /// </summary>
    public bool? MollierEnabled {get;init;}
    /// <summary>
    /// Mitataanko ilman kosteutta Mollier-kaaviota varten. null = ei asetettu.
    ///
    /// Kaavio tarvitsee tulo- ja puhallusilman suhteellisen kosteuden, joten
    /// ilman kosteusmittausta kaaviota ei voi piirtää.
    /// </summary>
    public bool? MollierHumidityMeasured {get;init;}
    /// <summary>
    /// Voiko Mollier-kaavion piirtää tässä projektissa.
    ///
    /// Kaavio vaatii sekä käyttöönoton projektissa että ilman kosteuden
    /// mittauksen.
    /// </summary>
    public bool MeasuresMollier=>MollierEnabled==true&&MollierHumidityMeasured==true;
    /// <summary>Onko jokin lämmönsiirtimen puolista ilmaa.</summary>
    public bool HasAirSide=>EquipmentSides.IsAir(EvapSide)||EquipmentSides.IsAir(CondSide);
    /// <summary>
    /// Mittausprofiili, joka on valittu verkkokäyttöliittymässä.
    ///
    /// Mittausasema seuraa valintaa eikä voi muuttaa sitä. Tyhjä arvo
    /// tarkoittaa, ettei valintaa ole tehty: silloin laite määrää profiilin
    /// laitetyypin mukaan.
    /// </summary>
    public string? MeasurementProfileId {get;init;}
    /// <summary>Käyttäjä on merkinnyt projektin pump down -tilaan webissä.</summary>
    public bool PumpDown {get;init;}
    /// <summary>measurement | recovery | tightness | vacuum. Puuttuva on suoritusmittaus.</summary>
    public string? ProjectKind {get;init;}
    public PressureTest.Baseline? TestBaseline {get;init;}
    public PressureTest.Channels TestChannels {get;init;}=new(true,false);
    public Dictionary<string,string> TestSensorLabels {get;init;}=new();
    public bool IsPressureTest=>PressureTest.IsTestKind(ProjectKind);
    public PressureTest.Kind? TestKind=>PressureTest.KindOf(ProjectKind);
    /// <summary>Mittausprofiili, jota tässä mittauksessa käytetään.</summary>
    public MeasurementProfile MeasurementProfile=>MeasurementProfiles.For(Equipment,HighPressureMeasured,MeasurementProfileId,OperatingMode);
    /// Onko laite ilma-ilmalämpöpumppu (ILP), jossa korkeapaine jää usein
    /// mittaamatta.
    public bool IsAirHeatPump=>Equipment is "air_to_air_hp";
    /// <summary>
    /// Lämmitystilan valinta kuuluu vain ilmalämpöpumpulle (ILP, ilma-ilma).
    /// VILP:lle ja MLP:lle valinta ei näy.
    /// </summary>
    public bool AllowsHeatingMode=>Equipment=="air_to_air_hp";
    /// <summary>
    /// Käsin valittu toimintatila projektista.
    ///
    /// Tyhjä arvo tarkoittaa automaattista tunnistusta: tila ratkaistaan
    /// kylmäaineen ja ilman lämpötiloista. Käsin valittu tila ohjaa laskennan
    /// ja voittaa automaattisen tunnistuksen.
    /// </summary>
    public string? ManualOperatingMode=>IlpOperatingMode.Manual(OperatingMode);
    /// <summary>Onko toimintatila automaattisesti tunnistettava.</summary>
    public bool AutoOperatingMode=>IlpOperatingMode.IsAuto(OperatingMode);
    /// <summary>
    /// Onko laite lämpöpumppu.
    ///
    /// Lämpöpumpussa COP lasketaan hyödyllisestä tehosta: lämmitystilassa
    /// lämpötehosta ja jäähdytystilassa jäähdytystehosta.
    /// </summary>
    public bool IsHeatPump=>Equipment is "air_to_water_hp" or "water_to_air_hp" or "ground_source_hp"
        or "exhaust_air_hp" or "air_to_air_hp" or "water_to_water_hp";
    /// Mitataanko korkeapaine tässä mittauksessa.
    public bool MeasuresHighPressure=>HighPressureMeasured ?? !IsAirHeatPump;
    /// <summary>
    /// Projektiin käsin tallennetut mittauspisteet (avain = mittausavain).
    ///
    /// Nämä täydentävät antureita: arvoa käytetään vain, kun mittarilta ei
    /// tule lukemaa. Käyttäjän sovellukseen syöttämä arvo voittaa nämä.
    /// </summary>
    public Dictionary<string,double> ManualPoints {get;set;}=new();
    /// <summary>
    /// Lämmitys- ja keruupiirin valinnat projektista (web-käyttöliittymän
    /// `hydronic`-sarake). Kaavio piirtyy näiden valintojen mukaan.
    /// </summary>
    public HydronicOptions Hydronic {get;init;}=HydronicOptions.Default;
    public JsonElement Circuit {get;init;}
    /// <summary>
    /// Mittauskokoonpano projektista (web on totuus).
    ///
    /// Puuttuva sarake ei kaata projektin lukea: silloin käytetään oletus,
    /// joka on yksi piiri ilman paikkoja, ja mittausasema käyttää klassista
    /// roolisidontaa.
    /// </summary>
    public MeasurementSetup Setup {get;init;}=MeasurementSetup.Default;
    /// <summary>
    /// Siirrettävä kaavion sijoittelu (web tallentaa sen piiridokumenttiin).
    /// null = tavallinen yhden silmukan piirustus.
    /// </summary>
    public PortableLayout? Layout {get;init;}
    public List<CircuitNode> Nodes=>Setup.IsMulti?CircuitDocument.ForSetup(Setup):CircuitDocument.Parse(Circuit);
    /// <summary>
    /// Mittauspisteet, joita täydellinen analyysi tarvitsee tässä kokoonpanossa.
    ///
    /// Lista on sama kuin verkkokäyttöliittymän analyysin vaatimukset: kylmäaine-
    /// puolen viisi lukemaa sekä höyrystimen ja lauhduttimen lämpötilat ja
    /// virtaama. Puuttuvia arvoja ei korvata, mutta ne on sanottava ääneen, jotta
    /// arviosta tiedetään, mikä osa analyysista jäi tekemättä.
    /// </summary>
    public IReadOnlyList<(string Key,string Label)> RequiredMeasurements=>RequiredMeasurementsFor(OperatingMode=="heating");
    /// <summary>
    /// Mittauspisteet, joita täydellinen analyysi tarvitsee käytössä olevassa
    /// tilassa.
    ///
    /// ILP:n automaattisessa tilassa tila vaihtuu mittauksen aikana, joten
    /// vaatimukset lasketaan sen hetken tilan mukaan eikä projektin tallennetun
    /// valinnan mukaan.
    /// </summary>
    /// <param name="heating">Onko laite lämmitystilassa.</param>
    public IReadOnlyList<(string Key,string Label)> RequiredMeasurementsFor(bool heating) {
        if(IsAirHeatPump) {
            return new List<(string,string)> {
                (heating?"p_high_barg":"p_low_barg",heating?"korkeapaine":"imupaine"),
                (heating?"t_discharge_c":"t_expansion_out_c",heating?"kuumakaasu · kylmäaine paluu":"kylmäaine meno paisuntaventtiilin jälkeen"),
                (heating?"t_liquid_c":"t_suction_c",heating?"lauhduttimen paluu · kylmäaine meno":"imuputken paluu"),
                ("evap_air_in_c",heating?"ulkoyksikön imu":"sisäyksikön imu"),
                ("evap_air_out_c",heating?"ulkoyksikön puhallus":"sisäyksikön puhallus"),
                ("cond_air_in_c",heating?"sisäyksikön imu":"ulkoyksikön imu"),
                ("cond_air_out_c",heating?"sisäyksikön puhallus":"ulkoyksikön puhallus"),
                (heating?"cond_airflow_m3h":"evap_airflow_m3h","sisäyksikön ilmamäärä"),
            };
        }
            var list=new List<(string,string)> {
                ("p_low_barg","imupaine"),
                ("t_suction_c","imukaasu"),
                ("t_discharge_c","kuumakaasu"),
                ("t_liquid_c","nestelinja"),
            };
            if(MeasuresHighPressure)list.Add(("p_high_barg","korkeapaine"));
            var evapAir=EquipmentSides.IsAir(EvapSide);
            list.Add((evapAir?"evap_air_in_c":"evap_in_c",evapAir?"höyrystimen ilma sisään":"höyrystimen neste sisään"));
            list.Add((evapAir?"evap_air_out_c":"evap_out_c",evapAir?"höyrystimen ilma ulos":"höyrystimen neste ulos"));
            list.Add((evapAir?"evap_airflow_m3h":"evap_flow",evapAir?"höyrystimen ilmanvirtaus":"höyrystimen nestevirtaus"));
            var condAir=EquipmentSides.IsAir(CondSide);
            list.Add((condAir?"cond_air_in_c":"cond_in_c",condAir?"lauhduttimen ilma sisään":"lauhduttimen neste sisään"));
            list.Add((condAir?"cond_air_out_c":"cond_out_c",condAir?"lauhduttimen ilma ulos":"lauhduttimen neste ulos"));
            list.Add((condAir?"cond_airflow_m3h":"cond_flow",condAir?"lauhduttimen ilmanvirtaus":"lauhduttimen nestevirtaus"));
            // Monipisteisessä kokoonpanossa sama tehtävä toistuu jokaisella
            // kompressorilla ja höyrystimellä, joten vaatimukset laajenevat.
            // Paineavaimet lisätään vain kerran, koska paine on yhteinen.
            if(Setup.IsMulti)foreach(var slot in Setup.Slots) {
                if(string.IsNullOrWhiteSpace(slot.Key))continue;
                if(list.Any(x=>x.Item1==slot.Key))continue;
                list.Add((slot.Key,slot.Label));
            }
            return list;
    }
    /// <summary>
    /// Onko rooli tässä kokoonpanossa käytössä.
    ///
    /// Monipisteisessä kokoonpanossa vanhat roolit (esim. SuctionTemperature)
    /// ovat yhä kelvollisiä: ne toimivat fallbackina, kun paikalle ei ole
    /// sidontaa.
    /// </summary>
    public bool IsRelevantRole(string role) {
        var evapAir=EquipmentSides.IsAir(EvapSide);var condAir=EquipmentSides.IsAir(CondSide);
        // ILP:n sisäkennolla ei ole luotettavaa lämpötila-anturia, joten T7 ja
        // T8 eivät ole ILP:n mittauspisteitä. Muille laitetyypeille ne ovat
        // ennellaan, joten rajaus tehdään vain ILP:n kohdalla.
        if(IsAirHeatPump&&role is "IlpIndoorCoilStartTemperature" or "IlpIndoorCoilEndTemperature")return false;
        if(role=="ElectricalPower"&&!ElectricalEnabled)return false;
        if((role.StartsWith("EvapAir")||role is "AirVelocity" or "AirVolumeFlow")&&!evapAir)return false;
        if((role.StartsWith("CondAir")||role=="CondAirVelocity")&&!condAir)return false;
        if((role is "EvapInTemperature" or "EvapOutTemperature" or "WaterFlow")&&evapAir)return false;
        if((role is "CondInTemperature" or "CondOutTemperature" or "CondWaterFlow")&&condAir)return false;
        // Lämmitys- ja keruupiirin pisteet ovat vain niissä piireissä, jotka
        // kyseiselle laiteelle kuuluvat (sama politiikka kuin webissä).
        var policy=HydronicAnchored.Policy(Equipment);
        if((role is "HeatSupplyTemperature" or "HeatReturnTemperature" or "HeatCircuitFlow")&&!policy.Heating)return false;
        if(role=="HeatFlow"&&!policy.Collection)return false;
        if(role=="DhwSupplyTemperature"&&!Hydronic.DhwTank)return false;
        return true;
    }
    public static ProjectConfiguration Parse(JsonElement row) {
        string S(string key)=>row.TryGetProperty(key,out var x) && x.ValueKind!=JsonValueKind.Null ? x.ToString() : "";
        var phase=S("supply_phase");int? supply=phase is "1" or "single_phase" or "single" ? 1 : phase is "3" or "three_phase" or "three" ? 3 : null;
        var meter=S("electrical_meter");string? electricalMeter=meter is "esp32" or "testo" or "shelly_pro_3em"?meter:null;
        // Mittarin osoite lähiverkossa (Shelly Pro 3EM). Tyhjä arvo on sama
        // kuin ei osoitetta: silloin mittaria ei voi lukea.
        var meterHost=S("electrical_meter_host");
        // Sähkömittarin kerroin (sääntö 5). Puuttuva sarake (migraatio ei ole
        // ajettu) ei saa kaata projektin lukea: silloin kerroin on 1.
        var meterFactor=row.TryGetProperty("electrical_meter_factor",out var factorRow)&&factorRow.ValueKind==JsonValueKind.Number&&factorRow.TryGetDouble(out var factor)&&double.IsFinite(factor)&&factor>0?factor:1.0;
        // Väliaineen korjausarvot (medium_overrides). Puuttuva sarake ei saa
        // kaata projektin lukea, joten korjaukset ovat tyhjät.
        var mediumOverrides=MediumOverrides.Parse(row.TryGetProperty("medium_overrides",out var mediumRow)?mediumRow:null);
        bool? highPressure=row.TryGetProperty("high_pressure_measured",out var high)&&high.ValueKind==JsonValueKind.True?true:high.ValueKind==JsonValueKind.False?false:null;
        // Mollier-kaavion asetukset luetaan projektista. Puuttuva sarake
        // (migraatio ei ole ajettu) ei saa kaata projektin lukea, joten
        // arvot jäävät nulliksi ja kaaviota ei piirretä.
        bool? mollierEnabled=row.TryGetProperty("mollier_enabled",out var mollier)&&mollier.ValueKind==JsonValueKind.True?true:mollier.ValueKind==JsonValueKind.False?false:null;
        bool? mollierHumidity=row.TryGetProperty("mollier_humidity_measured",out var humidity)&&humidity.ValueKind==JsonValueKind.True?true:humidity.ValueKind==JsonValueKind.False?false:null;
        // Mittausprofiili luetaan projektista. Puuttuva sarake (migraatio ei
        // ole ajettu) ei saa kaata projektin lukea, joten arvo jätetään
        // tyhjäksi ja laite määrää profiilin itse.
        var profile=S("measurement_profile");string? measurementProfile=profile is "full_circuit" or "refrigeration_plant" or "split_cooling" or "split_heating"?profile:null;
        var operatingMode=S("operating_mode");if(operatingMode is not "cooling" and not "heating" and not "auto")operatingMode=null;
        var fluid=Refrigerants.Normalize(S("refrigerant"));
        var pumpDown=row.TryGetProperty("pump_down",out var pump)&&(pump.ValueKind==JsonValueKind.True||pump.ValueKind==JsonValueKind.String&&pump.ToString() is "true" or "1"||pump.ValueKind==JsonValueKind.Number&&pump.TryGetDouble(out var pumpNumber)&&pumpNumber!=0);
        // Kompressorin laskentatiedot haetaan katalogista projektin
        // `compressor_model_id` -tunnisteen perusteella.
        string? modelId=row.TryGetProperty("compressor_model_id",out var idRow)&&idRow.ValueKind!=JsonValueKind.Null?idRow.ToString():null;
        var compressor=new Compressor{Refrigerant=fluid};
        compressor.Refrigerant=fluid;var equipment=S("equipment_type");var sides=EquipmentSides.Resolve(equipment,S("evap_side_type"),S("cond_side_type"));
        var manualPoints=new Dictionary<string,double>();
        if(row.TryGetProperty("manual_points",out var points)&&points.ValueKind==JsonValueKind.Object)foreach(var point in points.EnumerateObject())if(point.Value.ValueKind==JsonValueKind.Number&&point.Value.TryGetDouble(out var number)&&double.IsFinite(number))manualPoints[point.Name]=number;
        // Vanha sarakkeen virtaama on sama tieto kuin manual_points.evap_flow.
        // 0,00 ei ole syötetty virtaama, joten sitä ei näytetä.
        double? FlowColumn(string key)=>row.TryGetProperty(key,out var cell)&&cell.ValueKind==JsonValueKind.Number&&cell.TryGetDouble(out var flow)&&double.IsFinite(flow)?flow:null;
        ProjectManual.ApplyLegacyFlows(manualPoints,FlowColumn("evap_flow_l_min"),FlowColumn("cond_flow_l_min"));
        var hydronic=row.TryGetProperty("hydronic",out var hydronicRow)?HydronicAnchored.ParseOptions(hydronicRow):HydronicOptions.Default;
        // Mittauskokoonpano ja kaavion sijoittelu luetaan projektista. Puuttuva
        // sarake ei saa kaata projektin lukea, joten ne jätetään oletukseen.
        var setup=MeasurementSetup.Parse(row.TryGetProperty("measurement_setup",out var setupRow)?setupRow:null);
        var circuit=row.TryGetProperty("circuit",out var circuitRow)?circuitRow:default;
        var layout=PortableLayout.Parse(circuit);
        // Tiiveys- ja tyhjiöintikokeen kentät. Puuttuva sarake (migraatio ei
        // ole ajettu) ei saa kaata projektin lukea.
        var projectKind=S("project_kind");
        if(projectKind is not "measurement" and not "recovery" and not "tightness" and not "vacuum")projectKind="";
        var testBaseline=PressureTest.ParseBaselineFromProject(row);
        var testChannels=PressureTest.ParseChannels(row);
        var testLabels=PressureTest.ParseLabels(row);
        // Mittauskanava: käyttäjän valinta säilytetään sellaisenaan. Kun sarake
        // puuttuu tai on virheinen, 1-vaiheisessa mittauksessa oletus on C/L3,
        // koska Shelly Pro 3EM on 3-vaihemittari ja 1-vaiheinen laite kytketään
        // usein vaiheeseen C. 3-vaihemittauksessa kanava ei vaikuta.
        var meterChannel=int.TryParse(S("electrical_meter_channel"),out var channel)&&channel is >=1 and <=3?channel:(supply==1?3:1);
        return new(){Id=S("id"),Name=S("name"),Fluid=fluid,OperatingMode=operatingMode,PumpDown=pumpDown,Equipment=equipment,EvapSide=sides.Evap,CondSide=sides.Cond,ElectricalEnabled=true,SupplyPhase=supply,ElectricalMeter=electricalMeter,ElectricalMeterHost=string.IsNullOrWhiteSpace(meterHost)?null:meterHost,ElectricalMeterFactor=meterFactor,ElectricalMeterChannel=meterChannel,MediumOverrides=mediumOverrides,HighPressureMeasured=highPressure,MollierEnabled=mollierEnabled,MollierHumidityMeasured=mollierHumidity,MeasurementProfileId=measurementProfile,Compressor=compressor,CompressorModelId=modelId,ManualPoints=manualPoints,Hydronic=hydronic,Circuit=circuit.ValueKind==JsonValueKind.Undefined?default:circuit.Clone(),Setup=setup,Layout=layout,ProjectKind=string.IsNullOrEmpty(projectKind)?null:projectKind,TestBaseline=testBaseline,TestChannels=testChannels,TestSensorLabels=testLabels};
    }
}
public sealed class UserOpenMeasurementProvider(Cloud cloud,Func<Task<string>> accessToken) : IOpenMeasurementProvider {
    public async Task<IReadOnlyList<OpenMeasurement>> ListAsync(string hardwareId,CancellationToken cancellationToken=default) {
        var token=await accessToken();var rows=await cloud.Request(HttpMethod.Get,"/rest/v1/r1_projects?select=id,name,site_label,equipment_type,customers(name)&status=eq.active&order=updated_at.desc",token:token,ct:cancellationToken);
        return rows.EnumerateArray().Select(r=>new OpenMeasurement(r.GetProperty("id").GetString()!,r.GetProperty("name").GetString()??"",r.TryGetProperty("customers",out var c)&&c.ValueKind==JsonValueKind.Object&&c.TryGetProperty("name",out var n)?n.GetString()??"":"Asiakas puuttuu",r.TryGetProperty("site_label",out var site)&&site.ValueKind!=JsonValueKind.Null?site.GetString()??"":"Kohde puuttuu",r.TryGetProperty("equipment_type",out var e)?e.GetString()??"":"")).ToList();
    }
}
public static class EquipmentSides {
    public static bool IsAir(string side)=>side is "air" or "direct";
    public static (string Evap,string Cond) Resolve(string equipment,string evap,string cond) {
        // Tallennettu puoli säilyy aina. Oletus käytetään vain, kun arvo puuttuu.
        string Use(string value,string fallback)=>value is "air" or "direct" or "water" or "glycol" or "brine"?value:fallback;
        return equipment switch {
            "air_to_air_hp"=>(Use(evap,"air"),Use(cond,"air")),
            "air_to_water_hp"=>(Use(evap,"air"),Use(cond,"water")),
            "exhaust_air_hp"=>(Use(evap,"direct"),Use(cond,"water")),
            "ground_source_hp"=>(Use(evap,"brine"),Use(cond,"water")),
            "water_to_water_hp"=>(Use(evap,"water"),Use(cond,"water")),
            "water_to_air_hp"=>(Use(evap,"water"),Use(cond,"air")),
            "chiller"=>(Use(evap,"water"),Use(cond,"water")),
            "cold_room" or "freezer"=>(Use(evap,"air"),Use(cond,"air")),
            "air_conditioner"=>(Use(evap,"direct"),Use(cond,"water")),
            "custom" or _=>(Use(evap,"water"),Use(cond,"water"))
        };
    }
}
