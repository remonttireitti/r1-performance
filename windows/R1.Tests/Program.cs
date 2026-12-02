using System.Text.Json;
using R1.Core;
int passed=0,failed=0;
void Test(string name,Action check) {try{check();Console.WriteLine("PASS "+name);passed++;}catch(Exception e){Console.WriteLine("FAIL "+name+": "+e.Message);failed++;}}
void Assert(bool condition,string text="assertion failed") {if(!condition)throw new Exception(text);}
void Near(double? actual,double expected,double tolerance=1e-7) {Assert(actual!=null && Math.Abs(actual.Value-expected)<tolerance,$"{actual} != {expected}");}
var body=File.ReadAllText(Path.Combine(AppContext.BaseDirectory,"sample.json"));var data=Testo.Parse(body);
Test("iOS fixture: all three probes and four independent channels",()=>{Assert(data.ProbeCount==3);Assert(data.Channels.Count==4);Assert(data.AppVersion=="32.1.8.108231");});
Test("Finnish decimal temperature",()=>Near(data.Channels.Single(c=>c.Serial=="45948031").Value,18.3));
Test("T549i zero pressure is valid",()=>Near(data.Channels.Single(c=>c.Kind==Kind.Pressure).Value,0));
Test("T405i velocity",()=>Near(data.Channels.Single(c=>c.Kind==Kind.Velocity).Value,.05));
Test("Unicode minus",()=>Near(Testo.Measure("s","T549i","PressureT549i","−0,13bar").Value,-.13));
Test("Mangled degree symbol",()=>Near(Testo.Measure("s","T115i","LineTemperature","18,3�C").Value,18.3));
Test("Invalid sensor value stays null",()=>Assert(Testo.Measure("s","T549i","Pressure","---bar").Value==null));
Test("Pressure psi to bar",()=>Near(Testo.Measure("s","T549i","Pressure","100psi").Value,6.89475729));
Test("Temperature Fahrenheit to Celsius",()=>Near(Testo.Measure("s","x","Temperature","68°F").Value,20));
Test("Flow l/min to m3/h",()=>Near(Testo.Measure("s","x","Flow","10l/min").Value,.6));
Test("Power kW to W",()=>Near(Testo.Measure("s","x","Power","1,5kW").Value,1500));
Test("Temperature has no guessed role",()=>Assert(data.Channels.First(c=>c.Kind==Kind.Temperature).DefaultRole=="None"));
Test("Testo-pihdin virtakanava kytkeytyy vain Testo-mittarilla",()=>{
    var current=new Channel("t","T770","ClampCurrentAC","1",Kind.Current,4.2,"A");
    Assert(current.DefaultRole=="None","virta ei arvaa roolia ilman Testo-mittaria");
    Assert(Channel.TestoElectricalRole(Kind.Current)=="ElectricalCurrent");
    Assert(Channel.TestoElectricalRole(Kind.Voltage)=="ElectricalVoltage");
    Assert(Channel.TestoElectricalRole(Kind.PowerFactor)=="ElectricalPowerFactor");
    Assert(Channel.TestoElectricalRole(Kind.Power)=="ElectricalPower");
    Assert(Channel.TestoElectricalRole(Kind.Temperature)==null);
});
Test("Käsin imupaine ei päätä käyntiä",()=>{
    var manual=new Reading("t","t",new(){["p_low_barg"]=2,["p_high_barg"]=22},new(){["superheat_c"]=18,["evap_saturation_c"]=-5});
    Assert(UnitRun.Classify(manual.payload,manual.calculated,false,measuredSuction:false)==UnitRunState.Unknown,"käsin imupaine ei käynnistä");
    var stopped=new Reading("t","t",new(){["_status_electrical_connected"]=1,["electrical_power_w"]=0,["electrical_current_a"]=0,["p_low_barg"]=2,["p_high_barg"]=22},new(){["superheat_c"]=18});
    Assert(UnitRun.Classify(stopped.payload,stopped.calculated,false,measuredSuction:false)==UnitRunState.Stopped);
    var notes=new AssessmentEngine().Evaluate(stopped,"R410A","txv",new(),new[]{"LowPressure"});
    Assert(notes.Any(a=>a.Explanation==UnitRun.ManualIdleText));
    Assert(!notes.Any(a=>a.Title.StartsWith("Tulistus")),"seisovaa konetta ei arvioida käsinpaineesta");
    var rose=new Reading("t","t",new(){["p_high_barg"]=16},new());
    Assert(UnitRun.Classify(rose.payload,rose.calculated,false,startHigh:12,measuredSuction:false)==UnitRunState.Running,"mitattu korkeapaineen nousu käynnistää");
});
Test("549i defaults to high pressure like Android",()=>Assert(data.Channels.Single(c=>c.Kind==Kind.Pressure).DefaultRole=="HighPressure"));
Test("Testo candidates show address sensors and version",()=>{
    // Samassa lähiverkossa voi olla kaksi Testo Smart -sovellusta, joten
    // listarivissä näkyvät anturit ja versio erottavat ne toisistaan.
    var candidate=new TestoCandidate("192.168.50.61","33.1.0",new[]{"T115i","T549i"});
    Assert(candidate.Label=="192.168.50.61 · T115i, T549i · v33.1.0",candidate.Label);
    Assert(candidate.ProbeLabel=="T115i, T549i",candidate.ProbeLabel);
    var plain=new TestoCandidate("192.168.50.62",null,Array.Empty<string>());
    Assert(plain.Label=="192.168.50.62",plain.Label);
});
var time=DateTimeOffset.Parse("2026-11-11T05:00:00Z");
Test("Stale link, dropout only once and reconnect",()=>{var l=new Link();l.Observe(true,time);l.Expire(time.AddSeconds(16));l.Expire(time.AddSeconds(20));Assert(l.Dropouts==1);Assert(l.Stability(time.AddSeconds(20))=="katkennut");l.Observe(true,time.AddSeconds(21));Assert(l.Reconnects==1);l.Observe(false,time.AddSeconds(22));l.Observe(true,time.AddSeconds(23));Assert(l.Stability(time.AddSeconds(23))=="epävakaa");});
Test("Invalid packet cannot fabricate zero power",()=>{try{PowerData.Parse("{\"hello\":1}");throw new Exception("accepted unrelated packet");}catch(FormatException){}});
Test("Pressure-only UDP is accepted and does not invent power",()=>{
    var parsed=PowerData.Parse("{\"v_supply\":5.012,\"ratio_low\":0.1382,\"ratio_high\":0.4271,\"fault_low\":0,\"fault_high\":0,\"fault_supply\":0,\"offset_low\":-0.12,\"offset_high\":0.04,\"zeroed\":1,\"zero_at\":1731840000,\"p_low\":2.150,\"p_high\":18.400}");
    Assert(!parsed.HasElectrical,"painepaketti ei ole sähkömittaus");
    Assert(parsed.HasPressure,"painekentät");
    Assert(!parsed.Values.ContainsKey("tp"),"nollatehoa ei keksitä");
    Near(parsed.EspLowBarG,2.150);
    Near(parsed.EspHighBarG,18.400);
});
Test("Faulted ESP pressure is not a usable reading",()=>{
    var parsed=PowerData.Parse("{\"p_low\":1.0,\"p_high\":20.0,\"v_supply\":3.2,\"fault_low\":1,\"fault_high\":0,\"fault_supply\":1}");
    Assert(parsed.HasPressure && !parsed.HasElectrical);
    Assert(parsed.EspLowBarG==null && parsed.EspHighBarG==null,"viallinen kanava ja syöttö");
});
Test("Missing ESP pressure is computed from the ratio",()=>{
    var parsed=PowerData.Parse("{\"ratio_low\":0.5,\"fault_low\":0,\"fault_supply\":0,\"offset_low\":0.0}");
    Near(parsed.EspLowBarG,22.5,1e-6);
    Assert(parsed.EspHighBarG==null,"korkeapainetta ei arvata");
});
Test("Power packet keeps electrical values when pressure is included",()=>{
    var parsed=PowerData.Parse("{\"tp\":12.34,\"p\":12.34,\"p1\":4.1,\"p_low\":2.15,\"p_high\":18.4,\"fault_low\":0,\"fault_high\":0,\"fault_supply\":0}");
    Assert(parsed.HasElectrical);
    Near(parsed.EffectiveKw(true),12.34);
    Near(parsed.Values["p1"],4.1);
    Near(parsed.EspLowBarG,2.15);
    Near(parsed.EspHighBarG,18.4);
});
Test("Pressure ratio above the 90 % sensor range is not a usable reading",()=>{
    // 5,17 V syöttö ja lähes 5 V signaali on noin 96 %. Firmware merkitsee
    // viaksi vasta yli 95 %, joten 90–95 % näkyisi muuten noin 47 barina
    // ja katoaisi seuraavassa näytteessä.
    Assert(!EspPressureMath.RatioInSensorRange(0.949));
    Assert(!EspPressureMath.RatioInSensorRange(0.967));
    Assert(EspPressureMath.RatioInSensorRange(0.10));
    Assert(EspPressureMath.RatioInSensorRange(0.90));
    var nearFault=PowerData.Parse("{\"v_supply\":5.17,\"ratio_low\":0.9490,\"ratio_high\":0.9670,\"fault_low\":0,\"fault_high\":0,\"fault_supply\":0,\"p_low\":47.630,\"p_high\":48.640}");
    Assert(nearFault.EspLowBarG==null && nearFault.EspHighBarG==null,"yli 90 % ei ole mittaus");
    var atFull=PowerData.Parse("{\"ratio_low\":0.90,\"fault_low\":0,\"fault_supply\":0,\"offset_low\":0,\"p_low\":45.0}");
    Near(atFull.EspLowBarG,45.0);
});
Test("Another device's open recording blocks a second start",()=>{
    Assert(RecordingSessionGuard.IsForeign("device-other","device-pc"));
    Assert(!RecordingSessionGuard.IsForeign("device-pc","device-pc"),"oma jakso jatkuu");
    Assert(!RecordingSessionGuard.IsForeign(null,"device-pc"),"tuntematon jakso ei ole toisen laitteen");
    Assert(!RecordingSessionGuard.IsForeign("","device-pc"));
    Assert(RecordingSessionGuard.Message("PC-varasto")=="Tallennus käynnissä laitteella PC-varasto");
});
var power=PowerData.Parse("{\"tp\":3,\"p1\":1,\"p2\":1,\"p3\":1,\"u1\":230}");
Test("1 phase / 3 phase",()=>{Near(power.EffectiveKw(true),3);Near(power.EffectiveKw(false),1);});
Test("Clamp power stays one phase and is not multiplied",()=>{
    var line=new Dictionary<string,double?> {["ElectricalCurrent"]=6.1,["ElectricalVoltage"]=400};
    Near(Measurement.TestoPowerKw(line,null,false),2.074,.001);
    // 3-vaiheen arvio on √3·400·I·cosφ kerran. Jännitettä ei kerrota uudelleen.
    Near(Measurement.TestoPowerKw(line,null,true),Measurement.ThreePhaseEstimateW(6.1,Measurement.R1PowerFactorDefault)/1000,.001);
    var phase=new Dictionary<string,double?> {["ElectricalCurrent"]=6.1,["ElectricalVoltage"]=230};
    Near(Measurement.TestoPowerKw(phase,null,true),Measurement.ThreePhaseEstimateW(6.1,Measurement.R1PowerFactorDefault)/1000,.001);
    var measured=new Dictionary<string,double?> {["ElectricalPower"]=1000};
    Near(Measurement.TestoPowerKw(measured,null,true),3);
    Near(Measurement.TestoPowerKw(measured,null,false),1);
});
var engine=new Measurement();
Test("ESP pressure fills only the side Testo is not assigned to",()=>{
    var inputs=EspPressureRelay.Inputs(lowAssigned:false,highAssigned:true,highMeasured:true,lowBarG:2.1,highBarG:30);
    Assert(inputs.Count==1 && inputs[0].Role=="LowPressure","vain vapaa puoli");
    Near(inputs[0].Channel.Value,2.1);
    var none=EspPressureRelay.Inputs(true,true,true,2.1,30);
    Assert(none.Count==0,"Testo voittaa molemmat");
    var noHigh=EspPressureRelay.Inputs(false,false,false,2.1,30);
    Assert(noHigh.Count==1 && noHigh[0].Role=="LowPressure","korkeapainetta ei mitata");
    var suction=new Input(new Channel("t","T115i","Temperature","1",Kind.Temperature,10,"°C"),"SuctionTemperature",true);
    var reading=engine.Build("PC-T",inputs.Append(suction),null,false,"R410A",new(),time,out _);
    Near(reading.payload["p_low_barg"],2.1);
    Assert(reading.payload["p_high_barg"]==null,"korkeapaine jää Testolle");
});
Test("ESP temperatures without pressures count as live data",()=>{
    var parsed=PowerData.Parse("{\"v_supply\":5.17,\"ratio_low\":0.0128,\"ratio_high\":0.0000,\"fault_low\":1,\"fault_high\":1,\"fault_supply\":0,\"p_low\":null,\"p_high\":null,\"t_suction\":null,\"t_evap_in\":15.03,\"t_evap_out\":null}");
    Assert(parsed.EspLowBarG==null && parsed.EspHighBarG==null,"vialliset paineet pysyvät nullina");
    Near(parsed.EspEvapInC,15.03);
    Assert(parsed.HasEspValue,"pelkkä LoRa-lämpötila riittää");
    var empty=PowerData.Parse("{\"fault_low\":1,\"fault_high\":1,\"fault_supply\":0,\"p_low\":null,\"p_high\":null,\"t_evap_in\":null}");
    Assert(!empty.HasEspValue,"ei arvoja, ei tuoretta dataa");
});
Test("ESP temperatures parse and fill unassigned points",()=>{
    var parsed=PowerData.Parse("{\"p_low\":2.15,\"p_high\":18.4,\"fault_low\":0,\"fault_high\":0,\"fault_supply\":0,\"t_suction\":8.25,\"t_discharge\":78.1,\"t_expansion\":6.5,\"t_liquid\":null,\"t_evap_in\":7.1,\"t_evap_out\":4.2,\"t_cond_in\":30.0,\"t_cond_out\":0}");
    Near(parsed.EspSuctionC,8.25);
    Near(parsed.EspDischargeC,78.1);
    Near(parsed.EspExpansionOutC,6.5);
    Assert(parsed.EspLiquidC==null,"puuttuva lämpö ei ole nolla");
    Near(parsed.EspEvapInC,7.1);
    Near(parsed.EspCondOutC,0);
    var temps=EspPressureRelay.TemperatureInputs(role=>role=="SuctionTemperature","brine","water",parsed.EspSuctionC,parsed.EspDischargeC,parsed.EspExpansionOutC,parsed.EspLiquidC,parsed.EspEvapInC,parsed.EspEvapOutC,parsed.EspCondInC,parsed.EspCondOutC);
    Assert(!temps.Any(i=>i.Role=="SuctionTemperature"),"Testo voittaa imun");
    Assert(temps.Any(i=>i.Role=="DischargeTemperature"),"kuumakaasu ESP32:lta");
    Assert(temps.Any(i=>i.Role=="EvapInTemperature"),"keruu neste sisään");
    Assert(!temps.Any(i=>i.Role=="EvapAirInTemperature"),"ei ilmapistettä nesteelle");
    Near(temps.First(i=>i.Role=="EvapOutTemperature").Channel.Value,4.2);
    Near(temps.First(i=>i.Role=="CondOutTemperature").Channel.Value,0);
    var air=EspPressureRelay.TemperatureInputs(_=>false,"air","air",null,null,null,null,7.1,4.2,30,35.5);
    Assert(air.Any(i=>i.Role=="EvapAirInTemperature")&&air.Any(i=>i.Role=="CondAirOutTemperature"),"ilmapuolet");
    Assert(!air.Any(i=>i.Role=="EvapInTemperature"),"neste piilossa ilmalta");
    var direct=EspPressureRelay.TemperatureInputs(_=>false,"direct","water",null,null,null,null,7.1,4.2,30,35.5);
    Assert(!direct.Any(i=>i.Role is "EvapInTemperature" or "EvapAirInTemperature" or "EvapOutTemperature" or "EvapAirOutTemperature"),"suora kylmäaine piilottaa höyrystimen väliaineen");
    Assert(direct.Any(i=>i.Role=="CondInTemperature"),"lauhduttimen neste jää");
    Assert(EspPressureRelay.MediumRole("Evap","direct",true)==null);
    Assert(EspPressureRelay.MediumRole("Cond",null,true)=="CondInTemperature","ilman projektia neste");
});
Test("Fresh ESP temperatures count as measured, so manuals yield",()=>{
    var esp=EspPressureRelay.TemperatureInputs(_=>false,"brine","water",null,null,null,null,34.31,34.75,null,null);
    Assert(EspPressureRelay.HasRole(esp,"EvapInTemperature"),"keruu sisään ESP:ltä");
    Assert(EspPressureRelay.HasRole(esp,"EvapOutTemperature"),"keruu ulos ESP:ltä");
    Assert(!EspPressureRelay.HasRole(esp,"CondInTemperature"),"ei lauhdutinta");
    var stale=new[]{new Input(new Channel("ESP32","ESP32","EvapInTemperature","EvapInTemperature",Kind.Temperature,4.0,"°C"),"EvapInTemperature",false)};
    Assert(!EspPressureRelay.HasRole(stale,"EvapInTemperature"),"vanhentunut ESP ei voita käsinarvoa");
});
Test("Testo-mittari lähettää virran ja 3-vaiheen arvion",()=>{
    var current=new Channel("t","T770","ClampCurrentAC","1",Kind.Current,4.2,"A");
    var reading=engine.Build("PC-T",new[]{new Input(current,"ElectricalCurrent",true)},null,true,"R410A",new(),time,out _,electricalMeter:"testo");
    Near(reading.payload["electrical_current_a"],4.2);
    Near(reading.payload["_status_electrical_connected"],1);
    Near(reading.payload["_status_electrical_phase_estimate"],1);
});
Test("0,1 A pihti on seis eikä lähetä arvioitua tehoa",()=>{
    var clamp=new Input(new Channel("t","T770","ClampCurrentAC","1",Kind.Current,0.1,"A"),"ElectricalCurrent",true);
    var reading=engine.Build("PC-T",new[]{clamp},null,true,"R410A",new(),time,out _,electricalMeter:"testo");
    Near(reading.payload["electrical_current_a"],0.1);
    Near(reading.payload["electrical_power_w"],0);
    Near(reading.payload["_status_electrical_phase_estimate"],1);
    Assert(UnitRun.Classify(reading.payload,reading.calculated,false)==UnitRunState.Stopped,"0,1 A ei ole käynti");
    var notes=new AssessmentEngine().Evaluate(reading,"R410A","txv",new(),Array.Empty<string>());
    Assert(notes.Any(a=>a.Explanation==UnitRun.StoppedText));
    Assert(!notes.Any(a=>a.Title.StartsWith("Tulistus")),"seisovaa pihtiä ei arvioida");
    var running=new Dictionary<string,double?>(reading.payload){["electrical_current_a"]=2,["electrical_power_w"]=58.9};
    Assert(UnitRun.Classify(running,reading.calculated,false)==UnitRunState.Stopped,"2 A ilman kompressoria on pumppu, ei käynti");
});
Test("Pihti käy vasta 20 % nimellisestä tai yli 5 A",()=>{
    var payload=new Dictionary<string,double?>{["_status_electrical_connected"]=1,["_status_electrical_phase_estimate"]=1,["_status_electrical_source"]=2,["electrical_current_a"]=3,["electrical_power_w"]=1800};
    var calc=new Dictionary<string,double?>();
    Assert(UnitRun.Classify(payload,calc,false,ratedCurrentA:10)==UnitRunState.Running,"3 A on yli 20 % 10 A:sta");
    payload["electrical_current_a"]=1.5;payload["electrical_power_w"]=100;
    Assert(UnitRun.Classify(payload,calc,false,ratedCurrentA:10,ratedPowerW:2000)==UnitRunState.Stopped,"1,5 A on kiertopumppu");
    payload["electrical_power_w"]=500;
    Assert(UnitRun.Classify(payload,calc,false,ratedPowerW:2000)==UnitRunState.Running,"teho yli 20 % nimellisestä");
    payload["electrical_current_a"]=2;payload["electrical_power_w"]=120;payload["p_low_barg"]=4;payload["p_high_barg"]=16;
    Assert(UnitRun.Classify(payload,calc,false)==UnitRunState.Running,"ilman kompressoria paine ratkaisee");
    payload.Remove("p_low_barg");payload.Remove("p_high_barg");payload["electrical_current_a"]=6;
    Assert(UnitRun.Classify(payload,calc,false)==UnitRunState.Running,"yli 5 A ilman nimellisarvoa");
});
Test("80 A pihtivirta lähtee 80 A:na eikä kerrottuna",()=>{
    var clamp=new Input(new Channel("t","T770","ClampCurrentAC","1",Kind.Current,80,"A"),"ElectricalCurrent",true);
    var reading=engine.Build("PC-T",new[]{clamp},null,true,"R410A",new(),time,out _,electricalMeter:"testo",electricalMeterFactor:Measurement.R1ThreePhaseFactor);
    Near(reading.payload["electrical_current_a"],80);
    var expectedW=Measurement.ThreePhaseEstimateW(80,Measurement.R1PowerFactorDefault);
    Near(reading.payload["electrical_power_w"],expectedW,.05);
    Near(reading.payload["_status_electrical_phase_estimate"],1);
    Assert(Math.Abs(reading.payload["electrical_current_a"]!.Value-80*Measurement.R1ThreePhaseFactor)>1,"virtaa ei kerrota √3:lla");
    Near(Measurement.ThreePhaseEstimateW(80,1),3*230*80,80*3);
});
var input=data.Channels.Select(c=>new Input(c,c.DefaultRole,true)).ToArray();
var partial=engine.Build("PC-TEST",input,power,true,"R410A",new(),time,out var hint);
Test("Partial sample is retained with explicit nulls",()=>{Near(partial.payload["p_high_barg"],0);Assert(partial.payload["t_suction_c"]==null);Assert(hint.Contains("Osittainen"));Assert(partial.calculated["cop"]==null);});
Test("Stale readings excluded from payload",()=>{var r=engine.Build("PC-T",input.Select(i=>i with {Fresh=false}),null,true,"R410A",new(),time,out _);Assert(r.payload["p_high_barg"]==null);Near(r.payload["_status_pressure_connected"],0);});
Test("Payload W conversion and key limit",()=>{Near(partial.payload["electrical_power_w"],3000);Assert(partial.payload.Count<=Measurement.MaxPayloadFields);Assert(partial.payload.All(x=>x.Value==null || double.IsFinite(x.Value.Value)));});
Test("Exact ingest request shape and timestamp",()=>{var req=new IngestRequest("PC-TEST",Measurement.Version,new(){partial});using var json=JsonDocument.Parse(JsonSerializer.Serialize(req));Assert(json.RootElement.GetProperty("hardware_id").GetString()=="PC-TEST");var reading=json.RootElement.GetProperty("readings")[0];Assert(reading.GetProperty("payload").GetProperty("t_suction_c").ValueKind==JsonValueKind.Null);Assert(reading.GetProperty("sample_id").GetString()!.Length<=100);Assert(DateTimeOffset.Parse(reading.GetProperty("recorded_at").GetString()!)==time);});
Test("Finite and maximum-value filter",()=>{var v=new Dictionary<string,double?> { ["nan"]=double.NaN,["inf"]=double.PositiveInfinity,["huge"]=1000001,["zero"]=0};Measurement.Sanitize(v);Assert(v["nan"]==null && v["inf"]==null && v["huge"]==null);Near(v["zero"],0);});
Test("Kenttäraja estää liian suuren mittauspaketin",()=>{try{Measurement.Sanitize(Enumerable.Range(0,Measurement.MaxPayloadFields+1).ToDictionary(n=>n.ToString(),n=>(double?)n));throw new Exception("missing limit");}catch(InvalidOperationException){}// Raja on riittävän suuri Shellyn kolmelle vaiheelle.
Assert(Measurement.MaxPayloadFields>=128,"raja on vähintään 128 kenttää");});
Test("Private LAN scan scope",()=>{Assert(TestoClient.ValidateHost("172.20.10.1")=="172.20.10.1");try{TestoClient.ValidateHost("8.8.8.8");throw new Exception("public address accepted");}catch(FormatException){}});
Test("EN12900 polynomial",()=>Near(Thermo.Polynomial(new double[]{1,2,3,4,5,6,7,8,9,10},2,3),698));
Test("Compressor gate and approximate generic COP",()=>{
    var s=new Dictionary<string,double?> { ["LowPressure"]=7,["HighPressure"]=25,["SuctionTemperature"]=15,["DischargeTemperature"]=80,["LiquidTemperature"]=35};
    var thermo=new Thermo();var r=thermo.Calculate("R410A",s,2,new(),out var reason);Assert(!r.ContainsKey("cop") && reason.Contains("valmistaja"));
    r=thermo.Calculate("R410A",s,2,new(){Manufacturer="Test fixture",DisplacementM3h=10},out reason);Assert(r["mass_flow_kg_s"] is >0 && r["compressor_cop"] is >0);Assert(reason.Contains("arvioita"));
});
Test("Shared Android refrigerant table embedded",()=>Assert(new Thermo().Fluids.Contains("R410A")));
Test("Kylmäainekoodi normalisoidaan ja kyllästys tulee CoolPropista",()=>{
    Assert(Refrigerants.Normalize("R-410A")=="R410A");
    Assert(Refrigerants.Normalize("r32")=="R32");
    Assert(Refrigerants.All.Length==31);
    var t=new Thermo();
    Near(SaturationTables.Celsius("R410A",10,false),7.2735,.05);
    Near(SaturationTables.Celsius("R410A",10,true),7.165,.05);
    Near(t.SaturationAtGauge("R410A",10-1.01325,false),7.2735,.05);
    Near(SaturationTables.Celsius("R744",40,true),5.30,.15);
    Assert(SaturationTables.Celsius("R744",80,true)==null,"R744 yli kriittisen ei lauhdu");
    Assert(!SaturationTables.Has("R438A")&&!SaturationTables.Has("R513B"));
    Assert(Refrigerants.MissingTable=="kyllästystaulukko puuttuu");
});
Test("Käynti, pump down ja lauhtuman tieto",()=>{
    var running=new Reading("t","t",new(){["_status_electrical_connected"]=1,["electrical_power_w"]=800,["p_low_barg"]=4,["p_high_barg"]=18},new(){["superheat_c"]=6,["cond_saturation_c"]=34.4});
    Assert(UnitRun.Classify(running.payload,running.calculated,false)==UnitRunState.Running);
    var stopped=new Reading("t","t",new(){["_status_electrical_connected"]=1,["electrical_power_w"]=0,["electrical_current_a"]=0,["p_low_barg"]=7,["p_high_barg"]=8},new());
    var stoppedNotes=new AssessmentEngine().Evaluate(stopped,"R410A","txv",new(),Array.Empty<string>());
    Assert(stoppedNotes.Any(a=>a.Explanation==UnitRun.StoppedText));
    Assert(!stoppedNotes.Any(a=>a.Title.StartsWith("Tulistus")));
    var pump=new Reading("t","t",new(){["_status_electrical_connected"]=1,["electrical_power_w"]=0,["p_low_barg"]=2,["p_high_barg"]=8},new(){["superheat_c"]=12});
    Assert(UnitRun.Classify(pump.payload,pump.calculated,true)==UnitRunState.PumpDown);
    var info=new AssessmentEngine().Evaluate(running,"R410A","txv",new(),Array.Empty<string>());
    Assert(info.Any(a=>a.Title.StartsWith("Lauhtumislämpö")&&a.Level==AssessmentLevel.Note));
});
Test("Serial + DeviceId + channel role survives restart",()=>{
    var path=Path.Combine(AppContext.BaseDirectory,"role-test-"+Guid.NewGuid()+".json");
    try {
        IProbeRoleStore store=new LocalProbeRoleStore(path);var c=data.Channels.First(c=>c.Kind==Kind.Temperature);store.Assign(c,"SuctionTemperature");
        store=new LocalProbeRoleStore(path);Assert(store.RoleFor(c)=="SuctionTemperature");Assert(store.RoleFor(c with {Serial="other"})==null);Assert(store.RoleFor(c with {Model="other"})==null);
        var other=data.Channels.First(x=>x.Model=="T405i" && x.Kind==Kind.Temperature);store.Assign(other,"SuctionTemperature");Assert(store.RoleFor(c)=="None");Assert(store.RoleFor(other)=="SuctionTemperature");
    }finally{if(File.Exists(path))File.Delete(path);}
});
Test("Upload adapter uses exact device-key/header/contract (mock only)",()=>{
    using var client=new Cloud(new StubHandler(async req=>{
        Assert(req.RequestUri!.AbsolutePath=="/functions/v1/r1-monitor-ingest");Assert(req.Headers.GetValues("x-device-key").Single()==new string('a',64));Assert(req.Headers.Authorization!.ToString()=="Bearer test-token");
        using var json=JsonDocument.Parse(await req.Content!.ReadAsStringAsync());Assert(json.RootElement.GetProperty("hardware_id").GetString()=="PC-TEST");Assert(json.RootElement.GetProperty("readings").GetArrayLength()==1);Assert(!json.RootElement.TryGetProperty("project_id",out _));
        return new System.Net.Http.HttpResponseMessage(System.Net.HttpStatusCode.OK){Content=new StringContent("{\"accepted\":1}")};
    }));
    Assert(client.Ingest("PC-TEST",new string('a',64),new(){partial},token:"test-token").GetAwaiter().GetResult().GetProperty("accepted").GetInt32()==1);
});
Test("Upload carries the logged-in user token so the cloud can verify the login (mock only)",()=>{
    string? seen=null;
    using var client=new Cloud(new StubHandler(req=>{seen=req.Headers.Authorization?.ToString();return Task.FromResult(new System.Net.Http.HttpResponseMessage(System.Net.HttpStatusCode.OK){Content=new StringContent("{\"accepted\":1}")});}));
    client.Ingest("PC-TEST",new string('a',64),new(){partial},token:"user-access-token").GetAwaiter().GetResult();
    Assert(seen=="Bearer user-access-token");
});
Test("Upload carries the selected project so the device links to it (mock only)",()=>{
    using var client=new Cloud(new StubHandler(async req=>{
        using var json=JsonDocument.Parse(await req.Content!.ReadAsStringAsync());
        Assert(json.RootElement.GetProperty("project_id").GetString()=="11111111-1111-1111-1111-111111111111");
        return new System.Net.Http.HttpResponseMessage(System.Net.HttpStatusCode.OK){Content=new StringContent("{\"accepted\":1}")};
    }));
    client.Ingest("PC-TEST",new string('a',64),new(){partial},projectId:"11111111-1111-1111-1111-111111111111").GetAwaiter().GetResult();
});
Test("Upload rejection has a clear Finnish reason (mock only)",()=>{
    using var client=new Cloud(new StubHandler(_=>Task.FromResult(new HttpResponseMessage(System.Net.HttpStatusCode.Forbidden){Content=new StringContent("{}") })));
    try{client.Ingest("PC-TEST",new string('a',64),new(){partial}).GetAwaiter().GetResult();throw new Exception("missing rejection");}catch(HttpRequestException e){Assert(e.Message.Contains("laitetunnus") && e.Message.Contains("403"));}
});
Test("Multi-channel probe keeps separate serial-based roles",()=>{
    var path=Path.Combine(AppContext.BaseDirectory,"role-test-"+Guid.NewGuid()+".json");
    try {IProbeRoleStore store=new LocalProbeRoleStore(path);var temp=data.Channels.First(x=>x.Model=="T405i" && x.Kind==Kind.Temperature);var speed=data.Channels.First(x=>x.Kind==Kind.Velocity);store.Assign(temp,"EvapAirInTemperature");store.Assign(speed,"AirVelocity");store=new LocalProbeRoleStore(path);Assert(store.RoleFor(temp)=="EvapAirInTemperature" && store.RoleFor(speed)=="AirVelocity");Assert(store.IsRoleAssigned("AirVelocity"));}finally{if(File.Exists(path))File.Delete(path);}
});
Test("Probe roles are reported to the cloud as measurement keys",()=>{
    var temp=data.Channels.First(x=>x.Model=="T405i" && x.Kind==Kind.Temperature);
    var reports=Measurement.ProbeRoleReports(new[]{new Input(temp,"DischargeTemperature",true)});
    Assert(reports.Count==1);
    Assert(reports[0].role=="t_discharge_c");
    Assert(reports[0].model==temp.Model && reports[0].serial==temp.Serial);
});
Test("Probe roles skip channels without a cloud measurement key",()=>{
    var speed=data.Channels.First(x=>x.Kind==Kind.Velocity);
    Assert(Measurement.ProbeRoleReports(new[]{new Input(speed,"AirVelocity",true)}).Count==0);
    Assert(Measurement.ProbeRoleReports(new[]{new Input(speed,"None",true)}).Count==0);
});
Test("One role per probe: the first measured channel wins",()=>{
    var temp=data.Channels.First(x=>x.Model=="T405i" && x.Kind==Kind.Temperature);
    var reports=Measurement.ProbeRoleReports(new[]{
        new Input(temp,"SuctionTemperature",true),
        new Input(temp,"DischargeTemperature",true),
    });
    Assert(reports.Count==1 && reports[0].role=="t_suction_c");
});
Test("Upload sends probe roles to the cloud",()=>{
    var temp=data.Channels.First(x=>x.Model=="T405i" && x.Kind==Kind.Temperature);
    using var client=new Cloud(new StubHandler(async req=>{
        using var json=JsonDocument.Parse(await req.Content!.ReadAsStringAsync());
        var roles=json.RootElement.GetProperty("probe_roles");
        Assert(roles.GetArrayLength()==1);
        Assert(roles[0].GetProperty("role").GetString()=="t_discharge_c");
        Assert(roles[0].GetProperty("serial").GetString()==temp.Serial);
        return new System.Net.Http.HttpResponseMessage(System.Net.HttpStatusCode.OK){Content=new StringContent("{\"accepted\":1}")};
    }));
    var roles=Measurement.ProbeRoleReports(new[]{new Input(temp,"DischargeTemperature",true)});
    client.Ingest("PC-TEST",new string('a',64),new(){partial},probeRoles:roles).GetAwaiter().GetResult();
});
Test("Always-on capture begins at first fresh sample without start toggles",()=>{Assert(LiveMeasurementPolicy.CanCapture(false,false,true));Assert(!LiveMeasurementPolicy.CanCapture(false,false,false));});
Test("Paired PC uploads automatically; pending queue can drain without source",()=>{Assert(LiveMeasurementPolicy.CanUpload(false,false,true));Assert(!LiveMeasurementPolicy.CanUpload(false,false,false));});
Test("Temporary pause gates measurement and upload, default restart resumes",()=>{Assert(!LiveMeasurementPolicy.CanCapture(true,false,true));Assert(!LiveMeasurementPolicy.CanUpload(true,false,true));Assert(LiveMeasurementPolicy.CanCapture(false,false,true));Assert(LiveMeasurementPolicy.CanUpload(false,false,true));});
Test("Smoke diagnostics never capture or upload even when paired",()=>{Assert(!LiveMeasurementPolicy.CanCapture(false,true,true));Assert(!LiveMeasurementPolicy.CanUpload(false,true,true));});
Test("Ingest error response body preserved verbatim without exposing credentials",()=>{
    const string body="{\"error\":\"Laitetunnus ei vastaa rekisteröityä laitetta\"}";
    using var client=new Cloud(new StubHandler(_=>Task.FromResult(new HttpResponseMessage(System.Net.HttpStatusCode.Forbidden){Content=new StringContent(body)})));
    try{client.Ingest("PC-TEST",new string('a',64),new(){partial}).GetAwaiter().GetResult();throw new Exception("missing rejection");}catch(IngestHttpException e){Assert(e.ResponseBody==body);Assert(client.LastIngestResponse?.Status==403 && client.LastIngestResponse.Body==body);}
});
Test("Sample interval defaults to 2 s and accepts 0.5–60 s",()=>{Assert(LiveMeasurementPolicy.DefaultIntervalSeconds==2);Assert(LiveMeasurementPolicy.ValidateInterval(.5)==.5);Assert(LiveMeasurementPolicy.ValidateInterval(1)==1);Assert(LiveMeasurementPolicy.ValidateInterval(60)==60);foreach(var bad in new[]{0,61}){try{LiveMeasurementPolicy.ValidateInterval(bad);throw new Exception("invalid interval accepted");}catch(ArgumentOutOfRangeException){}}});
Test("0.5 s monotonic sample ticks preserve cadence without drift",()=>{var clock=new SampleCadence();for(int i=0;i<10;i++){var t=TimeSpan.FromMilliseconds(i*500+10);Assert(clock.IsDue(t));clock.MarkCaptured(t,.5);Assert(!clock.IsDue(t+TimeSpan.FromSeconds(.25)));}});
Test("Late sampler tick skips missed slots without fabricating historic timestamps",()=>{var clock=new SampleCadence();clock.MarkCaptured(TimeSpan.Zero,.5);Assert(clock.IsDue(TimeSpan.FromSeconds(3)));clock.MarkCaptured(TimeSpan.FromSeconds(3),.5);Assert(!clock.IsDue(TimeSpan.FromSeconds(3.1)));Assert(clock.IsDue(TimeSpan.FromSeconds(3.5)));});
Test("New device-key measurement endpoint remains explicitly stubbed",()=>{IOpenMeasurementProvider provider=new PendingOpenMeasurementProvider();Assert(provider.ListAsync("PC-TEST").GetAwaiter().GetResult().Count==0);});
Test("Measurement selection persists behind its storage interface",()=>{var path=Path.Combine(AppContext.BaseDirectory,"selection-test-"+Guid.NewGuid()+".json");try{IMeasurementSelectionStore store=new LocalMeasurementSelectionStore(path);store.ProjectId="project-test";store=new LocalMeasurementSelectionStore(path);Assert(store.ProjectId=="project-test");var item=new OpenMeasurement("project-test","Mittaus","Asiakas","Kohde","Ilmalämpöpumppu");Assert(item.Label.Contains("Asiakas") && item.Label.Contains("Kohde") && item.Label.Contains("Ilmalämpöpumppu"));}finally{if(File.Exists(path))File.Delete(path);}});
Test("Interval editing accepts comma and dot immediately, preserves invalid drafts",()=>{var i=new IntervalInput(2);Assert(i.Edit("0,5"));Near(i.Applied,.5);Assert(i.Text=="0,5");Assert(i.Edit("1.25"));Near(i.Applied,1.25);foreach(var value in new[]{"","−1","0,4","61","NaN","Infinity","abc"}){Assert(!i.Edit(value));Near(i.Applied,1.25);Assert(i.Error!=""&&i.Text==value);}Assert(i.Edit("60"));Near(i.Applied,60);Assert(i.Error=="");});
Test("Schematic saturation excludes out-of-table pressure instead of clamping",()=>{var t=new Thermo();Assert(t.SaturationAtGauge("R410A",7,false)!=null);Assert(t.SaturationAtGauge("R410A",-100,false)==null);Assert(t.SaturationAtGauge("unknown",7,true)==null);});
Test("Project configuration owns refrigerant/circuit; absent phase and compressor stay unknown",()=>{using var json=JsonDocument.Parse("{\"id\":\"p\",\"name\":\"Test\",\"refrigerant\":\"R32\",\"equipment_type\":\"air_to_air_hp\",\"circuit\":{\"version\":1,\"nodes\":[{\"id\":\"v\",\"kind\":\"expansion_valve\",\"variant\":\"eev\",\"leg\":\"liquid\",\"order\":40},{\"id\":\"d\",\"kind\":\"filter_drier\",\"leg\":\"liquid\",\"order\":20}]}}");var p=ProjectConfiguration.Parse(json.RootElement);Assert(p.Fluid=="R32"&&p.SupplyPhase==null&&p.Compressor.Manufacturer=="");Assert(p.Nodes.Count==5&&p.Nodes.Any(n=>n.Kind=="expansion_valve"&&n.Variant=="eev")&&p.Nodes.Any(n=>n.Kind=="compressor"));});
Test("Null project circuit produces the same four-node default loop as web",()=>{using var json=JsonDocument.Parse("{\"id\":\"p\",\"refrigerant\":\"R410A\",\"circuit\":null,\"supply_phase\":3}");var p=ProjectConfiguration.Parse(json.RootElement);Assert(p.Nodes.Count==4&&p.SupplyPhase==3);});
Test("Open projects provider uses saved user bearer and read-only RLS REST",()=>{using var cloud=new Cloud(new StubHandler(req=>{Assert(req.Method==HttpMethod.Get);Assert(req.RequestUri!.AbsolutePath=="/rest/v1/r1_projects");Assert(req.RequestUri.Query.Contains("status=eq.active"));Assert(req.Headers.Authorization?.Parameter=="saved-test-session");Assert(!req.Headers.Contains("x-device-key"));return Task.FromResult(new HttpResponseMessage(System.Net.HttpStatusCode.OK){Content=new StringContent("[{\"id\":\"p\",\"name\":\"Mittaus\",\"site_label\":\"Kohde\",\"equipment_type\":\"air_to_air_hp\",\"customers\":{\"name\":\"Asiakas\"}}]")});}));IOpenMeasurementProvider provider=new UserOpenMeasurementProvider(cloud,()=>Task.FromResult("saved-test-session"));var list=provider.ListAsync("PC-T").GetAwaiter().GetResult();Assert(list.Count==1&&list[0].Customer=="Asiakas");});
Test("Equipment side presets apply only when a side is not stored",()=>{
    Assert(EquipmentSides.Resolve("air_to_air_hp","","")==("air","air"));
    Assert(EquipmentSides.Resolve("ground_source_hp","","")==("brine","water"));
    Assert(EquipmentSides.Resolve("air_to_water_hp","","")==("air","water"));
    Assert(EquipmentSides.Resolve("chiller","","")==("water","water"));
    Assert(EquipmentSides.Resolve("cold_room","","")==("air","air"));
    Assert(EquipmentSides.Resolve("freezer","","")==("air","air"));
    Assert(EquipmentSides.Resolve("air_conditioner","","")==("direct","water"));
    Assert(EquipmentSides.Resolve("water_to_air_hp","","")==("water","air"));
    Assert(EquipmentSides.Resolve("air_to_air_hp","brine","water")==("brine","water"),"tallennettu puoli säilyy");
    Assert(EquipmentSides.Resolve("ground_source_hp","air","air")==("air","air"));
    Assert(EquipmentSides.Resolve("air_to_water_hp","brine","brine")==("brine","brine"));
    Assert(EquipmentSides.Resolve("water_to_air_hp","air","water")==("air","water"));
    Assert(EquipmentSides.Resolve("chiller","water","air")==("water","air"),"lauhdutin saa olla ilma");
    Assert(EquipmentSides.Resolve("cold_room","air","water")==("air","water"),"lauhdutin saa olla neste");
    Assert(EquipmentSides.Resolve("air_conditioner","water","air")==("water","air"),"VIK ei pakota puolia");
    Assert(EquipmentSides.Resolve("custom","","")==("water","water"),"custom sama kuin web");
    Assert(EquipmentSides.Resolve("","","")==("water","water"),"tuntematon sama oletus");
    Assert(EquipmentSides.Resolve("custom","air","air")==("air","air"),"custom säilyttää tallennetun");
});
Test("Separate evaporator/condenser coil roles retain independent measured values",()=>{var inputs=new[]{new Input(new Channel("e","T115i","Temperature","1",Kind.Temperature,1,"°C"),"EvapCoilTemperature",true),new Input(new Channel("c","T115i","Temperature","40",Kind.Temperature,40,"°C"),"CondCoilTemperature",true)};var reading=engine.Build("PC-T",inputs,null,true,"R410A",new(),time,out _);Near(reading.payload["evap_coil_c"],1);Near(reading.payload["cond_coil_c"],40);Assert(reading.payload.Count<=64);});
Test("PZEM energy contract is Wh and all per-phase values remain available",()=>{var p=PowerData.Parse("{\"tp\":1.2,\"e\":145230,\"u1\":231,\"i1\":2,\"pf1\":0.94}");Near(p.Values["e"]/1000,145.23);Near(p.Values["u1"],231);Near(p.Values["i1"],2);Near(p.Values["pf1"],.94);Assert(p.Values["u2"]==null);});Test("Partial circuit still calculates measurable saturation and superheat",()=>{var r=new Thermo().Calculate("R410A",new(){["LowPressure"]=4.4,["SuctionTemperature"]=18.4},null,new(),out _);Assert(r["evap_saturation_c"]!=null&&r["superheat_c"]>0&&r["cond_saturation_c"]==null&&!r.ContainsKey("cop"));});// Independent CoolProp 8.0.0 / Tillner-Roth & Yokozeki EOS: 5.42325 bar(a) -> -12.0492694 °C.
Test("R32 4.41 barg adds atmosphere once and interpolates, not the 5 bara grid floor",()=>{var t=new Thermo();var r=t.Calculate("R32",new(){["LowPressure"]=4.41,["HighPressure"]=20,["SuctionTemperature"]=18.4,["DischargeTemperature"]=60,["LiquidTemperature"]=25},null,new(),out _);Near(r["evap_saturation_c"],-12.0492694,.05);Near(r["superheat_c"],30.4492694,.05);Assert(Math.Abs(r["evap_saturation_c"]!.Value-t.SaturationAtGauge("R410A",4.41,false)!.Value)>.4);Assert(Math.Abs(r["evap_saturation_c"]!.Value-(-14.3306))>2);});
Test("Assessment ranges distinguish EEV and TXV without diagnosing a failed valve",()=>{var reading=new Reading("t","t",new(){["p_low_barg"]=7,["p_high_barg"]=25,["t_suction_c"]=20,["t_discharge_c"]=60,["t_liquid_c"]=30},new(){["superheat_c"]=10,["subcooling_c"]=5,["cop"]=3});var rules=new AssessmentEngine();Assert(rules.Evaluate(reading,"R32","eev",new(),Array.Empty<string>()).Single(a=>a.Title.StartsWith("Tulistus")).Level==AssessmentLevel.Warning);Assert(rules.Evaluate(reading,"R32","txv",new(),Array.Empty<string>()).Single(a=>a.Title.StartsWith("Tulistus")).Level==AssessmentLevel.Reference);Assert(rules.Evaluate(reading,"R32","txv",new(),new[]{"LowPressure"}).Any(a=>a.Explanation.Contains("käsinarvot",StringComparison.OrdinalIgnoreCase)));});
Test("Missing measurements and stopped-compressor pressure ratio limit diagnosis",()=>{var reading=new Reading("t","t",new(){["p_low_barg"]=4.41,["p_high_barg"]=4.41},new());var rules=new AssessmentEngine().Evaluate(reading,"R32","txv",new(),Array.Empty<string>());Assert(rules.Any(a=>a.Title=="Arvio on osittainen"));Assert(rules.Any(a=>a.Title.StartsWith("Painesuhde")&&a.Level==AssessmentLevel.Warning));});
Test("Malformed circuit nodes are ignored and required loop nodes restored",()=>{using var json=JsonDocument.Parse("{\"nodes\":[null,1,{\"kind\":\"receiver\",\"leg\":\"liquid\",\"order\":\"10\"}]}");var nodes=CircuitDocument.Parse(json.RootElement);Assert(nodes.Count==5&&nodes.Single(n=>n.Kind=="receiver").Order==10);});
Test("Equipment relevance hides liquid-only points for an ILP, electrical points stay in",()=>{using var json=JsonDocument.Parse("{\"equipment_type\":\"air_to_air_hp\"}");var p=ProjectConfiguration.Parse(json.RootElement);Assert(!p.IsRelevantRole("WaterFlow")&&p.IsRelevantRole("ElectricalPower")&&p.IsRelevantRole("CondAirInTemperature"));});
Test("Sähkölaatikon lähteet: teho ja virta samasta mittarista",()=>{
    var esp32=PowerData.Parse("{\"tp\":4.23,\"u1\":231,\"i1\":18.2,\"pf1\":0.94}");
    // ESP32 mittaa tehon, Teston pihtiamperimittari näyttää 0,0 A.
    var source=R1ElectricalSource.Resolve("esp32",4230,false,0.0,esp32,true);
    Assert(source.Meter=="esp32","lähte on ESP32");
    Near(source.PowerKw,4.23);
    Assert(source.CurrentA==null,"kolmivaiheessa virta näytetään vaiheriveillä");
    Near(source.OtherCurrentA,0.0);
    Assert(source.Warning!=null&&source.Warning.Contains("Pihtiamperimittari"),"ristiriidasta varoitetaan");
    // Testo on lähde: virta on samasta mittarista kuin teho.
    var testo=R1ElectricalSource.Resolve("testo",2500,true,11.2,null,false);
    Assert(testo.Meter=="testo","lähde on Testo");
    Near(testo.CurrentA,11.2);
    Assert(testo.OtherCurrentA==null,"toista mittaria ei ole");
    Assert(testo.Estimated,"arvio on merkitty");
    Assert(testo.Warning==null,"ei ristiriitaa");
    // Ilman mittaria lukema on käsinsyötetty.
    var manual=R1ElectricalSource.Resolve(null,3000,false,null,null,false);
    Assert(manual.Meter=="manual"&&manual.CurrentA==null&&manual.Warning==null);
});
Test("Testo current alone marks the electrical meter as connected",()=>{var clamp=new Channel("t","T770","ClampCurrentAC","1",Kind.Current,12.3,"A");var reading=engine.Build("PC-T",new[]{new Input(clamp,"ElectricalCurrent",true)},null,false,"R410A",new(),time,out _);Assert(reading.payload["_status_electrical_connected"]==1);Assert(reading.payload["electrical_power_w"]==null);var none=engine.Build("PC-T",new[]{new Input(new Channel("t","T115i","Temperature","1",Kind.Temperature,1,"C"),"SuctionTemperature",true)},null,false,"R410A",new(),time,out _);Assert(none.payload["_status_electrical_connected"]==0);});
Test("High pressure choice: air heat pumps default to not measured, the project setting decides",()=>{using var unset=JsonDocument.Parse("{\"equipment_type\":\"air_to_air_hp\"}");Assert(!ProjectConfiguration.Parse(unset.RootElement).MeasuresHighPressure);using var yes=JsonDocument.Parse("{\"equipment_type\":\"air_to_air_hp\",\"high_pressure_measured\":true}");Assert(ProjectConfiguration.Parse(yes.RootElement).MeasuresHighPressure);using var no=JsonDocument.Parse("{\"equipment_type\":\"water_to_water_hp\",\"high_pressure_measured\":false}");Assert(!ProjectConfiguration.Parse(no.RootElement).MeasuresHighPressure);});
Test("Without high pressure the COP comes from the measured heat output, not from the refrigerant",()=>{var inputs=new[]{new Input(new Channel("e","T115i","Temperature","1",Kind.Temperature,20,"°C"),"EvapAirInTemperature",true),new Input(new Channel("e2","T115i","Temperature","2",Kind.Temperature,10,"°C"),"EvapAirOutTemperature",true),new Input(new Channel("f","T405i","VolumeFlow","1",Kind.VolumeFlow,600,"m³/h"),"AirVolumeFlow",true),new Input(new Channel("p","PZEM","Power","1",Kind.Power,2000,"W"),"ElectricalPower",true)};var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,highPressureMeasured:false);Assert(reading.calculated["cop"]!=null,"COP mitataan lämpötehosta");Assert(reading.calculated["superheat_c"]==null,"kylmäaineen tilaa ei lasketa");});
Test("Heating mode measures the heat output from the condenser side",()=>{var inputs=new[]{new Input(new Channel("c","T115i","Temperature","1",Kind.Temperature,20,"°C"),"CondAirInTemperature",true),new Input(new Channel("c2","T115i","Temperature","2",Kind.Temperature,30,"°C"),"CondAirOutTemperature",true),new Input(new Channel("f","T405i","VolumeFlow","1",Kind.VolumeFlow,600,"m³/h"),"CondAirVolumeFlow",true),new Input(new Channel("p","PZEM","Power","1",Kind.Power,2000,"W"),"ElectricalPower",true)};var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,highPressureMeasured:false,heatingMode:true);
Test("Heat pump COP uses the useful output: heating power in heating mode",()=>{
    // COP lasketaan liuospuolesta (säännöt 2 ja 7): lämmitystilassa hyödyllinen
    // teho on lauhduttimen puolen lämpöteho.
    var inputs=new[]{new Input(new Channel("c","T115i","Temperature","1",Kind.Temperature,20,"°C"),"CondInTemperature",true),new Input(new Channel("c2","T115i","Temperature","2",Kind.Temperature,30,"°C"),"CondOutTemperature",true),new Input(new Channel("f","T405i","VolumeFlow","1",Kind.VolumeFlow,20,"l/min"),"CondWaterFlow",true),new Input(new Channel("p","PZEM","Power","1",Kind.Power,2000,"W"),"ElectricalPower",true)};
    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,highPressureMeasured:false,heatingMode:true,condMedium:"water");
    Assert(reading.calculated["cop"]!=null,"lämmityksen COP");
    // 20 l/min vettä ja 10 K: 20/60·0,998·4,186·10 = 13,92 kW → COP = 6,96
    Near(reading.calculated["cop"]!.Value,6.9627133,.0001);
    // Kylmäainepuolen laskenta säilyy erillisenä ristiintarkistuksena.
    var s=new Dictionary<string,double?> { ["LowPressure"]=7,["HighPressure"]=25,["SuctionTemperature"]=15,["DischargeTemperature"]=80,["LiquidTemperature"]=35};
    var compressor=new Compressor{Manufacturer="Test fixture",DisplacementM3h=10};
    var refrigerant=new Thermo().Calculate("R410A",s,2,compressor,out _);
    Assert(refrigerant["compressor_cop"] is >0,"kylmäainepuolen hyötysuhde lasketaan");
    Assert(!refrigerant.ContainsKey("cop"),"kylmäainepuolesta ei lasketa COP:ia");
});Assert(reading.calculated["cop"]!=null,"lämmityksen COP");Assert(reading.calculated["cop"]!.Value>0,"lämmityksen COP on positiivinen");});
Test("Projektin käsin tallennetut arvot täydentävät puuttuvan mittarin",()=>{using var json=JsonDocument.Parse("{\"id\":\"p1\",\"name\":\"MLP\",\"equipment_type\":\"ground_source_hp\",\"manual_points\":{\"electrical_power_w\":5000,\"p_low_barg\":3.2}}");var project=ProjectConfiguration.Parse(json.RootElement);Assert(project.ManualPoints.Count==2,"projektin käsinarvot");Assert(project.ManualPoints["electrical_power_w"]==5000,"sähköteho");var manual=new Input(new Channel("PROJEKTI-ElectricalPower","Projekti","ElectricalPower","1",Kind.Power,5000,"W"),"ElectricalPower",true);var inputs=new[]{new Input(new Channel("e","T115i","Temperature","1",Kind.Temperature,20,"°C"),"EvapAirInTemperature",true),new Input(new Channel("e2","T115i","Temperature","2",Kind.Temperature,10,"°C"),"EvapAirOutTemperature",true),new Input(new Channel("f","T405i","VolumeFlow","1",Kind.VolumeFlow,600,"m³/h"),"AirVolumeFlow",true),manual};var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,highPressureMeasured:false);Assert(reading.calculated["cop"]!=null,"COP projektin sähkötehosta");Assert(Measurement.RoleForField("electrical_power_w")=="ElectricalPower","avain rooliksi");});
Test("Projektin manual_points ja virtaamasarakkeet ovat sama tieto kuin webissä",()=>{
    using var stored=JsonDocument.Parse("{\"id\":\"b4958e08\",\"manual_points\":{\"p_low_barg\":4},\"evap_flow_l_min\":0,\"cond_flow_l_min\":0}");
    var project=ProjectConfiguration.Parse(stored.RootElement);
    Assert(project.ManualPoints.Count==1,"nollavirtaama ei ole käsinarvo");
    Assert(project.ManualPoints["p_low_barg"]==4,"imupaine");
    using var legacy=JsonDocument.Parse("{\"id\":\"p\",\"evap_flow_l_min\":18.5,\"cond_flow_l_min\":0,\"manual_points\":{\"t_suction_c\":6}}");
    var flows=ProjectConfiguration.Parse(legacy.RootElement);
    Assert(flows.ManualPoints["evap_flow"]==18.5,"sarakkeen virtaama");
    Assert(flows.ManualPoints["t_suction_c"]==6,"muu piste säilyy");
    Assert(!flows.ManualPoints.ContainsKey("cond_flow"),"nollaa ei kopioida");
    using var preferred=JsonDocument.Parse("{\"manual_points\":{\"evap_flow\":9},\"evap_flow_l_min\":18}");
    Assert(ProjectConfiguration.Parse(preferred.RootElement).ManualPoints["evap_flow"]==9,"objekti voittaa sarakkeen");
    var choice=ProjectManual.Select(4.2,9);
    Assert(!choice.Manual&&choice.Value==4.2,"mitattu voittaa");
    var missing=ProjectManual.Select(null,4);
    Assert(missing.Manual&&missing.Value==4,"käsin täydentää puuttuvan");
    var patch=ProjectManual.Build(project.ManualPoints,new (string,double?)[]{("LowPressure",6.5),("WaterFlow",18)});
    Assert(patch.Points["p_low_barg"]==6.5,"imupaine päivittyy");
    Assert(patch.Points["evap_flow"]==18,"virtaama on payload-avain");
    Assert(patch.WriteEvapFlow&&patch.EvapFlowLMin==18,"evap_flow_l_min");
    Assert(!patch.WriteCondFlow,"toista virtaamaa ei kirjoiteta");
    var cleared=ProjectManual.Build(patch.Points,new (string,double?)[]{("LowPressure",null),("CondWaterFlow",0)});
    Assert(!cleared.Points.ContainsKey("p_low_barg"),"tyhjä poistaa pisteen");
    Assert(cleared.Points["evap_flow"]==18,"muu piste säilyy");
    Assert(cleared.WriteCondFlow&&cleared.CondFlowLMin==0,"nollavirtaama tyhjentää sarakkeen");
    Assert(!cleared.Points.ContainsKey("cond_flow"),"nollavirtaama ei jää objektiin");
    var sensor=new Input(new Channel("p","Testo","Pressure","1",Kind.Pressure,7.2,"bar"),"LowPressure",true);
    var hand=new Input(new Channel("PROJEKTI-LowPressure","Projekti","LowPressure","1",Kind.Pressure,4,"bar"),"LowPressure",true);
    var reading=engine.Build("PC-T",new[]{sensor,hand},null,false,"R410A",new(),time,out _);
    Near(reading.payload["p_low_barg"],7.2);
    var onlyHand=engine.Build("PC-T",new[]{hand},null,false,"R410A",new(),time,out _);
    Near(onlyHand.payload["p_low_barg"],4);
});
Test("Arvioitu virtaama Q/(cp·ρ·ΔT), sähkötehoa ei keksitä",()=>{
    var evap=EstimatedFlow.Liquid("brine",4,-4,12);
    Assert(evap!=null && evap.LitresPerMinute>0,"höyrystimen arvio");
    Assert(evap!.LowReliability==false,"ΔT 8 K on luotettava");
    Assert(EstimatedFlow.Liquid("brine",50,50.5,12)==null,"alle 1 K ei riitä");
    Assert(EstimatedFlow.CondCapacityKw(12,null)==null,"sähkötehoa ei keksitä");
    Assert(EstimatedFlow.CondCapacityKw(12,3)==15,"lauhdutin = kylmäteho + mitattu sähkö");
    var reason=EstimatedFlow.MissingReason("water",50,51,null,condSide:true,hasElectricalPower:false);
    Assert(reason!=null && reason.Contains("Sähkötehoa ei keksitä"),"lauhduttimen syy");
});
Test("Käsisyötetty sähköteho laskee COP:n, vaikka mittaria ei ole",()=>{var manual=new Input(new Channel("MANUAL-ElectricalPower","Käsin","ElectricalPower","1",Kind.Power,5000,"W"),"ElectricalPower",true);var inputs=new[]{new Input(new Channel("e","T115i","Temperature","1",Kind.Temperature,20,"°C"),"EvapAirInTemperature",true),new Input(new Channel("e2","T115i","Temperature","2",Kind.Temperature,10,"°C"),"EvapAirOutTemperature",true),new Input(new Channel("f","T405i","VolumeFlow","1",Kind.VolumeFlow,600,"m³/h"),"AirVolumeFlow",true),manual};var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,highPressureMeasured:false);Assert(reading.calculated["cop"]!=null,"COP käsisyötetyllä sähköteholla");Near(reading.payload["electrical_power_w"],5000);});
Test("New refrigerant points keep their own payload keys",()=>{var inputs=new[]{new Input(new Channel("t1","T115i","Temperature","1",Kind.Temperature,8,"°C"),"ExpansionOutTemperature",true),new Input(new Channel("t2","T115i","Temperature","2",Kind.Temperature,16,"°C"),"SuctionTemperature",true)};var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _);Near(reading.payload["t_expansion_out_c"],8);Near(reading.payload["t_suction_c"],16);});
Test("Imupuolella on vain yksi mitattu lämpötila: imuputki",()=>{
    // Imukaasu-rooli on poistettu: kylmäaineen lämpötila lasketaan paineesta.
    Assert(!Roles.All.Any(r=>r.Id=="SuctionLineTemperature"));
    Assert(!Measurement.Fields.ContainsKey("SuctionLineTemperature"));
    Assert(Roles.Find("SuctionTemperature").Label.Contains("Imuputki"));
    Assert(Measurement.Fields["SuctionTemperature"]=="t_suction_c");
});
Test("Offline queue keeps the project of every sample",()=>{var dir=Path.Combine(Path.GetTempPath(),"r1-queue-"+Guid.NewGuid());Directory.CreateDirectory(dir);try{var path=Path.Combine(dir,"pending.json");var reading=new Reading("s1","2026-11-11T12:00:00Z",new(){["p_low_barg"]=7.1},new());PendingQueueFile.Save(path,new List<PendingSample>{new PendingSample("project-a",reading)});var loaded=PendingQueueFile.Load(path);Assert(loaded.Count==1,"vain yksi näyte");Assert(loaded[0].ProjectId=="project-a","projekti");Assert(loaded[0].Reading!=null,"näyte null");Assert(loaded[0].Reading.sample_id=="s1","näytteen tunnus");File.WriteAllText(path,JsonSerializer.Serialize(new List<Reading>{reading}));var legacy=PendingQueueFile.Load(path);Assert(legacy.Count==1,"vanha jono");Assert(legacy[0].ProjectId==null,"vanha jono ilman projektia");Assert(legacy[0].Reading.sample_id=="s1","vanha näyte");}finally{if(Directory.Exists(dir))Directory.Delete(dir,true);}});if(args.Contains("--live")) {
    var i=Array.IndexOf(args,"--live");var host=args.Length>i+1 ? args[i+1] : "192.168.50.61";
    try {using var client=new TestoClient();var live=await client.Read(host);Console.WriteLine($"LIVE {host}: {live.ProbeCount} probes / {live.Channels.Count} channels / Testo {live.AppVersion}");foreach(var c in live.Channels)Console.WriteLine($"LIVE {c.Model} {c.Serial} {c.Name} = {c.Value} {c.Unit}");Test("Live iPhone endpoint returns all three connected probes",()=>Assert(live.ProbeCount>=3));}
    catch(Exception e){Test("Live iPhone",()=>throw new Exception(e.Message));}
}
if(args.Contains("--scan")) {
    var i=Array.IndexOf(args,"--scan");var prefix=args.Length>i+1 ? args[i+1] : "192.168.50";
    try{using var client=new TestoClient();using var timeout=new CancellationTokenSource(TimeSpan.FromSeconds(40));var hosts=await client.Scan(prefix,timeout.Token);Console.WriteLine("SCAN "+prefix+".0/24 -> "+string.Join(", ",hosts.Select(h=>h.Label)));Test("LAN scan validates Testo endpoint",()=>Assert(hosts.Length>0));}catch(Exception e){Test("LAN scan",()=>throw new Exception(e.Message));}
}
if(args.Contains("--shelly")) {
    var i=Array.IndexOf(args,"--shelly");var host=args.Length>i+1 ? args[i+1] : "192.168.50.120";
    try{using var client=new ShellyClient();var shellyData=await client.Read(host);Console.WriteLine($"SHELLY {host}: {shellyData.TotalPowerW} W / {shellyData.TotalCurrentA} A / {shellyData.TotalApparentPowerVa} VA");foreach(var shellyPhase in shellyData.Phases)Console.WriteLine($"SHELLY {shellyPhase.Name}: {shellyPhase.VoltageV} V {shellyPhase.CurrentA} A {shellyPhase.PowerW} W cos {shellyPhase.PowerFactor}");Test("Live Shelly read returns three phases",()=>Assert(shellyData.Phases.Count==3));}
    catch(Exception e){Test("Live Shelly",()=>throw new Exception(e.Message));}
}
if(args.Contains("--shelly-scan")) {
    var i=Array.IndexOf(args,"--shelly-scan");var prefix=args.Length>i+1 ? args[i+1] : "192.168.50";
    try{using var client=new ShellyClient();using var timeout=new CancellationTokenSource(TimeSpan.FromSeconds(60));var hosts=await client.Scan(prefix,timeout.Token);Console.WriteLine("SHELLY SCAN "+prefix+".0/24 -> "+string.Join(", ",hosts));Test("LAN scan finds the Shelly meter",()=>Assert(hosts.Length>0));}
    catch(Exception e){Test("LAN scan",()=>throw new Exception(e.Message));}
}
if(args.Contains("--timing")) {
    using var client=new TestoClient();var host="192.168.50.61";var start=System.Diagnostics.Stopwatch.StartNew();
    Console.WriteLine("TESTO TIMING: one HTTP poll per 0.5 s, 20 observations; no source timestamp available.");
    for(int i=0;i<20;i++) {
        var live=await client.Read(host);Console.WriteLine($"POLL {start.Elapsed.TotalSeconds:F3}s "+string.Join("; ",live.Channels.Select(c=>$"{c.Serial}/{c.Name}={c.Value} {c.Unit}")));
        if(i<19)await Task.Delay(TimeSpan.FromSeconds(Math.Max(0,(i+1)*.5-start.Elapsed.TotalSeconds)));
    }
}
Test("Käsilaskettu arvo ohittaa lasketun arvon analyysissa eikä lähde lähetettävään näytteeseen",()=>{
    var reading=new Reading("id","2026-11-11T05:00:00Z",new Dictionary<string,double?>(),new Dictionary<string,double?>{["cop"]=2.1});
    var applied=ManualCalculated.Apply(reading,new Dictionary<string,double?>{["cop"]=3.4,["mass_flow_kg_s"]=0.12});
    Assert(applied==2);
    Near(reading.calculated["cop"],3.4);
    Near(reading.calculated["mass_flow_kg_s"],0.12);
    // Tyhjä arvo ei tee mitään ja tuntematon avain ohitetaan.
    var other=new Reading("id2","2026-11-11T05:00:00Z",new Dictionary<string,double?>(),new Dictionary<string,double?>());
    ManualCalculated.Apply(other,new Dictionary<string,double?>{["cop"]=null,["unknown_key"]=5});
    Assert(other.calculated.Count==0);
    // Käsinsyötettävät avaimet ovat laskennan tuloksia, ei anturiarvoja.
    Assert(ManualCalculated.IsKnown("cop") && ManualCalculated.IsKnown("cooling_capacity_kw"));
    Assert(!ManualCalculated.IsKnown("p_low_barg"));
});
Test("Teston yhden vaiheen mittaus pysyy vaiheen watteina myös 3-vaiheessa",()=>{
    var values=new Dictionary<string,double?>{["ElectricalPower"]=2500.0};
    Near(Measurement.TestoPowerKw(values,null,false)!.Value,2.5);
    Near(Measurement.TestoPowerKw(values,null,true)!.Value,7.5);
    // Ilman omaa tehokanavaa teho lasketaan vaiheen arvoista: P = U * I * cos fi.
    var current=new Dictionary<string,double?>{["ElectricalCurrent"]=10.0,["ElectricalVoltage"]=230.0,["ElectricalPowerFactor"]=0.9};
    Near(Measurement.TestoPowerKw(current,null,false)!.Value,2.07);
    // Jännite ja tehokerroin otetaan ESP32-mittasalkusta, jos Testolta ei ole.
    var pzem=PowerData.Parse("{\"tp\":1,\"u1\":230,\"pf1\":0.9}");
    Near(Measurement.TestoPowerKw(new Dictionary<string,double?>{["ElectricalCurrent"]=10.0},pzem,false)!.Value,2.07);
    Assert(Measurement.TestoPowerKw(new Dictionary<string,double?>{},null,false)==null);
});
Test("Projektin sähkömittari määrää tehon lähteen ja arvio-lipun",()=>{
    var pzem=PowerData.Parse("{\"tp\":3,\"u1\":230,\"pf1\":0.9}");
    var testo=new Input(new Channel("t","T770","Power","1",Kind.Power,2500,"W"),"ElectricalPower",true);
    // Testo mittaa yhden vaiheen: ilman virtaa teho arvioidaan kolminkertaisena, kerran.
    var withTesto=engine.Build("PC-T",new[]{testo},pzem,true,"R410A",new(),time,out _,electricalMeter:"testo");
    Near(withTesto.payload["electrical_power_w"],7500);
    Near(withTesto.payload["_status_electrical_phase_estimate"],1);
    Assert(!withTesto.payload.ContainsKey("electrical_total_current_a"),"pihti ei lähetä kokonaisvirtaa");
    // ESP32 mittaa kaikki vaiheet: tulos on tarkka eikä arvio-lippua laiteta.
    var withEsp32=engine.Build("PC-T",new[]{testo},pzem,true,"R410A",new(),time,out _,electricalMeter:"esp32");
    Near(withEsp32.payload["electrical_power_w"],3000);
    Assert(!withEsp32.payload.ContainsKey("_status_electrical_phase_estimate"),"ESP32 ei arvioi");
    // Ilman mittarivalintaa käytetään ESP32:ta, kun se on yhteydessä.
    var automatic=engine.Build("PC-T",new[]{testo},pzem,true,"R410A",new(),time,out _);
    Near(automatic.payload["electrical_power_w"],3000);
    // 1-vaiheessa Teston lukema on koko laitteen teho eikä sitä arvioida.
    var single=engine.Build("PC-T",new[]{testo},pzem,false,"R410A",new(),time,out _,electricalMeter:"testo");
    Near(single.payload["electrical_power_w"],2500);
    Assert(!single.payload.ContainsKey("_status_electrical_phase_estimate"),"1-vaiheessa ei arviota");
    // Sähkön lähde kirjataan mukaan, jotta kaavio näyttää mistä teho on tullut.
    Near(withTesto.payload["_status_electrical_source"],2);
    Near(withEsp32.payload["_status_electrical_source"],1);
    var manualPower=new Input(new Channel("MANUAL-ElectricalPower","Kasin","ElectricalPower","1",Kind.Power,5000,"W"),"ElectricalPower",true);
    var manualReading=engine.Build("PC-T",new[]{manualPower},null,false,"R410A",new(),time,out _);
    Near(manualReading.payload["_status_electrical_source"],3);
});
Test("Shelly Pro 3EM:n RPC-vastaus lukee vaiheet ja summat",()=>{
    var body="{\"id\":0,\"a_current\":4.029,\"a_voltage\":236.1,\"a_act_power\":951.2,\"a_pf\":1,\"b_current\":4.027,\"b_voltage\":236.2,\"b_act_power\":951.1,\"b_pf\":1,\"c_current\":3.03,\"c_voltage\":236.4,\"c_act_power\":715.4,\"c_pf\":1,\"n_current\":null,\"total_current\":11.086,\"total_act_power\":2617.7,\"total_aprt_power\":2620.1}";
    var data=ShellyData.Parse(body);
    Near(data.TotalPowerW!.Value,2617.7);
    Near(data.TotalCurrentA!.Value,11.086);
    Assert(data.Phases.Count==3,"kolme vaihetta");
    Near(data.Phases[0].VoltageV!.Value,236.1);
    Near(data.Phases[2].PowerW!.Value,715.4);
    var power=data.ToPowerData();
    Near(power.EffectiveKw(true)!.Value,2.6177);
    Near(power.Values["u1"]!.Value,236.1);
    Near(power.Values["i3"]!.Value,3.03);
    // JSON-RPC-kääntö hyväksytään myös.
    var wrapped=ShellyData.Parse("{\"id\":1,\"result\":"+body+"}");
    Near(wrapped.TotalPowerW!.Value,2617.7);
    // Osoite hyväksytään vain lähiverkosta.
    ShellyClient.ValidateHost("192.168.50.61");
    var rejected=false;
    try{ShellyClient.ValidateHost("8.8.8.8");}catch(FormatException){rejected=true;}
    Assert(rejected,"ulkoverkon osoite pitää hylätä");
});
Test("Shelly EM3 (Gen1) lukee vaiheet /status-taulukosta",()=>{
    // Gen1 (Shelly EM3) ei tunnista RPC-rajapintaa: vaiheet ovat
    // "emeters"-taulukossa ja kokonaisteho "total_power"-kentässä.
    var body="{\"wifi_sta\":{\"connected\":true,\"ip\":\"192.168.50.120\"},\"relays\":[{\"ison\":false}],\"emeters\":[{\"power\":261.62,\"pf\":0.73,\"current\":1.52,\"voltage\":234.04,\"is_valid\":true},{\"power\":5232.74,\"pf\":1.00,\"current\":23.56,\"voltage\":220.51,\"is_valid\":true},{\"power\":852.78,\"pf\":0.86,\"current\":4.24,\"voltage\":231.47,\"is_valid\":true}],\"total_power\":6347.14,\"emeter_n\":{\"current\":0.00}}";
    var data=ShellyData.Parse(body);
    Assert(data.Phases.Count==3,"kolme vaihetta");
    Near(data.Phases[0].VoltageV!.Value,234.04);
    Near(data.Phases[0].CurrentA!.Value,1.52);
    Near(data.Phases[0].PowerW!.Value,261.62);
    Near(data.Phases[1].PowerW!.Value,5232.74);
    Near(data.Phases[2].PowerFactor!.Value,0.86);
    Near(data.TotalPowerW!.Value,6347.14);
    // Kokonaisvirta summataan vaiheista, koska Gen1 ei ilmoita sitä.
    Near(data.TotalCurrentA!.Value,29.32);
    var power=data.ToPowerData();
    Near(power.Values["tp"]!.Value,6.34714);
    Near(power.Values["i_total"]!.Value,29.32);
    // Mitattu vaihe (is_valid = false) jätetään pois.
    var invalid=ShellyData.Parse("{\"emeters\":[{\"power\":0,\"pf\":0,\"current\":0,\"voltage\":230,\"is_valid\":false},{\"power\":100,\"pf\":1,\"current\":1,\"voltage\":230,\"is_valid\":true},{\"power\":0,\"pf\":0,\"current\":0,\"voltage\":230,\"is_valid\":false}],\"total_power\":100}");
    Assert(invalid.Phases[0].PowerW==null,"virheellinen vaihe jää pois");
    Near(invalid.TotalPowerW!.Value,100);
});
Test("Kolmivaiheinen Shelly mahtuu mittauspakettiin",()=>{
    // Täydellinen anturisto (kaikki roolit) ja kolmivaiheinen Shelly: näytteen
    // kenttämäärä nousee yli 60:een, joten raja ei saa jäädä 64:ään.
    var inputs=Measurement.Fields.Keys.Select((role,index)=>new Input(new Channel("T"+(index+1),"Model","Ch"+index,role,Kind.Temperature,10,"°C"),role,true)).ToArray();
    var shelly=ShellyData.Parse("{\"emeters\":[{\"power\":254.97,\"pf\":0.73,\"current\":1.47,\"voltage\":234.49,\"is_valid\":true},{\"power\":5293.35,\"pf\":1.00,\"current\":23.84,\"voltage\":220.74,\"is_valid\":true},{\"power\":776.35,\"pf\":0.85,\"current\":3.92,\"voltage\":232.19,\"is_valid\":true}],\"total_power\":6324.67}");
    var reading=engine.Build("PC-T",inputs,shelly.ToPowerData(),true,"R410A",new(),time,out _,electricalMeter:"shelly_pro_3em");
    Assert(reading.payload.Count>60,"täysi anturisto ylittää 60 kenttää: "+reading.payload.Count);
    Assert(reading.payload.Count<=Measurement.MaxPayloadFields,"paketti mahtuu kenttärajaan: "+reading.payload.Count);
    Near(reading.payload["electrical_l1_power_w"],254.97);
    Near(reading.payload["electrical_l2_current_a"],23.84);
    Near(reading.payload["electrical_total_current_a"],29.23);
});
Test("Shelly on sähkön päälähde ja sen vaiheet julkaistaan",()=>{
    var data=ShellyData.Parse("{\"a_current\":4.029,\"a_voltage\":236.1,\"a_act_power\":951.2,\"a_pf\":1,\"b_current\":4.027,\"b_voltage\":236.2,\"b_act_power\":951.1,\"b_pf\":1,\"c_current\":3.03,\"c_voltage\":236.4,\"c_act_power\":715.4,\"c_pf\":1,\"total_current\":11.086,\"total_act_power\":2617.7}");
    var reading=engine.Build("PC-S",new Input[0],data.ToPowerData(),true,"R410A",new(),time,out _,electricalMeter:"shelly_pro_3em");
    Near(reading.payload["electrical_power_w"],2617.7);
    // Lähdekoodi 4 kertoo, että teho on mitattu Shellylla.
    Near(reading.payload["_status_electrical_source"],4);
    Near(reading.payload["electrical_l1_voltage_v"],236.1);
    Near(reading.payload["electrical_l3_power_w"],715.4);
    Near(reading.payload["electrical_total_current_a"],11.086);
    Assert(!reading.payload.ContainsKey("_status_electrical_phase_estimate"),"2-3 vaihetta ei ole arvio");
    Near(reading.payload["electrical_l1_power_factor"],1);
    var source=R1ElectricalSource.Resolve("shelly_pro_3em",2617.7,false,null,data.ToPowerData(),true,4);
    Assert(source.Meter=="shelly_pro_3em","Shelly on lähde");
    Near(source.CurrentA!.Value,11.086);
});
Test("Yksi Shelly-vaihe 3-vaiheprojektissa lähetetään kertomatta",()=>{
    var data=ShellyData.Parse("{\"a_current\":4.029,\"a_voltage\":236.1,\"a_act_power\":951.2,\"a_pf\":1,\"b_current\":0.02,\"b_voltage\":236.2,\"b_act_power\":0,\"b_pf\":1,\"c_current\":0,\"c_voltage\":236.4,\"c_act_power\":0,\"c_pf\":1,\"total_current\":4.049,\"total_act_power\":951.2}");
    var reading=engine.Build("PC-S",new Input[0],data.ToPowerData(),true,"R410A",new(),time,out _,electricalMeter:"shelly_pro_3em");
    Near(reading.payload["electrical_power_w"],951.2);
    Near(reading.payload["electrical_current_a"],4.029);
    Near(reading.payload["electrical_l1_voltage_v"],236.1);
    Near(reading.payload["_status_electrical_phase_estimate"],1);
    Near(reading.payload["_status_electrical_connected"],1);
    Assert(!reading.payload.ContainsKey("electrical_total_current_a"),"yhtä vaihetta ei lähetetä kokonaisvirtana");
});
Test("Shellyn nollalukema lukitsee avaimella eikä arvioi vaihetta",()=>{
    var data=ShellyData.Parse("{\"a_current\":0,\"a_voltage\":230,\"a_act_power\":0,\"a_pf\":1,\"b_current\":0,\"b_voltage\":230,\"b_act_power\":0,\"b_pf\":1,\"c_current\":0,\"c_voltage\":230,\"c_act_power\":0,\"c_pf\":1,\"total_current\":0,\"total_act_power\":0}");
    var reading=engine.Build("PC-S",new Input[0],data.ToPowerData(),true,"R410A",new(),time,out _,electricalMeter:"shelly_pro_3em");
    Near(reading.payload["electrical_power_w"],0);
    Near(reading.payload["electrical_total_current_a"],0);
    Near(reading.payload["_status_electrical_connected"],1);
    Assert(!reading.payload.ContainsKey("_status_electrical_phase_estimate"),"nolla ei ole yhden vaiheen arvio");
});
Test("Ei mittaria piilottaa sähkökortin ja poistaa mittausavaimet",()=>{
    var reading=engine.Build("PC-H",new Input[0],PowerData.Parse("{\"tp\":1,\"p1\":1}"),false,"R410A",new(),time,out _);
    Measurement.HideElectricalCard(reading.payload);
    Near(reading.payload["_status_electrical_enabled"],0);
    Near(reading.payload["_status_electrical_connected"],0);
    Assert(!reading.payload.Keys.Any(k=>k.StartsWith("electrical_")),"mittausavaimet puuttuvat");
});
Test("Lämmitystila vain ilmalämpöpumpulla (ILP)",()=>{
    using var ilp=JsonDocument.Parse("{\"equipment_type\":\"air_to_air_hp\"}");
    using var vilp=JsonDocument.Parse("{\"equipment_type\":\"water_to_air_hp\"}");
    using var mlp=JsonDocument.Parse("{\"equipment_type\":\"ground_source_hp\"}");
    Assert(ProjectConfiguration.Parse(ilp.RootElement).AllowsHeatingMode);
    Assert(!ProjectConfiguration.Parse(vilp.RootElement).AllowsHeatingMode);
    Assert(!ProjectConfiguration.Parse(mlp.RootElement).AllowsHeatingMode);
});
Test("PC kirjoittaa mittarin ja tyhjentää osoitteen nullina",()=>{
    Assert(ProjectConfiguration.ElectricalMeterCode("Shelly EM3 / Pro 3EM")=="shelly_pro_3em");
    Assert(ProjectConfiguration.ElectricalMeterCode("Ei mittaria")==null);
    Assert(ShellyClient.StatusUrl("192.168.50.61")=="http://192.168.50.61/rpc/EM.GetStatus?id=0");
    using var cloud=new Cloud(new StubHandler(req=>{
        Assert(req.Method==HttpMethod.Patch);
        Assert(req.RequestUri!.AbsolutePath=="/rest/v1/r1_projects");
        Assert(req.RequestUri.Query.Contains("id=eq.p1"));
        var body=req.Content!.ReadAsStringAsync().GetAwaiter().GetResult();
        using var json=JsonDocument.Parse(body);
        Assert(json.RootElement.GetProperty("electrical_meter").ValueKind==JsonValueKind.Null);
        Assert(json.RootElement.GetProperty("electrical_meter_host").ValueKind==JsonValueKind.Null);
        return Task.FromResult(new HttpResponseMessage(System.Net.HttpStatusCode.OK){Content=new StringContent("{}")});
    }));
    cloud.Request(HttpMethod.Patch,"/rest/v1/r1_projects?id=eq.p1",new Dictionary<string,string?>{["electrical_meter"]=null,["electrical_meter_host"]=null},token:"saved-test-session",writeNulls:true).GetAwaiter().GetResult();
});
Test("Mittarin nolla ei estä käsinsyötettyä sähkötehoa",()=>{
    // Laite on pois päältä: mittari lukee 0 A, joten käsinsyötetty teho
    // täydentää puuttuvan mittauksen.
    var zero=new Input(new Channel("t","T770","Current","1",Kind.Current,0,"A"),"ElectricalCurrent",true);
    var manual=new Input(new Channel("MANUAL-ElectricalPower","Kasin","ElectricalPower","1",Kind.Power,5000,"W"),"ElectricalPower",true);
    var reading=engine.Build("PC-Z",new[]{zero,manual},null,false,"R410A",new(),time,out _,electricalMeter:"testo");
    Near(reading.payload["electrical_power_w"],5000);
    Near(reading.payload["_status_electrical_source"],3);
});
Test("Sähköasetukset tulevat projektista eikä tuntematta arvoa hyväksytä",()=>{
    using var json=JsonDocument.Parse("{\"id\":\"p\",\"supply_phase\":\"three_phase\",\"electrical_meter\":\"testo\"}");
    var project=ProjectConfiguration.Parse(json.RootElement);
    Assert(project.SupplyPhase==3&&project.ElectricalMeter=="testo");
    Assert(project.ElectricalMeterLabel.Contains("Testo"));
    using var unknown=JsonDocument.Parse("{\"id\":\"p2\",\"electrical_meter\":\"mystery\"}");
    var other=ProjectConfiguration.Parse(unknown.RootElement);
    Assert(other.ElectricalMeter==null&&other.SupplyPhase==null);
    using var shelly=JsonDocument.Parse("{\"id\":\"p3\",\"electrical_meter\":\"shelly_pro_3em\",\"electrical_meter_host\":\"192.168.50.61\"}");
    var shellyProject=ProjectConfiguration.Parse(shelly.RootElement);
    Assert(shellyProject.ElectricalMeter=="shelly_pro_3em"&&shellyProject.ElectricalMeterHost=="192.168.50.61");
    Assert(shellyProject.ElectricalMeterLabel.Contains("Shelly"));
});
Test("Maalämpöpumpun kaaviossa lämmitys- ja keruupiiri kiinnitetään lämpönvaihtimiin",()=>{
    Assert(HydronicAnchored.Policy("ground_source_hp")==(true,true));
    Assert(HydronicAnchored.Policy("air_to_water_hp")==(true,false));Assert(HydronicAnchored.Policy("water_to_air_hp")==(true,false));
    Assert(HydronicAnchored.Policy("exhaust_air_hp")==(true,false));

    Assert(HydronicAnchored.Policy(null)==(false,false));
    var drawing=HydronicAnchored.Layout(new HydronicLayoutInput(true,true,HydronicOptions.Default,
        new HydronicPoint(134,348),new HydronicPoint(134,292),168,
        new HydronicPoint(870,348),new HydronicPoint(870,292),836,"VESI","KERUULIUOS"));
    Assert(drawing!=null,"piiri piirtyy");
    // Lämmitys lähtee lauhduttimen alemmasta vesiputkesta ja palaa ylempään.
    Assert(drawing!.Boxes.Any(b=>b.Key=="cond_out_c"&&b.Caption=="ULOS"));
    Assert(drawing.Boxes.Any(b=>b.Key=="cond_in_c"&&b.Caption=="SISÄÄN"));
    Assert(drawing.Boxes.Any(b=>b.Key=="cond_flow"&&b.Unit=="l/min"));
    // Keruu lähtee höyrystimen alemmasta liitoksesta ja palaa ylempään.
    Assert(drawing.Boxes.Any(b=>b.Key=="evap_out_c"));
    Assert(drawing.Boxes.Any(b=>b.Key=="evap_flow"));
    Assert(drawing.Symbols.Any(s=>s.Kind=="circulation_pump"&&s.Role=="brine-pump"));
    Assert(drawing.Symbols.Any(s=>s.Kind=="ground_collector"));
    // Piiri ulottuu lämpönvaihtimen ulkopuolelle, ei erilliseen nauhkaan.
    Assert(drawing.MinX<0);
    Assert(drawing.MaxX>900);
    Assert(drawing.Pipes.Count>10);
    // Keruupiirissä on vain kiertopumppu: läpivirtausvastus kuuluu lämmitysverkkoon.
    Assert(!drawing.Symbols.Any(s=>s.Role=="brine-pump"&&s.Kind=="flow_resistance"));
});
Test("Lämmityspiirin valinnat ohjaavat kaaviota",()=>{
    using var json=JsonDocument.Parse("{\"equipment_type\":\"ground_source_hp\",\"hydronic\":{\"dhw_tank\":true,\"dhw_mode\":\"fresh_water_coil\",\"buffer\":\"four_port\",\"flow_heater\":true,\"heating_pump\":true}}");
    var project=ProjectConfiguration.Parse(json.RootElement);
    Assert(project.Hydronic.DhwTank&&project.Hydronic.FourPortBuffer&&project.Hydronic.FlowHeater&&project.Hydronic.DhwMode=="fresh_water_coil");
    var drawing=HydronicAnchored.Layout(new HydronicLayoutInput(true,false,project.Hydronic,
        new HydronicPoint(134,348),new HydronicPoint(134,292),168,
        new HydronicPoint(870,348),new HydronicPoint(870,292),836,"VESI","VESI"));
    Assert(drawing!=null,"piiri piirtyy");
    Assert(drawing!.Symbols.Any(s=>s.Kind=="dhw_tank"&&s.DhwMode=="fresh_water_coil"));
    Assert(drawing.Symbols.Any(s=>s.Role=="buffer-four"));
    Assert(drawing.Symbols.Any(s=>s.Role=="heater"));
    Assert(drawing.Boxes.Any(b=>b.Key=="heat_circuit_flow"));
    Assert(drawing.Symbols.Any(s=>s.Kind=="three_way_valve"));
    // Ilman käyttövesivaraajaa ei ole teetä eikä venttiiliä.
    var simple=HydronicAnchored.Layout(new HydronicLayoutInput(true,false,new HydronicOptions(true,false,false,"stored_potable","series"),
        new HydronicPoint(134,348),new HydronicPoint(134,292),168,
        new HydronicPoint(870,348),new HydronicPoint(870,292),836,"VESI","VESI"));
    Assert(simple!=null&&!simple!.Symbols.Any(s=>s.Kind=="dhw_tank")&&!simple.Symbols.Any(s=>s.Kind=="three_way_valve"));
    Assert(simple.Symbols.Any(s=>s.Kind=="heat_emitter"));
});
// Kaavion yhteinen piirustusmoottori: koordinaatit ovat samat kuin
// verkkokäyttöliittymässä, joten kaavio näyttää molemmissa alustoissa samalta.
Test("Yhden laitteen kaavion koordinaatit ovat samat kuin webissä",()=>{
    var nodes=new List<CircuitNode>{
        new("evap","evaporator","evaporator",0),
        new("comp","compressor","suction",50),
        new("cond","condenser","condenser",0),
        new("valve","expansion_valve","liquid",40,"txv")};
    var layout=SchematicLayoutEngine.Layout(nodes);
    Near(layout.Width,1004);Near(layout.Height,876);
    Assert(layout.Paths.Count==4,"putkien määrä");
    var evaporator=layout.Symbols.First(s=>s.Kind=="evaporator");
    var compressor=layout.Symbols.First(s=>s.Kind=="compressor");
    var condenser=layout.Symbols.First(s=>s.Kind=="condenser");
    var valve=layout.Symbols.First(s=>s.Kind=="expansion_valve");
    Near(evaporator.X,168);Near(evaporator.Y,240);
    Near(compressor.X,472);Near(compressor.Y,282);
    Near(condenser.X,700);Near(condenser.Y,240);
    Near(valve.X,278);Near(valve.Y,450);
    Assert(valve.Orientation=="vertical","paisuntaventtiili on pystyssä");
    // Putket ovat polylinereinä: imu, kuumakaasu ja nestelinjan kaksi osaa.
    Near(layout.Paths[0].Points[0].X,304);Near(layout.Paths[0].Points[1].X,472);Near(layout.Paths[0].Points[0].Y,318);
    Near(layout.Paths[1].Points[0].X,544);Near(layout.Paths[1].Points[1].X,700);
    Near(layout.Paths[2].Points[0].X,768);Near(layout.Paths[2].Points[1].Y,548);Near(layout.Paths[2].Points[2].X,304);Near(layout.Paths[2].Points[3].Y,518);
    Near(layout.Paths[3].Points[0].Y,450);Near(layout.Paths[3].Points[1].Y,396);
    SchematicInstrument Instrument(string key)=>layout.Instruments.First(i=>i.MetricKey==key);
    Near(Instrument("p_low_barg").X,236);Near(Instrument("p_low_barg").Y,112);
    Near(Instrument("p_high_barg").X,768);Near(Instrument("p_high_barg").Y,112);
    Near(Instrument("t_suction_c").X,362);Near(Instrument("t_suction_c").Y,318);Assert(Instrument("t_suction_c").Place=="below");
    Near(Instrument("t_discharge_c").X,622);Near(Instrument("t_discharge_c").Y,318);Assert(Instrument("t_discharge_c").Place=="above");
    Near(Instrument("t_liquid_c").X,522);Near(Instrument("t_liquid_c").Y,548);Assert(Instrument("t_liquid_c").Place=="below");
    // Nestelinjan mittari ei saa istua mutkassa: siellä mittarin johto jatkaisi
    // pystysuuntaista putkea alaspäin ja mutka näyttäisi silti rikkinäiseltä.
    var elbow=layout.Paths[2].Points[2];
    Near(elbow.X,304);Near(elbow.Y,548);
    Assert(Instrument("t_liquid_c").X>elbow.X+60,"nestelinjan mittari on liian lähellä mutkaa");
    Assert(Instrument("t_liquid_c").Y==elbow.Y,"mittari on nestelinjan korkeudella");
    Near(Instrument("t_expansion_out_c").X,304);Near(Instrument("t_expansion_out_c").Y,396);Assert(Instrument("t_expansion_out_c").Place=="below");
    var hydronic=layout.Hydronic;
    Assert(hydronic!=null,"hydroniikan kiinnityskohdat");
    Near(hydronic!.EvapOutX,134);Near(hydronic.EvapOutY,348);
    Near(hydronic.EvapInX,134);Near(hydronic.EvapInY,292);
    Near(hydronic.EvapFaceX,168);
    Near(hydronic.CondOutX,870);Near(hydronic.CondOutY,348);
    Near(hydronic.CondInX,870);Near(hydronic.CondInY,292);
    Near(hydronic.CondFaceX,836);
    Near(hydronic.SupplyY,668);Near(hydronic.ReturnY,836);
    // Lämmitys- ja kerupiiri jäävät niiden alle, jotka roikkuvat nestelinjan
    // alapuolella: nestelinjan lämpötilalaatikko ja sen käyttäjän antama nimi.
    // Muuten lämmityspiirin otsikko osuu laatikon päälle.
    var liquidBox=Instrument("t_liquid_c");
    Assert(hydronic.SupplyY-24-8>liquidBox.Y+50+18,"lämmityspiiri on liian lähellä nestelinjan laatikkoa");
    var electrical=layout.Electrical;
    Assert(electrical!=null,"sähköalue");
    Near(electrical!.X,376);Near(electrical.Y,40);Near(electrical.W,252);Near(electrical.H,92);
});
Test("Keskuskoneikon kaavion koordinaatit ovat samat kuin webissä",()=>{
    var nodes=new List<CircuitNode>{
        new("evap-1","evaporator","evaporator",0),
        new("evap-2","evaporator","evaporator",1),
        new("comp-1","compressor","suction",50),
        new("comp-2","compressor","suction",51),
        new("cond-1","condenser","condenser",0),
        new("drier","filter_drier","liquid",20),
        new("solenoid-1","solenoid","liquid",31),
        new("solenoid-2","solenoid","liquid",32),
        new("valve-1","expansion_valve","liquid",41,"txv"),
        new("valve-2","expansion_valve","liquid",42,"txv")};
    var layout=SchematicLayoutEngine.Layout(nodes);
    Near(layout.Width,1606);Near(layout.Height,968);
    Assert(layout.Paths.Count==16,"putkien määrä");
    var evaporators=layout.Symbols.Where(s=>s.Kind=="evaporator").ToList();
    var compressors=layout.Symbols.Where(s=>s.Kind=="compressor").ToList();
    var valves=layout.Symbols.Where(s=>s.Kind=="expansion_valve").ToList();
    var solenoids=layout.Symbols.Where(s=>s.Kind=="solenoid").ToList();
    var driers=layout.Symbols.Where(s=>s.Kind=="filter_drier").ToList();
    Near(evaporators[0].X,168);Near(evaporators[0].Y,268);
    Near(evaporators[1].X,504);Near(evaporators[1].Y,268);
    Near(compressors[0].X,970);Near(compressors[0].Y,358);
    Near(compressors[1].X,970);Near(compressors[1].Y,462);
    Near(layout.Symbols.First(s=>s.Kind=="condenser").X,1302);
    Near(valves[0].X,278);Near(valves[0].Y,464);
    Near(valves[1].X,614);Near(valves[1].Y,464);
    Assert(valves.All(v=>v.Orientation=="vertical"),"paisuntaventtiilit ovat pystyssä");
    // Kuivain on yhteinen ja jokaisella höyrystimmellä on oma
    // magneettiventtiili pystyssä nestelinjalla.
    Assert(driers.Count==1,"kuivain on yhteinen");
    Near(driers[0].X,1272);Near(driers[0].Y,620);
    Assert(solenoids.Count==2,"jokaisella höyrystimmellä on magneettiventtiili");
    Near(solenoids[0].X,264);Near(solenoids[0].Y,516);
    Near(solenoids[1].X,600);Near(solenoids[1].Y,516);
    Assert(solenoids.All(s=>s.Orientation=="vertical"),"magneettiventtiilit ovat pystyssä");
    // Imupuutaras nousee höyrystimen oikeasta reunasta yhteiselle rungolle.
    Near(layout.Paths[0].Points[0].X,304);Near(layout.Paths[0].Points[1].X,454);Near(layout.Paths[0].Points[2].Y,192);
    Near(layout.Paths[1].Points[0].X,640);Near(layout.Paths[1].Points[1].X,790);Near(layout.Paths[1].Points[2].Y,192);
    // Yhteinen imurunko alkaa ensimmäisestä haarasta ja laskeutuu viimeisen
    // kompressorin liitokseen, joten putki ei pääty mihinkään.
    Near(layout.Paths[2].Points[0].X,454);Near(layout.Paths[2].Points[1].X,830);Near(layout.Paths[2].Points[2].Y,498);
    // Nestelinja kulkee koko piirin alapuolella, kuivain katkaisee sen ja
    // kunkin höyrystimen haarassa on oma magneettiventtiili.
    Near(layout.Paths[8].Points[0].X,1370);Near(layout.Paths[8].Points[1].Y,640);Near(layout.Paths[8].Points[2].X,1346);
    Near(layout.Paths[9].Points[0].X,1272);Near(layout.Paths[9].Points[1].X,304);
    Near(layout.Paths[10].Points[1].Y,580);Near(layout.Paths[11].Points[0].Y,516);Near(layout.Paths[11].Points[1].Y,532);
    Near(layout.Paths[12].Points[0].Y,464);Near(layout.Paths[12].Points[1].Y,424);
    SchematicInstrument Instrument(string key)=>layout.Instruments.First(i=>i.MetricKey==key);
    Near(Instrument("p_low_barg").X,236);Near(Instrument("p_low_barg").Y,112);
    Near(Instrument("p_high_barg").X,1370);Near(Instrument("p_high_barg").Y,112);
    // Ulostulomittari istuu höyrystimen vaakasuuntaisen ulostuloputken
    // päällä, ei nousuputken mutkassa.
    Near(Instrument("evap_outlet_1_c").X,379);Near(Instrument("evap_outlet_1_c").Y,346);Assert(Instrument("evap_outlet_1_c").Place=="above");
    Near(Instrument("evap_outlet_2_c").X,715);Near(Instrument("evap_outlet_2_c").Y,346);Assert(Instrument("evap_outlet_2_c").Place=="above");
    Near(Instrument("t_discharge_c").X,1082);Near(Instrument("t_discharge_c").Y,394);Assert(Instrument("t_discharge_c").Place=="above");
    Near(Instrument("t_discharge_2_c").X,1082);Near(Instrument("t_discharge_2_c").Y,498);Assert(Instrument("t_discharge_2_c").Place=="above");
    // Yhteinen imuputki mitataan kompressorin imupuolelta.
    Near(Instrument("t_suction_header_c").X,900);Near(Instrument("t_suction_header_c").Y,394);Assert(Instrument("t_suction_header_c").Place=="above");
    // Keskuskoneikossa ei ole omia imuputkimittareita höyrystimille.
    Assert(!layout.Instruments.Any(i=>i.MetricKey=="t_suction_c"),"höyrystimen imuputkimittari ei näy kaaviossa");
    Assert(!layout.Instruments.Any(i=>i.MetricKey=="t_suction_2_c"),"höyrystimen imuputkimittari ei näy kaaviossa");
    Near(Instrument("t_liquid_c").X,1212);Near(Instrument("t_liquid_c").Y,640);Assert(Instrument("t_liquid_c").Place=="above");
    var hydronic=layout.Hydronic;
    Assert(hydronic!=null,"hydroniikan kiinnityskohdat");
    Near(hydronic!.EvapOutX,134);Near(hydronic.EvapOutY,376);
    Near(hydronic.EvapInX,134);Near(hydronic.EvapInY,320);
    Near(hydronic.EvapFaceX,168);
    Near(hydronic.CondOutX,1472);Near(hydronic.CondOutY,376);
    Near(hydronic.CondInX,1472);Near(hydronic.CondInY,320);
    Near(hydronic.CondFaceX,1438);
    // Lämmitys- ja kerupiiri ovat nestelinjan alla, joten nestelinja ei jää
    // niiden taakse.
    Near(hydronic.SupplyY,760);Near(hydronic.ReturnY,928);
    var electrical=layout.Electrical;
    Assert(electrical!=null,"sähköalue");
    Near(electrical!.X,677);Near(electrical.Y,40);Near(electrical.W,252);Near(electrical.H,92);
});
// Keskuskoneikon kaavion rakenne: putket eivät riste toisiinsa, imupuussa on
// T-haara jokaisen höyrystimen kohdalla ja paisuntaventtiili on heti
// höyrystimen edessä. Samat tarkistukset ovat verkkokäyttöliittymässä.
List<CircuitNode> RackNodes(int compressors,int evaporators) {
    var nodes=new List<CircuitNode>();
    for(var i=1;i<=evaporators;i++)nodes.Add(new($"evap-{i}","evaporator","evaporator",i));
    for(var i=1;i<=compressors;i++)nodes.Add(new($"comp-{i}","compressor","suction",50+i));
    nodes.Add(new("cond","condenser","condenser",0));
    // Kuivain on yhteinen ja jokaisella höyrystimmellä on oma magneettiventtiili.
    nodes.Add(new("drier","filter_drier","liquid",20));
    for(var i=1;i<=evaporators;i++)nodes.Add(new($"solenoid-{i}","solenoid","liquid",30+i));
    for(var i=1;i<=evaporators;i++)nodes.Add(new($"valve-{i}","expansion_valve","liquid",40+i,"txv"));
    return nodes;
}
SchematicLayout SetupLayout(int compressors,int evaporators)=>SchematicLayoutEngine.Layout(
    compressors>1||evaporators>1?RackNodes(compressors,evaporators):CircuitDocument.Defaults());
// Putken suorat osat: vaaka- ja pystyviivat erikseen.
List<(double X1,double Y1,double X2,double Y2,int Pipe)> PipeParts(SchematicLayout layout) {
    var parts=new List<(double,double,double,double,int)>();
    for(var index=0;index<layout.Paths.Count;index++) {
        var points=layout.Paths[index].Points;
        for(var i=1;i<points.Count;i++)parts.Add((points[i-1].X,points[i-1].Y,points[i].X,points[i].Y,index));
    }
    return parts;
}
// Leikkaavatko kaksi putken osaa toisensa läpi. Osat saavat koskettaa toisiaan
// päissä (T-haara), mutta ne eivät saa leikkautua sisältä päältä.
bool Crosses((double X1,double Y1,double X2,double Y2,int Pipe) a,(double X1,double Y1,double X2,double Y2,int Pipe) b) {
    var aHorizontal=a.Y1==a.Y2;var bHorizontal=b.Y1==b.Y2;
    if(aHorizontal&&bHorizontal) {
        if(a.Y1!=b.Y1)return false;
        var left=Math.Max(Math.Min(a.X1,a.X2),Math.Min(b.X1,b.X2));
        var right=Math.Min(Math.Max(a.X1,a.X2),Math.Max(b.X1,b.X2));
        return right-left>0.5;
    }
    if(!aHorizontal&&!bHorizontal) {
        if(a.X1!=b.X1)return false;
        var top=Math.Max(Math.Min(a.Y1,a.Y2),Math.Min(b.Y1,b.Y2));
        var bottom=Math.Min(Math.Max(a.Y1,a.Y2),Math.Max(b.Y1,b.Y2));
        return bottom-top>0.5;
    }
    var horizontal=aHorizontal?a:b;var vertical=aHorizontal?b:a;
    var x=vertical.X1;var y=horizontal.Y1;
    var onHorizontal=x>Math.Min(horizontal.X1,horizontal.X2)+0.5&&x<Math.Max(horizontal.X1,horizontal.X2)-0.5;
    var onVertical=y>Math.Min(vertical.Y1,vertical.Y2)+0.5&&y<Math.Max(vertical.Y1,vertical.Y2)-0.5;
    return onHorizontal&&onVertical;
}
Test("Putket ovat polylinereinä",()=>{
    foreach(var setup in new[]{(1,1),(2,1),(3,2),(4,3)}) {
        var layout=SetupLayout(setup.Item1,setup.Item2);
        Assert(layout.Paths.Count>0,"putkia on");
        foreach(var path in layout.Paths)Assert(path.Points.Count>=2,"putkella on vähintään kaksi pistettä");
    }
});
Test("Putket eivät riste toisiinsa",()=>{
    foreach(var setup in new[]{(1,1),(2,1),(3,2),(4,3)}) {
        var layout=SetupLayout(setup.Item1,setup.Item2);
        var parts=PipeParts(layout);
        for(var i=0;i<parts.Count;i++)for(var j=i+1;j<parts.Count;j++) {
            if(parts[i].Pipe==parts[j].Pipe)continue;
            Assert(!Crosses(parts[i],parts[j]),
                $"{setup.Item1}k/{setup.Item2}v: putket risteävät ({parts[i].X1},{parts[i].Y1})-({parts[i].X2},{parts[i].Y2}) ja ({parts[j].X1},{parts[j].Y1})-({parts[j].X2},{parts[j].Y2})");
        }
    }
});
Test("Lämpötilamittarit istuvat vaakusuuntaisen putken päällä",()=>{
    // Mittarin johto ei saa jatkua pystypuuta, joten mittaripisteen on
    // oltava vaakasuuntaisen putken sisällä eikä putken mutkassa.
    foreach(var setup in new[]{(2,1),(3,2),(4,3)}) {
        var layout=SetupLayout(setup.Item1,setup.Item2);
        var parts=PipeParts(layout);
        foreach(var probe in layout.Instruments.Where(i=>i.Kind=="temperature")) {
            var onHorizontal=parts.Any(part=>{
                if(part.Y1!=part.Y2)return false;
                var left=Math.Min(part.X1,part.X2);
                var right=Math.Max(part.X1,part.X2);
                return Math.Abs(part.Y1-probe.Y)<1&&probe.X>left+0.5&&probe.X<right-0.5;
            });
            Assert(onHorizontal,
                $"{setup.Item1}k/{setup.Item2}v: {probe.MetricKey} ei ole vaakasuuntaisen putken päällä");
        }
    }
});
Test("Imupuussa on haarukka jokaisen höyrystimen kohdalla",()=>{
    var layout=SetupLayout(3,2);
    var suction=layout.Paths.Where(p=>p.Tone=="low").ToList();
    // Yhteinen imurunko on vaakasuunnassa ja korkeimmallaan.
    var header=suction.Where(p=>p.Points[0].Y==p.Points[1].Y).OrderBy(p=>p.Points[0].Y).FirstOrDefault();
    Assert(header!=null,"yhteistä imurunkoa ei löytynyt");
    var headerY=header!.Points[0].Y;
    var headerLeft=Math.Min(header.Points[0].X,header.Points[1].X);
    var headerRight=Math.Max(header.Points[0].X,header.Points[1].X);
    foreach(var evap in layout.Symbols.Where(s=>s.Kind=="evaporator")) {
        // Kunkin höyrystimen haarassa on haarukka: haara nousee rungon sisäpuolelle.
        var branch=suction.FirstOrDefault(p=>{
            var first=p.Points[0];var last=p.Points[^1];var before=p.Points[^2];
            return first.X==evap.X+136&&last.Y==headerY&&last.X==before.X;});
        Assert(branch!=null,"höyrystimen imupuutaras puuttuu");
        var joint=branch!.Points[^1];
        Assert(joint.X>=headerLeft-0.5&&joint.X<=headerRight+0.5,"haarukka ei ole rungon varrella");
        // Haaralle ei saa jäädä toista höyrystintä väliin.
        Assert(joint.X>evap.X+136,"imupuutaras on höyrystimen vasemmalla puolella");
    }
    // Runko alkaa ensimmäisestä haarasta, joten vasemmalla ei ole avointa päätä.
    var firstBranch=suction.FirstOrDefault(p=>{
        var first=p.Points[0];var last=p.Points[^1];
        return first.X==layout.Symbols.Where(s=>s.Kind=="evaporator").First().X+136&&last.Y==headerY;});
    Assert(firstBranch!=null,"ensimmäisen höyrystimen haarukka puuttuu");
    Near(headerLeft,firstBranch!.Points[^1].X);
    // Runko jatkuu rungosta kompressorin imupuolelle.
    var trunkX=header.Points[^1].X;
    foreach(var compressor in layout.Symbols.Where(s=>s.Kind=="compressor"))Assert(trunkX<compressor.X,"imurunko ei jatku kompressorikolonnille");
});
Test("Pystysuuntainen paisuntaventtiilin nimi on symbolin oikealla puolella",()=>{
    var layout=SetupLayout(2,2);
    var plan=SchematicTexts.Plan(layout,null);
    foreach(var valve in layout.Symbols.Where(s=>s.Kind=="expansion_valve")) {
        // Nimi piirtyy symbolin oikealle puolelle ja on vasemman reunan mukaan.
        Assert(plan.SymbolCaptionAnchor[valve.Id]=="start","nimi on vasemman reunan mukaan");
        Near(plan.SymbolCaptionX[valve.Id],valve.X+52+12);
        Near(plan.SymbolCaptionY[valve.Id],valve.Y+34);
    }
    // Muissa symboleissa nimi on keskitetty.
    foreach(var symbol in layout.Symbols.Where(s=>s.Kind=="compressor"))
        Assert(plan.SymbolCaptionAnchor[symbol.Id]=="middle","kompressorin nimi on keskitetty");
});
Test("Paisuntaventtiili on heti höyrystimen edessä",()=>{
    var layout=SetupLayout(2,3);
    var evaporators=layout.Symbols.Where(s=>s.Kind=="evaporator").ToList();
    var valves=layout.Symbols.Where(s=>s.Kind=="expansion_valve").ToList();
    Assert(valves.Count==evaporators.Count,"venttiili jokaiselle höyrystimelle");
    foreach(var valve in valves) {
        Assert(valve.Orientation=="vertical","paisuntaventtiili on pystyssä");
        // Venttiili on pystyssä heti höyrystimen tuloaukon alapuolella.
        var evap=evaporators.FirstOrDefault(e=>Math.Abs(e.X+136-(valve.X+26))<1);
        Assert(evap!=null,"venttiilillä ei ole omaa höyrystintä");
        Assert(valve.Y>=evap!.Y+140,"venttiili ei ole höyrystimen edessä");
        Assert(valve.Y<evap.Y+220,"venttiili on liian kaukana höyrystimestä");
        Near(SchematicLayoutEngine.SymbolSize(valve.Kind,valve.Orientation).W,52);
        Near(SchematicLayoutEngine.SymbolSize(valve.Kind,valve.Orientation).H,68);
    }
});
// Mittauksen luotettavuus: lähestymislämpötila, energiatasapainon
// ristiintarkistus ja kylmäaineen määrän tila.
Test("Approach temperature is the outlet temperature minus saturation",()=>{
    var reading=new Reading("t","t",new(){["evap_out_c"]=12.0,["cond_out_c"]=45.0},new(){["evap_saturation_c"]=5.0,["cond_saturation_c"]=40.0});
    var analysis=PerformanceAnalysis.Evaluate(reading,false,"R410A");
    Near(analysis.Approach.EvaporatorK,7.0);Near(analysis.Approach.CondenserK,5.0);
    Assert(!analysis.Approach.EvaporatorTooSmall&&!analysis.Approach.CondenserTooSmall);
});
Test("Small approach temperature warns about the one degree error",()=>{
    var reading=new Reading("t","t",new(){["evap_out_c"]=7.0},new(){["evap_saturation_c"]=5.0});
    var analysis=PerformanceAnalysis.Evaluate(reading,false,"R410A");
    Assert(analysis.Approach.EvaporatorTooSmall);
    var warning=new AssessmentEngine().Evaluate(reading,"R410A","txv",new(),Array.Empty<string>()).Single(a=>a.Title=="Höyrystimen lähestymislämpö on pieni");
    Assert(warning.Level==AssessmentLevel.Warning);
    Assert(warning.Explanation.Contains("2,0 K")&&warning.Explanation.Contains("50 %"));
    // Lähestymislämpö ei esiinny lämpötehon laskennassa, joten siitä ei sanota
    // lämpötehon muuttuvan prosentteina.
    Assert(!warning.Explanation.Contains("muuttaa lämpötehoa"));
    Assert(warning.Explanation.Contains("ei voi pitää luotettavana"));
    // Havainto nimeää lämmönvaihtimen, väliaineen ja lämpötilaparin.
    Assert(warning.Explanation.Contains("Höyrystimen lähestymislämpö"));
    Assert(warning.Explanation.Contains("mitattu lähtölämpötila 7,0 °C"));
    Assert(warning.Explanation.Contains("höyrystymislämpö 5,0 °C"));
});
Test("Lähestymislämpö nimeää projektin väliaineen",()=>{
    var reading=new Reading("t","t",new(){["evap_out_c"]=7.0},new(){["evap_saturation_c"]=5.0});
    var warning=new AssessmentEngine().Evaluate(reading,"R410A","txv",new(),Array.Empty<string>(),true,false,null,"brine","water").Single(a=>a.Title=="Höyrystimen lähestymislämpö on pieni");
    Assert(warning.Explanation.Contains("keruuliuos"),"väliaine puuttuu: "+warning.Explanation);
});
Test("Sub kelvin approach temperature is reported as a multiple",()=>{
    var reading=new Reading("t","t",new(){["evap_out_c"]=5.0},new(){["evap_saturation_c"]=5.16});
    var analysis=PerformanceAnalysis.Evaluate(reading,false,"R410A");
    Assert(analysis.Approach.EvaporatorTooSmall);
    var warning=new AssessmentEngine().Evaluate(reading,"R410A","txv",new(),Array.Empty<string>()).Single(a=>a.Title=="Höyrystimen lähestymislämpö on pieni");
    Assert(warning.Explanation.Contains("0,16 K")&&warning.Explanation.Contains("6-kertainen"));
});
Test("Small fluid side delta makes the heat output sensitive",()=>{
    var reading=new Reading("t","t",new(){["evap_in_c"]=12.0,["evap_out_c"]=11.84},new(){["evap_saturation_c"]=5.0});
    var analysis=PerformanceAnalysis.Evaluate(reading,false,"R410A");
    Near(analysis.FluidDelta.EvaporatorK,.16);
    Assert(analysis.FluidDelta.EvaporatorTooSmall);
    var warning=new AssessmentEngine().Evaluate(reading,"R410A","txv",new(),Array.Empty<string>()).Single(a=>a.Title=="Höyrystimen lämpötilaero on pieni");
    Assert(warning.Level==AssessmentLevel.Warning);
    Assert(warning.Explanation.Contains("0,16 K")&&warning.Explanation.Contains("625 %"));
});
Test("Energy balance compares the refrigerant side with the liquid side",()=>{
    var reading=new Reading("t","t",new(){["evap_air_capacity_kw"]=10.0},new(){["cooling_capacity_kw"]=12.0});
    var analysis=PerformanceAnalysis.Evaluate(reading,false,"R410A");
    Near(analysis.Balance.DeviationPct,16.6666666,.0001);
    var warning=new AssessmentEngine().Evaluate(reading,"R410A","txv",new(),Array.Empty<string>()).Single(a=>a.Title=="Energiatasapaino ei täsmää");
    Assert(warning.Level==AssessmentLevel.Warning);
    Assert(warning.Explanation.Contains("16,7 %")&&warning.Explanation.Contains("12,00 kW"));
});
Test("Energy balance notes a five to ten percent deviation and stays quiet below five",()=>{
    var noted=new Reading("t","t",new(){["evap_air_capacity_kw"]=10.0},new(){["cooling_capacity_kw"]=10.7});
    var rules=new AssessmentEngine().Evaluate(noted,"R410A","txv",new(),Array.Empty<string>());
    Assert(rules.Any(a=>a.Title=="Energiatasapainon poikkeama"&&a.Level==AssessmentLevel.Note));
    var quiet=new Reading("t","t",new(){["evap_air_capacity_kw"]=10.0},new(){["cooling_capacity_kw"]=10.2});
    var none=new AssessmentEngine().Evaluate(quiet,"R410A","txv",new(),Array.Empty<string>());
    Assert(!none.Any(a=>a.Title=="Energiatasapaino ei täsmää"||a.Title=="Energiatasapainon poikkeama"));
});
Test("Undercharge and overcharge are read from superheat and subcooling",()=>{
    var low=new Reading("t","t",new(),new(){["superheat_c"]=15.0,["subcooling_c"]=1.0});
    Assert(PerformanceAnalysis.Evaluate(low,false,"R410A").Charge.Undercharged);
    Assert(new AssessmentEngine().Evaluate(low,"R410A","txv",new(),Array.Empty<string>()).Any(a=>a.Title=="Kylmäainetta on liian vähän"));
    var high=new Reading("t","t",new(),new(){["superheat_c"]=2.0,["subcooling_c"]=9.0});
    Assert(PerformanceAnalysis.Evaluate(high,false,"R410A").Charge.Overcharged);
    Assert(new AssessmentEngine().Evaluate(high,"R410A","txv",new(),Array.Empty<string>()).Any(a=>a.Title=="Kylmäainetta on liikaa"));
    var normal=new Reading("t","t",new(),new(){["superheat_c"]=8.0,["subcooling_c"]=5.0});
    Assert(!PerformanceAnalysis.Evaluate(normal,false,"R410A").Charge.Undercharged&&!PerformanceAnalysis.Evaluate(normal,false,"R410A").Charge.Overcharged);
});
Test("Ilmalauhduttimen suuri alijäähdytys ei ole varoitus",()=>{
    var rules=new AssessmentEngine();
    var near=new Reading("t","t",new(){["t_liquid_c"]=8.0,["cond_air_in_c"]=2.0,["electrical_power_w"]=2000.0},new(){["subcooling_c"]=18.0,["superheat_c"]=6.0,["cop"]=3.0});
    var ok=rules.Evaluate(near,"R407C","txv",new(),Array.Empty<string>(),condSide:"air");
    var sub=ok.Single(a=>a.Title.StartsWith("Alijäähdytys"));
    Assert(sub.Level==AssessmentLevel.Reference,"neste lähellä ulkoilmaa ei ole vika");
    Assert(!ok.Any(a=>a.Title=="Kylmäainetta on liikaa"),"ilmalauhdutin ei ole ylitäytetty");
    var cold=new Reading("t","t",new(){["electrical_power_w"]=2000.0},new(){["subcooling_c"]=18.0,["superheat_c"]=6.0,["cop"]=3.0});
    var noted=rules.Evaluate(cold,"R407C","txv",new(),Array.Empty<string>(),condSide:"air").Single(a=>a.Title.StartsWith("Alijäähdytys"));
    Assert(noted.Level==AssessmentLevel.Note,"ilman ulkolämpötilaa korkea alijäähdytys on havainto");
    Assert(noted.Level!=AssessmentLevel.Warning,"ei varoitusta");
    var low=new Reading("t","t",new(){["electrical_power_w"]=2000.0},new(){["subcooling_c"]=1.2,["superheat_c"]=6.0,["cop"]=3.0});
    var warn=rules.Evaluate(low,"R407C","txv",new(),Array.Empty<string>(),condSide:"air").Single(a=>a.Title.StartsWith("Alijäähdytys"));
    Assert(warn.Level==AssessmentLevel.Warning,"alle 2 K voi olla vajaa täyttö");
});
Test("Käsin syötetty imupaine alentaa tulistuksen havainnoksi",()=>{
    var reading=new Reading("t","t",new(){["p_low_barg"]=4,["p_high_barg"]=18,["electrical_power_w"]=80000.0},new(){["superheat_c"]=18.0,["subcooling_c"]=5.0,["cop"]=2.0});
    var note=new AssessmentEngine().Evaluate(reading,"R407C","txv",new(),new[]{"LowPressure"}).Single(a=>a.Title.StartsWith("Tulistus"));
    Assert(note.Level==AssessmentLevel.Note,"varoitus alenee havainnoksi");
    Assert(note.Title.Contains("arvio – imupaine käsin"),note.Title);
});
Test("R407C: tulistus kastepisteestä ja alijäähdytys kuplapisteestä",()=>{
    const double p=5.05;
    var bubble=new Thermo().SaturationAtGauge("R407C",p-1.01325,true);
    var dew=new Thermo().SaturationAtGauge("R407C",p-1.01325,false);
    Assert(bubble!=null&&dew!=null,"R407C:n kyllästys");
    Assert(dew!.Value-bubble!.Value>4,"zeotroopin glide");
    var reading=new Thermo().Calculate("R407C",new(){["LowPressure"]=p-1.01325,["HighPressure"]=p-1.01325,["SuctionTemperature"]=dew.Value+10,["LiquidTemperature"]=bubble.Value-6},null,new(),out _);
    Near(reading["evap_saturation_c"],dew.Value,.02);
    Near(reading["cond_saturation_c"],bubble.Value,.02);
    Near(reading["superheat_c"],10,.05);
    Near(reading["subcooling_c"],6,.05);
});
Test("Käsinarvot lasketaan lähetettävään calculated-kenttään, eivät payloadiin",()=>{
    var sensor=engine.Build("PC-T",new[]{new Input(new Channel("s","T115i","Temperature","1",Kind.Temperature,10,"°C"),"SuctionTemperature",true),new Input(new Channel("p","PZEM","Power","1",Kind.Power,85000,"W"),"ElectricalPower",true)},null,false,"R407C",new(),time,out _);
    Assert(sensor.calculated["superheat_c"]==null,"ilman imupainetta ei ole tulistusta");
    var hand=new Input(new Channel("PROJEKTI-LowPressure","Projekti","LowPressure","4",Kind.Pressure,4,"bar"),"LowPressure",true);
    var analysis=engine.Build("PC-T",new[]{new Input(new Channel("s","T115i","Temperature","1",Kind.Temperature,10,"°C"),"SuctionTemperature",true),new Input(new Channel("p","PZEM","Power","1",Kind.Power,85000,"W"),"ElectricalPower",true),hand},null,false,"R407C",new(),time,out _);
    Assert(analysis.calculated["superheat_c"]!=null,"käsin imupaineesta lasketaan tulistus");
    Assert(analysis.calculated["evap_saturation_c"]!=null,"kastepiste");
    var sent=Measurement.WithCalculatedFrom(sensor,analysis);
    Assert(sent.payload.GetValueOrDefault("p_low_barg")==null,"käsinpainetta ei lähetetä raakamittauksena");
    Near(sent.calculated["superheat_c"],analysis.calculated["superheat_c"]!.Value,.001);
    Near(sent.calculated["evap_saturation_c"],analysis.calculated["evap_saturation_c"]!.Value,.001);
});
Test("Diagnoosi odottaa käynnistyksen jälkeen vakautta",()=>{
    var start=new DateTimeOffset(2026,11,16,8,0,0,TimeSpan.Zero);
    List<DiagnosisSettle.Point> Series(double minutes,Func<double,double> high) {
        var list=new List<DiagnosisSettle.Point>();
        for(var t=0.0;t<=minutes+1e-9;t+=0.25)list.Add(new(start.AddMinutes(t),4.0,high(t),10.0,28.0));
        return list;
    }
    var early=Series(2,_=>16);
    var waiting=DiagnosisSettle.Judge(early,start.AddMinutes(2),true,true,start);
    Assert(!waiting.Ready,"kolme minuuttia ei ole kulunut");
    Assert(waiting.Note!=null&&waiting.Note.Contains("noin 1 min"),waiting.Note??"");
    var ready=DiagnosisSettle.Judge(Series(3,_=>16),start.AddMinutes(3),true,true,start);
    Assert(ready.Ready&&!ready.Indicative,"kolme minuuttia ja tasainen trendi");
    var opened=DiagnosisSettle.Judge(early,start.AddMinutes(2),true,false,null);
    Assert(opened.Ready,"jo käyvä kone ei odota kolmea minuuttia");
    // Puhallin heiluttaa 13,5–14,3 bar keskiarvon ympärillä. Vaihteluväli on
    // 0,8 bar, mutta puolikkaiden keskiarvot ovat samat.
    var fan=new List<DiagnosisSettle.Point>();
    for(var i=0;i<=8;i++)fan.Add(new(start.AddMinutes(i*0.25),4.0,i%2==0?13.5:14.3,10.0,28.0));
    Assert(DiagnosisSettle.Judge(fan,start.AddMinutes(2),true,false,null).Ready,"heilunta keskiarvon ympärillä sallitaan");
    var drift=Series(2,t=>t<1?13.5:14.3);
    var moving=DiagnosisSettle.Judge(drift,start.AddMinutes(2),true,false,null);
    Assert(!moving.Ready,"puolikkaiden keskiarvot erkanevat");
    var temps=new List<DiagnosisSettle.Point>();
    for(var t=0.0;t<=2+1e-9;t+=0.25)temps.Add(new(start.AddMinutes(t),4.0,16.0,t<1?10:11.6,28.0));
    Assert(!DiagnosisSettle.Judge(temps,start.AddMinutes(2),true,false,null).Ready,"lämpötilan trendi yli 1 K");
    var late=DiagnosisSettle.Judge(Series(5,t=>13+t*0.6),start.AddMinutes(5),true,true,start);
    Assert(late.Ready&&late.Indicative,"viiden minuutin jälkeen diagnoosi näytetään");
    Assert(late.IndicativeNote==DiagnosisSettle.IndicativeText,late.IndicativeNote??"");
    Assert(DiagnosisSettle.Judge(Series(3,_=>16),start.AddMinutes(3),false,true,start).Note==null,"seisova kone ei näytä vakautumisohjetta");
    Assert(DiagnosisSettle.PressureLimit(14)>0.4,"14 bar: 3 % on suurempi kuin 0,3 bar");
    Assert(DiagnosisSettle.PressureLimit(4)==0.3,"4 bar: 0,3 bar on suurempi kuin 3 %");
});
// Alimitoitettu höyrystin: ilmahöyrystimellä ilman ja höyrystymislämpötilan
// ero kertoo lämmönsiirron tehokkuudesta. Sama logiikka on verkkokäyttöliittymässä.
Test("Alimitoitettu höyrystin erotetaan muista ilmapuolen vioista",()=>{
    var normal=EvaporatorSizing.Evaluate(1,-10,8,5);
    Assert(normal==null,"normaali lähestymislämpö ei anna havaintoa");
    var undersized=EvaporatorSizing.Evaluate(5,-10,8,5);
    Assert(undersized!=null&&undersized.State=="undersized",undersized?.State??"null");
    Assert(undersized!.Title.Contains("alimitoitettu"),undersized.Title);
    Assert(undersized.Explanation.Contains("15,0 K"),undersized.Explanation);
    Assert(undersized.Reference.Length>0&&undersized.Action.Length>0,"viitearvo ja korjausehdotus");
    var weak=EvaporatorSizing.Evaluate(5,-10,2,5);
    Assert(weak!=null&&weak.State=="weak_transfer",weak?.State??"null");
    var low=EvaporatorSizing.Evaluate(5,-10,20,1);
    Assert(low!=null&&low.State=="undercharge",low?.State??"null");
    Assert(low!.Title.Contains("kylmäainevajaukseen"),low.Title);
    var blocked=EvaporatorSizing.Evaluate(5,-10,20,5);
    Assert(blocked!=null&&blocked.State=="blocked",blocked?.State??"null");
    Assert(EvaporatorSizing.Evaluate(5,-10,null,5)==null,"ilman imutulistusta ei arvioida");
});
Test("Pakastekoneikon normaali imutulistus ei ole kylmäainevajaus",()=>{
    var freezer=EvaporatorSizing.Evaluate(-10,-25,25,5,isFreezer:true);
    Assert(freezer!=null&&freezer.State=="undersized",freezer?.State??"null");
    var freezerHigh=EvaporatorSizing.Evaluate(-10,-25,35,5,isFreezer:true);
    Assert(freezerHigh!=null&&freezerHigh.State=="blocked",freezerHigh?.State??"null");
    Assert(freezerHigh!.Explanation.Contains("20–30 K"),freezerHigh.Explanation);
    var coldRoom=EvaporatorSizing.Evaluate(-10,-25,25,5);
    Assert(coldRoom!=null&&coldRoom.State=="blocked",coldRoom?.State??"null");
});
Test("Kylmiökoneikon arvio kertoo alimitoitetusta höyrystimestä",()=>{
    var reading=new Reading("t","t",
        new(){["evap_air_out_c"]=5.0,["p_low_barg"]=3.0,["p_high_barg"]=12.0},
        new(){["evap_saturation_c"]=-10.0,["superheat_c"]=8.0,["subcooling_c"]=5.0});
    var warning=new AssessmentEngine().Evaluate(reading,"R410A","txv",new(),Array.Empty<string>(),true,false,null,"direct","air",false,1.0,"cold_room")
        .Single(a=>a.Title.Contains("alimitoitettu"));
    Assert(warning.Level==AssessmentLevel.Warning);
    Assert(warning.Explanation.Contains("15,0 K"),warning.Explanation);
    Assert(warning.Reference!=null&&warning.Action!=null,"viitearvo ja korjausehdotus");
    // Split-laitteella (ILP) tarkistus ei kuulu, koska sille on oma diagnostiikka.
    Assert(!new AssessmentEngine().Evaluate(reading,"R410A","txv",new(),Array.Empty<string>(),true,false,null,"air","air",false,1.0,"air_to_air_hp")
        .Any(a=>a.Title.Contains("alimitoitettu")),"ILP:lle ei alimitoitusvaroitusta");
    // Normaali lähestymislämpö ei varoita.
    var normal=new Reading("t","t",
        new(){["evap_air_out_c"]=-8.0},
        new(){["evap_saturation_c"]=-10.0,["superheat_c"]=8.0,["subcooling_c"]=5.0});
    Assert(!new AssessmentEngine().Evaluate(normal,"R410A","txv",new(),Array.Empty<string>(),true,false,null,"direct","air",false,1.0,"cold_room")
        .Any(a=>a.Title.Contains("alimitoitettu")),"normaalille koneikolle ei varoiteta");
});
Test("Energy balance is skipped when the powers are too small to compare",()=>{
    var reading=new Reading("t","t",new(){["evap_air_capacity_kw"]=0.05},new(){["cooling_capacity_kw"]=0.05});
    var analysis=PerformanceAnalysis.Evaluate(reading,false,"R410A");
    Assert(!analysis.Balance.Comparable);
    Assert(analysis.Balance.SkippedReason!=null&&analysis.Balance.SkippedReason.Contains("liian pieniä"));
});
Test("Heating mode energy balance uses the condenser side and the discharge enthalpy",()=>{
    var reading=new Reading("t","t",
        new(){["p_low_barg"]=4.4,["p_high_barg"]=25.0,["t_suction_c"]=10.0,["t_discharge_c"]=70.0,["cond_air_capacity_kw"]=12.0},
        new(){["evap_saturation_c"]=0.0,["cond_saturation_c"]=40.0,["mass_flow_kg_s"]=0.05});
    var analysis=PerformanceAnalysis.Evaluate(reading,true,"R410A");
    Assert(analysis.Balance.HeatingMode);
    Assert(analysis.Balance.RefrigerantKw is {} kw&&kw>0);
    Near(analysis.Balance.RefrigerantKw!.Value,0.05*(455.8722-421.5937),.001);
    Assert(analysis.Balance.DeviationPct is {} deviation&&deviation>50);
});
Test("Superheated enthalpy is interpolated inside the table and null outside",()=>{
    var thermo=new Thermo();
    Assert(thermo.SuperheatedEnthalpy("R410A",10.0,10.0) is {} h&&h>400);
    Assert(thermo.SuperheatedEnthalpy("R410A",0.1,10.0)==null);
    Assert(thermo.SuperheatedEnthalpy("Tuntematon",10.0,10.0)==null);
});
Test("Volumetric efficiency follows the compressor type like on the web",()=>{
    Near(CompressorTypes.VolumetricEfficiency("scroll"),.90);
    Near(CompressorTypes.VolumetricEfficiency("rotary"),.90);
    Near(CompressorTypes.VolumetricEfficiency("twin-rotary"),.90);
    Near(CompressorTypes.VolumetricEfficiency("reciprocating"),.80);
    Near(CompressorTypes.VolumetricEfficiency("screw"),.80);
    Near(CompressorTypes.VolumetricEfficiency(""),CompressorTypes.VolumetricEfficiencyUnknown);
    Near(CompressorTypes.VolumetricEfficiency(null),CompressorTypes.VolumetricEfficiencyUnknown);
    Near(new Compressor{Type="scroll"}.VolumetricEfficiency,.90);
});
Test("Compressor type changes the displacement based mass flow",()=>{
    var s=new Dictionary<string,double?> { ["LowPressure"]=7,["HighPressure"]=25,["SuctionTemperature"]=15,["DischargeTemperature"]=80,["LiquidTemperature"]=35};
    var thermo=new Thermo();
    var scroll=thermo.Calculate("R410A",s,2,new(){Manufacturer="Test",Model="Scroll",Type="scroll",DisplacementM3h=10},out _);
    var piston=thermo.Calculate("R410A",s,2,new(){Manufacturer="Test",Model="Manta",Type="reciprocating",DisplacementM3h=10},out _);
    var unknown=thermo.Calculate("R410A",s,2,new(){Manufacturer="Test",Model="Tuntematon",DisplacementM3h=10},out _);
    Near(scroll["mass_flow_kg_s"]!.Value/piston["mass_flow_kg_s"]!.Value,1.1266,.001);
    Assert(scroll["mass_flow_kg_s"]!.Value>piston["mass_flow_kg_s"]!.Value);
    Assert(piston["mass_flow_kg_s"]!.Value>unknown["mass_flow_kg_s"]!.Value);
});
Test("App version is shown and sent from one place",()=>{
    Assert(Measurement.Version=="r1-pc/"+Measurement.AppVersion);
    Assert(Measurement.AppVersion.StartsWith("1.0."));
    var project=Path.GetFullPath(Path.Combine(AppContext.BaseDirectory,"..","..","..","..","R1.Mittari.PC","R1.Mittari.PC.csproj"));
    if(File.Exists(project)) {
        var csproj=File.ReadAllText(project);
        var match=System.Text.RegularExpressions.Regex.Match(csproj,"<Version>([^<]+)</Version>");
        Assert(match.Success,"csprojista puuttuu Version");
        Assert(match.Groups[1].Value==Measurement.AppVersion,$"csproj-versio {match.Groups[1].Value} != näytettävä {Measurement.AppVersion}");
    }
});
Test("Testo-lämpötila-antureilla tuloksen luotettavuus on yli 80 %",()=>{
    Assert(!Reliability.TestoTemperatureConnected(null),"ilman lukemaa ei ole ilmoitusta");
    Assert(!Reliability.TestoTemperatureConnected(new Reading("t","t",new(),new())),"ilman tilaa ei ole ilmoitusta");
    Assert(!Reliability.TestoTemperatureConnected(new Reading("t","t",new(){["_status_refrigerant_temp_connected"]=0},new())),"anturi ei ole yhdistetty");
    Assert(Reliability.TestoTemperatureConnected(new Reading("t","t",new(){["_status_refrigerant_temp_connected"]=1},new())),"kylmäaineen lämpötila-anturi");
    Assert(Reliability.TestoTemperatureConnected(new Reading("t","t",new(){["_status_water_temp_connected"]=2},new())),"veden lämpötila-anturit");
    Assert(Reliability.TestoTemperatureConnected(new Reading("t","t",new(){["_status_air_temp_connected"]=1},new())),"ilman lämpötila-anturit");
    Assert(Reliability.TestoNotice.Contains("80 %"),"ilmoitus kertoo luotettavuuden");
});
Test("Verkkokäyttöliittymän käsinarvot mappautuvat mittausrooleiksi",()=>{
    Assert(Measurement.RoleForField("evap_flow")=="WaterFlow","evap_flow");
    Assert(Measurement.RoleForField("cond_flow")=="CondWaterFlow","cond_flow");
    Assert(Measurement.RoleForField("evap_in_c")=="EvapInTemperature","evap_in_c");
    Assert(Measurement.RoleForField("evap_out_c")=="EvapOutTemperature","evap_out_c");
    Assert(Measurement.RoleForField("cond_in_c")=="CondInTemperature","cond_in_c");
    Assert(Measurement.RoleForField("heat_supply_c")=="HeatSupplyTemperature","heat_supply_c");
    Assert(Measurement.RoleForField("heat_return_c")=="HeatReturnTemperature","heat_return_c");
    Assert(Measurement.RoleForField("heat_circuit_flow")=="HeatCircuitFlow","heat_circuit_flow");
    Assert(Measurement.RoleForField("heat_flow")=="HeatFlow","heat_flow");
    Assert(Measurement.RoleForField("dhw_supply_c")=="DhwSupplyTemperature","dhw_supply_c");
    Assert(Measurement.FieldUnit("WaterFlow")=="l/min","nestevirtaus");
    Assert(Measurement.FieldUnit("CondWaterFlow")=="l/min","lauhduttimen nestevirtaus");
    Assert(Measurement.FieldUnit("HeatCircuitFlow")=="l/min","lämmityspiirin virtaama");
    Assert(Measurement.FieldUnit("AirVolumeFlow")=="m³/h","ilmavirtaus");
});
Test("Nestevirtaus on l/min ja lämpöteho lasketaan kuten verkkokäyttöliittymässä",()=>{
    var inputs=new[]{
        new Input(new Channel("e","T115i","Temperature","1",Kind.Temperature,7,"°C"),"EvapInTemperature",true),
        new Input(new Channel("e2","T115i","Temperature","2",Kind.Temperature,2.2,"°C"),"EvapOutTemperature",true),
        new Input(new Channel("f","T405i","VolumeFlow","1",Kind.VolumeFlow,25,"l/min"),"WaterFlow",true)};
    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,highPressureMeasured:false);
    // 25 l/min = 0,4167 kg/s ja 0,4167 * 4,18 * 4,8 K = 8,36 kW
    Near(reading.payload["evap_air_capacity_kw"],8.36,.01);
    Near(reading.payload["evap_flow"],25);
});
Test("Lämmitys- ja keruupiirin pisteet kuuluvat vain oikeaan piiriin",()=>{
    using var mlp=JsonDocument.Parse("{\"equipment_type\":\"ground_source_hp\",\"hydronic\":{\"dhw_tank\":true}}");
    var p=ProjectConfiguration.Parse(mlp.RootElement);
    Assert(p.IsRelevantRole("HeatSupplyTemperature")&&p.IsRelevantRole("HeatReturnTemperature"),"lämmityspiiri");
    Assert(p.IsRelevantRole("HeatFlow")&&p.IsRelevantRole("HeatCircuitFlow"),"keruu- ja lämmitysvirtaama");
    Assert(p.IsRelevantRole("DhwSupplyTemperature"),"käyttövesi");
    using var vilp=JsonDocument.Parse("{\"equipment_type\":\"water_to_air_hp\"}");
    var q=ProjectConfiguration.Parse(vilp.RootElement);
    Assert(q.IsRelevantRole("HeatSupplyTemperature"),"VILP:n lämmityspiiri");
    Assert(!q.IsRelevantRole("HeatFlow"),"VILP:llä ei ole keruupiiriä");
    // Oletuksena käyttövesivaraaja on, kuten webissä. Kun se pois kytketään,
    // myös käyttöveden mittauspiste jää pois.
    Assert(q.IsRelevantRole("DhwSupplyTemperature"),"oletuksena käyttövesivaraaja on");
    using var noTank=JsonDocument.Parse("{\"equipment_type\":\"water_to_air_hp\",\"hydronic\":{\"dhw_tank\":false}}");
    var r=ProjectConfiguration.Parse(noTank.RootElement);
    Assert(!r.IsRelevantRole("DhwSupplyTemperature"),"ilman käyttövesivaraajaa");
});
Test("Arvio luettelee myös puuttuvat liuospuolen arvot",()=>{
    using var json=JsonDocument.Parse("{\"equipment_type\":\"ground_source_hp\"}");
    var project=ProjectConfiguration.Parse(json.RootElement);
    var required=project.RequiredMeasurements;
    Assert(required.Any(x=>x.Key=="evap_in_c")&&required.Any(x=>x.Key=="evap_flow"),"höyrystimen lämpötilat ja virtaama");
    Assert(required.Any(x=>x.Key=="cond_in_c")&&required.Any(x=>x.Key=="cond_flow"),"lauhduttimen lämpötilat ja virtaama");
    var reading=new Reading("t","t",new(){["p_low_barg"]=3.2,["p_high_barg"]=25.0,["t_suction_c"]=10.0,["t_discharge_c"]=60.0,["t_liquid_c"]=30.0},new());
    var rules=new AssessmentEngine().Evaluate(reading,"R410A","txv",new(),Array.Empty<string>(),requiredMeasurements:required);
    var partial=rules.FirstOrDefault(a=>a.Title=="Arvio on osittainen");
    Assert(partial!=null,"osittainen arvio");
    Assert(partial!.Explanation.Contains("höyrystimen neste sisään"),"liuoksen lämpötila mainitaan");
    Assert(partial.Explanation.Contains("höyrystimen nestevirtaus"),"virtaama mainitaan");
    Assert(!partial.Explanation.Contains("imupaine"),"mitattu arvo ei ole puuttuvien listassa");
});
Test("Ilmapuolinen laite vaatii ilman lämpötilat ja ilmanvirtauksen",()=>{
    using var json=JsonDocument.Parse("{\"equipment_type\":\"air_to_air_hp\"}");
    var project=ProjectConfiguration.Parse(json.RootElement);
    var required=project.RequiredMeasurements;
    Assert(required.Any(x=>x.Key=="evap_air_in_c")&&required.Any(x=>x.Key=="evap_airflow_m3h"),"ilmapuoli");
    Assert(!required.Any(x=>x.Key=="evap_in_c"),"vesipuoli ei kuulu ilmalaitteeseen");
});
Test("Palvelimen rakenteinen arvio jäsennetään samoilla tasoilla kuin webissä",()=>{
    using var json=JsonDocument.Parse("{\"ok\":true,\"assessment\":[{\"level\":\"warning\",\"title\":\"Energiatasapaino ei täsmää\",\"explanation\":\"Kylmäainepuolen ja liuospuolen lämpötehot eroavat 54,0 %.\"},{\"level\":\"limitation\",\"title\":\"Lämpötehoa ei voitu laskea\",\"explanation\":\"Tarvitaan liuoksen virtaama.\"},{\"level\":\"note\",\"title\":\"Mittarinkarkkuus\",\"explanation\":\"Sähkömittarin tarkkuus on rajattu.\"},{\"level\":\"unknown\",\"title\":\"Tuntematon taso\",\"explanation\":\"Lukee oletustasona.\"}]}");
    var items=Assessment.ParseServer(json.RootElement);
    Assert(items.Count==4,"havaintojen määrä");
    Assert(items[0].Level==AssessmentLevel.Warning&&items[0].Title=="Energiatasapaino ei täsmää","hälytys");
    Assert(items[1].Level==AssessmentLevel.Limitation,"rajaus");
    Assert(items[2].Level==AssessmentLevel.Note,"tieto");
    Assert(items[3].Level==AssessmentLevel.Note,"tuntematon taso lukee oletuksena");
    Assert(items[0].Explanation.Contains("54,0"),"selitys");
});
Test("Palvelimen vastauksen puuttuva arvio ei aiheuta virhettä",()=>{
    using var json=JsonDocument.Parse("{\"ok\":true}");
    Assert(Assessment.ParseServer(json.RootElement).Count==0,"tyhjä lista");
});
Test("Mittausprofiili valitaan laitetyypin mukaan",()=>{
    Assert(MeasurementProfiles.For("ground_source_hp",true).Id=="full_circuit","maalampopumppu");
    Assert(MeasurementProfiles.For("chiller",true).Id=="full_circuit","vedenjahdytyskone");
    Assert(MeasurementProfiles.For("freezer",true).Id=="refrigeration_plant","pakastinkoneikko");
    Assert(MeasurementProfiles.For("cold_room",true).Id=="refrigeration_plant","kylmiokoneikko");
    Assert(MeasurementProfiles.For("air_to_air_hp",false).Id=="split_cooling","ilma-ilmalampopumppu");
    Assert(MeasurementProfiles.For("ground_source_hp",false).Id=="split_cooling","ilman korkeapaineetta");
});
Test("Ilma-ilmalampopumpun profiili jattaa korkeapaineen pois",()=>{
    var profile=MeasurementProfiles.SplitCooling;
    Assert(!profile.HighPressure,"korkeapainetta ei mitata");
    Assert(!profile.Includes("HighPressure"),"korkeapainerooli ei kuulu profiiliin");
    Assert(profile.Includes("EvapAirInHumidity"),"ilman kosteus kuuluu profiiliin");
    Assert(profile.Includes("EvapAirOutHumidity"),"ilman kosteus kuuluu profiiliin");
    Assert(profile.Includes("AirVolumeFlow"),"ilmavirtaus kuuluu profiiliin");
    Assert(profile.Points.Contains("evap_air_humidity_in_pct"),"kosteuspiste");
    Assert(profile.Points.Contains("evap_air_humidity_out_pct"),"kosteuspiste");
});
Test("Koneikkoprofiili käyttää profiilikohtaisia tulistusrajoja",()=>{
    var plant=MeasurementProfiles.RefrigerationPlant;
    Assert(plant.HighPressure,"korkeapaine mitataan");
    Assert(!plant.Includes("WaterFlow"),"nestevirtaama ei kuulu koneikkoon");
    Assert(plant.Points.Contains("cond_airflow_m3h"),"ilmavirtaus");
});
Test("Maalampopumpun profiili sisaltaa energiatasapainon pisteet",()=>{
    var full=MeasurementProfiles.FullCircuit;
    Assert(full.Points.Contains("evap_flow")&&full.Points.Contains("cond_flow"),"virtaamat");
    Assert(full.Points.Contains("p_high_barg"),"korkeapaine");
    Assert(MeasurementProfiles.PointLabels.ContainsKey("evap_air_humidity_in_pct"),"pisteen nimi");
    Assert(MeasurementProfiles.PointUnits["evap_airflow_m3h"]=="m³/h","yksikko");
});
Test("Mittausprofiili tulee projektista eikä mittausasema voi muuttaa sitä",()=>{
    using var json=JsonDocument.Parse("{\"id\":\"p\",\"equipment_type\":\"ground_source_hp\",\"measurement_profile\":\"split_cooling\"}");
    var project=ProjectConfiguration.Parse(json.RootElement);
    Assert(project.MeasurementProfileId=="split_cooling","profiili luettu projektista");
    Assert(project.MeasurementProfile.Id=="split_cooling","verkkovalinta ohittaa laitetyypin");
    Assert(!project.MeasurementProfile.HighPressure,"korkeapainetta ei mitata");
    using var none=JsonDocument.Parse("{\"id\":\"p2\",\"equipment_type\":\"freezer\"}");
    var other=ProjectConfiguration.Parse(none.RootElement);
    Assert(other.MeasurementProfileId==null,"ilman valintaa");
    Assert(other.MeasurementProfile.Id=="refrigeration_plant","laitetyyppi määrää profiilin");
    using var broken=JsonDocument.Parse("{\"id\":\"p3\",\"equipment_type\":\"chiller\",\"measurement_profile\":\"mystery\"}");
    Assert(ProjectConfiguration.Parse(broken.RootElement).MeasurementProfileId==null,"tuntematon arvo hylatään");
});
Test("Versionvertailu: uusempi versio tunnistetaan osa kerrallaan",()=>{
    Assert(R1.Core.AppVersion.IsNewer("1.0.39","1.0.38"),"1.0.39 > 1.0.38");
    Assert(!R1.Core.AppVersion.IsNewer("1.0.38","1.0.38"),"sama versio ei ole uusempi");
    Assert(R1.Core.AppVersion.IsNewer("1.1.0","1.0.99"),"1.1.0 > 1.0.99");
    Assert(R1.Core.AppVersion.IsNewer("1.10.0","1.9.0"),"1.10.0 > 1.9.0");
    Assert(R1.Core.AppVersion.IsNewer("2.0.0","1.9.9"),"2.0.0 > 1.9.9");
});
Test("Versionvertailu: virheellinen tunnus ei kaada eikä tarjoa päivitystä",()=>{
    Assert(!R1.Core.AppVersion.IsNewer("virhe","1.0.38"),"vertailematon osa");
    Assert(!R1.Core.AppVersion.IsNewer("1.0.38","virhe"),"vertailematon paikallinen osa");
    Assert(!R1.Core.AppVersion.IsNewer("","1.0.38"),"tyhjä palvelimen versio");
    Assert(!R1.Core.AppVersion.IsNewer("1.0.39",""),"tyhjä asennettu versio");
});
Test("Päivitystiedon jäsentäminen lukee kaikki kentät",()=>{
    var json="{\"versionName\":\"1.0.39\",\"downloadUrl\":\"/r1-mittari/R1-Mittari-PC-1.0.39-portable.zip?v=321d65985141\",\"sizeBytes\":67000000,\"sha256\":\"abc123\",\"publishedAt\":\"2026-11-14T09:00:00Z\",\"notes\":\"Päivityksen pääkohdat\"}";
    var info=AppUpdateClient.Parse(json);
    Assert(info!=null,"päivitystiedot puuttuu");
    Assert(info!.VersionName=="1.0.39","versio");
    Assert(info.DownloadUrl=="/r1-mittari/R1-Mittari-PC-1.0.39-portable.zip?v=321d65985141","latausosoite");
    Assert(info.SizeBytes==67000000,"koko");
    Assert(info.Sha256=="abc123","tarkistussumma");
    Assert(info.Notes=="Päivityksen pääkohdat","muistiinpanot");
    Assert(info.PublishedAt=="2026-11-14T09:00:00Z","julkaisuaika");
});
Test("Päivitystiedon jäsentäminen hylkää kelvottoman sisällön",()=>{
    Assert(AppUpdateClient.Parse("{rö")==null,"virheellinen json");
    Assert(AppUpdateClient.Parse("{\"downloadUrl\":\"/x.zip\"}")==null,"ilman versionName");
    var info=AppUpdateClient.Parse("{\"versionName\":\"1.0.39\"}");
    Assert(info!=null,"versio riittää");
    Assert(info!.Notes==null&&info.PublishedAt==null,"valinnaiset kentät puuttuvat");
    Assert(info.DownloadUrl==""&&info.SizeBytes==0&&info.Sha256=="","turvalliset oletukset");
});
Test("Latausosoite yhdistetään perusosoitteeseen",()=>{
    Assert(AppUpdateClient.ResolveDownloadUrl("https://bestcool.eu","/r1-mittari/x.zip")=="https://bestcool.eu/r1-mittari/x.zip","suhteellinen polku");
    Assert(AppUpdateClient.ResolveDownloadUrl("https://bestcool.eu","https://muu/x.zip")=="https://muu/x.zip","absoluuttinen osoite");
    Assert(AppUpdateClient.ResolveDownloadUrl("https://bestcool.eu","")=="","tyhjä osoite");
});
// Monipisteinen kokoonpano: mittauspaikat, mittausavaimet ja paikkasidonta.
Test("measurement_setup: yksipiirinen kokoonpano lukee paikat ja avaimet",()=>{
    using var json=JsonDocument.Parse("{\"version\":1,\"mode\":\"single\",\"compressors\":1,\"evaporators\":1,\"slots\":[{\"id\":\"suction_line_1\",\"position\":\"suction_line\",\"index\":1,\"label\":\"Imuputki\"},{\"id\":\"discharge_line_1\",\"position\":\"discharge_line\",\"index\":1,\"label\":\"Kuumakaasu\"}],\"units\":[]}");
    var setup=MeasurementSetup.Parse(json.RootElement);
    Assert(setup.Mode=="single","tila");
    Assert(!setup.IsMulti,"yksipiiri ei ole monipisteinen");
    Assert(setup.Slots.Count==2,"paikat");
    Assert(setup.Slots[0].Key=="t_suction_c","imuputken avain");
    Assert(setup.Slots[1].Key=="t_discharge_c","kuumakaasun avain");
});
Test("measurement_setup: rack-kokoonpano on monipisteinen ja avaimet instanssikohtaisia",()=>{
    // Keskuskoneikossa on yksi yhteinen imuputki, joten vanha tallennus, jossa
    // höyrystimillä oli omat imuputket, pudotetaan.
    using var json=JsonDocument.Parse("{\"version\":1,\"mode\":\"rack\",\"compressors\":2,\"evaporators\":2,\"slots\":[{\"id\":\"suction_line_2\",\"position\":\"suction_line\",\"index\":2,\"label\":\"Höyrystin 2 imu\"},{\"id\":\"discharge_line_2\",\"position\":\"discharge_line\",\"index\":2,\"label\":\"Kompressori 2 kuumakaasu\"},{\"id\":\"evap_outlet_1\",\"position\":\"evap_outlet\",\"index\":1,\"label\":\"Höyrystin 1 ulostulo\"}],\"units\":[{\"index\":1,\"kind\":\"compressor\",\"modelId\":\"m1\",\"isEstimate\":false,\"estimateNote\":null}]}");
    var setup=MeasurementSetup.Parse(json.RootElement);
    Assert(setup.IsMulti,"rack on monipisteinen");
    Assert(setup.Compressors==2&&setup.Evaporators==2,"määrät");
    Assert(setup.Slots.Count==2,"paikat");
    Assert(setup.Slots.All(s=>s.Position!="suction_line"),"rack-kokoonpanossa ei ole höyrystimen omia imuputkia");
    Assert(setup.Slots[0].Key=="t_discharge_2_c","toinen kuumakaasu");
    Assert(setup.Slots[1].Key=="evap_outlet_1_c","ulostuloputki");
    Assert(setup.Units.Count==1&&setup.Units[0].ModelId=="m1","piirin laite");
});
Test("measurement_setup: rack-kokoonpanossa mitataan ulostuloputki ja yhteinen imuputki",()=>{
    var slots=MeasurementSetup.SlotsFor("rack",2,2);
    Assert(slots.All(s=>s.Position!="suction_line"),"rack-kokoonpanossa ei ole höyrystimen omia imuputkia");
    Assert(slots.Count(s=>s.Position=="suction_header")==1,"yhteinen imuputki");
    Assert(slots.Count(s=>s.Position=="evap_outlet")==2,"jokaisella höyrystimellä oma ulostuloputki");
    Assert(slots.Count(s=>s.Position=="discharge_line")==2,"jokaisella kompressorilla oma kuumakaasu");
    // Yksipiirissä imuputki mitataan edelleen.
    var single=MeasurementSetup.SlotsFor("single",1,1);
    Assert(single.Any(s=>s.Position=="suction_line"&&s.Key=="t_suction_c"),"yksipiirin imuputki");
});
Test("measurement_setup: puuttuva sarake ei kaada projektin lukea",()=>{
    using var json=JsonDocument.Parse("{\"id\":\"p\",\"refrigerant\":\"R32\"}");
    var project=ProjectConfiguration.Parse(json.RootElement);
    Assert(project.Setup.Mode=="single","oletus");
    Assert(project.Setup.Slots.Count==0,"ei paikkoja");
    Assert(!project.Setup.IsMulti,"ei monipisteinen");
    Assert(project.Layout==null,"ei sijoittelua");
});
Test("measurement_setup: tyhjä tai tuntematon arvo ei kaada",()=>{
    using var empty=JsonDocument.Parse("{\"measurement_setup\":{}}");
    var setup=MeasurementSetup.Parse(empty.RootElement.GetProperty("measurement_setup"));
    Assert(setup.Slots.Count==0&&!setup.IsMulti,"tyhjä oletukseen");
    using var broken=JsonDocument.Parse("{\"measurement_setup\":{\"mode\":\"rack\",\"compressors\":\"x\",\"slots\":[{\"position\":\"tuntematon\",\"index\":\"y\"},null,5]}}");
    var parsed=MeasurementSetup.Parse(broken.RootElement.GetProperty("measurement_setup"));
    Assert(parsed.IsMulti,"rack tunnetaan");
    Assert(parsed.Compressors==1&&parsed.Evaporators==1,"virheellinen määrä");
    Assert(parsed.Slots.All(s=>s.Key.Length>0),"paikoilla on mittausavain");
});
Test("Mittausavainten nimet täsmäävät sopimukseen (web ja Android)",()=>{
    Assert(MeasurementSetup.KeyFor("pressure_low",1)=="p_low_barg","matalapaine");
    Assert(MeasurementSetup.KeyFor("pressure_high",1)=="p_high_barg","korkeapaine");
    Assert(MeasurementSetup.KeyFor("suction_header",1)=="t_suction_header_c","yhteinen imuputki");
    Assert(MeasurementSetup.KeyFor("suction_line",1)=="t_suction_c","ensimmäinen imuputki");
    Assert(MeasurementSetup.KeyFor("suction_line",2)=="t_suction_2_c","toinen imuputki");
    Assert(MeasurementSetup.KeyFor("discharge_line",1)=="t_discharge_c","ensimmäinen kuumakaasu");
    Assert(MeasurementSetup.KeyFor("discharge_line",3)=="t_discharge_3_c","kolmas kuumakaasu");
    Assert(MeasurementSetup.KeyFor("liquid_line",1)=="t_liquid_c","nestelinja");
    Assert(MeasurementSetup.KeyFor("evap_outlet",1)=="evap_outlet_1_c","ulostuloputki");
    Assert(MeasurementSetup.KeyFor("evap_outlet",2)=="evap_outlet_2_c","toinen ulostuloputki");
    Assert(MeasurementSetup.KeyFor("evap_coil",1)=="evap_coil_c","höyrystimen kenno");
    Assert(MeasurementSetup.KeyFor("evap_coil",2)=="evap_coil_2_c","toinen höyrystimen kenno");
    Assert(MeasurementSetup.KeyFor("cond_coil",1)=="cond_coil_c","lauhduttimen kenno");
    Assert(MeasurementSetup.KeyFor("cond_coil",2)=="cond_coil_2_c","toinen lauhduttimen kenno");
    Assert(MeasurementSetup.KeyFor("evap_in",1)=="evap_in_c","höyrystin sisään");
    Assert(MeasurementSetup.KeyFor("evap_out",1)=="evap_out_c","höyrystin ulos");
});
Test("Paikkasidonta: sidonta, purku ja säilyminen levyllä",()=>{
    var path=Path.Combine(Path.GetTempPath(),"r1-slots-"+Guid.NewGuid()+".json");
    try {
        var channel=new Channel("45948031","T115i","Temperature","",Kind.Temperature,21.5,"°C");
        var store=new SlotStore(path);
        store.Bind("suction_line_2",channel);
        Assert(store.TryGet("suction_line_2",out var bound)&&bound!=null,"sidonta löytyy");
        Assert(bound!.Serial=="45948031"&&bound.Model=="T115i"&&bound.Name=="Temperature","kanavan tunnus");
        // Sidonta säilyy uudelleenkäynnistyksessä.
        store=new SlotStore(path);
        Assert(store.TryGet("suction_line_2",out var reloaded)&&reloaded!=null&&reloaded.Serial=="45948031","luetaan levyltä");
        store.Unbind("suction_line_2");
        Assert(!store.TryGet("suction_line_2",out _),"sidonta purettu");
        store=new SlotStore(path);
        Assert(!store.TryGet("suction_line_2",out _),"purku tallentui");
    } finally {if(File.Exists(path))File.Delete(path);}
});
Test("Sidotun paikan arvo lähtee omalla mittausavaimellaan",()=>{
    var slot=new SetupSlot("suction_line_2","suction_line",2,"Höyrystin 2 imu","t_suction_2_c");
    var reading=engine.Build("PC-T",Array.Empty<Input>(),null,true,"R410A",new(),time,out _,slotValues:new[]{(slot,18.5)});
    Near(reading.payload["t_suction_2_c"],18.5);
    Assert(reading.payload.Count<=Measurement.MaxPayloadFields,"kenttäraja");
});
Test("Monipisteessä anturin rooli on paikan mittausavain",()=>{
    var temp=data.Channels.First(x=>x.Model=="T405i"&&x.Kind==Kind.Temperature);
    var keys=new Dictionary<string,string>{{SlotStore.ChannelId(temp),"t_suction_2_c"}};
    var reports=Measurement.ProbeRoleReports(new[]{new Input(temp,"None",true)},keys);
    Assert(reports.Count==1&&reports[0].role=="t_suction_2_c","paikan mittausavain");
    Assert(Measurement.ProbeRoleReports(new[]{new Input(temp,"DischargeTemperature",true)}).Single().role=="t_discharge_c","ilman sidontaa klassinen rooli");
});
Test("Monipisteisessä kokoonpanossa vaatimukset laajenevat per instanssi",()=>{
    // Keskuskoneikossa on yksi yhteinen imuputki, joten ulostuloputki on
    // höyrystimen oma mittauspiste.
    using var json=JsonDocument.Parse("{\"measurement_setup\":{\"mode\":\"rack\",\"compressors\":2,\"evaporators\":2,\"slots\":[{\"position\":\"evap_outlet\",\"index\":2,\"label\":\"Höyrystin 2 ulostulo\"},{\"position\":\"discharge_line\",\"index\":2,\"label\":\"Kompressori 2 kuumakaasu\"}]}}");
    var project=ProjectConfiguration.Parse(json.RootElement);
    var keys=project.RequiredMeasurements.Select(r=>r.Key).ToList();
    Assert(keys.Contains("evap_outlet_2_c"),"toinen ulostuloputki");
    Assert(keys.Contains("t_discharge_2_c"),"toinen kuumakaasu");
    Assert(!keys.Contains("t_suction_2_c"),"rack-kokoonpanossa ei ole höyrystimen omia imuputkia");
    Assert(keys.Count(k=>k=="p_low_barg")==1,"paine vain kerran");
});
Test("Siirrettävä kaavio luetaan piiridokumentista",()=>{
    using var json=JsonDocument.Parse("{\"layout\":{\"width\":900,\"height\":800,\"symbols\":[{\"id\":\"comp-1\",\"kind\":\"compressor\",\"variant\":null,\"x\":40,\"y\":190},{\"id\":\"evap-1\",\"kind\":\"evaporator\",\"x\":40,\"y\":404},{\"id\":\"valve-1\",\"kind\":\"expansion_valve\",\"orientation\":\"vertical\",\"x\":200,\"y\":500}],\"paths\":[{\"points\":[{\"x\":112,\"y\":226},{\"x\":112,\"y\":152}],\"tone\":\"high\",\"side\":null,\"flow\":\"end\"}],\"instruments\":[{\"id\":\"p-low\",\"kind\":\"pressure\",\"metricKey\":\"p_low_barg\",\"x\":210,\"y\":78,\"tone\":\"low\"}]}}");
    var layout=PortableLayout.Parse(json.RootElement);
    Assert(layout!=null,"sijoittelu luettu");
    Assert(layout!.Width==900&&layout.Height==800,"mitat");
    Assert(layout.Symbols.Count==3&&layout.Symbols[0].Kind=="compressor","symbolit");
    // Asennuksen suunta säilyy tallennetussa sijainnissa.
    Assert(layout.Symbols[2].Orientation=="vertical","pystysuuntainen venttiili");
    Assert(layout.Symbols[0].Orientation==null,"muut symbolit ovat normaaleja");
    Assert(layout.Paths.Count==1&&layout.Paths[0].Tone=="high"&&layout.Paths[0].Flow=="end","putki");
    Assert(layout.Paths[0].Points.Count==2&&layout.Paths[0].Points[0].X==112&&layout.Paths[0].Points[1].Y==152,"putken pisteet");
    Assert(layout.Instruments.Count==1&&layout.Instruments[0].MetricKey=="p_low_barg","mittari");
    // Putki ilman vähintään kahta pistettä hylätään, jottei piirros rikkoudu.
    using var broken=JsonDocument.Parse("{\"layout\":{\"width\":900,\"height\":800,\"symbols\":[{\"id\":\"comp-1\",\"kind\":\"compressor\",\"x\":40,\"y\":190}],\"paths\":[{\"points\":[{\"x\":112,\"y\":226}],\"tone\":\"high\"}]}}");
    var partial=PortableLayout.Parse(broken.RootElement);
    Assert(partial!=null&&partial!.Paths.Count==0,"yhden pisteen putki hylätään");
    using var projectJson=JsonDocument.Parse("{\"circuit\":{\"version\":1,\"nodes\":[{\"id\":\"c1\",\"kind\":\"compressor\",\"leg\":\"suction\",\"order\":50}],\"layout\":{\"width\":900,\"height\":800,\"symbols\":[{\"id\":\"comp-1\",\"kind\":\"compressor\",\"x\":40,\"y\":190}]}}}");
    var project=ProjectConfiguration.Parse(projectJson.RootElement);
    Assert(project.Layout!=null&&project.Layout!.Symbols.Count==1,"projekti lukee sijainnin");
});
Test("Mittarilaatikon paikka luetaan sijainnista",()=>{
    // Laatikon paikka määrää, onko arvolaatikko mittaripisteen ylä- vai
    // alapuolella. Sama tieto on webissä, joten kaavio on molemmilla
    // alustoilla mittakaavassa sama.
    using var json=JsonDocument.Parse("{\"layout\":{\"width\":900,\"height\":800,\"symbols\":[{\"id\":\"comp-1\",\"kind\":\"compressor\",\"x\":40,\"y\":190}],\"instruments\":[{\"id\":\"t-discharge-1\",\"kind\":\"temperature\",\"metricKey\":\"t_discharge_c\",\"x\":300,\"y\":400,\"tone\":\"high\",\"place\":\"above\"},{\"id\":\"t-suction-header\",\"kind\":\"temperature\",\"metricKey\":\"t_suction_header_c\",\"x\":200,\"y\":700,\"tone\":\"low\",\"place\":\"below\"}]}}");
    var layout=PortableLayout.Parse(json.RootElement);
    Assert(layout!=null,"sijoittelu luettu");
    Assert(layout!.Instruments.Count==2,"mittarit");
    Assert(layout.Instruments[0].Place=="above","kuumakaasu ylhäällä");
    Assert(layout.Instruments[1].Place=="below","rakeen mittari alhaalla");
    // Tuntematon paikka jätetään pois, jolloin piirros ei kaadu.
    using var unknown=JsonDocument.Parse("{\"layout\":{\"width\":900,\"height\":800,\"symbols\":[{\"id\":\"comp-1\",\"kind\":\"compressor\",\"x\":40,\"y\":190}],\"instruments\":[{\"id\":\"t1\",\"kind\":\"temperature\",\"metricKey\":\"t_suction_c\",\"x\":300,\"y\":400,\"tone\":\"low\",\"place\":\"kummalla tahansa\"}]}}");
    var fallback=PortableLayout.Parse(unknown.RootElement);
    Assert(fallback!=null&&fallback!.Instruments[0].Place==null,"tuntematon paikka hylätään");
});
Test("Sijoittelu puuttuu tai on virheellinen: kaavio ei kaatu",()=>{
    using var missing=JsonDocument.Parse("{\"nodes\":[]}");
    Assert(PortableLayout.Parse(missing.RootElement)==null,"puuttuva sijoittelu");
    using var broken=JsonDocument.Parse("{\"layout\":{\"width\":\"x\",\"symbols\":[{\"kind\":\"tuntematon\"},null]}}");
    Assert(PortableLayout.Parse(broken.RootElement)==null,"virheellinen sijoittelu");
    using var empty=JsonDocument.Parse("{\"layout\":{\"width\":100,\"height\":100,\"symbols\":[]}}");
    Assert(PortableLayout.Parse(empty.RootElement)==null,"ilman symboleja");
});
Test("Kaavion tekstit eivät mene päällekkäin",()=>{
    // Käyttäjän antamat paikannimet ovat pitkiä, joten ne antavat pahimman
    // tapauksen: saman pituiset nimet eivät saa mennä päällekkäin.
    var labels=new Dictionary<string,string>{
        ["t_suction_c"]="Höyrystin 1 imu",
        ["t_discharge_c"]="Kompressori 1 kuumakaasu",
        ["t_discharge_2_c"]="Kompressori 2 kuumakaasu",
        ["t_liquid_c"]="Nestelinja",
        ["t_suction_header_c"]="Yhteinen imuputki (konehuone)",
        ["evap_outlet_1_c"]="Höyrystin 1 ulostulo",
        ["evap_outlet_2_c"]="Höyrystin 2 ulostulo"};
    var single=new List<CircuitNode>{
        new("evap","evaporator","evaporator",0),
        new("comp","compressor","suction",50),
        new("cond","condenser","condenser",0),
        new("valve","expansion_valve","liquid",40,"txv")};
    var rack=new List<CircuitNode>{
        new("evap-1","evaporator","evaporator",0),
        new("evap-2","evaporator","evaporator",1),
        new("comp-1","compressor","suction",50),
        new("comp-2","compressor","suction",51),
        new("cond-1","condenser","condenser",0),
        new("valve-1","expansion_valve","liquid",40,"txv"),
        new("valve-2","expansion_valve","liquid",41,"txv")};
    foreach(var nodes in new[]{single,rack}) {
        var layout=SchematicLayoutEngine.Layout(nodes);
        var h=layout.Hydronic!;
        var drawing=HydronicAnchored.Layout(new HydronicLayoutInput(true,true,HydronicOptions.Default,
            new HydronicPoint(h.EvapOutX,h.EvapOutY),new HydronicPoint(h.EvapInX,h.EvapInY),h.EvapFaceX,
            new HydronicPoint(h.CondOutX,h.CondOutY),new HydronicPoint(h.CondInX,h.CondInY),h.CondFaceX,
            "VESI","KERUULIUOS",h.SupplyY,h.ReturnY));
        var texts=SchematicTexts.Plan(layout,drawing,labels).Texts;
        for(var i=0;i<texts.Count;i++)for(var j=i+1;j<texts.Count;j++) {
            var a=texts[i];var b=texts[j];
            Assert(!a.Area.Hits(b.Area),$"tekstit päällekkäin: '{a.Text}' ja '{b.Text}'");
        }
    }
});
Test("Mittarilaatikon otsikot ovat samat kuin webissä",()=>{
    Assert(SchematicTexts.CaptionFor("t_suction_c")=="IMUPUTKI");
    Assert(SchematicTexts.CaptionFor("t_discharge_c")=="KUUMAKAASU");
    Assert(SchematicTexts.CaptionFor("t_liquid_c")=="NESTE");
    Assert(SchematicTexts.CaptionFor("t_expansion_out_c")=="TXV JÄLKEEN");
    Assert(SchematicTexts.CaptionFor("t_suction_header_c")=="IMUKOLEKTORI");
    Assert(SchematicTexts.CaptionFor("evap_coil_c")=="HÖYRYSTIN KENNO");
    Assert(SchematicTexts.CaptionFor("cond_coil_c")=="LAUHDUTIN KENNO");
    Assert(SchematicTexts.CaptionFor("t_suction_2_c")=="IMUPUTKI 2");
    Assert(SchematicTexts.CaptionFor("t_discharge_2_c")=="KUUMAKAASU 2");
    Assert(SchematicTexts.CaptionFor("evap_outlet_1_c")=="ULOSTULO 1");
    Assert(SchematicTexts.CaptionFor("evap_coil_1_c")=="KENNO 1");
    Assert(SchematicTexts.CaptionFor("cond_coil_2_c")=="KENNO 2");
    // Käsinsyötetty arvo merkitään ja laatikko on leveämpi.
    Assert(SchematicTexts.BoxCaption("t_suction_c",new HashSet<string>{"t_suction_c"})=="IMUPUTKI · KÄSIN");
    Assert(SchematicTexts.BoxWidth("t_suction_c",new HashSet<string>{"t_suction_c"})==108);
    Assert(SchematicTexts.BoxWidth("t_suction_c",null)==80);
});
// Mollier-kaavio: psykrometria ja teholaskenta ovat samat kuin
// verkkosovelluksessa (bc-smartapp: scripts/test-r1-mollier.mjs), joten
// molemmat alustat antavat samat luvut.
Test("Mollier: kylläisen vesi höyryn paine 20 °C ja jääpisteen alapuolella",()=>{
    Near(Psychrometrics.SaturationPressureKpa(20),2.338,.005);
    Near(Psychrometrics.SaturationPressureKpa(-10),0.2599,.002);
});
Test("Mollier: kosteusluku, entalpia, kastepiste ja ominaistilavuus",()=>{
    var w20=Psychrometrics.HumidityRatio(20,50);Assert(w20!=null,"kosteusluku 20 °C");
    Near(Psychrometrics.HumidityRatioGkg(w20!.Value),7.26,.02);
    var w25=Psychrometrics.HumidityRatio(25,50);Assert(w25!=null,"kosteusluku 25 °C");
    Near(Psychrometrics.AirEnthalpy(25,w25!.Value),50.3,.2);
    Near(Psychrometrics.DewPoint(w20.Value),9.3,.2);
    Near(Psychrometrics.AirSpecificVolume(20,w20.Value),0.840,.002);
});
Test("Mollier: kastepiste alle 0 °C",()=>{
    var w=Psychrometrics.HumidityRatio(-12,85);Assert(w!=null);
    Near(Psychrometrics.DewPoint(w!.Value),-14.1,.4);
});
// Tyypillinen ILP-mittaus: tuloilma 27 °C / 50 %, puhallusilma 14 °C / 90 %, 600 m³/h.
var coolingValues=new Dictionary<string,double?> {
    ["evap_air_in_c"]=27,["evap_air_out_c"]=14,["evap_air_humidity_in_pct"]=50,["evap_air_humidity_out_pct"]=90,["evap_airflow_m3h"]=600,
};
Test("Mollier: jäähdytyksen pisteet ovat oikein",()=>{
    var result=Mollier.Diagram(Mollier.InputFromValues(MollierSide.Evap,coolingValues));
    Assert(result.Available,result.Reason??"");
    Assert(result.Direction==MollierDirection.Cooling,"jäähdytys");
    Assert(result.Points.Count==2,"kaksi pistettä");
    Near(result.Points[0].HumidityRatioGkg,11.12,.05);
    Near(result.Points[1].HumidityRatioGkg,8.94,.05);
    Near(result.Points[0].EnthalpyKJkg,55.53,.05);
    Near(result.Points[1].EnthalpyKJkg,36.68,.05);
    Assert(result.Points[1].HumidityRatioGkg<result.Points[0].HumidityRatioGkg,"puhallusilma on kuivempi");
    Assert(result.Points[1].EnthalpyKJkg<result.Points[0].EnthalpyKJkg,"puhallusilman entalpia on pienempi");
});
Test("Mollier: jäähdytyksen tehot, kondenssivesi ja SHF",()=>{
    var result=Mollier.Diagram(Mollier.InputFromValues(MollierSide.Evap,coolingValues));
    Assert(result.Available,result.Reason??"");
    Near(result.TotalKw,3.63,.03);
    Near(result.LatentKw,1.03,.03);
    Near(result.SensibleKw,2.60,.03);
    Near(result.CondensateLh,1.51,.05);
    Near(result.SensibleHeatFactor,0.717,.02);
    Assert(result.MassFlowKgS!=null&&result.MassFlowKgS>0,"massavirta");
});
Test("Mollier: lämmityksessä koko teho on tuntuvaa eikä synny kondenssivettä",()=>{
    // Lämmin kenno ei lisää ilmaan kosteutta, joten kosteusluku pysyy samana:
    // 14 °C ja 90 % vastaa noin 27 °C ja 40 %:aa.
    var result=Mollier.Diagram(Mollier.InputFromValues(MollierSide.Cond,new Dictionary<string,double?> {
        ["cond_air_in_c"]=14,["cond_air_out_c"]=27,["cond_air_humidity_in_pct"]=90,["cond_air_humidity_out_pct"]=40,["cond_airflow_m3h"]=600,
    }));
    Assert(result.Available,result.Reason??"");
    Assert(result.Direction==MollierDirection.Heating,"lämmitys");
    Near(result.TotalKw,2.65,.03);
    Near(result.SensibleKw,result.TotalKw!.Value,.001);
    Near(result.LatentKw,0,.001);
    Near(result.CondensateLh,0,.001);
    Near(result.SensibleHeatFactor,1,.001);
});
Test("Mollier: ristiriitainen kosteuslukema huomautetaan",()=>{
    var result=Mollier.Diagram(Mollier.InputFromValues(MollierSide.Cond,new Dictionary<string,double?> {
        ["cond_air_in_c"]=14,["cond_air_out_c"]=27,["cond_air_humidity_in_pct"]=90,["cond_air_humidity_out_pct"]=50,["cond_airflow_m3h"]=600,
    }));
    Assert(result.Available,result.Reason??"");
    Assert(result.Notes.Count==1,"ristiriita kosteusluvuista pitää huomauttaa");
    Assert(result.Notes[0].Contains("mittausepävarmuus"),"huomautus kertoo mittausepävarmuudesta");
});
Test("Mollier: puuttuvat arvot kertovat mitä puuttuu",()=>{
    var result=Mollier.Diagram(Mollier.InputFromValues(MollierSide.Evap,new Dictionary<string,double?> {
        ["evap_air_in_c"]=27,["evap_air_out_c"]=14,["evap_airflow_m3h"]=600,
    }));
    Assert(!result.Available,"kaaviota ei piirretä");
    Assert(result.Reason!=null&&result.Reason.Contains("kosteus"),"syy kertoo kosteudesta");
});
Test("Mollier: käyrät ovat järkevän kokoisia ja RH:n mukaan järjestyksessä",()=>{
    var result=Mollier.Diagram(Mollier.InputFromValues(MollierSide.Evap,coolingValues));
    Assert(result.Available,result.Reason??"");
    Assert(result.Saturation.Count>10,"kylläinen käyrä on liian lyhyt");
    Assert(result.RhCurves.Count==4,"suhteellisen kosteuden käyriä pitää olla 4");
    foreach(var curve in result.RhCurves)Assert(curve.Points.Count>10,"käyrä "+curve.RhPct+" % on liian lyhyt");
    var dry=result.RhCurves.First(curve=>curve.RhPct==20).Points[12];
    var wet=result.RhCurves.First(curve=>curve.RhPct==80).Points[12];
    Assert(wet.X>dry.X,"80 % RH on kosteampi kuin 20 % RH");
    Assert(wet.Y>dry.Y,"80 % RH on suurempi entalpia");
});
Test("Mollier: lauhdutuspuolen avaimet luetaan omilla avaimillaan",()=>{
    var input=Mollier.InputFromValues(MollierSide.Cond,new Dictionary<string,double?> {
        ["cond_air_in_c"]=10,["cond_air_out_c"]=25,["cond_air_humidity_in_pct"]=80,["cond_air_humidity_out_pct"]=45,["cond_airflow_m3h"]=900,
    });
    Near(input.InTempC,10);Near(input.OutTempC,25);Near(input.InRhPct,80);Near(input.OutRhPct,45);Near(input.AirflowM3h,900);
});
Test("Ilmapuolen lämpöteho käyttää samaa psykrometriaa kuin Mollier-kaavio",()=>{
    var inputs=new[]{
        new Input(new Channel("e","T115i","Temperature","1",Kind.Temperature,27,"°C"),"EvapAirInTemperature",true),
        new Input(new Channel("e2","T115i","Temperature","2",Kind.Temperature,14,"°C"),"EvapAirOutTemperature",true),
        new Input(new Channel("h1","T115i","Humidity","1",Kind.Humidity,50,"%"),"EvapAirInHumidity",true),
        new Input(new Channel("h2","T115i","Humidity","2",Kind.Humidity,90,"%"),"EvapAirOutHumidity",true),
        new Input(new Channel("f","T405i","VolumeFlow","1",Kind.VolumeFlow,600,"m³/h"),"AirVolumeFlow",true),
    };
    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _);
    var result=Mollier.Diagram(Mollier.InputFromValues(MollierSide.Evap,reading.payload));
    Assert(result.Available,result.Reason??"");
    Near(reading.payload["evap_air_capacity_kw"],result.TotalKw!.Value,.001);
});
Test("Projektin Mollier-asetukset luetaan ja puuttuva sarake ei kaada",()=>{
    using var json=JsonDocument.Parse("{\"id\":\"p\",\"equipment_type\":\"air_to_air_hp\",\"mollier_enabled\":true,\"mollier_humidity_measured\":true}");
    var project=ProjectConfiguration.Parse(json.RootElement);
    Assert(project.MollierEnabled==true&&project.MollierHumidityMeasured==true,"asetukset projektista");
    Assert(project.MeasuresMollier,"kaavio on käytössä");
    Assert(project.HasAirSide,"ILP:lla on ilmapuoli");
    using var missing=JsonDocument.Parse("{\"id\":\"p\",\"equipment_type\":\"air_to_air_hp\"}");
    var unset=ProjectConfiguration.Parse(missing.RootElement);
    Assert(unset.MollierEnabled==null&&unset.MollierHumidityMeasured==null,"puuttuva sarake jää nulliksi");
    Assert(!unset.MeasuresMollier,"kaavio ei ole käytössä ilman asetuksia");
});
Test("Sähkökatron jälkeen pilvessä oleva jakso otetaan käyttöön",()=>{
    var decision=RecordingContinuity.Decide(new(true,true,true,"jakso-1",null));
    Assert(decision.ResumeMeasurement,"mittaus jatkuu");
    Assert(decision.RecordingSessionId=="jakso-1","sama jakso jatkuu");
    Assert(!decision.NeedsManualStart,"ei manuaalista aloitusta");
});
Test("Kirjautuminen puuttuu: käyttäjä aloittaa käsin",()=>{
    var decision=RecordingContinuity.Decide(new(false,true,true,"jakso-1",null));
    Assert(!decision.ResumeMeasurement,"ilman kirjautumista ei aloiteta");
    Assert(decision.NeedsManualStart,"käyttäjä aloittaa");
    Assert(decision.RecordingSessionId==null,"jaksoa ei oteta käyttöön");
});
Test("Ei jaksoa mutta mittaus oli käynnissä: mittaus jatkuu",()=>{
    var decision=RecordingContinuity.Decide(new(true,true,true,null,null));
    Assert(decision.ResumeMeasurement,"mittaus jatkuu");
    Assert(decision.RecordingSessionId==null,"jaksoa ei ole");
    Assert(!decision.NeedsManualStart,"ei manuaalista aloitusta");
});
Test("Ei mitään käynnissä: käyttäjä aloittaa käsin",()=>{
    var decision=RecordingContinuity.Decide(new(true,true,false,null,null));
    Assert(!decision.ResumeMeasurement,"mittaus ei käynnisty itsestään");
    Assert(decision.NeedsManualStart,"käyttäjä aloittaa");
});
Test("Jo käytössä oleva jakso tunnistetaan",()=>{
    var decision=RecordingContinuity.Decide(new(true,true,true,"jakso-1","jakso-1"));
    Assert(decision.ResumeMeasurement,"mittaus jatkuu");
    Assert(decision.Reason.Contains("jo käynnissä"),decision.Reason);
});
Test("Tallennusmerkki säilyy levyllä ja luetaan takaisin",()=>{
    var path=Path.Combine(Path.GetTempPath(),"r1-marker-"+Guid.NewGuid().ToString("N")+".json");
    try {
        var started=new DateTimeOffset(2026,11,15,10,30,0,TimeSpan.Zero);
        RecordingMarkerFile.Save(path,new RecordingMarker("projekti-1","jakso-1",started));
        var marker=RecordingMarkerFile.Load(path);
        Assert(marker!=null,"merkki luetaan");
        Assert(marker!.ProjectId=="projekti-1","projekti säilyy");
        Assert(marker.SessionId=="jakso-1","jakso säilyy");
        Assert(marker.StartedAt==started,"aloitusaika säilyy");
        RecordingMarkerFile.Clear(path);
        Assert(RecordingMarkerFile.Load(path)==null,"merkki poistuu lopetettaessa");
    } finally { if(File.Exists(path))File.Delete(path); }
});
Test("Vioittunut merkki ei kaada käynnistystä",()=>{
    var path=Path.Combine(Path.GetTempPath(),"r1-marker-broken-"+Guid.NewGuid().ToString("N")+".json");
    try {
        File.WriteAllText(path,"{ this is not json");
        Assert(RecordingMarkerFile.Load(path)==null,"vioittunut merkki jätetään väliin");
    } finally { if(File.Exists(path))File.Delete(path); }
});
Test("Uudelleenkäynnistys estetään, jos kaatuminen toistui heti",()=>{
    var now=new DateTimeOffset(2026,11,15,10,30,0,TimeSpan.Zero);
    Assert(RestartGuard.ShouldRestart(null,now),"ensimmäinen kaatuminen käynnistää uudelleen");
    Assert(!RestartGuard.ShouldRestart(now.AddSeconds(-20),now),"ketju pysäytetään");
    Assert(RestartGuard.ShouldRestart(now.AddMinutes(-5),now),"vanha kaatuminen ei estä uudelleenkäynnistystä");
});
// R1 COP- ja teholaskennan sopimus (15.11.2026): samat tapaukset kuin
// verkkosovelluksessa. Sama syöte, sama luku.
Input[] LiquidSide(string side,double flow,double inC,double outC)=>new[]{
    new Input(new Channel(side+"f","T405i","VolumeFlow","1",Kind.VolumeFlow,flow,"l/min"),side=="evap"?"WaterFlow":"CondWaterFlow",true),
    new Input(new Channel(side+"i","T115i","Temperature","1",Kind.Temperature,inC,"°C"),side=="evap"?"EvapInTemperature":"CondInTemperature",true),
    new Input(new Channel(side+"o","T115i","Temperature","2",Kind.Temperature,outC,"°C"),side=="evap"?"EvapOutTemperature":"CondOutTemperature",true)};
Input MeasuredPower(double watts)=>new Input(new Channel("p","PZEM","Power","1",Kind.Power,watts,"W"),"ElectricalPower",true);
Test("Sääntö 1: alle 0,5 K lämpötilaero on kohinaa, COP:ta ei lasketa",()=>{
    var inputs=LiquidSide("evap",25,5.0,4.6).Concat(new[]{MeasuredPower(2000)}).ToArray();
    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"brine",condMedium:"water");
    Assert(reading.calculated["cop"]==null,"COP:ta ei lasketa alle 0,5 K lämpötilaerolla");
    Assert(reading.payload["evap_air_capacity_kw"]==null,"lämpötehoa ei lasketa eikä lähetetä");
    Assert(reading.Assessments.Any(a=>a.Explanation.Contains("0,5 K")),"havainto kertoo kohinarajasta");
    Assert(reading.Assessments.Any(a=>a.Level==AssessmentLevel.Limitation),"kohina on Limitation-taso");
});
// Sääntö 3 (uusi): energiatasapaino sähkötehon avulla. Lämpöpumpussa
// lauhduttimenpuolen teho on aina höyrystinpuolen tehoa sähkötehon verran
// suurempi, joten tehoja ei verrata toisiinsa vaan niiden erotusta mitattuun
// sähkötehoon. Samat luvut kuin verkkosovelluksen testissä.
var brineProps=MediumTable.For("brine");
var waterProps=MediumTable.For("water");
double DeltaFor(MediumProperties props,double flow,double targetKw)=>targetKw/((flow/60)*(props.Density/1000)*props.Cp);
Test("Sääntö 3: terve lämpöpumppu lämmitystilassa antaa COP:n",()=>{
    // Keruupuoli (brine) 8 l/min ja 15,5 K → 7,5398 kW; lämmitysvesi 25 l/min
    // ja 6,738 K → 11,7287 kW; sähköteho 4190 W. Tehojen erotus on 4,19 kW
    // eli sähkötehon suuruinen, joten energiatasapaino täsmää.
    var condDelta=DeltaFor(waterProps,25,11.7287);
    var inputs=LiquidSide("evap",8,7.0,-8.5).Concat(LiquidSide("cond",25,30.0,30.0+condDelta)).Concat(new[]{MeasuredPower(4190)}).ToArray();
    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"brine",condMedium:"water");
    Near(reading.payload["evap_air_capacity_kw"]!.Value,7.5398,.001);
    Near(reading.payload["cond_air_capacity_kw"]!.Value,-11.7287,.001);
    Near(reading.calculated["cop"]!.Value,2.7992,.001);
    Assert(reading.Assessments.Any(a=>a.Title=="Puolten energiatasapaino täsmää"),"energiatasapainosta on kerrottava");
    Assert(reading.CopBlockReason==null,"tasapaino ei estä COP:ta");
});
Test("Sääntö 3: energiatasapainon virhe estää COP:n",()=>{
    // Keruupuoli 25 l/min ja 15,5 K: 23,5620 kW; lämmitysvesi 20 l/min ja 1 K:
    // 1,3924 kW; sähköteho 4190 W. Tehojen erotus on 22,17 kW, vaikka sen
    // pitäisi olla sähkötehon suuruinen. Virhe löytyy fysiikan perusteella:
    // käsinsyötetty keruuvirtaama on väärä.
    var inputs=LiquidSide("evap",25,7.0,-8.5).Concat(LiquidSide("cond",20,49.0,50.0)).Concat(new[]{MeasuredPower(4190)}).ToArray();
    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"brine",condMedium:"water");
    Assert(reading.calculated["cop"]!=null,"epäuskottava COP näytetään");
    Assert(reading.Assessments.Any(a=>(a.Explanation??"").Contains(CopCalculation.ImplausibleCopText)),"virtaama tai lämpötilaero huomautetaan");
    Near(reading.payload["evap_air_capacity_kw"]!.Value,23.5620,.001);
    Near(reading.payload["cond_air_capacity_kw"]!.Value,-1.3924,.001);
    var warning=reading.Assessments.Single(a=>a.Title=="Puolten energiatasapaino ei täsmää");
    Assert(warning.Level==AssessmentLevel.Warning,"energiatasapainon virhe on varoitustaso");
    Assert(warning.Explanation.Contains("17,98"),"virhe kerrotaan kW:na: "+warning.Explanation);
    Assert(warning.Explanation.Contains("3,95"),"sallinta kerrotaan kW:na: "+warning.Explanation);
    Assert(warning.Explanation.Contains("4,19"),"sähköteho kerrotaan: "+warning.Explanation);
    Assert(!warning.Explanation.Contains("puolten lämpötehot eivät täsmää"),"vanha väärä viesti ei saa näkyä");
    Assert(reading.CopBlockReason==null,"COP:ia ei estetä");
});
Test("Sääntö 3: ilman sähkötehoa energiatasapainoa ei tarkisteta",()=>{
    var condDelta=DeltaFor(waterProps,25,11.7287);
    var inputs=LiquidSide("evap",8,7.0,-8.5).Concat(LiquidSide("cond",25,30.0,30.0+condDelta)).ToArray();
    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"brine",condMedium:"water");
    Assert(reading.calculated["cop"]==null,"ilman sähkötehoa COP:ta ei lasketa");
    Assert(reading.Assessments.All(a=>a.Title!="Puolten energiatasapaino ei täsmää"),"energiatasapainoa ei tarkisteta");
    Assert(reading.CopBlockReason==null,"energiatasapaino ei estä COP:ta");
});
Test("Sääntö 3: jäähdytystilassa hyödyllinen teho on imupuoli",()=>{
    // Vain imapuoli mitataan: 15 l/min ja 9,5719 K → 10 kW; sähköteho 2000 W.
    // Hyödyllinen teho on jäähdytystilassa imapuolen teho, joten COP = 5.
    Test("Sääntö 3: vain kuuma puoli mitattavissa: lämpöteho ei voi olla pienempi kuin sähköteho",()=>{
    // Keruupuolen lämpötilaero on 0,4 K (alle kohinarajan), joten vain
    // lauhdutuspuolen lämpöteho 1,39 kW syntyy. Sähköteho on kuitenkin
    // 4018 W. Fysiikan mukaan kuuma puoli ei voi tuottaa vähemmän lämpöä
    // kuin kuluttaa sähköä (Q = W + Q_kylmä), joten mitattu lämpöteho on
    // väärin eikä COP:ta saa näyttää. Sama tilanne kuin oikean projektin
    // viimeisimmässä lukemassa.
    var condDelta=DeltaFor(waterProps,20,1.393);
    var inputs=LiquidSide("evap",25,7.2,6.8).Concat(LiquidSide("cond",20,30.0,30.0+condDelta)).Concat(new[]{MeasuredPower(4018)}).ToArray();
    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"brine",condMedium:"water");
    Assert(reading.payload["evap_air_capacity_kw"]==null,"kohinainen keruupuoli ei lasketa");
    Near(reading.payload["cond_air_capacity_kw"]!.Value,-1.393,.001);
    Assert(reading.calculated["cop"]!=null,"epäuskottava COP näytetään");
    Assert(reading.Assessments.Any(a=>(a.Explanation??"").Contains(CopCalculation.ImplausibleCopText)),"virtaama tai lämpötilaero huomautetaan");
    var warning=reading.Assessments.Single(a=>a.Title=="Lämmön tuotanto ei vastaa sähkötehoa");
    Assert(warning.Level==AssessmentLevel.Warning,"epäselvästä mittauksesta on kerrottava varoituksena");
    Assert(warning.Explanation.Contains("1,39"),"mitattu lämpöteho kerrotaan: "+warning.Explanation);
    Assert(warning.Explanation.Contains("4,02"),"sähköteho kerrotaan: "+warning.Explanation);
    Assert(warning.Explanation.Contains("sallinta"),"sallinta kerrotaan: "+warning.Explanation);
    Assert(reading.CopBlockReason==null,"COP:ia ei estetä");
});
Test("Sääntö 3: vain kuuma puoli mitattavissa: vastaava lämpöteho ei estä COP:ta",()=>{
    // Vain lauhdutuspuoli mitataan: 20 l/min ja 6 kW; sähköteho 4018 W.
    // Kuuma puoli tuottaa enemmän lämpöä kuin sähköä kuluttaa, joten
    // energiatasapaino täsmää eikä COP:ta estetä.
    var condDelta=DeltaFor(waterProps,20,6);
    var inputs=LiquidSide("evap",25,7.2,6.8).Concat(LiquidSide("cond",20,30.0,30.0+condDelta)).Concat(new[]{MeasuredPower(4018)}).ToArray();
    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"brine",condMedium:"water");
    Near(reading.calculated["cop"]!.Value,6000.0/4018.0,.001);
    Assert(reading.Assessments.Any(a=>a.Title=="Lämmön tuotanto vastaa sähkötehoa"),"tasapainosta on kerrottava");
    Assert(reading.CopBlockReason==null,"tasapaino ei estä COP:ta");
});
var delta=DeltaFor(waterProps,15,10);
    var inputs=LiquidSide("evap",15,20.0,20.0-delta).Concat(new[]{MeasuredPower(2000)}).ToArray();    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"water",condMedium:"water");
    Near(reading.payload["evap_air_capacity_kw"]!.Value,10,.001);
    Near(reading.calculated["cop"]!.Value,5,.001);
});
Test("Sääntö 3: väärä mittarin kerroin löytyy energiatasapainosta",()=>{
    // Kun molemmat puolet on mitattu, kaksinkertainen sähköteho ei vastaa
    // tehojen erotusta, joten COP estetään eikä väärää lukua näytetä.
    var condDelta=DeltaFor(waterProps,25,11.7287);
    var inputs=LiquidSide("evap",8,7.0,-8.5).Concat(LiquidSide("cond",25,30.0,30.0+condDelta)).Concat(new[]{MeasuredPower(4190)}).ToArray();
    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"brine",condMedium:"water",electricalMeterFactor:2);
    Assert(reading.calculated["cop"]!=null,"väärä kerroin ei piilota COP:ia");
    Near(reading.calculated["cop"]!.Value,1.3996,.02);
    Assert(reading.Assessments.Any(a=>a.Title=="Puolten energiatasapaino ei täsmää"),"väärä kerroin kerrotaan varoituksena");
    Assert(reading.Assessments.Any(a=>(a.Explanation??"").Contains(CopCalculation.ImplausibleCopText)),"epäuskottavuus huomautetaan");
});
Test("Sääntö 5: sähkömittarin kerroin skaalaa laskennan, ei lähetettävää dataa",()=>{
    // Vain hyödyllinen puoli mitataan, joten energiatasapainon tarkistusta ei
    // voi tehdä eikä se estä COP:ta.
    var condDelta=DeltaFor(waterProps,25,11.7287);
    var inputs=LiquidSide("cond",25,30.0,30.0+condDelta).Concat(new[]{MeasuredPower(4190)}).ToArray();
    var plain=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"brine",condMedium:"water");
    var scaled=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"brine",condMedium:"water",electricalMeterFactor:2);
    // Lähetettävä ja tallennettava mittausdata on raakaa mittaridataa:
    // kerroin sovelletaan laskennassa ja näytössä, ei datassa.
    Near(plain.payload["electrical_power_w"]!.Value,4190);
    Near(scaled.payload["electrical_power_w"]!.Value,4190);
    // PC:n oma laskenta käyttää skaalattua sähkötehoa, joten COP puolittuu.
    Near(scaled.calculated["cop"]!.Value,plain.calculated["cop"]!.Value/2,.0001);
    Assert(scaled.CopIsEstimate,"skaalattu sähköteho tekee COP:sta arvion");
    Assert(scaled.Assessments.Any(a=>a.Title.Contains("skaalattu kertoimella")),"kerroin kerrotaan havainnossa");
});
Test("Sääntö 5: kerroin 1 ei muuta mitään",()=>{
    var condDelta=DeltaFor(waterProps,25,11.7287);
    var inputs=LiquidSide("cond",25,30.0,30.0+condDelta).Concat(new[]{MeasuredPower(4190)}).ToArray();
    var plain=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"brine",condMedium:"water");
    var one=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"brine",condMedium:"water",electricalMeterFactor:1);
    Near(one.payload["electrical_power_w"]!.Value,plain.payload["electrical_power_w"]!.Value);
    Near(one.calculated["cop"]!.Value,plain.calculated["cop"]!.Value,.0001);
    Assert(!one.CopIsEstimate,"kerroin 1 ei tee COP:sta arviota");
});
Test("Sääntö 5: käsinsyötetty sähköteho ei skaalaudu",()=>{
    var manual=new Input(new Channel("MANUAL-ElectricalPower","Käsin","ElectricalPower","1",Kind.Power,5000,"W"),"ElectricalPower",true);
    var inputs=LiquidSide("evap",10,20.0,10.0).Concat(new[]{manual}).ToArray();
    var plain=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"water",condMedium:"water");
    var scaled=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"water",condMedium:"water",electricalMeterFactor:2);
    // Käsinsyötetty arvo on käyttäjän antama oikea luku, joten sitä ei kerrota.
    Near(plain.payload["electrical_power_w"]!.Value,5000);
    Near(scaled.payload["electrical_power_w"]!.Value,5000);
    Near(scaled.calculated["cop"]!.Value,plain.calculated["cop"]!.Value,.0001);
});
Test("Sääntö 5: vaihekohtaiset sähkölukemat lähetetään raakoina",()=>{
    // Shelly Pro 3EM -tyyppinen mittari: kokonaisvirta on i_total.
    var meter=new PowerData(new Dictionary<string,double?> {["tp"]=3,["p1"]=1,["p2"]=1,["p3"]=1,["i1"]=5,["i2"]=5,["i3"]=5,["u1"]=230,["i_total"]=15});
    var reading=engine.Build("PC-T",new Input[0],meter,true,"R410A",new(),time,out _,electricalMeter:"esp32",electricalMeterFactor:2);
    Near(reading.payload["electrical_power_w"]!.Value,3000);
    Near(reading.payload["electrical_l1_current_a"]!.Value,5);
    Near(reading.payload["electrical_l1_power_w"]!.Value,1000);
    Near(reading.payload["electrical_total_current_a"]!.Value,15);
});
Test("Sääntö 5: näyttö näyttää laskennan mukaisen skaalattun arvon",()=>{
    var inputs=LiquidSide("evap",10,20.0,10.0).Concat(LiquidSide("cond",10,30.0,40.0)).Concat(new[]{MeasuredPower(2000)}).ToArray();
    var plain=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"water",condMedium:"water");
    var scaled=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"water",condMedium:"water",electricalMeterFactor:2);
    // Kojelauta ja kaavio näyttävät saman luvun, jota laskenta käyttää.
    Near(Measurement.DisplayElectricalPowerW(plain,2)!.Value,4000);
    Near(Measurement.DisplayElectricalPowerW(scaled,2)!.Value,4000);
    Near(Measurement.DisplayElectricalPowerW(plain,1)!.Value,2000);
    var manual=new Input(new Channel("MANUAL-ElectricalPower","Käsin","ElectricalPower","1",Kind.Power,5000,"W"),"ElectricalPower",true);
    var manualReading=engine.Build("PC-T",LiquidSide("evap",10,20.0,10.0).Concat(new[]{manual}).ToArray(),null,false,"R410A",new(),time,out _,evapMedium:"water",condMedium:"water",electricalMeterFactor:2);
    Near(Measurement.DisplayElectricalPowerW(manualReading,2)!.Value,5000);
});
Test("Sääntö 6: väliaine vaikuttaa lämpötehoon",()=>{
    var inputs=LiquidSide("evap",25,15.0,5.0).ToArray();
    var brine=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"brine",condMedium:"water");
    var water=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"water",condMedium:"water");
    var glycol=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"glycol",condMedium:"water");
    var brineKw=brine.payload["evap_air_capacity_kw"]!.Value;
    var waterKw=water.payload["evap_air_capacity_kw"]!.Value;
    // Keruuliuos 28 %: cp 3,794 ja ρ 961,6 → 15,20 kW; vesi: 17,41 kW
    Near(brineKw,15.2013,.001);
    Near(waterKw,17.40678,.001);
    // Vanha PC:n veden vakio (cp 4,18 ja ρ 1,0 kg/l) yliarvioi keruuliuesta noin 15 %
    // ja glykolista noin 8 %.
    var old=25.0/60*4.18*10;
    Near((old-brineKw)/brineKw*100,14.57,.05);
    Near((old-glycol.payload["evap_air_capacity_kw"]!.Value)/glycol.payload["evap_air_capacity_kw"]!.Value*100,8.24,.05);
    // Verkkosovelluksen väliainetaulukko on sama:
    Near(MediumTable.For("brine").Cp,3.794,.0001);
    Near(MediumTable.For("brine").Density,961.6,.0001);
    Near(MediumTable.For("glycol").Cp,3.706,.0001);
    Near(MediumTable.For("glycol").Density,1042.0,.0001);
    Near(MediumTable.For("water").Cp,4.186,.0001);
    Near(MediumTable.For("water").Density,998.0,.0001);
    Near(MediumTable.For("air").Cp,1.006,.0001);
    Near(MediumTable.For("air").Density,1.2,.0001);
});
Test("Sääntö 7: COP täsmää verkkosovelluksen laskentaan",()=>{
    var flow=12.5;var inC=19.0;var outC=8.0;var watts=2750;
    var inputs=LiquidSide("evap",flow,inC,outC).Concat(new[]{MeasuredPower(watts)}).ToArray();
    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"water",condMedium:"water");
    // Verkkosovelluksen lasku: m = (l/min / 60) · (ρ / 1000), Q = m · cp · |ΔT|,
    // COP = Q · 1000 / sähköteho.
    var props=MediumTable.For("water");
    var mass=(flow/60)*(props.Density/1000);
    var expected=mass*props.Cp*Math.Abs(inC-outC)*1000/watts;
    Near(reading.calculated["cop"]!.Value,expected,1e-9);
    Near(reading.calculated["cop"]!.Value,3.48135667,.0001);
});
Test("Sääntö 4: peruste näkyy, käsinsyötetty virtaama tekee COP:sta arvion",()=>{
    var manual=new Input(new Channel("MANUAL-WaterFlow","Käsin","VolumeFlow","1",Kind.VolumeFlow,25,"l/min"),"WaterFlow",true);
    var inputs=new[]{manual,new Input(new Channel("i","T115i","Temperature","1",Kind.Temperature,20,"°C"),"EvapInTemperature",true),new Input(new Channel("o","T115i","Temperature","2",Kind.Temperature,10,"°C"),"EvapOutTemperature",true),MeasuredPower(2000)};
    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"water",condMedium:"water");
    Assert(reading.CopIsEstimate,"käsinsyötetty virtaama tekee COP:sta arvion");
    Assert(reading.Assessments.Any(a=>a.Title=="Laskennan peruste"&&a.Explanation.Contains("käsinsyötetty")),"peruste kerrotaan havainnossa");
    Assert(reading.Assessments.Any(a=>a.Title=="Laskennan peruste"&&a.Explanation.Contains("arvio")),"COP on arvio");
});
Test("Sääntö 3: toleranssi on sama kuin verkkosovelluksessa",()=>{
    Near(CopCalculation.Tolerance("water",false,1.0),33.0,.0001);
    Near(CopCalculation.Tolerance("brine",false,15.5),13.94,.01);
    Near(CopCalculation.Tolerance("water",true,10.0),8.0,.0001);
    Near(CopCalculation.Tolerance("brine",true,0.05),15.0,.0001);
    Near(CopCalculation.Tolerance("water",false,null),13.0,.0001);
});
Test("Projektin sähkömittarin kerroin ja väliaineen korjausarvot luetaan",()=>{
    using var json=JsonDocument.Parse("{\"id\":\"p1\",\"equipment_type\":\"ground_source_hp\",\"electrical_meter_factor\":2.5,\"medium_overrides\":{\"evap\":{\"glycol_pct\":35,\"cp\":3.6},\"cond\":{\"density\":990}}}");
    var project=ProjectConfiguration.Parse(json.RootElement);
    Near(project.ElectricalMeterFactor,2.5,.0001);
    Near(project.MediumOverrides.For("evap")!.GlycolPct!.Value,35,.0001);
    Near(project.MediumOverrides.For("evap")!.Cp!.Value,3.6,.0001);
    Near(project.MediumOverrides.For("cond")!.Density!.Value,990,.0001);
    // Puuttuva sarake ei kaata lukua: kerroin on 1 ja korjaukset ovat tyhjät.
    using var missing=JsonDocument.Parse("{\"id\":\"p2\",\"equipment_type\":\"ground_source_hp\"}");
    var plain=ProjectConfiguration.Parse(missing.RootElement);
    Near(plain.ElectricalMeterFactor,1.0,.0001);
    Assert(plain.MediumOverrides.For("evap")==null,"ilman korjausta ei ole ylitystä");
    // Korjausarvot ylittävät väliaineen oletusarvot.
    Near(MediumTable.For("brine",project.MediumOverrides.For("evap")).Cp,3.6,.0001);
});
Test("Väliaineen korjausarvot ylittävät oletusarvot laskennassa",()=>{
    var inputs=LiquidSide("evap",25,15.0,5.0).ToArray();
    var overrides=new MediumOverrides(Evap:new MediumOverride(Cp:3.0));
    var corrected=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,evapMedium:"brine",condMedium:"water",mediumOverrides:overrides);
    // cp 3,0 ja ρ 961,6: 0,40067 kg/s · 3,0 · 10 K = 12,02 kW
    Near(corrected.payload["evap_air_capacity_kw"]!.Value,12.0200,.001);
});

Test("Tiiveys- ja tyhjiöintikoe: lähtöpiste ja kanavat",()=>{
    using var legacy=JsonDocument.Parse("{\"pressure\":10.2,\"temperature\":21,\"at\":\"2026-11-20T10:00:00.000Z\"}");
    var parsed=PressureTest.ParseBaseline(legacy.RootElement);
    Assert(parsed?.Low?.Pressure==10.2,"vanha lähtöpiste on matalapaine");
    Assert(parsed?.Low?.At=="2026-11-20T10:00:00.000Z");
    using var missing=JsonDocument.Parse("{\"id\":\"p\"}");
    var channels=PressureTest.ParseChannels(missing.RootElement);
    Assert(channels.Low && !channels.High,"puuttuva valinta on vain matalapaine");
    using var bothOff=JsonDocument.Parse("{\"test_pressure_channels\":{\"low\":false,\"high\":false}}");
    var fallback=PressureTest.ParseChannels(bothOff.RootElement);
    Assert(fallback.Low && !fallback.High,"molemmat kiinni palaa matalapaineeseen");
});
Test("Tiiveyskoe: hidas pudotus on tiivis",()=>{
    var start=DateTimeOffset.Parse("2026-11-20T10:00:00Z").ToUnixTimeMilliseconds();
    var end=start+3600_000;
    var result=PressureTest.Evaluate(PressureTest.Kind.Tightness,[
        new PressureTest.Sample(start,PLowBarG:10,TSuctionC:20),
        new PressureTest.Sample(end,PLowBarG:9.97,TSuctionC:20)
    ],Baseline(start,10,20),new PressureTest.Channels(true,false),end+60_000);
    Assert(result.Verdict==PressureTest.Verdict.Pass,result.Summary);
    Assert(result.Label=="Tiivis");
    Assert(result.DurationSeconds==3600);
    Assert(-(result.Channels[0].CorrectedChangeBar??0)<PressureTest.MaxDropBar);
    Assert(result.Summary.Contains(PressureTest.ToleranceLabel()));
    Assert(result.Notes.Any(n=>n.StartsWith("ΔT")));
    Assert(PressureTest.FormatChange(-0.03,"mbar")=="−30,0 mbar (lasku)");
});
Test("Tiiveyskoe: nopea pudotus korkeapaineessa on ei tiivis",()=>{
    var start=DateTimeOffset.Parse("2026-11-20T10:00:00Z").ToUnixTimeMilliseconds();
    var end=start+3600_000;
    using var json=JsonDocument.Parse("{\"low\":{\"pressure\":10,\"at\":\"2026-11-20T10:00:00.000Z\"},\"high\":{\"pressure\":20,\"at\":\"2026-11-20T10:00:00.000Z\"}}");
    var result=PressureTest.Evaluate(PressureTest.Kind.Tightness,[
        new PressureTest.Sample(start,PLowBarG:10,PHighBarG:20,TSuctionC:20),
        new PressureTest.Sample(end,PLowBarG:9.97,PHighBarG:18,TSuctionC:20)
    ],PressureTest.ParseBaseline(json.RootElement),new PressureTest.Channels(true,true),end);
    Assert(result.Verdict==PressureTest.Verdict.Fail,result.Summary);
    Assert(result.Label=="Ei tiivis");
    Assert(result.Channels.First(c=>c.Channel=="high").Verdict==PressureTest.Verdict.Fail);
    Assert(result.Channels.First(c=>c.Channel=="low").Verdict==PressureTest.Verdict.Pass);
});
Test("Tiiveyskoe: liian lyhyt mittaus on kesken",()=>{
    var start=DateTimeOffset.Parse("2026-11-20T10:00:00Z").ToUnixTimeMilliseconds();
    var end=start+(PressureTest.MinDurationSeconds-10)*1000L;
    using var json=JsonDocument.Parse("{\"pressure\":10,\"at\":\"2026-11-20T10:00:00.000Z\"}");
    var result=PressureTest.Evaluate(PressureTest.Kind.Tightness,[
        new PressureTest.Sample(start,PLowBarG:10,TLiquidC:21),
        new PressureTest.Sample(end,PLowBarG:10,TLiquidC:21)
    ],PressureTest.ParseBaseline(json.RootElement),new PressureTest.Channels(true,false),end);
    Assert(result.Verdict==PressureTest.Verdict.Incomplete);
    Assert(result.Label=="Ei vielä arvioitavissa");
});
Test("Tiiveyskoe: lämpötilan nousu korjataan",()=>{
    var start=DateTimeOffset.Parse("2026-11-20T10:00:00Z").ToUnixTimeMilliseconds();
    var end=start+3600_000;
    var startTemp=20.0;var endTemp=30.0;
    var endBarG=(10+PressureTest.AtmosphereBar)*((endTemp+273.15)/(startTemp+273.15))-PressureTest.AtmosphereBar;
    var result=PressureTest.Evaluate(PressureTest.Kind.Tightness,[
        new PressureTest.Sample(start,PLowBarG:10,TSuctionC:startTemp),
        new PressureTest.Sample(end,PLowBarG:endBarG,TSuctionC:endTemp)
    ],Baseline(start,10,startTemp),new PressureTest.Channels(true,false),end);
    Assert(result.Verdict==PressureTest.Verdict.Pass,result.Summary);
    Assert(result.Notes.Any(n=>n.Contains("ΔT")));
    Assert(result.Notes.Any(n=>n.Contains("raaka muutos") && n.Contains("lämpötilakorjattu muutos")));
});
Test("Tyhjiöinti: pidätys on pitää",()=>{
    var start=DateTimeOffset.Parse("2026-11-20T10:00:00Z").ToUnixTimeMilliseconds();
    var samples=Enumerable.Range(0,19).Select(step=>new PressureTest.Sample(start+step*10_000,VacuumMbar:step<3?20:0.8,TSuctionC:22)).ToList();
    using var json=JsonDocument.Parse("{\"at\":\"2026-11-20T10:00:00.000Z\",\"pressure\":20}");
    var result=PressureTest.Evaluate(PressureTest.Kind.Vacuum,samples,PressureTest.ParseBaseline(json.RootElement),new PressureTest.Channels(true,false),start+180_000);
    Assert(result.Verdict==PressureTest.Verdict.Pass,result.Summary);
    Assert(result.Label=="Pitää");
});
Test("Tyhjiöinti: nousu tavoitetason jälkeen on vuoto",()=>{
    var start=DateTimeOffset.Parse("2026-11-20T10:00:00Z").ToUnixTimeMilliseconds();
    var samples=Enumerable.Range(0,19).Select(step=>{
        var mbar=step<3?20.0:step<10?0.8:8.0;
        return new PressureTest.Sample(start+step*10_000,VacuumMbar:mbar);
    }).ToList();
    using var json=JsonDocument.Parse("{\"at\":\"2026-11-20T10:00:00.000Z\"}");
    var result=PressureTest.Evaluate(PressureTest.Kind.Vacuum,samples,PressureTest.ParseBaseline(json.RootElement),new PressureTest.Channels(true,false),start+180_000);
    Assert(result.Verdict==PressureTest.Verdict.Fail,result.Summary);
    Assert(result.Label=="Vuoto");
});
Test("Tyhjiöinti: korkea jäänöspaine on kosteus",()=>{
    var start=DateTimeOffset.Parse("2026-11-20T10:00:00Z").ToUnixTimeMilliseconds();
    var end=start+180_000;
    using var json=JsonDocument.Parse("{\"at\":\"2026-11-20T10:00:00.000Z\"}");
    var result=PressureTest.Evaluate(PressureTest.Kind.Vacuum,[
        new PressureTest.Sample(start,VacuumMbar:120),
        new PressureTest.Sample(end,VacuumMbar:80)
    ],PressureTest.ParseBaseline(json.RootElement),new PressureTest.Channels(true,false),end);
    Assert(result.Verdict==PressureTest.Verdict.Moisture);
    Assert(result.Label=="Kosteus");
});
Test("Tyhjiöinti ilman mittaria on kesken",()=>{
    var start=DateTimeOffset.Parse("2026-11-20T10:00:00Z").ToUnixTimeMilliseconds();
    using var json=JsonDocument.Parse("{\"at\":\"2026-11-20T10:00:00.000Z\"}");
    var result=PressureTest.Evaluate(PressureTest.Kind.Vacuum,[
        new PressureTest.Sample(start,PLowBarG:3,TSuctionC:21)
    ],PressureTest.ParseBaseline(json.RootElement),new PressureTest.Channels(true,false),start+1000);
    Assert(result.Verdict==PressureTest.Verdict.Incomplete);
    Assert(result.Summary.Contains("alipainemittari"));
});
Test("Tiiveyskoe ilman lähtöpistettä pyytää aloittamaan tallennuksen",()=>{
    var start=DateTimeOffset.Parse("2026-11-20T10:00:00Z").ToUnixTimeMilliseconds();
    var result=PressureTest.Evaluate(PressureTest.Kind.Tightness,[
        new PressureTest.Sample(start,PLowBarG:10)
    ],null,new PressureTest.Channels(true,false),start+1000);
    Assert(result.Verdict==PressureTest.Verdict.Incomplete);
    Assert(result.Summary.Contains("Aloita tallennus"));
});
Test("Tallennuksen ensimmäiset lukemat ovat lähtöpiste",()=>{
    var built=PressureTest.BuildBaseline(PressureTest.Kind.Tightness,new PressureTest.Channels(true,true),"2026-11-20T10:00:00.000Z",8.5,16,null,21);
    var parsed=PressureTest.ParseBaseline(JsonSerializer.SerializeToElement(built));
    Assert(parsed?.Low?.Pressure==8.5);
    Assert(parsed?.High?.Pressure==16);
    Assert(parsed?.At=="2026-11-20T10:00:00.000Z");
    Assert(PressureTest.IsComplete(parsed,PressureTest.Kind.Tightness,new PressureTest.Channels(true,true)));
    var first=PressureTest.ParseBaseline(JsonSerializer.SerializeToElement(PressureTest.BuildBaseline(PressureTest.Kind.Tightness,new PressureTest.Channels(true,true),"2026-11-20T10:00:00.000Z",8.5,null,null,21)));
    Assert(!PressureTest.IsComplete(first,PressureTest.Kind.Tightness,new PressureTest.Channels(true,true)));
    var merged=PressureTest.ParseBaseline(JsonSerializer.SerializeToElement(PressureTest.MergeFirstReadings(first,PressureTest.Kind.Tightness,new PressureTest.Channels(true,true),"2026-11-20T10:00:10.000Z",9.9,16,null,22)));
    Assert(merged?.Low?.Pressure==8.5,"myöhempi lukema ei korvaa jo otettua matalapainetta");
    Assert(merged?.High?.Pressure==16);
    Assert(merged?.At=="2026-11-20T10:00:00.000Z");
    var vacuum=PressureTest.ParseBaseline(JsonSerializer.SerializeToElement(PressureTest.BuildBaseline(PressureTest.Kind.Vacuum,new PressureTest.Channels(true,false),"2026-11-20T10:00:00.000Z",3,10,4.2,19)));
    Assert(vacuum?.Low?.Pressure==4.2);
    Assert(vacuum?.High==null);
    Assert(PressureTest.IsComplete(vacuum,PressureTest.Kind.Vacuum,new PressureTest.Channels(true,false)));
});
Test("Projektin tiiveyskentät luetaan, puuttuva sarake ei kaada",()=>{
    using var row=JsonDocument.Parse("{\"id\":\"p1\",\"name\":\"koe\",\"project_kind\":\"tightness\",\"test_pressure_channels\":{\"low\":false,\"high\":true},\"test_sensor_labels\":{\"t_suction_c\":\"Imevä putki\"},\"test_baseline\":{\"low\":{\"pressure\":8.5,\"at\":\"2026-11-20T10:00:00.000Z\"}}}");
    var project=ProjectConfiguration.Parse(row.RootElement);
    Assert(project.IsPressureTest);
    Assert(project.TestKind==PressureTest.Kind.Tightness);
    Assert(!project.TestChannels.Low && project.TestChannels.High);
    Assert(project.TestSensorLabels["t_suction_c"]=="Imevä putki");
    Assert(project.TestBaseline?.Low?.Pressure==8.5);
    using var missing=JsonDocument.Parse("{\"id\":\"p2\",\"equipment_type\":\"ground_source_hp\"}");
    var plain=ProjectConfiguration.Parse(missing.RootElement);
    Assert(!plain.IsPressureTest);
    Assert(plain.TestChannels.Low && !plain.TestChannels.High);
    Assert(plain.TestBaseline==null);
});
static PressureTest.Baseline Baseline(long start,double pressure,double temperature) {
    using var json=JsonDocument.Parse($"{{\"low\":{{\"pressure\":{pressure.ToString(System.Globalization.CultureInfo.InvariantCulture)},\"temperature\":{temperature.ToString(System.Globalization.CultureInfo.InvariantCulture)},\"at\":\"2026-11-20T10:00:00.000Z\"}},\"at\":\"2026-11-20T10:00:00.000Z\",\"temperature\":{temperature.ToString(System.Globalization.CultureInfo.InvariantCulture)}}}");
    return PressureTest.ParseBaseline(json.RootElement)!;
}

Test("Ruutunäkymä: oletus on aiempi kaavionäkymä, JSON ja asettelu ilman koordinaatteja",()=>{
    var def=TileLayouts.Default();
    Assert(def.Tiles.Count==1&&def.Tiles[0].Type==TileType.Schematic&&def.Tiles[0].Size==TileSize.Wide,"oletus = koko leveyden kaavio");
    var layout=TileLayouts.Add(TileLayouts.Add(def,TileType.Value,"p_low_barg"),TileType.Value,"cop");
    var round=TileLayouts.Decode(TileLayouts.Encode(layout));
    Assert(round.Tiles.Select(t=>t.Source).SequenceEqual(layout.Tiles.Select(t=>t.Source))&&round.Tiles[1].Type==TileType.Value,"JSON-kierros");
    Assert(TileLayouts.Decode("{rikki").Tiles.Count==1,"viallinen JSON -> oletus");
    var moved=TileLayouts.Move(layout,layout.Tiles[2].Id,-5);Assert(moved.Tiles[0].Source=="cop","siirto alkuun");
    var rows=TileLayouts.Rows(moved.Tiles,2);Assert(rows.Count==3&&rows[0].Count==1&&rows[1].Single().Type==TileType.Schematic,"leveä ruutu omalle rivilleen");
    Assert(TileLayouts.CycleSize(moved,moved.Tiles[0].Id).Tiles[0].Size==TileSize.Wide,"koko vaihtuu");
    Assert(TileLayouts.Remove(moved,moved.Tiles[0].Id).Tiles.Count==2,"poisto");
    var root=Path.Combine(Path.GetTempPath(),"r1-tiles-"+Guid.NewGuid().ToString("N"));Directory.CreateDirectory(root);
    try{TileLayouts.Save(root,"p1",moved);Assert(TileLayouts.Load(root,"p1").Tiles.Count==3,"tallennus projektikohtaisesti");Assert(TileLayouts.Load(root,"p2").Tiles.Count==1,"toinen projekti = oletus");TileLayouts.Save(root,"p1",null);Assert(TileLayouts.Load(root,"p1").Tiles.Count==1,"palauta oletus");}
    finally{Directory.Delete(root,true);}
});
Test("Päivityspaketin SHA-256: täsmäävä hyväksytään, väärä tai puuttuva hylätään",()=>{
    var path=Path.GetTempFileName();
    try {
        File.WriteAllText(path,"abc");
        const string abc="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
        Assert(UpdateChecksum.Sha256Hex(path)==abc,"summa");
        Assert(UpdateChecksum.Matches(path,abc),"täsmää");
        Assert(UpdateChecksum.Matches(path," "+abc.ToUpperInvariant()+" "),"kirjainkoko");
        Assert(!UpdateChecksum.Matches(path,abc.Replace('b','c')),"väärä summa");
        Assert(!UpdateChecksum.Matches(path,null)&&!UpdateChecksum.Matches(path,"")&&!UpdateChecksum.Matches(path,"abc"),"puuttuva summa");
        Assert(!UpdateChecksum.Matches(path+".none",abc),"puuttuva tiedosto");
    } finally {File.Delete(path);}
});
Test("Shelly relay and unrelated JSON cannot masquerade as a three-phase meter",()=>{
    foreach(var json in new[]{"{}", "{\"meters\":[{\"power\":0,\"is_valid\":false}],\"relays\":[{}]}", "{\"result\":{\"code\":404}}", "{\"emeters\":[]}"}) {
        bool rejected=false;try{ShellyData.Parse(json);}catch(FormatException){rejected=true;}Assert(rejected,json);
    }
});
Test("Valid zero Shelly readings remain connected but invalid phases do not",()=>{
    var phase="{\"power\":0,\"voltage\":230,\"current\":0,\"is_valid\":true}";
    var json="{\"emeters\":["+string.Join(",",Enumerable.Repeat(phase,3))+"]}";
    Assert(ShellyData.Parse(json).HasMeasurement);
    var invalid=ShellyData.Parse(json.Replace("true","false"));
    Assert(!invalid.HasMeasurement);Assert(invalid.Phases.All(p=>p.ApparentPowerVa==null));
});
Test("Single-phase project uses selected Shelly C channel without summing A/B or multiplying",()=>{
    var p=new PowerData(new Dictionary<string,double?>{{"p1",1},{"p2",2},{"p3",.42},{"u3",230},{"i3",2},{"pf3",.91},{"tp",3.42},{"i_total",15}});
    var r=engine.Build("PC-C",Array.Empty<Input>(),p,false,"R410A",new(),time,out _,electricalMeter:"shelly_pro_3em",electricalMeterChannel:3);
    Near(r.payload["electrical_power_w"],420);Near(r.payload["electrical_current_a"],2);Near(r.payload["electrical_voltage_v"],230);Near(r.payload["_status_electrical_channel"],3);
    Assert(r.payload.GetValueOrDefault("_status_electrical_phase_estimate")!=1);
    p.Values["p3"]=0;
    var idle=engine.Build("PC-C",Array.Empty<Input>(),p,false,"R410A",new(),time,out _,electricalMeter:"shelly_pro_3em",electricalMeterChannel:3);
    Near(idle.payload["electrical_power_w"],0);
    using var json=JsonDocument.Parse("{\"id\":\"p\",\"electrical_meter_channel\":3}");
    Assert(ProjectConfiguration.Parse(json.RootElement).ElectricalMeterChannel==3);
});
Test("Sähkömittarin oletuskanava on 1-vaiheisessa mittauksessa C/L3",()=>{
    // Shelly Pro 3EM on 3-vaihemittari, mutta 1-vaiheisessa mittauksessa
    // mitataan vain valitun vaiheen virta. Oletus on C/L3, kun kanavaa ei ole
    // valittu, ja 3-vaihemittauksessa kanava ei vaikuta.
    using var single=JsonDocument.Parse("{\"id\":\"p\",\"supply_phase\":\"single_phase\"}");
    Assert(ProjectConfiguration.Parse(single.RootElement).ElectricalMeterChannel==3,"1-vaihe ilman kanavaa");
    using var three=JsonDocument.Parse("{\"id\":\"p\",\"supply_phase\":\"three_phase\"}");
    Assert(ProjectConfiguration.Parse(three.RootElement).ElectricalMeterChannel==1,"3-vaihe ilman kanavaa");
    using var none=JsonDocument.Parse("{\"id\":\"p\"}");
    Assert(ProjectConfiguration.Parse(none.RootElement).ElectricalMeterChannel==1,"ilman syöttövaihetta");
    // Käyttäjän valinta säilytetään sellaisenaan.
    using var chosen=JsonDocument.Parse("{\"id\":\"p\",\"supply_phase\":\"single_phase\",\"electrical_meter_channel\":2}");
    Assert(ProjectConfiguration.Parse(chosen.RootElement).ElectricalMeterChannel==2,"valittu kanava");
    // Virheellinen arvo ei ole valinta, joten siihen käytetään oletusta.
    using var invalid=JsonDocument.Parse("{\"id\":\"p\",\"supply_phase\":\"single_phase\",\"electrical_meter_channel\":4}");
    Assert(ProjectConfiguration.Parse(invalid.RootElement).ElectricalMeterChannel==3,"virheellinen kanava");
});
Test("ILP:n tila tunnistetaan kylmäaineen lämpötiloista",()=>{
    // Jäähdytyksessä paksu putki on viileä imukaasu ja ulkoyksikön kenno lämmin
    // lauhdutin, joten kylmäaine jäähtyy vasta ulkoyksikön jälkeen.
    Assert(IlpOperatingMode.FromRefrigerant(5,40)==IlpOperatingMode.Cooling,"jäähdytys");
    // Lämmityksessä paksu putki on kuuma kuumakaasu ja ulkoyksikön kenno kylmä
    // höyrystin, joten kylmäaine jäähtyy ulkoyksikössä.
    Assert(IlpOperatingMode.FromRefrigerant(70,5)==IlpOperatingMode.Heating,"lämmitys");
    // Alle yhden asteen ero ei erota tiloja.
    Assert(IlpOperatingMode.FromRefrigerant(20,20.5)==null,"pieni ero ei erota tiloja");
    Assert(IlpOperatingMode.FromRefrigerant(null,40)==null,"ilman T1:tä ei tunnisteta");
    Assert(IlpOperatingMode.FromRefrigerant(70,null)==null,"ilman T3:a ei tunnisteta");
    // Tila ratkaistaan kylmäaineen lämpötiloista, kun ilma-anturia ei ole.
    Assert(IlpOperatingMode.Resolve(new IlpOperatingMode.StateInput(ThickPipeC:70,OutdoorCoilC:5))==IlpOperatingMode.Heating,"ratkaisu lämmitykseksi");
    Assert(IlpOperatingMode.Resolve(new IlpOperatingMode.StateInput(ThickPipeC:5,OutdoorCoilC:40))==IlpOperatingMode.Cooling,"ratkaisu jäähdytykseksi");
});
Test("ILP:n käsin valittu tila voittaa automaattisen tunnistuksen",()=>{
    using var json=JsonDocument.Parse("{\"id\":\"p\",\"equipment_type\":\"air_to_air_hp\",\"operating_mode\":\"heating\"}");
    var project=ProjectConfiguration.Parse(json.RootElement);
    Assert(project.ManualOperatingMode==IlpOperatingMode.Heating,"käsin valittu lämmitys");
    Assert(!project.AutoOperatingMode,"lämmitys ei ole automaattinen");
    // Käsin valittu tila ohjaa laskennan, vaikka kylmäaineen lämpötilat
    // osoittaisivat toista.
    Assert(IlpOperatingMode.Resolve(new IlpOperatingMode.StateInput(ProjectOperatingMode:"heating",ThickPipeC:5,OutdoorCoilC:40))==IlpOperatingMode.Heating,"käsin tila voittaa");
    Assert(IlpOperatingMode.Resolve(new IlpOperatingMode.StateInput(ProjectOperatingMode:"cooling",ThickPipeC:70,OutdoorCoilC:5))==IlpOperatingMode.Cooling,"käsin jäähdytys voittaa");
    // Automaattisessa tilassa tila ratkaistaan lukemista.
    using var auto=JsonDocument.Parse("{\"id\":\"p\",\"equipment_type\":\"air_to_air_hp\",\"operating_mode\":\"auto\"}");
    var autoProject=ProjectConfiguration.Parse(auto.RootElement);
    Assert(autoProject.ManualOperatingMode==null,"automaattisessa tilassa ei ole käsin valittua tilaa");
    Assert(autoProject.AutoOperatingMode,"tila tunnistetaan automaattisesti");
    Assert(IlpOperatingMode.Resolve(new IlpOperatingMode.StateInput(ProjectOperatingMode:"auto",ThickPipeC:70,OutdoorCoilC:5))==IlpOperatingMode.Heating,"automaattinen tunnistus");
    Assert(IlpOperatingMode.Resolve(new IlpOperatingMode.StateInput(ProjectOperatingMode:"auto",ThickPipeC:5,OutdoorCoilC:40))==IlpOperatingMode.Cooling,"automaattinen tunnistus");
    Assert(IlpOperatingMode.ShowPressureGauge("p_low_barg")&&IlpOperatingMode.ShowPressureGauge("p_high_barg"),"molemmat mittarit näkyvät");
    Assert(!IlpOperatingMode.ShowPressureGauge("t_suction_c"),"lämpötila ei ole painemittari");
});
Test("ILP:n sulatus on etusija toimintatilalle",()=>{
    Assert(IlpOperatingMode.Resolve(new IlpOperatingMode.StateInput(Defrost:true,ProjectOperatingMode:"cooling"))==IlpOperatingMode.Defrost,"sulatus ennen käsin valittua tilaa");
    Assert(IlpOperatingMode.Resolve(new IlpOperatingMode.StateInput(Defrost:true,ThickPipeC:5,OutdoorCoilC:40))==IlpOperatingMode.Defrost,"sulatus ennen kylmäaineen lämpötiloja");
});
Test("ILP:n sulatus tunnistetaan sisäilman lämpötilaeron romahtamisesta",()=>{
    // Lämmityksen puhallusilma lämpeni ennen vähintään 3 K ja nyt ei lämpene
    // enää lainkaan: silloin ulkoyksikön kenno jäätää ja laite sulattaa.
    Assert(IlpOperatingMode.SupplyCollapsed(3.5,0),"lämpötilaero romahti");
    Assert(IlpOperatingMode.SupplyCollapsed(5,-0.5),"ei enää lämpenä lainkaan");
    // Pieni ero ei ole romahtanut.
    Assert(!IlpOperatingMode.SupplyCollapsed(2.9,0),"ero ei ollut tarpeeksi suuri");
    Assert(!IlpOperatingMode.SupplyCollapsed(4,1.5),"lämpötilaero yhä kasvaa");
    Assert(!IlpOperatingMode.SupplyCollapsed(4,0.5),"lämpötilaero kasvaa vielä");
    // Ilman edellistä lukua ei voi päätellä sulatusta.
    Assert(!IlpOperatingMode.SupplyCollapsed(null,0),"ei edellistä lukua");
    Assert(!IlpOperatingMode.SupplyCollapsed(4,null),"ei nykyistä lukua");
});
Test("ILP:n sisäkennon lämpötila johdetaan puhallusilmasta",()=>{
    // Jäähdytyksessä kenno on puhallusilmaa kylmämpi ja lämmityksessä
    // lämpimämpi: käyttäjän antama ero on 1,5 K.
    Near(IlpOperatingMode.IndoorCoilTemperature(IlpOperatingMode.Cooling,20),18.5);
    Near(IlpOperatingMode.IndoorCoilTemperature(IlpOperatingMode.Heating,20),21.5);
    Near(IlpOperatingMode.CoilSurfaceDeltaK,1.5);
    // Epäselvässä tilassa arvoa ei näytetä.
    Assert(IlpOperatingMode.IndoorCoilTemperature(null,20)==null,"tilaa ei ole tunnistettu");
    Assert(IlpOperatingMode.IndoorCoilTemperature(IlpOperatingMode.Auto,20)==null,"automaattinen tila ei vielä selvä");
    // Ilman puhallusilmaa kennosta ei voi johtaa mitään.
    Assert(IlpOperatingMode.IndoorCoilTemperature(IlpOperatingMode.Cooling,null)==null,"ei puhallusilmaa");
});
Test("ILP:n mittauspisteissä ei ole sisäkennon antureita",()=>{
    // T7 ja T8 olivat sisäkennon alku- ja loppupää. Niitä ei voi mitata
    // luotettavasti, joten ne eivät ole ILP:n mittauspisteitä. Muille
    // laitetyypeille ne ovat ennellaan, joten roolit ja avaimet säilyvät.
    Assert(Roles.All.Any(r=>r.Id=="IlpIndoorCoilStartTemperature"),"T7 on rooli");
    Assert(Roles.All.Any(r=>r.Id=="IlpIndoorCoilEndTemperature"),"T8 on rooli");
    Assert(Measurement.Fields.Values.Contains("ilp_t7_indoor_coil_start_c"),"T7 on mittausavain");
    Assert(Measurement.Fields.Values.Contains("ilp_t8_indoor_coil_end_c"),"T8 on mittausavain");
    Assert(Measurement.RoleForField("ilp_t7_indoor_coil_start_c")=="IlpIndoorCoilStartTemperature","T7 on rooli");
    Assert(Measurement.RoleForField("ilp_t8_indoor_coil_end_c")=="IlpIndoorCoilEndTemperature","T8 on rooli");
    Assert(!MeasurementProfiles.SplitCooling.Points.Contains("ilp_t7_indoor_coil_start_c"),"jäähdytysprofiilissa ei ole T7:tä");
    Assert(!MeasurementProfiles.SplitHeating.Points.Contains("ilp_t8_indoor_coil_end_c"),"lämmitysprofiilissa ei ole T8:a");
    // ILP:n kokoonpanossa T7 ja T8 eivät ole käytössä, muilla laitteilla ne ovat.
    using(var ilpJson=JsonDocument.Parse("{\"id\":\"p\",\"equipment_type\":\"air_to_air_hp\"}")) {
        var ilpConfig=ProjectConfiguration.Parse(ilpJson.RootElement);
        Assert(!ilpConfig.IsRelevantRole("IlpIndoorCoilStartTemperature"),"T7 ei ole ILP:n rooli");
        Assert(!ilpConfig.IsRelevantRole("IlpIndoorCoilEndTemperature"),"T8 ei ole ILP:n rooli");
    }
    using(var otherJson=JsonDocument.Parse("{\"id\":\"p\",\"equipment_type\":\"air_to_water_hp\",\"evap_side_type\":\"water\",\"cond_side_type\":\"water\"}")) {
        var other=ProjectConfiguration.Parse(otherJson.RootElement);
        Assert(other.IsRelevantRole("IlpIndoorCoilStartTemperature"),"T7 on muilla laitteilla käytössä");
        Assert(other.IsRelevantRole("IlpIndoorCoilEndTemperature"),"T8 on muilla laitteilla käytössä");
    }
    // Keskusyksikön lämpötilakanavat eivät enää täydennä sisäkennolle rooleja,
    // vaan ne ovat T1–T4 ja sisäyksikön ilma T5 ja T6.
    var ilp=EspPressureRelay.TemperatureInputs(_=>false,"air","air",8.25,78.1,6.5,38.2,7.1,4.2,30.0,0,true);
    Assert(!ilp.Any(i=>i.Role is "IlpIndoorCoilStartTemperature" or "IlpIndoorCoilEndTemperature"),"ei sisäkennon kanavia");
    Assert(ilp.Any(i=>i.Role=="SuctionTemperature")&&ilp.Any(i=>i.Role=="ExpansionOutTemperature"),"putken anturit");
    Assert(ilp.Any(i=>i.Role=="EvapAirInTemperature")&&ilp.Any(i=>i.Role=="EvapAirOutTemperature"),"sisäyksikön ilma");
    Assert(ilp.All(i=>i.Role!="CondAirInTemperature"&&i.Role!="CondAirOutTemperature"),"ulkoyksikön ilmaa ei ole");
});
Test("ILP:n sisäyksikkö on puoli, jossa on tulo- ja lähtölämpötila",()=>{
    Assert(IlpOperatingMode.IndoorSide(true,false)=="evap","höyrystimen puoli");
    Assert(IlpOperatingMode.IndoorSide(false,true)=="cond","lauhduttimen puoli");
    Assert(IlpOperatingMode.IndoorSide(true,true)==null,"molemmilla puolilla on ilmaa");
    Assert(IlpOperatingMode.IndoorSide(IlpOperatingMode.Heating)=="cond","lämmityksessä sisäyksikkö on lauhdutin");
    Assert(IlpOperatingMode.IndoorSide(IlpOperatingMode.Cooling)=="evap","jäähdytyksessä sisäyksikkö on höyrystin");
});
Test("Piirikaavion kosteus näkyy per puoli",()=>{
    // Muu ilmapuoli: näytetään vain ne pisteet, joista on arvo.
    Assert(IlpOperatingMode.AirHumidityVisible("evap",null,50,90)==(true,true),"tulo ja lähtö");
    Assert(IlpOperatingMode.AirHumidityVisible("evap",null,50,null)==(true,false),"vain tulo");
    Assert(IlpOperatingMode.AirHumidityVisible("cond",null,null,null)==(false,false),"arvottomasta ei tule riviä");
    // ILP jäähdytyksessä: kosteus kuuluu sisäyksikön ilmaan.
    Assert(IlpOperatingMode.AirHumidityVisible("evap",IlpOperatingMode.Cooling,50,90)==(true,true),"sisäyksikön ilma");
    Assert(IlpOperatingMode.AirHumidityVisible("cond",IlpOperatingMode.Cooling,50,90)==(false,false),"ulkoyksikön ilma");
    // ILP lämmityksessä sisäyksikkö lämpiää kennosta, joten siinä ei ole RH:ta.
    Assert(IlpOperatingMode.AirHumidityVisible("cond",IlpOperatingMode.Heating,50,90)==(false,false),"lämmityksessä ei ole RH:ta");
    // Mittausavaimet ovat samat kuin webissä.
    Assert(SideEntry.HumidityKey("evap",true)=="evap_air_humidity_in_pct","tulon avain");
    Assert(SideEntry.HumidityKey("evap",false)=="evap_air_humidity_out_pct","lähdön avain");
    Assert(SideEntry.HumidityKey("cond",true)=="cond_air_humidity_in_pct","lauhduttimen tulon avain");
    Assert(SideEntry.HumidityKey("cond",false)=="cond_air_humidity_out_pct","lauhduttimen lähdön avain");
});
Test("Ilmamäärän käsinsyöttö avaa saman mittausavaimen kuin webissä",()=>{
    Assert(SideEntry.FlowKey("evap",true)=="evap_airflow_m3h","höyrystimen ilmamäärä");
    Assert(SideEntry.FlowKey("cond",true)=="cond_airflow_m3h","lauhduttimen ilmamäärä");
    Assert(SideEntry.FlowKey("evap",false)=="evap_flow","höyrystimen virtaama");
    Assert(SideEntry.FlowKey("cond",false)=="cond_flow","lauhduttimen virtaama");
    // Käsinsyöttö avautuu saman roolin kautta kuin mittausavain.
    Assert(SideEntry.Role(SideEntry.FlowKey("evap",true))=="AirVolumeFlow","ilmamäärän rooli");
    Assert(SideEntry.Role(SideEntry.FlowKey("cond",true))=="CondAirVolumeFlow","lauhduttimen ilmamäärän rooli");
    Assert(SideEntry.Role(SideEntry.FlowKey("evap",false))=="WaterFlow","virtaaman rooli");
    Assert(SideEntry.Role(SideEntry.FlowKey("cond",false))=="CondWaterFlow","lauhduttimen virtaaman rooli");
    // Rooli on käsinsyötettävissä, joten napsautus avaa syötön.
    Assert(Roles.All.Any(r=>r.Id==SideEntry.Role(SideEntry.FlowKey("evap",true))),"ilmamäärä on käsinsyötettävissä");
});
Test("ILP:n automaattisessa tilassa profiili ja vaatimukset seuraavat todellista tilaa",()=>{
    using var json=JsonDocument.Parse("{\"id\":\"p\",\"equipment_type\":\"air_to_air_hp\",\"operating_mode\":\"auto\",\"measurement_profile\":\"split_heating\"}");
    var project=ProjectConfiguration.Parse(json.RootElement);
    // Automaattisessa tilassa profiili pysyy käyttäjän valitsemana.
    Assert(project.MeasurementProfile.Id=="split_heating","profiili pysyy valittuna");
    // Vaatimukset lasketaan sen hetken tilan mukaan.
    Assert(project.RequiredMeasurementsFor(false).Any(x=>x.Key=="p_low_barg"),"jäähdytyksen imupaine");
    Assert(project.RequiredMeasurementsFor(true).Any(x=>x.Key=="p_high_barg"),"lämmityksen korkeapaine");
    Assert(project.RequiredMeasurementsFor(true).Any(x=>x.Key=="cond_airflow_m3h"),"lämmityksen ilmamäärä");
    // Käsin valittu tila määrää profiilin.
    using var cooling=JsonDocument.Parse("{\"id\":\"p\",\"equipment_type\":\"air_to_air_hp\",\"operating_mode\":\"cooling\",\"measurement_profile\":\"split_heating\"}");
    Assert(ProjectConfiguration.Parse(cooling.RootElement).MeasurementProfile.Id=="split_cooling","käsin tila määrää profiilin");
});
Test("Ulkoilma arvioidaan kennon imupuolen lukemasta, ei haihtumislämpönä",()=>{
    // Kenno on 0–2 K kylmempi kuin ulkoilma: arvio on kenno + 1 K.
    Near(OutdoorAirEstimate.FromCoil(4),5);
    Near(OutdoorAirEstimate.CoilOffsetK,1);
    Near(OutdoorAirEstimate.AgreeMaxK,3);
    // Ulkoilma puuttuu: käytetään kennon arviota.
    var missing=OutdoorAirEstimate.Resolve(null,false,4,false);
    Assert(missing!=null&&missing.Estimated,"puuttuva ulkoilma on arvio");
    Near(missing!.Value,5);
    // Mitattu ulkoilma täsmää kennon kanssa: mittaus voittaa.
    var match=OutdoorAirEstimate.Resolve(5.2,true,4,false);
    Assert(match!=null&&match.Measured&&!match.Estimated,"täsmäävä mittaus voittaa");
    Near(match!.Value,5.2);
    // Käsinarvo täsmää: käsinarvo voittaa, ei merkitä arvioksi.
    var hand=OutdoorAirEstimate.Resolve(4.5,false,4,false);
    Assert(hand!=null&&hand.Manual&&!hand.Estimated,"täsmäävä käsinarvo säilyy");
    Near(hand!.Value,4.5);
    // Pieni bulb poikkeaa kennosta selvästi: käytetään kennon arviota.
    var disagree=OutdoorAirEstimate.Resolve(12,true,4,false);
    Assert(disagree!=null&&disagree.Estimated,"poikkeava bulb väistyy");
    Near(disagree!.Value,5);
    // Sulatuksessa kennon lukemaa ei käytetä, koska kenno voi olla eri kuin ulkoilma.
    var defrost=OutdoorAirEstimate.Resolve(null,false,4,true);
    Assert(defrost==null,"sulatuksessa ei arviota ilman ulkoilmaa");
    var defrostKeep=OutdoorAirEstimate.Resolve(6,true,4,true);
    Assert(defrostKeep!=null&&defrostKeep.Measured&&!defrostKeep.Estimated,"sulatuksessa mittaus säilyy");
    Near(defrostKeep!.Value,6);
    // Ilman kennoa jäljelle jää vain ulkoilma.
    var onlyAir=OutdoorAirEstimate.Resolve(-2,false,null,false);
    Assert(onlyAir!=null&&onlyAir.Manual,"vain käsinarvo");
    Near(onlyAir!.Value,-2);
});
Test("ILP:n alijäähtymisen arvio käyttää ulkoilmaa, ei sisäilmaa",()=>{
    var rules=new AssessmentEngine();
    // ILP: cond_air_in_c voi olla sisäilma, joten sitä ei käytetä ulkoilmana.
    var indoor=new Reading("t","t",new(){["t_liquid_c"]=8.0,["cond_air_in_c"]=22.0,["ilp_outdoor_ambient_c"]=3.0},new(){["subcooling_c"]=18.0,["superheat_c"]=6.0});
    var ilp=rules.Evaluate(indoor,"R32","txv",new(),Array.Empty<string>(),condSide:"air",equipmentType:"air_to_air_hp");
    var note=ilp.Single(a=>a.Title.StartsWith("Alijäähdytys"));
    Assert(note.Level==AssessmentLevel.Reference,"ILP:n ulkoilma 0–10 K nesteen alapuolella");
    var noOutdoor=new Reading("t","t",new(){["t_liquid_c"]=8.0,["cond_air_in_c"]=22.0},new(){["subcooling_c"]=18.0,["superheat_c"]=6.0});
    var missing=rules.Evaluate(noOutdoor,"R32","txv",new(),Array.Empty<string>(),condSide:"air",equipmentType:"air_to_air_hp").Single(a=>a.Title.StartsWith("Alijäähdytys"));
    Assert(missing.Level==AssessmentLevel.Note,"ilman ILP-ulkoilmaa ei käytetä sisäilmaa");
});
Test("ILP-lämmityksen ilmamäärän ARVIO täsmää webin laskentaan",()=>{
    var r=IlpAirflowEstimate.Calculate(new(true,"R410A",2000,true,false,null,22,75,35,-2,20,38));
    Assert(r.Ok!=null,r.Reason);Near(r.Ok!.Value,820.8,1.5);Near(r.Ok.Low,757.6,1.5);Near(r.Ok.High,947.0,1.5);Near(r.Ok.HeatKw,5.023,0.01);
    Assert(r.Ok.SuctionPressureEstimated,"imupaine on arvio T3:sta");
});
Test("ILP-jäähdytyksen ilmamäärän ARVIO täsmää webin laskentaan (kosteus 50 % ARVIO)",()=>{
    var r=IlpAirflowEstimate.Calculate(new(false,"R410A",1500,true,false,5.5,null,12,30,38,27,13));
    Assert(r.Ok!=null,r.Reason);Near(r.Ok!.Value,381.0,1.0);Assert(r.Ok.HighPressureEstimated&&r.Ok.HumidityEstimated,"korkeapaine ja kosteus ARVIO");
    var measured=IlpAirflowEstimate.Calculate(new(false,"R32",1500,true,false,5.5,null,12,30,38,27,13,60,90));
    Assert(measured.Ok!=null&&!measured.Ok.HumidityEstimated,"mitattu kosteus");Near(measured.Ok!.Value,696.6,1.5);
});
Test("ILP-ilmamäärää ei lasketa ilman perustetta eikä oletusta käytetä",()=>{
    string? Why(IlpAirflowEstimate.Input i)=>IlpAirflowEstimate.Calculate(i).Reason;
    var ok=new IlpAirflowEstimate.Input(true,"R410A",2000,true,false,null,22,75,35,-2,20,38);
    Assert(Why(ok with {Running=false})=="kone ei käy");
    Assert(Why(ok with {Defrost=true})=="sulatus");
    Assert(Why(ok with {ElectricalW=null})=="sähköteho puuttuu");
    Assert(Why(ok with {AirOutC=22})=="ilman ΔT alle 3 K");
    Assert(Why(ok with {HighBarg=null})=="korkeapaine puuttuu");
    Assert(Why(ok with {OutdoorCoilC=null})=="ulkoyksikön kennon T (T3) puuttuu");
    Assert(Why(ok with {AirInC=null})=="ilman lämpötila puuttuu");
    Assert(Why(ok with {Refrigerant="R1234yf"})=="kylmäaineen taulukko puuttuu");
});
Test("Mitattu imupaine voittaa arvion",()=>{
    var est=IlpAirflowEstimate.Calculate(new(true,"R410A",2000,true,false,null,22,75,35,-2,20,38)).Ok!;
    var meas=IlpAirflowEstimate.Calculate(new(true,"R410A",2000,true,false,6.0,22,75,35,-2,20,38)).Ok!;
    Assert(!meas.SuctionPressureEstimated&&Math.Abs(meas.Value-est.Value)>1,"mitattu paine muuttaa tulosta");
});
Test("ILP-ilmamäärän arvio tasoitetaan 3 min mediaanilla",()=>{
    var sm=new IlpAirflowEstimate.Smoother();var t0=DateTimeOffset.UtcNow;
    IlpAirflowEstimate.Result R(double v)=>new(true,v,v*.9,v*1.1,v/150,v/160,v/140,0.02,false,false,false);
    sm.Add(t0,R(800));sm.Add(t0.AddSeconds(10),R(1000));var s=sm.Add(t0.AddSeconds(20),R(900));
    Near(s!.Value,900);Near(s.Low,720);Near(s.High,1100);
    Assert(sm.Add(t0.AddSeconds(30),null)==null,"ei arviota, kun kone ei käy");
    Assert(sm.Add(t0.AddMinutes(10),R(500))!.Value==500,"vanhat näytteet poistuvat");
});
Test("Arvioitu ilmamäärä tuottaa tehon ja COP:n samalla laskennalla kuin mitattu",()=>{
    var r=IlpAirflowEstimate.Calculate(new(true,"R410A",2000,true,false,null,22,75,35,-2,20,38)).Ok!;
    var inputs=new[]{new Input(new Channel("c","T115i","Temperature","1",Kind.Temperature,20,"°C"),"CondAirInTemperature",true),new Input(new Channel("c2","T115i","Temperature","2",Kind.Temperature,38,"°C"),"CondAirOutTemperature",true),new Input(new Channel("ARVIO-ILMAMAARA","Arvio","CondAirVolumeFlow","1",Kind.VolumeFlow,r.Value,"m³/h"),"CondAirVolumeFlow",true),new Input(new Channel("p","PZEM","Power","1",Kind.Power,2000,"W"),"ElectricalPower",true)};
    var reading=engine.Build("PC-T",inputs,null,false,"R410A",new(),time,out _,highPressureMeasured:false,heatingMode:true);
    var kw=reading.payload.GetValueOrDefault("cond_air_capacity_kw");
    Assert(kw!=null,"teho lasketaan arvioidusta virtaamasta");Near(Math.Abs(kw!.Value),r.HeatKw,0.1);
    Assert(reading.calculated.GetValueOrDefault("cop") is >2 and <4,"COP lasketaan arvioidusta virtaamasta");
});
Console.WriteLine($"RESULT {passed} passed, {failed} failed");return failed==0 ? 0 : 1;
public sealed class StubHandler(Func<HttpRequestMessage,Task<HttpResponseMessage>> send) : HttpMessageHandler {
    protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request,CancellationToken cancellationToken)=>send(request);
}
