using System.Collections.ObjectModel;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using System.Windows;
using System.Windows.Threading;
using R1.Core;

namespace R1.PC;
public sealed record IlpSensorReadout(string Id,string Location,string Value,string State);
public sealed class Station : Notify, IDisposable {
    public Storage Store {get;}=new(Environment.GetEnvironmentVariable("R1_UI_PREVIEW_ROOT"));
    public Settings Settings {get;private set;}
    private readonly IntervalInput intervalInput; private readonly SemaphoreSlim sessionGate=new(1,1); private bool refreshingSession; private DateTimeOffset? lastSessionCheck; private string sessionError=""; private readonly string pairedKeyAtStartup;
    public event Action<Reading>? SampleCaptured;
    private Secrets secrets; private readonly IProbeRoleStore roleStore; private readonly SlotStore slotStore;
    private readonly IOpenMeasurementProvider measurementProvider; private readonly IMeasurementSelectionStore measurementSelection;
    public ObservableCollection<OpenMeasurement> OpenMeasurements {get;}=new(); private OpenMeasurement? chosenMeasurement;
    public OpenMeasurement? ChosenMeasurement {get=>chosenMeasurement;set{
        // Projektin vaihto on estetty tallennuksen aikana, jotta lukemat eivät
        // siirry toiseen projektiin kesken tallennusjaksoa.
        if(recordingActive){Message="Lopeta tallennus ennen projektin vaihtamista.";Refresh();return;}
        if(!Set(ref chosenMeasurement,value))return;
        if(value!=null){SelectedProjectConfiguration=null;ClearPressureTestDrafts();measurementSelection.ProjectId=value.Id;ApplyStoredManuals();_ = LoadProjectConfiguration(value.Id);_ = RefreshRecordingState();}
        else{SelectedProjectConfiguration=null;ClearPressureTestDrafts();ApplyStoredManuals();RecordingActive=false;recordingSessionId=null;cloudSessionOpen=false;Refresh();}
    }}
    /// <summary>
    /// Voiiko mittausprojektiin vaihtaa.
    ///
    /// Vaihto on mahdollista vain, kun tallennus ei ole käynnissä.
    /// </summary>
    public bool CanChangeProject=>!recordingActive;
    public string OpenMeasurementStatus {get;private set;}="Ladataan tallennetun käyttäjän avoimet mittaukset…";
    /// <summary>
    /// Projektivalitsimen ohje.
    ///
    /// Projektin vaihto on mahdollista vain, kun tallennus ei ole käynnissä.
    /// </summary>
    public string ProjectSelectionHint=>OpenMeasurementStatus+(recordingActive?" · Tallennus on käynnissä: lopeta tallennus ennen projektin vaihtamista.":"");
    public ProjectConfiguration? SelectedProjectConfiguration {get;private set;}
    public bool HasProject=>ChosenMeasurement!=null;
    public bool IsPressureTestProject=>SelectedProjectConfiguration?.IsPressureTest==true;
    public bool ShowCircuitMeasurement=>!IsPressureTestProject;
    public bool ShowPressureTestMeasurement=>IsPressureTestProject;
    public bool ShowTightnessChannels=>SelectedProjectConfiguration?.TestKind==PressureTest.Kind.Tightness;
    public bool ShowVacuumMetrics=>SelectedProjectConfiguration?.TestKind==PressureTest.Kind.Vacuum;
    public bool ShowTightnessLow=>ShowTightnessChannels && TestChannelLow;
    public bool ShowTightnessHigh=>ShowTightnessChannels && TestChannelHigh;
    public string PressureTestTitle=>SelectedProjectConfiguration?.TestKind==PressureTest.Kind.Vacuum?"Tyhjiöinti":"Tiiveyskoe";
    public string PressureTestHint=>ShowVacuumMetrics
        ?"Arvio käyttää vain Teston alipainemittaria. ESP-paineantureita ei käytetä, koska ne mittaavat ylipainetta."
        :"Valitse matala- ja/tai korkeapaine. Jokaisella kanavalla on oma lähtöpiste ja poikkeama.";
    public string PressureTestDurationText=>"Kesto "+FormatDuration(CurrentPressureTest?.DurationSeconds);
    public string PressureTestBaselineHint=>EffectiveTestBaseline==null
        ?"Lähtöpiste on ensimmäinen lukema tallennuksen alkaessa. Arvio alkaa siitä hetkestä."
        :"Lähtöpiste on tallennuksen alku.";
    public string PressureTestVerdictLabel=>CurrentPressureTest?.Label??"Ei vielä arvioitavissa";
    public string PressureTestVerdictSummary=>CurrentPressureTest?.Summary??"";
    public string PressureTestVerdictNotes=>CurrentPressureTest==null?"":string.Join("\n",CurrentPressureTest.Notes);
    public string VacuumCurrentText=>FormatPressure(Current?.payload.GetValueOrDefault("vacuum_mbar"),"mbar");
    public string VacuumStartText=>FormatPressure(EffectiveTestBaseline?.Low?.Pressure,"mbar");
    public string VacuumDeviationText=>FormatDeviation(Current?.payload.GetValueOrDefault("vacuum_mbar"),EffectiveTestBaseline?.Low?.Pressure,"mbar");
    public string LowCurrentText=>FormatPressure(Current?.payload.GetValueOrDefault("p_low_barg"),"bar(g)",3);
    public string LowStartText=>FormatPressure(ChannelStart("low"),"bar(g)",3);
    public string LowRawChangeText=>FormatChannelChange("low", raw:true);
    public string LowCorrectedChangeText=>FormatChannelChange("low", raw:false);
    public string LowRateText=>FormatChannelRate("low");
    public string HighCurrentText=>FormatPressure(Current?.payload.GetValueOrDefault("p_high_barg"),"bar(g)",3);
    public string HighStartText=>FormatPressure(ChannelStart("high"),"bar(g)",3);
    public string HighRawChangeText=>FormatChannelChange("high", raw:true);
    public string HighCorrectedChangeText=>FormatChannelChange("high", raw:false);
    public string HighRateText=>FormatChannelRate("high");
    public string PressureTestDeltaTempText=>PressureTest.FormatDeltaTemp(CurrentPressureTest?.Channels.FirstOrDefault(c=>c.DeltaTempK!=null)?.DeltaTempK);
    public string PressureTestToleranceText=>PressureTest.ToleranceLabel();
    public string TempSuctionLabel=>PressureTest.LabelFor("t_suction_c",SelectedProjectConfiguration?.TestSensorLabels);
    public string TempDischargeLabel=>PressureTest.LabelFor("t_discharge_c",SelectedProjectConfiguration?.TestSensorLabels);
    public string TempExpansionLabel=>PressureTest.LabelFor("t_expansion_out_c",SelectedProjectConfiguration?.TestSensorLabels);
    public string TempLiquidLabel=>PressureTest.LabelFor("t_liquid_c",SelectedProjectConfiguration?.TestSensorLabels);
    public string TempSuctionText=>FormatPressure(Current?.payload.GetValueOrDefault("t_suction_c"),"°C",1);
    public string TempDischargeText=>FormatPressure(Current?.payload.GetValueOrDefault("t_discharge_c"),"°C",1);
    public string TempExpansionText=>FormatPressure(Current?.payload.GetValueOrDefault("t_expansion_out_c"),"°C",1);
    public string TempLiquidText=>FormatPressure(Current?.payload.GetValueOrDefault("t_liquid_c"),"°C",1);
    private readonly List<(long Time,Dictionary<string,double?> Values)> liveTrend=new();
    private string? liveTrendProject;
    private long lastLiveTrend;
    public IReadOnlyList<PressureTestTrendSeries> LivePressureTrend=>TrendSeries(("p_low_bar","Imupaine","bar"),("p_high_bar","Korkeapaine","bar"));
    public IReadOnlyList<PressureTestTrendSeries> LiveTemperatureTrend=>TrendSeries(("t_suction_c","Imu","°C"),("t_discharge_c","Kuuma kaasu","°C"),("t_liquid_c","Nestelinja","°C"));
    public IReadOnlyList<PressureTestTrendSeries> LivePowerTrend=>TrendSeries(("electrical_power_w","Sähköteho","W"));
    private IReadOnlyList<PressureTestTrendSeries> TrendSeries(params (string Key,string Label,string Unit)[] fields)=>fields.Select(f=>new PressureTestTrendSeries(f.Key,f.Label,f.Unit,liveTrend.Where(p=>p.Values.GetValueOrDefault(f.Key) is {} v&&double.IsFinite(v)).Select(p=>new PressureTestTrendPoint(p.Time,p.Values[f.Key]!.Value)).ToArray())).ToArray();
    private void ObserveLiveTrend(DateTimeOffset now) {
        var project=ChosenMeasurement?.Id;
        if(liveTrendProject!=project){liveTrend.Clear();lastLiveTrend=0;liveTrendProject=project;}
        var time=now.ToUnixTimeMilliseconds();
        if(time-lastLiveTrend<1000||DisplayReading==null)return;
        lastLiveTrend=time;liveTrend.Add((time,new Dictionary<string,double?>(DisplayReading.payload)));
        liveTrend.RemoveAll(p=>p.Time<time-30*60*1000);
        Changed(nameof(LivePressureTrend));Changed(nameof(LiveTemperatureTrend));Changed(nameof(LivePowerTrend));
    }
    public IReadOnlyList<PressureTestTrendSeries> PressureTestTrend=>pressureTestTrend.ToArray();
    private PressureTest.Channels EffectiveTestChannels=>channelDraft ?? SelectedProjectConfiguration?.TestChannels ?? new(true,false);
    private PressureTest.Baseline? EffectiveTestBaseline=>baselineDraft ?? SelectedProjectConfiguration?.TestBaseline;
    private PressureTest.Result? CurrentPressureTest {
        get {
            var kind=SelectedProjectConfiguration?.TestKind;
            if(kind==null)return null;
            return PressureTest.Evaluate(kind.Value,pressureTestSamples,EffectiveTestBaseline,EffectiveTestChannels,DateTimeOffset.UtcNow.ToUnixTimeMilliseconds());
        }
    }
    public bool TestChannelLow {
        get=>EffectiveTestChannels.Low;
        set { if(value!=TestChannelLow)_ = SetTestPressureChannels(value,TestChannelHigh); }
    }
    public bool TestChannelHigh {
        get=>EffectiveTestChannels.High;
        set { if(value!=TestChannelHigh)_ = SetTestPressureChannels(TestChannelLow,value); }
    }
    private bool ProjectReady=>!HasProject || SelectedProjectConfiguration?.Id==ChosenMeasurement?.Id;
    public bool NoProject=>!HasProject;
    public string EffectiveFluid=>HasProject?SelectedProjectConfiguration?.Fluid??"":Fluid;
    public string RefrigerantStatus{get{var fluid=string.IsNullOrWhiteSpace(EffectiveFluid)?"ei asetettu webissä":EffectiveFluid;return Refrigerants.IsKnown(fluid)&&!SaturationTables.Has(fluid)?fluid+" · "+Refrigerants.MissingTable:fluid;}}
    public Compressor EffectiveCompressor=>HasProject?SelectedProjectConfiguration?.Compressor??new Compressor{Refrigerant=""}:Settings.Compressor;
    public bool EffectiveThreePhase=>IsThreePhase;
    public string ProjectSettingsSummary=>SelectedProjectConfiguration is {} p ? $"{p.Name} · {p.Fluid} · {(p.SupplyPhase is {} phase ? phase+" vaihetta" : "syöttöä ei ole asetettu webissä")}\nSähkömittari: {p.ElectricalMeterLabel}{(string.IsNullOrWhiteSpace(p.ElectricalMeterHost)?"":" · "+p.ElectricalMeterHost)}\nKompressori: {(string.IsNullOrWhiteSpace(p.Compressor.Manufacturer)?"ei tietoa projektissa":p.Compressor.Manufacturer+" "+p.Compressor.Model)} · tyyppi {CompressorTypes.Label(p.Compressor.Type)}\nPyyhkäisytilavuus: {(p.Compressor.DisplacementM3h is {} displacement ? displacement.ToString("0.###",System.Globalization.CultureInfo.GetCultureInfo("fi-FI"))+" m³/h" : "ei tietoa projektissa")}\nPiiri: {p.Nodes.Count} komponenttia · syöttövaihe webistä, mittari PC:stä" : HasProject?"Projektin asetuksia ladataan. Paikallisia arvoja ei käytetä projektin sijasta.":"Ei valittua projektia. Alla olevat paikalliset vara-asetukset ovat käytössä.";
    public string SchematicSummary=>SelectedProjectConfiguration is {} p ? p.Name+" · "+p.Fluid : "Paikallinen mittaus · "+Fluid;
    /// <summary>Antureiden luotettavuus: Testo-lämpötiloilla tulos on yli 80 %.</summary>
    public bool HasReliabilityNotice=>Reliability.TestoTemperatureConnected(DisplayReading);
    public string ReliabilityNoticeText=>HasReliabilityNotice?Reliability.TestoNotice:"";
    /// Mitataanko lämmitystoimintoa. ILP:ssä (ilmalämpöpumppu) lämmityksessä
    /// lämpöteho mitataan lauhduttimen puolelta.
    private bool heatingMode;
    public bool CanSelectHeatingMode=>SelectedProjectConfiguration?.AllowsHeatingMode==true;
    public bool HeatingMode{get=>CanSelectHeatingMode&&heatingMode; private set=>Set(ref heatingMode,CanSelectHeatingMode&&value);}
    private int ilpModeCandidateTicks;
    private double? previousIndoorDelta;
    private bool ilpDefrosting;
    private string ilpOperatingState="TILAA EI VIELÄ TUNNISTETA";
    private bool ilpModeKnown;
    // ILP:n sisäyksikön ilmamäärän ARVIO kylmäainepuolelta (sama laskenta kuin webissä).
    private readonly IlpAirflowEstimate.Smoother airflowSmoother=new();
    private IlpAirflowEstimate.Result? airflowEstimate;
    private string? airflowReason;
    private Input[] airflowInjection=Array.Empty<Input>();
    private static readonly string[] IndoorFlowRoles={"AirVolumeFlow","CondAirVolumeFlow"};
    /// <summary>Ilmamäärä on laskettu (ARVIO), ei mitattu eikä syötetty käsin.</summary>
    public bool AirflowIsEstimated=>airflowEstimate!=null;
    /// <summary>Syy, miksi ilmamäärän arviota ei voitu laskea (null, kun virtaama on mitattu tai arvio onnistui).</summary>
    public string? AirflowEstimateReason=>airflowEstimate==null?airflowReason:null;
    public IlpAirflowEstimate.Result? AirflowEstimate=>airflowEstimate;
    /// <summary>
    /// Laskee ILP:n ilmamäärän arvion tämän kierroksen raakasyötteistä. Mitattu tai käsin
    /// syötetty ilmamäärä voittaa arvion. Arvio lisätään vain analyysiin, ei lähetettävään näytteeseen.
    /// </summary>
    private void UpdateAirflowEstimate(IEnumerable<Input> rawInputs,DateTimeOffset now) {
        airflowInjection=Array.Empty<Input>();airflowReason=null;
        if(!CanSelectHeatingMode||SelectedProjectConfiguration?.IsAirHeatPump!=true){airflowEstimate=null;airflowSmoother.Clear();return;}
        var raw=rawInputs.Concat(projectInputs).Concat(ActiveManualInputs.Select(m=>m.AsInput())).ToArray();
        double? Read(string role)=>raw.LastOrDefault(i=>i.Fresh&&i.Role==role&&i.Channel.Value!=null)?.Channel.Value;
        var heating=HeatingMode;
        var flowRole=heating?"CondAirVolumeFlow":"AirVolumeFlow";
        if(Read(flowRole) is >0){airflowEstimate=null;airflowSmoother.Clear();return;}
        // Ilmakehän kohina (|p| < 0,5 bar) ei ole piirin paine, kuten webissä.
        double? Circuit(string role)=>Read(role) is {} p&&Math.Abs(p)>=0.5?p:null;
        var p1=Circuit("LowPressure");var p2=Circuit("HighPressure");
        var reading=analysisReading;
        var compressor=EffectiveCompressor;
        var running=true;
        if(reading!=null) {
            var run=UnitRun.Classify(reading.payload,reading.calculated,SelectedProjectConfiguration?.PumpDown??false,measuredSuction:!ManualRoles.Contains("LowPressure"),ratedCurrentA:compressor.RatedCurrentA,ratedPowerW:compressor.NominalPowerW());
            running=run!=UnitRunState.Stopped&&run!=UnitRunState.PumpDown;
        }
        var electricalW=Measurement.DisplayElectricalPowerW(reading,SelectedProjectConfiguration?.ElectricalMeterFactor??1);
        var input=new IlpAirflowEstimate.Input(
            heating,EffectiveFluid,electricalW,running,ilpDefrosting||ilpOperatingState=="SULATUS",
            heating?p2:p1,heating?p1:p2,
            Read("SuctionTemperature"),Read("ExpansionOutTemperature"),Read("LiquidTemperature"),
            Read("EvapAirInTemperature")??Read("CondAirInTemperature"),Read("EvapAirOutTemperature")??Read("CondAirOutTemperature"),
            Read("EvapAirInHumidity")??Read("CondAirInHumidity"),Read("EvapAirOutHumidity")??Read("CondAirOutHumidity"));
        var outcome=IlpAirflowEstimate.Calculate(input);
        airflowEstimate=airflowSmoother.Add(now,outcome.Ok);
        airflowReason=outcome.Reason;
        if(airflowEstimate==null)return;
        var list=new List<Input>{new(new Channel("ARVIO-ILMAMAARA","Arvio",flowRole,"1",Kind.VolumeFlow,airflowEstimate.Value,"m³/h"),flowRole,true)};
        if(!heating) {
            // Jäähdytyksen arvio olettaa puuttuvan kosteuden 50 %:ksi (ARVIO), kuten webissä.
            if(input.RhInPct==null)list.Add(new(new Channel("ARVIO-KOSTEUS","Arvio","EvapAirInHumidity","1",Kind.Humidity,IlpAirflowEstimate.DefaultRhPct,"%"),"EvapAirInHumidity",true));
            if(input.RhOutPct==null)list.Add(new(new Channel("ARVIO-KOSTEUS","Arvio","EvapAirOutHumidity","1",Kind.Humidity,IlpAirflowEstimate.DefaultRhPct,"%"),"EvapAirOutHumidity",true));
        }
        airflowInjection=list.ToArray();
    }
    public string IlpOperatingState=>ilpOperatingState;
    /// <summary>Kaavion ja otsikon tilateksti. Käsin valittu tila merkitään KÄSIN.</summary>
    public string IlpOperatingStateLabel=>ilpOperatingState+(SelectedProjectConfiguration?.ManualOperatingMode!=null?" · KÄSIN":"");
    /// <summary>
    /// ILP:n toimintatilan tunnistus.
    ///
    /// Tila ratkaistaan näin: sulatus, käsin valittu tila projektista, kylmäaineen
    /// lämpötilat (T1 ja T3) ja lopuksi sisäyksikön ilman lämpötilaero, joka
    /// vahvistetaan kolmella lukemalla. Yksi poikkeava lukema ei vaihda tilaa.
    /// </summary>

    /// <summary>
    /// Ulkoilma laskentaan ja kaavioon: mittaus tai käsinarvo, tai kennon
    /// imupuolen lukemasta johdettu ARVIO. T3:a ei käytetä haihtumislämpönä.
    /// </summary>
    private OutdoorAirEstimate.Result? CurrentOutdoorAir() {
        if(SelectedProjectConfiguration?.IsAirHeatPump!=true)return null;
        var now=DateTimeOffset.UtcNow;
        var inputs=Rows.Where(r=>r.Role!="None"&&IsRoleRelevant(r.Role)).Select(r=>r.Input(now))
            .Concat(EspPressureInputs(now))
            .Concat(projectInputs)
            .Concat(ActiveManualInputs.Select(m=>m.AsInput()))
            .ToArray();
        return ResolveOutdoorAir(inputs);
    }
    /// <summary>Ulkoilman arvo raaoista rooleista: T3 on LiquidTemperature.</summary>
    private OutdoorAirEstimate.Result? ResolveOutdoorAir(Input[] inputs) {
        if(SelectedProjectConfiguration?.IsAirHeatPump!=true)return null;
        var outdoor=inputs.LastOrDefault(i=>i.Fresh&&i.Role=="IlpOutdoorAmbientTemperature"&&i.Channel.Value!=null);
        var serial=outdoor?.Channel.Serial??"";
        var measured=outdoor!=null&&!serial.StartsWith("MANUAL-",StringComparison.Ordinal)&&!serial.StartsWith("PROJEKTI-",StringComparison.Ordinal)&&!serial.StartsWith("ARVIO-",StringComparison.Ordinal);
        var coil=inputs.LastOrDefault(i=>i.Fresh&&i.Role=="LiquidTemperature")?.Channel.Value;
        var defrost=ilpDefrosting||ilpOperatingState=="SULATUS";
        return OutdoorAirEstimate.Resolve(outdoor?.Channel.Value,measured,coil,defrost);
    }
    /// <summary>
    /// Lisää ulkoilman arvion analyysin syötteisiin. Lähetettävää näytettä
    /// ei täytetä, jotta arvio ei näyttäisi anturin mittaukselta pilvessä.
    /// </summary>
    private Input[] WithOutdoorAirEstimate(IEnumerable<Input> raw,IEnumerable<Input> aligned) {
        var list=aligned.ToList();
        foreach(var estimated in airflowInjection)if(!list.Any(i=>i.Fresh&&i.Role==estimated.Role&&i.Channel.Value!=null))list.Add(estimated);
        var resolved=ResolveOutdoorAir(raw.ToArray());
        if(resolved==null)return list.ToArray();
        Input Make(string role)=>new(new Channel(resolved.Estimated?"ARVIO-ULKOILMA":resolved.Manual?"PROJEKTI-IlpOutdoorAmbientTemperature":"MITTAUS-ULKOILMA","Ulkoilma",role,"1",Kind.Temperature,resolved.Value,"°C"),role,true);
        if(resolved.Estimated)list.Add(Make("IlpOutdoorAmbientTemperature"));
        var airIn=HeatingMode?"EvapAirInTemperature":"CondAirInTemperature";
        if(!list.Any(i=>i.Fresh&&i.Role==airIn&&i.Channel.Value!=null))list.Add(Make(airIn));
        return list.ToArray();
    }

    private void DetectIlpOperatingState(Input[] inputs) {
        if(!CanSelectHeatingMode)return;
        double? Read(string role)=>inputs.LastOrDefault(i=>i.Fresh&&i.Role==role)?.Channel.Value;
        // Kylmäaineen lämpötilat ovat fyysiset kanavat: T1 on paksu putki ja T3
        // ulkoyksikön kenno. Kun T1 on kuumempi kuin T3, kylmäaine jäähtyy
        // ulkoyksikössä ja laite on lämmitystilassa.
        var thickPipe=Read("SuctionTemperature");
        var outdoorCoil=Read("LiquidTemperature");
        // Sisäyksikön ilma: T5 ja T6 ovat aina sisäyksikön tulo- ja lähtöilma.
        // Roolit kertovat saman asian, kun keskusyksikkö ei ole käytössä.
        var esp=EspPressureFresh?espPressure:null;
        var insideIn=esp?.EspEvapInC??Read("EvapAirInTemperature");
        var insideOut=esp?.EspEvapOutC??Read("EvapAirOutTemperature");
        var insideDelta=insideIn is {} ii&&insideOut is {} io?io-ii:(double?)null;
        // Sulatus: lämmityksessä sisäilma lakkaa lämpenemästä, kun ulkoyksikön
        // kenno jäätää. Sisäkennolla ei ole luotettavaa lämpötila-anturia,
        // joten tunnus perustuu yksin ilman lämpötilaeron romahtamiseen:
        // puhallusilma lämpeni ennen vähintään 3 K ja nyt ei lämpene enää
        // lainkaan.
        if(!HeatingMode||insideDelta is {} recovered&&recovered>=1.5)ilpDefrosting=false;
        if(HeatingMode&&IlpOperatingMode.SupplyCollapsed(previousIndoorDelta,insideDelta))ilpDefrosting=true;
        previousIndoorDelta=insideDelta;
        // Käsin valittu tila voittaa automaattisen tunnistuksen. Sen jälkeen
        // kylmäaineen lämpötilat kertovat tilan, ja vasta lopuksi sisäilman
        // lämpötilaero, joka on vahvistettu kolmella lukemalla.
        var manual=SelectedProjectConfiguration?.ManualOperatingMode;
        var state=IlpOperatingMode.Resolve(new IlpOperatingMode.StateInput(
            Defrost:ilpDefrosting,
            ProjectOperatingMode:SelectedProjectConfiguration?.OperatingMode,
            ThickPipeC:thickPipe,
            OutdoorCoilC:outdoorCoil,
            ConfirmedAirMode:manual==null?ConfirmedAirMode(insideDelta):null));
        if(state==IlpOperatingMode.Defrost)HeatingMode=true;
        else if(state!=null)HeatingMode=state==IlpOperatingMode.Heating;
        if(state is IlpOperatingMode.Heating or IlpOperatingMode.Cooling or IlpOperatingMode.Defrost)ilpModeKnown=true;
        var label=ilpDefrosting||state==IlpOperatingMode.Defrost?"SULATUS"
            :state==IlpOperatingMode.Heating||(state==null&&HeatingMode)?"LÄMMITYS"
            :state==IlpOperatingMode.Cooling||(state==null&&ilpModeKnown)?"JÄÄHDYTYS"
            :"TILAA EI VIELÄ TUNNISTETA";
        if(ilpOperatingState!=label){ilpOperatingState=label;Changed(nameof(IlpOperatingState));Changed(nameof(IlpOperatingStateLabel));}
    }
    /// <summary>
    /// Sisäilman lämpötilaerosta ehdotettu tila, joka on vahvistettu kolmella
    /// peräkkäisellä lukemalla.
    ///
    /// Ilma-anturi voi antaa yhden poikkeavan lukeman, joten tila vaihtuu vasta
    /// kolmannen yhdenmukaisen lukeman jälkeen.
    /// </summary>
    private string? ConfirmedAirMode(double? insideDelta) {
        if(insideDelta is not {} d)return null;
        var candidate=IlpOperatingMode.FromAirDeltaK(d);
        var current=HeatingMode?IlpOperatingMode.Heating:IlpOperatingMode.Cooling;
        if(candidate is {} next&&next!=current) {
            if(++ilpModeCandidateTicks>=3){ilpModeCandidateTicks=0;return next;}
        } else ilpModeCandidateTicks=0;
        return null;
    }
    /// Mitataanko kylmäaineen korkeapaine tässä mittauksessa.
    /// Mittausprofiili voi jättää korkeapaineen pois, vaikka projekti
    /// olisi määritellyt sen mitattavaksi.
    public bool MeasuresHighPressure=>SelectedProjectConfiguration?.IsAirHeatPump==true
        ? SelectedProjectConfiguration.MeasuresHighPressure||HeatingMode
        : ChosenMeasurementProfile?.HighPressure??(SelectedProjectConfiguration?.MeasuresHighPressure??true);
    /// <summary>
    /// Mittausprofiili, jota tässä mittauksessa käytetään.
    ///
    /// Profiili valitaan verkkokäyttöliittymässä projektin asetuksena, ja
    /// mittausasema seuraa sitä. Sitä ei voi muuttaa mittausasemasta.
    /// </summary>
    public MeasurementProfile? ChosenMeasurementProfile=>SelectedProjectConfiguration?.MeasurementProfile;
    /// Mittausprofiilin kuvaus käyttöliittymää varten.
    public string MeasurementProfileSummary=>ChosenMeasurementProfile is {} profile
        ?profile.Label+" · "+profile.Requirements
        :"Ei mittausprofiilia valittu";

    /// <summary>
    /// Onko valittu profiili yhteensopiva projektin laitetyypin kanssa.
    public string MeasurementProfileMismatch=>ChosenMeasurementProfile is {} profile
        &&SelectedProjectConfiguration is {} configuration
        &&profile.Id=="split_cooling"&&configuration.Equipment!="air_to_air_hp"
            ?"Projektin laite on "+configuration.Equipment+", mutta profiili on ilma-ilmalämpöpumpulle."
            :"";
    /// Mittauspisteen tila käyttöliittymää varten.
    public sealed record ProfilePointStatus(string Label,string Key,bool Ok,string Unit);
    /// <summary>
    /// Profiilin mittauspisteet ja se, onko kukin saatu.
    ///
    /// Vihreä piste on mitattu ja harmaa puuttuu, joten tekniko näkee
    /// suoraan, mitä vielä tarvitaan.
    /// </summary>
    public IReadOnlyList<ProfilePointStatus> ProfilePointStatuses {
        get {
            var profile=ChosenMeasurementProfile;
            if(profile==null)return Array.Empty<ProfilePointStatus>();
            var payload=DisplayReading?.payload;
            var rows=new List<ProfilePointStatus>();
            foreach(var key in profile.Points){
                var value=payload?.GetValueOrDefault(key);
                if(value==null){
                    var role=Measurement.Fields.FirstOrDefault(pair=>pair.Value==key).Key;
                    if(role!=null)value=ActiveManualInputs.FirstOrDefault(m=>m.Role.Id==role)?.Value;
                }
                rows.Add(new ProfilePointStatus(
                    ProfilePointLabel(key),
                    key,
                    value!=null,
                    MeasurementProfiles.PointUnits.GetValueOrDefault(key,"")));
            }
            return rows;
        }
    }
    private string ProfilePointLabel(string key) {
        var label=MeasurementProfiles.PointLabels.GetValueOrDefault(key,key);
        if(SelectedProjectConfiguration?.IsAirHeatPump!=true)return label;
        var id=key switch {
            "p_low_barg"=>HeatingMode?"P2 · imupaine":"P1 · imupaine",
            "p_high_barg"=>HeatingMode?"P1 · korkeapaine":"P2 · korkeapaine",
            "t_suction_c"=>HeatingMode?"T1 · paksu putki · kuumakaasu":"T1 · paksu putki · imukaasu",
            "t_expansion_out_c"=>HeatingMode?"T2 · ohut putki · neste":"T2 · ohut putki · paisunnan jälkeen",
            "t_liquid_c"=>HeatingMode?"T3 · ulkoyksikön höyrystinkenno":"T3 · ulkoyksikön lauhdutinkenno",
            "t_discharge_c"=>HeatingMode?"T4 · ulkoyksikön höyrystimen puhallus":"T4 · ulkoyksikön lauhduttimen puhallus",
            "evap_air_in_c" or "cond_air_in_c"=>"T5 · sisäyksikön imu",
            "evap_air_out_c" or "cond_air_out_c"=>"T6 · sisäyksikön puhallus",
            "ilp_t7_indoor_coil_start_c"=>"T7 · sisäkennon alkupää",
            "ilp_t8_indoor_coil_end_c"=>"T8 · sisäkennon loppupää",
            "ilp_outdoor_ambient_c"=>CurrentOutdoorAir() is {} outdoor?(outdoor.Estimated?"Ulkoilma · ARVIO":outdoor.Manual?"Ulkoilma · käsin":"Ulkoilma"):"Ulkoilma",
            _=>null
        };
        return id??label;
    }
    /// Tallennusjakso: lukemat tallentuvat vain jakson aikana.
    private bool recordingActive;
    private string? recordingSessionId;
    /// Onko pilvessä tälle projektille auki oleva tallennusjakso.
    private bool cloudSessionOpen;
    /// Toisen laitteen nimi, jos sillä on tähän projektiin auki oleva jakso.
    private string? foreignRecordingLabel;
    /// Onko tallennus käynnissä.
    public bool RecordingActive{get=>recordingActive;private set=>Set(ref recordingActive,value);}
    /// Tallennuksen tila käyttöliittymää varten.
    public string RecordingStatus=>recordingActive?"Tallennus käynnissä":"Tallennus ei käynnissä";
    /// Tallennuspainikkeen teksti kertoo, mitä painike tekee.
    public string RecordingButtonLabel=>recordingActive?"Lopeta tallennus":"Aloita tallennus";
    public string RecordingDetail=>recordingActive
        ?"Lukemat tallentuvat tähän projektiin. Lopeta tallennus, kun mittaus on riittävä."
        :foreignRecordingLabel is {} other
            ?RecordingSessionGuard.Message(other)
            :cloudSessionOpen
            ?"Pilvessä on tälle projektille auki oleva tallennusjakso, mutta PC ei lähetä lukemia tallennettavaksi. Aloita tallennus painikkeella."
            :"Ennen tallennuksen aloittamista mittaus näkyy vain livenä eikä lukemia tallenneta.";
    /// Voiko tallennuksen aloittaa.
    public bool CanStartRecording=>HasProject&&HasUser&&!recordingActive;
    /// <summary>Mittauksen jatkuvuudesta kertova viesti.</summary>
    /// <remarks>
    /// Viesti näytetään, kun asema on käynnistynyt uudelleen sähkökatkon tai
    /// kaatumisen jälkeen ja mittausjakso on jatkunut keskeytyneestä kohdasta.
    /// </remarks>
    private string continuityMessage="";
    /// <summary>Mittauksen jatkuvuuden tila käyttöliittymää varten.</summary>
    public string ContinuityStatus=>continuityMessage;
    /// <summary>Onko jatkuvuusviestiä näytettävä.</summary>
    public bool HasContinuityStatus=>continuityMessage!="";
    /// <summary>Edellisen käynnistyksen virhe käyttöliittymää varten.</summary>
    public string CrashNotice{get;private set;}="";
    /// <summary>Onko edellisen käynnistyksen virhe näytettävä.</summary>
    public bool HasCrashNotice=>CrashNotice!="";
    /// <summary>Onko mittausaseman automaattinen käynnistys käytössä.</summary>
    public bool AutoStartEnabled{get=>AutoStart.Read().Enabled;set{
        if(value)AutoStart.Enable(AutoStart.ExecutablePath());else AutoStart.Disable();
        Refresh();
    }}
    /// <summary>Automaattisen käynnistyksen tila käyttöliittymää varten.</summary>
    public string AutoStartHint{
        get {
            var status=AutoStart.Read();
            if(!status.Enabled)return "Ei käytössä: mittausasema ei käynnisty itsestään sähkökatkon jälkeen.";
            if(!status.PathMatches)return "Käytössä, mutta tallennettu polku ei vastaa tätä asennusta ("+status.InstalledPath+"). Ota käyttöön uudelleen.";
            return "Käytössä: mittausasema käynnistyy uudelleen kirjautuessa ja jatkaa mittausjaksoa keskeytyneestä kohdasta.";
        }
    }
    /// <summary>
    /// Varmistaa, että mittausasema käynnistyy uudelleen kirjautuessa.
    ///
    /// Sähkökatkon jälkeen aseman pitää käynnistyä itsestään, muuten mittausjakso
    /// katkeaa. Asetus tallennetaan nykyisen käyttäjän Run-avainten, joten sitä
    /// ei tarvita järjestelmänvalvojan oikeuksia. Käyttäjä voi poistaa asetuksen
    /// asetusvälilehden ruudusta.
    /// </summary>
    private void EnsureAutoStart() {
        try {
            var status=AutoStart.Read();
            if(status.Enabled&&status.PathMatches)return;
            if(AutoStart.Enable(AutoStart.ExecutablePath()))
                continuityMessage="Automaattinen käynnistys on käytössä: mittausasema käynnistyy uudelleen kirjautuessa.";
        } catch { }
    }
    /// Aloittaa tallennusjakson ja lähettää sen pilveen.
    ///
    /// Pilvessä jo oleva auki oleva jakso jatketaan, joten uutta jaksoa ei
    /// avata turhaan. Käynnistys ei aloita tallennusta: tallennus alkaa vain
    /// tästä painikkeesta.
    public async Task StartRecording() {
        var project=ChosenMeasurement;
        if(project==null){Message="Valitse projekti ennen tallennuksen aloittamista.";Refresh();return;}
        if(recordingActive)return;
        try {
            var token=await AccessToken();
            // Oma auki oleva jakso jatketaan. Toisen laitteen jakso estää toisen tallennuksen.
            var open=await OpenCloudSession(project.Id,token);
            if(open!=null && RecordingSessionGuard.IsForeign(open.DeviceId,secrets.DeviceId)) {
                await BlockForeignRecording(open.DeviceId,token);
                return;
            }
            var sessionId=open?.Id;
            if(sessionId==null) {
                try {
                    await cloud.Request(HttpMethod.Post,"/rest/v1/r1_recording_sessions",new {project_id=project.Id,device_id=secrets.DeviceId,started_at=DateTimeOffset.UtcNow.ToString("O")},token,ct:life.Token);
                } catch(Exception) {
                    // Jakso on voinut avautua samalla hetkellä toisella laitteella.
                }
                open=await OpenCloudSession(project.Id,token);
                if(open!=null && RecordingSessionGuard.IsForeign(open.DeviceId,secrets.DeviceId)) {
                    await BlockForeignRecording(open.DeviceId,token);
                    return;
                }
                sessionId=open?.Id;
            }
            if(sessionId==null)throw new InvalidOperationException("Tallennusjaksoa ei voitu avata pilveen.");
            foreignRecordingLabel=null;
            recordingSessionId=sessionId;
            RecordingActive=true;cloudSessionOpen=true;
            // Merkki levylle: sähkökatkon jälkeen asema tietää jatkavansa samaa mittausta.
            Store.SaveRecordingMarker(new RecordingMarker(project.Id,recordingSessionId,DateTimeOffset.UtcNow));
            Message="Tallennus aloitettu. Lukemat tallentuvat, kunnes lopetat tallennuksen.";
            if(IsPressureTestProject)await CaptureTestBaseline(true);
        } catch(Exception e){RecordingActive=false;Message="Tallennuksen aloitus epäonnistui: "+e.Message;}
        Refresh();
    }
    /// Näyttää toisen laitteen käynnissä olevan tallennuksen eikä aloita toista.
    private async Task BlockForeignRecording(string? deviceId,string token) {
        var label=await RecordingDeviceLabel(deviceId,token);
        foreignRecordingLabel=label;
        RecordingActive=false;recordingSessionId=null;cloudSessionOpen=true;
        Message=RecordingSessionGuard.Message(label);
        Refresh();
    }
    /// Lopettaa käynnissä olevan tallennusjakson.
    public async Task StopRecording() {
        var sessionId=recordingSessionId;
        string error="";
        try {
            var token=await AccessToken();
            if(!string.IsNullOrEmpty(sessionId))await cloud.Request(HttpMethod.Patch,$"/rest/v1/r1_recording_sessions?id=eq.{sessionId}",new {ended_at=DateTimeOffset.UtcNow.ToString("O")},token,ct:life.Token);
        } catch(Exception e){error=e.Message;}
        // Tallennus loppuu paikallisesti joka tapauksessa: muuten asema jäisi
        // tallentamaan, vaikka käyttäjä pyysi lopettamista.
        RecordingActive=false;
        Store.ClearRecordingMarker();
        if(error=="") {
            recordingSessionId=null;cloudSessionOpen=false;
            Message="Tallennus lopetettu. Lukemia ei tallenneta enempää.";
        } else {
            // Pilvessä jakso on yhä auki. Tunnus säilytetään, jotta jakso
            // sulkeutuu myöhemmin eikä uutta jaksoa avata turhaan.
            cloudSessionOpen=true;
            Message="Tallennus lopetettu paikallisesti, mutta jaksoa ei voitu sulkea pilveen: "+error+" Jakso on yhä auki ja sulkeutuu seuraavalla lopetuskerralla.";
        }
        Refresh();
    }
    /// Auki oleva tallennusjakso ja sen laite. Tyhjä, jos jaksoa ei ole.
    private async Task<CloudSession?> OpenCloudSession(string projectId,string token) {
        var rows=await cloud.Request(HttpMethod.Get,$"/rest/v1/r1_recording_sessions?project_id=eq.{Uri.EscapeDataString(projectId)}&ended_at=is.null&select=id,device_id&order=started_at.desc&limit=1",token:token,ct:life.Token);
        if(rows.ValueKind!=System.Text.Json.JsonValueKind.Array||rows.GetArrayLength()==0)return null;
        var row=rows[0];
        var id=row.TryGetProperty("id",out var idRow)&&idRow.ValueKind==System.Text.Json.JsonValueKind.String?idRow.GetString():null;
        if(string.IsNullOrEmpty(id))return null;
        var device=row.TryGetProperty("device_id",out var deviceRow)&&deviceRow.ValueKind==System.Text.Json.JsonValueKind.String?deviceRow.GetString():null;
        return new CloudSession(id,device);
    }
    /// Laitteen nimi tallennusviestiin. Nimi, muuten laitetunnus, muuten "toinen laite".
    private async Task<string> RecordingDeviceLabel(string? deviceId,string token) {
        if(string.IsNullOrWhiteSpace(deviceId))return "toinen laite";
        var known=Devices.FirstOrDefault(d=>d.id==deviceId);
        if(!string.IsNullOrWhiteSpace(known?.name))return known!.name!;
        if(!string.IsNullOrWhiteSpace(known?.hardware_id))return known!.hardware_id;
        try {
            var rows=await cloud.Request(HttpMethod.Get,$"/rest/v1/r1_devices?id=eq.{Uri.EscapeDataString(deviceId)}&select=name,hardware_id&limit=1",token:token,ct:life.Token);
            if(rows.ValueKind==System.Text.Json.JsonValueKind.Array&&rows.GetArrayLength()>0) {
                var row=rows[0];
                var name=row.TryGetProperty("name",out var nameRow)&&nameRow.ValueKind==System.Text.Json.JsonValueKind.String?nameRow.GetString():null;
                if(!string.IsNullOrWhiteSpace(name))return name!;
                var hardware=row.TryGetProperty("hardware_id",out var hardwareRow)&&hardwareRow.ValueKind==System.Text.Json.JsonValueKind.String?hardwareRow.GetString():null;
                if(!string.IsNullOrWhiteSpace(hardware))return hardware!;
            }
        } catch { }
        return "toinen laite";
    }
    private sealed record CloudSession(string Id,string? DeviceId);
    /// Päivittää tallennuksen tilan valitulle projektille.
    ///
    /// Käynnistys ei aloita tallennusta: pilvessä oleva auki oleva jakso vain
    /// kirjataan ylös, ja tallennus alkaa käyttäjän painikkeesta.
    public async Task RefreshRecordingState() {
        var project=ChosenMeasurement;
        if(project==null||!HasUser){RecordingActive=false;cloudSessionOpen=false;Refresh();return;}
        try {
            var token=await AccessToken();
            var open=await OpenCloudSession(project.Id,token);
            if(open!=null && RecordingSessionGuard.IsForeign(open.DeviceId,secrets.DeviceId)) {
                foreignRecordingLabel=await RecordingDeviceLabel(open.DeviceId,token);
                recordingSessionId=null;cloudSessionOpen=true;
                if(recordingActive){RecordingActive=false;Store.ClearRecordingMarker();Message=RecordingSessionGuard.Message(foreignRecordingLabel);}
                Refresh();return;
            }
            foreignRecordingLabel=null;
            recordingSessionId=open?.Id;
            cloudSessionOpen=recordingSessionId!=null;
            if(recordingActive&&recordingSessionId==null){RecordingActive=false;Message="Tallennusjakso sulkeutui pilvessä. Tallennus lopetettu.";}
        } catch(Exception e){sessionError=e.Message;}
        Refresh();
    }
    /// <summary>
    /// Jatkaa mittausjaksoa käynnistyksen jälkeen.
    ///
    /// Sähkökatkon tai kaatumisen jälkeen asema käynnistyy uudelleen ja
    /// mittaus pitää jatkua keskeytyneestä kohdasta. Päätös tehdään yhteisellä
    /// säännöllä (R1.Core.RecordingContinuity): pilvessä oleva auki oleva jakso
    /// otetaan käyttöön, eikä uutta jaksoa avata turhaan.
    /// </summary>
    public async Task ResumeRecordingAfterRestart() {
        if(diagnostics||!HasUser)return;
        var marker=Store.LoadRecordingMarker();
        if(marker==null){await RefreshRecordingState();return;}
        // Mittaus oli käynnissä juuri ennen katkoa: sama projekti palautetaan.
        var project=ChosenMeasurement;
        if(project==null||project.Id!=marker.ProjectId) {
            var match=OpenMeasurements.FirstOrDefault(p=>p.Id==marker.ProjectId);
            if(match==null) {
                // Projektilista ei ole vielä synkattu: odotetaan hetki ja
                // haetaan se uudelleen.
                await Task.Delay(TimeSpan.FromSeconds(3));
                await RefreshOpenMeasurements();
                match=OpenMeasurements.FirstOrDefault(p=>p.Id==marker.ProjectId);
            }
            if(match==null)return;
            chosenMeasurement=match;
            await LoadProjectConfiguration(match.Id);
            project=match;
        }
        CloudSession? open=null;
        try { open=await OpenCloudSession(project.Id,await AccessToken()); }
        catch(Exception e){sessionError="Tallennusjakson tarkistus: "+e.Message;}
        if(open!=null && RecordingSessionGuard.IsForeign(open.DeviceId,secrets.DeviceId)) {
            var label=await RecordingDeviceLabel(open.DeviceId,await AccessToken());
            foreignRecordingLabel=label;
            RecordingActive=false;recordingSessionId=null;cloudSessionOpen=true;
            Store.ClearRecordingMarker();
            Message=RecordingSessionGuard.Message(label);
            Refresh();return;
        }
        var openId=open?.Id;
        var decision=RecordingContinuity.Decide(new(true,ChosenMeasurement!=null,true,openId,recordingSessionId));
        if(!decision.ResumeMeasurement)return;
        recordingSessionId=decision.RecordingSessionId??openId;
        if(recordingSessionId==null) {
            // Pilvi ei ollut käytettävissä: jakso avataan heti yhteyden palaessa.
            try {
                var token=await AccessToken();
                await cloud.Request(HttpMethod.Post,"/rest/v1/r1_recording_sessions",new {project_id=project.Id,device_id=secrets.DeviceId,started_at=DateTimeOffset.UtcNow.ToString("O")},token,ct:life.Token);
                var created=await OpenCloudSession(project.Id,token);
                if(created!=null && RecordingSessionGuard.IsForeign(created.DeviceId,secrets.DeviceId)) {
                    await BlockForeignRecording(created.DeviceId,token);
                    return;
                }
                recordingSessionId=created?.Id;
            } catch(Exception e){sessionError="Tallennusjakson avaus: "+e.Message;}
        }
        RecordingActive=true;cloudSessionOpen=recordingSessionId!=null;
        continuityMessage=decision.Reason+(marker.StartedAt==default?"":" Jakso aloitettu "+marker.StartedAt.ToLocalTime().ToString("d.M.yyyy HH:mm")+".");
        Message=continuityMessage;
        Refresh();
    }
    private readonly TestoClient testo=new();private readonly Cloud cloud=new();private readonly Measurement engine=new();private readonly ShellyClient shellyClient=new();private readonly AppUpdateClient updateClient=new();
    private readonly CancellationTokenSource life=new();private CancellationTokenSource? scan;private CancellationTokenSource? shellyScan;
    private UdpClient? udp;private readonly DispatcherTimer timer=new(){Interval=TimeSpan.FromMilliseconds(500)};
    /// <summary>
    /// Mittausprojektin automaattinen haku.
    ///
    /// Verkkokäyttöliittymässä syötetyt käsinarvot ja asetukset päivittyvät
    /// mittausasemaan noin viiden sekunnin välein. Web ei voi pakottaa
    /// päivitystä, koska mittausasema avaa yhteyden ulospäin eikä palvelin
    /// lähetä sille käskyjä.
    /// </summary>
    private readonly DispatcherTimer projectTimer=new(){Interval=TimeSpan.FromSeconds(5)};
    /// <summary>
    /// Analyysin haku palvelimelta.
    ///
    /// Analyysi lasketaan palvelimella samalla koodilla kuin
    /// verkkokäyttöliittymässä (kompressorikatalogi ja kylmäaineen ominaisuudet
    /// mukaan lukien). Mittausasema näyttää saman havainnon kuin raportti.
    /// </summary>
    private readonly DispatcherTimer assessmentTimer=new(){Interval=TimeSpan.FromSeconds(10)};
    private bool assessing;private DateTimeOffset? lastAssessmentSync;private string assessmentError="";
    private IReadOnlyList<Assessment> serverAssessments=new List<Assessment>();
    private bool refreshingProject;private DateTimeOffset lastProjectSync;private string projectError="";
    /// <summary>Projektin automaattisen haun tila käyttöliittymää varten.</summary>
    public string ProjectSyncStatus=>projectError!=""?"Projektin päivitys epäonnistui: "+projectError:lastProjectSync==default?"Projektia ei ole vielä päivitetty":$"Projekti päivitetty {lastProjectSync.ToLocalTime():HH:mm:ss} · väli 5 s";
    private readonly SampleCadence sampleCadence=new(); private readonly System.Diagnostics.Stopwatch sampleClock=System.Diagnostics.Stopwatch.StartNew();
    private DateTimeOffset? lastTesto,lastPower,lastCapture,lastUpload,lastSuccessfulUpload,lastLiveUpload;
    /// Live-lähetyksen väli tallennusjakson ulkopuolella.
    private const int LiveIntervalSeconds=3;
    private readonly bool diagnostics; private bool suspended; private readonly DateTimeOffset startedAt=DateTimeOffset.UtcNow; private int successfulUploads,acceptedSamples,capturedSamples; private readonly Queue<string> recentSamples=new(); private const int UploadIntervalSeconds=10;
    private PowerData? power;private PowerData? espPressure;private DateTimeOffset? lastEspPressure;private string? powerRemote;private string? testoVersion;private string? testoError;
    private ShellyData? shelly;private DateTimeOffset? lastShelly;private string? shellyError;
    private bool started,editing,sending,authenticating;
    /// <summary>Jonoista hylättyjen lukemien määrä.</summary>
    private int droppedSamples;
    /// <summary>Hylättyjen lukemien ilmoitus käyttöliittymää varten.</summary>
    public string DroppedSampleNotice=>droppedSamples==0?"":"Lähetysjono oli täynnä: "+droppedSamples+" vanhinta lukemaa hylättiin, koska pilvi ei ollut tavoitettavissa.";
    /// <summary>Onko hylättyjen lukemien ilmoitus näytettävä.</summary>
    public bool HasDroppedSampleNotice=>droppedSamples>0;
    private readonly List<PendingSample> pending;
    public Reading? Current {get;private set;}
    private Reading? analysisReading;public Reading? DisplayReading=>analysisReading??Current;private readonly AssessmentEngine assessmentEngine=new();
    /// <summary>Käynnissä olon näytteet diagnoosin vakautumista varten.</summary>
    private readonly List<DiagnosisSettle.Point> settlePoints=new();
    private readonly List<PressureTest.Sample> pressureTestSamples=new();
    private readonly List<PressureTestTrendSeries> pressureTestTrend=new();
    private PressureTest.Channels? channelDraft;
    private PressureTest.Baseline? baselineDraft;

    private bool settleSeen,settleWasRunning,settleRequireRun;
    private DateTimeOffset? settleRunStarted;
    private DiagnosisSettle.Verdict settle;
    public ObservableCollection<ManualInput> ManualInputs {get;}=new();
    /// <summary>Roolit, joita käyttäjä on muokannut eikä niitä saa korvata projektin päivityksellä.</summary>
    private readonly HashSet<string> manualDirty=new();
    private int manualSaveGeneration;
    private string? manualProjectId;
    public ObservableCollection<ManualCalculatedInput> ManualCalculatedInputs {get;}=new();
    /// <summary>
    /// Käsinarvot, jotka ovat mukana analyysissä.
    ///
    /// Sähköteho voidaan syöttää käsin myös silloin, kun sähkömittari ei
    /// kuulu projektin kokoonpanoon: ilman sähkötehoa COP:ia ei voi laskea.
    /// Mittarista tullut arvo on aina ensisijainen käsinarvoon nähden.
    /// </summary>
    /// <summary>
    /// Onko mittausrooli tässä mittauksessa käytössä.
    ///
    /// Projektin kokoonpano määrää, mitkä puolet mitataan. Mittausprofiili
    /// voi sen lisäksi jättää korkeapaineen pois, kun profiili on sellainen,
    /// jossa korkeapainetta ei mitata.
    /// </summary>
    private bool IsRoleRelevant(string role) {
        if(IsPressureTestProject && role is "HighPressure" or "VacuumPressure")return true;
        if(!(SelectedProjectConfiguration?.IsRelevantRole(role)??true))return false;
        if(role=="HighPressure"&&SelectedProjectConfiguration?.IsAirHeatPump!=true&&!(ChosenMeasurementProfile?.HighPressure??true))return false;
        var evap=SelectedProjectConfiguration?.EvapSide;
        var cond=SelectedProjectConfiguration?.CondSide;
        if(evap=="direct" && role is "EvapInTemperature" or "EvapOutTemperature" or "EvapAirInTemperature" or "EvapAirOutTemperature")return false;
        if(cond=="direct" && role is "CondInTemperature" or "CondOutTemperature" or "CondAirInTemperature" or "CondAirOutTemperature")return false;
        return true;
    }
    /// <summary>
    /// Onko sähkömittarilta tullut käyttökelpoinen lukema.
    ///
    /// Nolla tarkoittaa, ettei mittari mittaa: laite on pois päältä tai mittari
    /// ei ole asennettu mittaamaan. Silloin käsinsyötetty sähköteho saa käyttää,
    /// joten nolla ei lukitse kenttää.
    /// </summary>
    private bool MeterHasElectricalReading=>Current?.payload.GetValueOrDefault("electrical_power_w") is {} powerW&&powerW>=0
        ||Current?.payload.GetValueOrDefault("electrical_current_a") is {} currentA&&currentA>=0;
    private IEnumerable<ManualInput> ActiveManualInputs=>ManualInputs.Where(m=>m.Value!=null && (m.Role.Id=="ElectricalPower" || IsRoleRelevant(m.Role.Id)) && !(m.Role.Id=="ElectricalPower"&&MeterHasElectricalReading&&(!HasProject||SupplyPhase!=null)) && !Rows.Any(r=>r.Role==m.Role.Id && r.Channel.Value!=null && r.Link.Fresh(DateTimeOffset.UtcNow)) && !EspPressureRelay.HasRole(EspPressureInputs(DateTimeOffset.UtcNow),m.Role.Id));
    private IEnumerable<ManualCalculatedInput> ActiveManualCalculated=>ManualCalculatedInputs.Where(m=>m.Value!=null);
    /// <summary>
    /// Projektin käsinsyötetyt arvot, jotka ovat tällä hetkellä käytössä.
    ///
    /// Ne täydentävät antureita: arvoa käytetään vain, kun mittarilta ei tule
    /// lukemaa. Arvot päivittyvät, kun mittausasema hakee projektin pilvestä.
    /// </summary>
    private List<Input> projectInputs=new();
    public string[] ManualRoles=>ActiveManualInputs.Select(m=>m.Role.Id).Concat(projectInputs.Select(i=>i.Role)).Distinct().ToArray();
    /// <summary>Kennon imupuolelta johdettu ulkoilman ARVIO, ei mittaus eikä käsinarvo.</summary>
    public string[] EstimatedRoles {
        get {
            var roles=new List<string>();
            if(CurrentOutdoorAir()?.Estimated==true)roles.Add("IlpOutdoorAmbientTemperature");
            if(AirflowEstimate is {} flow)roles.Add(flow.Heating?"CondAirVolumeFlow":"AirVolumeFlow");
            return roles.ToArray();
        }
    }
    /// <summary>Syy kaavion ilmamäärälaatikkoon, kun arviota ei saatu (muuten null).</summary>
    public string? AirflowNote=>AirflowEstimateReason is {} reason?"syy: "+reason:null;
    public string ManualSummary=>ActiveManualInputs.Any()||ActiveManualCalculated.Any()?$"Analyysissä {ActiveManualInputs.Count()+ActiveManualCalculated.Count()} käsinarvoa":"Käsinarvot";
    public IReadOnlyList<Assessment> Assessments {
        get {
            // Analyysi lasketaan palvelimella samalla koodilla kuin
            // verkkokäyttöliittymässä. Jos palvelin ei ole tavoitettavissa,
            // näytetään mittausaseman oma pikakartoitus ja sanotaan se
            // ääneen, jotta tulosta ei luettaisi täydellisenä analysinä.
            var analysis=serverAssessments.Count>0
                ? serverAssessments
                : assessmentEngine.Evaluate(DisplayReading,EffectiveFluid,SelectedProjectConfiguration?.Nodes.FirstOrDefault(n=>n.Kind=="expansion_valve")?.Variant??"txv",EffectiveCompressor,ManualRoles.Concat(ActiveManualCalculated.Select(m=>m.Key)).ToArray(),ElectricalEnabled||ActiveManualInputs.Any(m=>m.Role.Id=="ElectricalPower"),HeatingMode,SelectedProjectConfiguration?.RequiredMeasurementsFor(HeatingMode),SelectedProjectConfiguration?.EvapSide??"",SelectedProjectConfiguration?.CondSide??"",SelectedProjectConfiguration?.IsHeatPump??false,SelectedProjectConfiguration?.ElectricalMeterFactor??1,SelectedProjectConfiguration?.Equipment??"",SelectedProjectConfiguration?.PumpDown??false);
            var items=new List<Assessment>(analysis);
            // Mittausaseman oma laskennan havainnot (säännöt 1–4) näytetään
            // aina: ne kertovat, miksi COP on puuttuu tai on arvio. Sama
            // otsikko ei lisätä kahteen kertaan, jos palvelimen analyysi on
            // jo sanonut saman asian.
            foreach(var local in DisplayReading?.Assessments??Array.Empty<Assessment>())
                if(!items.Any(a=>a.Title==local.Title))items.Add(local);
            if(serverAssessments.Count==0)items.Insert(0,new(AssessmentLevel.Limitation,"Analyysi ei ole palvelimelta",(assessmentError!=""?assessmentError:"Palvelinta ei ole tavoitettu")+". Alla on mittausaseman oma pikakartoitus, ei täydellinen analyysi."));
            items.AddRange(DataQualityAssessments);
            if(settle.Note is {} waiting) {
                items.RemoveAll(DiagnosisSettle.IsHeldBack);
                items.Insert(0,new(AssessmentLevel.Note,"Kone käynnistyi",waiting));
            } else if(settle.IndicativeNote is {} indicative) {
                items.Insert(0,new(AssessmentLevel.Note,"Arvot heiluvat",indicative));
            }
            return items.OrderByDescending(a=>a.Level).ToArray();
        }
    }
    /// <summary>Analyysin lähde ja päivitysaika käyttöliittymää varten.</summary>
    public string AssessmentSource=>serverAssessments.Count>0
        ?"Analyysi laskettu palvelimella "+(lastAssessmentSync?.ToLocalTime().ToString("HH:mm:ss")??"")+" · sama moottori kuin bc-smartappissa"
        :"Analyysi ei ole saatavilla palvelimelta · näytetään mittausaseman pikakartoitus";
    /// <summary>
    /// Arvioiden määrä painikkeessa.
    ///
    /// Käyttäjä näkee painikkeen tekstistä, onko analyysissa huomautuksia, ja
    /// avaa ne erilliseen ikkunaan.
    /// </summary>
    public int AssessmentCount=>Assessments.Count;
    /// <summary>Arviopainikkeen teksti kertoo huomautusten määrän.</summary>
    public string AssessmentButtonLabel=>"ARVIO ("+AssessmentCount+")";
    /// <summary>
    /// Mittauspääteen omat tarkistukset mittausdatan luotettavuudesta.
    ///
    /// Nämä koskevat yhteyttä ja anturin vakautta, eivät kylmäainepiirin tilaa.
    /// Kylmäainepiirin analyysi tehdään verkkokäyttöliittymässä, jossa on
    /// kompressorikatalogi ja kylmäaineen fyysiset ominaisuudet.
    /// </summary>
    private IReadOnlyList<Assessment> DataQualityAssessments {
        get {
            var now=DateTimeOffset.UtcNow;var result=new List<Assessment>();
            var unstable=Rows.Where(r=>r.Role!="None"&&r.Channel.Value!=null&&r.Link.Stability(now)=="epävakaa").ToArray();
            if(unstable.Length>0)result.Add(new(AssessmentLevel.Warning,"Anturin lukema on epävakaa",string.Join(", ",unstable.Select(r=>r.Source+" ("+r.Name+")"))+": yhteys katkeilee. Tarkista asennus, paritus ja johto ennen kuin luotat lukemaan."));
            var broken=Rows.Where(r=>r.Role!="None"&&r.Channel.Value!=null&&!r.Link.Fresh(now)).ToArray();
            if(broken.Length>0)result.Add(new(AssessmentLevel.Limitation,"Anturilukema on katkennut",string.Join(", ",broken.Select(r=>r.Source+" ("+r.Name+")"))+": lukema on vanhentunut, joten sitä ei käytetä laskennassa. Tarkista yhteys ja anturin virransyöttö."));
            return result;
        }
    }
    /// <summary>Sovelluksen versio näytettäväksi.</summary>
    public string AppVersion=>Measurement.AppVersion;
    /// <summary>Otsikon versiolinja: yksi totuus versionumerosta.</summary>
    public string VersionCaption=>"MITTAUSASEMA / "+Measurement.AppVersion;
    /// <summary>Asennetun version tunnus asetuksissa.</summary>
    public string AppVersionLabel=>"Asennettu versio "+Measurement.AppVersion;
    /// <summary>Palvelimella julkaistu uudempi versio, jos sellainen on.</summary>
    public AppUpdateInfo? UpdateAvailable {get;private set;}
    /// <summary>Onko palvelimella uudempi versio saatavilla.</summary>
    public bool HasUpdate=>UpdateAvailable!=null;
    /// <summary>Päivityksen tarkistuksen tulos käyttöliittymää varten.</summary>
    public string UpdateCheckMessage {get;private set;}="";
    /// <summary>Päivityspainikkeen teksti kertoo saatavilla olevasta versiosta.</summary>
    public string UpdateButtonLabel=>UpdateAvailable is {} u ? $"PÄÄVITYS {u.VersionName}" : "PÄÄVITYS";
    /// <summary>
    /// Tarkistaa palvelimelta uusimman version.
    ///
    /// Haku ei koskaan kaada sovellusta: virhetilanteessa käyttäjälle
    /// kerrotaan vain, ettei tarkistus onnistunut.
    /// </summary>
    public async Task CheckForUpdateAsync() {
        var info=await updateClient.FetchAsync(life.Token);
        ApplyUpdateInfo(info,true);
    }
    /// <summary>
    /// Käynnistyksen automaattinen tarkistus.
    ///
    /// Tehdään vain kerran käynnistyksessä eikä se estä mittausta. Jos haku
    /// epäonnistuu, viestiä ei näytetä lainkaan.
    /// </summary>
    private async Task CheckUpdateSilentlyAsync() {
        AppUpdateInfo? info=null;
        try {info=await updateClient.FetchAsync(life.Token);}
        catch {return;}
        ApplyUpdateInfo(info,false);
    }
    /// <summary>Asettaa päivitystilan ja ilmoittaa muutoksesta käyttöliittymälle.</summary>
    private void ApplyUpdateInfo(AppUpdateInfo? info,bool reportFailure) {
        OnUiThread(()=>{
            if(info!=null&&R1.Core.AppVersion.IsNewer(info.VersionName,Measurement.AppVersion)) {
                UpdateAvailable=info;
                UpdateCheckMessage=$"Uusi versio {info.VersionName} on saatavilla.";
            } else if(info!=null) {
                UpdateAvailable=null;
                UpdateCheckMessage=$"Sovellus on ajan tasalla ({Measurement.AppVersion}).";
            } else {
                UpdateAvailable=null;
                if(reportFailure)UpdateCheckMessage="Päivityksen tarkistus epäonnistui.";
            }
            Changed(nameof(UpdateAvailable));Changed(nameof(HasUpdate));Changed(nameof(UpdateCheckMessage));Changed(nameof(UpdateButtonLabel));Refresh();
        });
    }
    /// <summary>Päivityksen lataus on käynnissä.</summary>
    private bool updateDownloading;
    /// <summary>
    /// Lataa päivityspaketin sovelluksen sisällä Lataukset-kansioon, tarkistaa
    /// sen SHA-256-summan ja näyttää tarkistetun zipin Resurssienhallinnassa.
    /// Käyttäjä purkaa zipin ja korvaa exen itse. Väärä summa: pakettia ei avata.
    /// </summary>
    public async Task OpenUpdateDownload() {
        if(updateDownloading||UpdateAvailable is not {} info)return;
        var url=info.DownloadUrl??"";
        if(url==""){Message="Päivityksen latausosoite puuttuu.";Refresh();return;}
        if(!url.StartsWith("http://",StringComparison.OrdinalIgnoreCase)&&!url.StartsWith("https://",StringComparison.OrdinalIgnoreCase)) {
            // Vain verkko-osoite ladataan, jotta väärä arvo ei käynnistä mitään muuta.
            Message="Päivityksen latausosoite ei ole kelvollinen.";Refresh();return;
        }
        updateDownloading=true;Message=$"Ladataan päivitystä {info.VersionName}…";Refresh();
        try {
            var folder=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),"Downloads");
            var zip=await updateClient.DownloadAsync(info,folder,life.Token);
            Message=$"Päivitys {info.VersionName} ladattu ja tarkistettu: {zip}. Sulje ohjelma, pura zip ja korvaa vanha exe.";Refresh();
            System.Diagnostics.Process.Start(new System.Diagnostics.ProcessStartInfo("explorer.exe","/select,\""+zip+"\""){UseShellExecute=true});
        } catch(Exception e) when(e is not OperationCanceledException) {
            Message="Päivityksen lataus epäonnistui: "+e.Message;Refresh();
        } finally {updateDownloading=false;}
    }
    /// <summary>Suorittaa toiminnon käyttöliittymän säikeellä.</summary>
    private void OnUiThread(Action action) {
        var dispatcher=Application.Current?.Dispatcher;
        if(dispatcher!=null&&!dispatcher.CheckAccess())dispatcher.Invoke(action);else action();
    }
    public string TestoChip=>"Testo "+(lastTesto is {} t&&DateTimeOffset.UtcNow-t<TimeSpan.FromSeconds(15)?"●":"○");public string PowerChip=>(UseShelly?"Shelly":EffectiveElectricalMeter=="testo"?"Testo-sähkö":UseEsp32?"ESP32":"Sähkö")+" "+((UseShelly?ShellyFresh:UseEsp32?PowerFresh:lastTesto is {} t&&DateTimeOffset.UtcNow-t<TimeSpan.FromSeconds(15))?"●":"○");public string CloudChip=>"Pilvi "+(secrets.UserRemoved||!IsPaired?"○":CloudStatus.Contains("epäonnistui")?"!":"●");
    public ObservableCollection<SensorRow> Rows {get;}=new();
    /// <summary>
    /// Mittauspaikkojen taulukko monipisteisessä kokoonpanossa.
    ///
    /// Taulukko näytetään vain, kun verkkokäyttöliittymä on antanut
    /// kokoonpanon. Yksipiirissä käytetään klassista roolitaulukkoa.
    /// </summary>
    public ObservableCollection<SlotRow> SlotRows {get;}=new();
    /// <summary>Onko mittauspaikkojen taulukko näkyvissä.</summary>
    public bool HasSlotRows=>SlotRows.Count>0;
    /// <summary>Kokoonpanon kuvaus käyttöliittymää varten.</summary>
    public string SetupSummary=>SelectedProjectConfiguration is {} p && p.Setup.IsMulti
        ? $"{(p.Setup.Mode=="rack"?"Keskuskoneikko":"Monipisteinen piiri")}: {p.Setup.Compressors} kompressoria, {p.Setup.Evaporators} höyrystintä · {p.Setup.Slots.Count} mittauspaikkaa"
        : "Yksipiirinen kokoonpano: mittauspaikkoja ei ole, käytetään mittausrooleja.";
    public ObservableCollection<TestoCandidate> FoundHosts {get;}=new();
    public ObservableCollection<Project> Projects {get;}=new();
    public ObservableCollection<Device> Devices {get;}=new();
    public string[] Subnets {get;}
    private string subnet="";public string Subnet {get=>subnet;set=>Set(ref subnet,value);}
    private Device? selectedDevice;public Device? SelectedDevice {get=>selectedDevice;set{Set(ref selectedDevice,value);Refresh();}}
    private Project? selectedProject;public Project? SelectedProject {get=>selectedProject;set{Set(ref selectedProject,value);Refresh();}}
    public string ProjectInfo=>SelectedProject is {} p ? $"Projekti: {p.name} · {p.id}" : "Kirjautuminen lataa oman käyttäjäsi näkyvissä olevat projektit ja laitteet (RLS).";
    public string HardwareId {get;}
    public string Host {get=>Settings.Host;set{Settings.Host=value;Changed();}}
    private string activeHost;
    public string[] Fluids {get;}=new Thermo().Fluids;
    private string refrigerantChoice="";
    /// <summary>
    /// Kylmäaineen valinta, joka tallennetaan mittausprojektiin.
    ///
    /// Valinta näkyy projektin asetuksissa. Tyhjä arvo tarkoittaa, ettei
    /// kylmäainetta ole vielä valittu.
    /// </summary>
    public string RefrigerantChoice {get=>refrigerantChoice;set{if(refrigerantChoice==value)return;refrigerantChoice=value;Changed();}}
    public string Fluid {get=>Settings.Fluid;set{Settings.Fluid=value;Settings.Compressor.Refrigerant=value;Save();Refresh();}}
    public string CompressorFluid {get=>Settings.Compressor.Refrigerant;set{Settings.Compressor.Refrigerant=value;Save();Refresh();}}
    public string IntervalText {get=>intervalInput.Text;set{
        if(intervalInput.Text==value)return;
        if(intervalInput.Edit(value)){Settings.SampleIntervalSeconds=intervalInput.Applied;sampleCadence.Reset();Save();}
        Changed();Changed(nameof(IntervalError));Changed(nameof(TimingSummary));Changed(nameof(CadenceDescription));
    }}
    public string IntervalError=>intervalInput.Error;
    public string TimingSummary=>$"{Settings.SampleIntervalSeconds.ToString("0.##",System.Globalization.CultureInfo.GetCultureInfo("fi-FI"))} s · lähetyserä 10 s · jatkuva mittaus · "+(recordingActive?"tallennus käynnissä":"ei tallenneta");
    public bool HasUser=>!secrets.UserRemoved && !string.IsNullOrWhiteSpace(secrets.UserId);
    public string SessionSummary=>HasUser ? $"Kirjautunut · {(string.IsNullOrWhiteSpace(secrets.Email) ? "tallennettu käyttäjä" : secrets.Email)}" : secrets.UserRemoved ? "Käyttäjä poistettu tältä PC:ltä" : "Käyttäjää ei ole tallennettu";
    public string SessionDetail=>sessionError!="" ? sessionError : HasUser ? "Istunto palautuu ja uusiutuu automaattisesti. Salasanaa ei tallenneta." : "Kirjaudu kerran omalla bc-smartapp-tunnuksellasi.";
    public bool PairingUnchanged=>secrets.DeviceKey==pairedKeyAtStartup;
    public bool CloudSetupNeeded=>!IsPaired;
    public bool ShowLoginEditor=>!HasUser;
    public bool NeedsTestoSetup=>lastTesto==null && sampleClock.Elapsed.TotalSeconds>5;
    public string TestoSummary=>$"{activeHost} · {TestoStatus}";
    public string CloudSummary=>$"{SessionSummary} · "+(IsPaired ? "PC paritettu" : "paritus puuttuu");
    public string ProbeSummary=>$"{Rows.Count(r=>r.Role!="None")} roolitettua kanavaa / {Rows.Count} · sarjanumerokohtainen muisti";
    public bool IsIlpSensorLayout=>SelectedProjectConfiguration?.IsAirHeatPump==true;
    public string IlpSensorConnectionSummary {
        get {
            if(!IsIlpSensorLayout)return "";
            var fresh=EspPressureFresh;
            var p=espPressure;
            var pressureCount=new[]{p?.EspLowBarG,p?.EspHighBarG}.Count(v=>v!=null);
            var centralCount=new[]{p?.EspSuctionC,p?.EspDischargeC,p?.EspExpansionOutC,p?.EspLiquidC}.Count(v=>v!=null);
            var loraCount=new[]{p?.EspEvapInC,p?.EspEvapOutC}.Count(v=>v!=null);
            return $"Keskusyksikkö {(fresh?"yhdistetty":"ei yhteydessä")} · paine {pressureCount}/2 · kylmäaineen lämpötilat {centralCount}/4. Sisäyksikön ilmalämpötilat {loraCount}/2.";
        }
    }
    public IReadOnlyList<IlpSensorReadout> IlpSensorRows {
        get {
            if(!IsIlpSensorLayout)return Array.Empty<IlpSensorReadout>();
            var p=espPressure;
            var fresh=EspPressureFresh;
            string Value(double? value,string unit)=>value==null?"—":FormatPressure(value,unit,unit=="bar(g)"?2:1);
            string State(double? value)=>!fresh?"Ei yhteyttä":value==null?"Ei lukemaa":"Yhdistetty";
            string PressureValue(double? value)=>value is {} pressure&&pressure>0?Value(pressure,"bar(g)"):"—";
            string PressureState(double? value)=>!fresh?"Ei yhteyttä":value is {} pressure&&pressure>0?"Yhdistetty":"Ei lukemaa";
            return new[] {
                new IlpSensorReadout("P1",HeatingMode?"Huoltoyhte · korkeapaine":"Huoltoyhte · imupaine",PressureValue(p?.EspLowBarG),PressureState(p?.EspLowBarG)),
                new IlpSensorReadout("P2",HeatingMode?"Toinen mittaus · imupaine":"Toinen mittaus · korkeapaine",PressureValue(p?.EspHighBarG),PressureState(p?.EspHighBarG)),
                new IlpSensorReadout("T1",HeatingMode?"Paksu putki · kuumakaasu":"Paksu putki · imukaasu",Value(p?.EspSuctionC,"°C"),State(p?.EspSuctionC)),
                new IlpSensorReadout("T2",HeatingMode?"Ohut putki · lauhduttimelta paluu":"Ohut putki · paisunnan jälkeen",Value(p?.EspExpansionOutC,"°C"),State(p?.EspExpansionOutC)),
                new IlpSensorReadout("T3",HeatingMode?"Ulkoyksikön höyrystinkenno":"Ulkoyksikön lauhdutinkenno",Value(p?.EspLiquidC,"°C"),State(p?.EspLiquidC)),
                new IlpSensorReadout("T4",HeatingMode?"Ulkoyksikön höyrystimen puhallus":"Ulkoyksikön lauhduttimen puhallus",Value(p?.EspDischargeC,"°C"),State(p?.EspDischargeC)),
                new IlpSensorReadout("T5","Sisäyksikön imuilma",Value(p?.EspEvapInC,"°C"),State(p?.EspEvapInC)),
                new IlpSensorReadout("T6","Sisäyksikön puhallusilma",Value(p?.EspEvapOutC,"°C"),State(p?.EspEvapOutC)),
            };
        }
    }
    public string CalculationSummary=>$"{EffectiveFluid} · {(IsThreePhase ? "3-vaihe" : "1-vaihe")} · "+(string.IsNullOrWhiteSpace(Manufacturer) ? "kompressoritiedot puuttuvat" : Manufacturer+" "+Model);
    public string CadenceDescription=>$"Live-näkymä on mittaus · näyte {Settings.SampleIntervalSeconds} s välein · lähetyserä 10 s välein · Testo-luku 1 s välein";
    public bool ThreePhase {get=>Settings.ThreePhase;set{Settings.ThreePhase=value;Save();Refresh();}}
    /// <summary>
    /// Sähkön syöttövaihe: 1 = yksi vaihe (L1), 3 = kolme vaihetta (L1-L3).
    ///
    /// Valinta tulee mittausprojektista, joka määritellään verkkokäyttöliittymässä.
    /// Ilman valittua projektia käytetään PC:n paikallista valintaa.
    /// </summary>
    /// <summary>Projektin määritelemä syöttövaihe (null, jos projektissa ei ole asetettu).</summary>
    public int? ProjectSupplyPhase=>SelectedProjectConfiguration?.SupplyPhase;
    /// <summary>Käytössä oleva syöttövaihe (1 tai 3).</summary>
    public int EffectiveSupplyPhase=>SelectedProjectConfiguration?.SupplyPhase ?? Settings.SupplyPhase ?? (ThreePhase?3:1);
    /// <summary>Onko käytössä kolme vaihetta.</summary>
    public bool IsThreePhase=>EffectiveSupplyPhase==3;
    /// <summary>Onko syöttövaihe asetettu (projektissa tai PC:n valinnassa).</summary>
    public bool HasSupplyPhase=>SelectedProjectConfiguration?.SupplyPhase!=null || Settings.SupplyPhase!=null;
    /// <summary>Projektin sähkömittari: "esp32", "testo", "shelly_pro_3em" tai null.</summary>
    public string? EffectiveElectricalMeter=>SelectedProjectConfiguration?.ElectricalMeter;
    /// <summary>PC lukee ESP32-mittasalkkua, kun se on valittu tai projektia ei ole.</summary>
    private bool UseEsp32=>EffectiveElectricalMeter=="esp32"||(!HasProject&&EffectiveElectricalMeter==null);
    /// <summary>PC lukee Shelly Pro 3EM:ää, kun se on valittu ja osoite on annettu.</summary>
    private bool UseShelly=>EffectiveElectricalMeter=="shelly_pro_3em"&&!string.IsNullOrWhiteSpace(ShellyHost);
    /// <summary>Sähkömittarin kuvaus käyttöliittymää varten.</summary>
    public string ElectricalMeterLabel=>SelectedProjectConfiguration is {} project
        ? project.ElectricalMeter==null ? "mittaria ei ole asetettu projektissa" : project.ElectricalMeterLabel+" (projektista)"
        : "mittaria ei ole asetettu";
    public string[] MeterChannelChoices=>new[]{"A / L1","B / L2","C / L3"};
    private int meterChannelIndex;
    public int MeterChannelIndex {get=>meterChannelIndex;set{if(Set(ref meterChannelIndex,Math.Clamp(value,0,2)))meterDraftDirty=true;}}
    public bool MeterChannelVisible=>ShellyHostEditorVisible&&SupplyPhase==1;
    public string[] MeterChoices=>ProjectConfiguration.ElectricalMeterChoices.Select(c=>c.Label).ToArray();
    private string electricalMeterChoice="Ei mittaria";
    private string shellyHostDraft="";
    private bool meterDraftDirty;
    private string? meterDraftProjectId;
    public string ElectricalMeterChoice{get=>electricalMeterChoice;set{if(Set(ref electricalMeterChoice,string.IsNullOrWhiteSpace(value)?"Ei mittaria":value)){meterDraftDirty=true;Changed(nameof(ShellyHostEditorVisible));Changed(nameof(MeterChannelVisible));}}}
    public string ShellyHostDraft{get=>shellyHostDraft;set{if(Set(ref shellyHostDraft,value??""))meterDraftDirty=true;}}
    public bool ShellyHostEditorVisible=>ProjectConfiguration.ElectricalMeterCode(ElectricalMeterChoice)=="shelly_pro_3em";
    public ObservableCollection<string> FoundShellyHosts {get;}=new();
    public string ShellyScanStatus {get;private set;}="";
    public bool ElectricalPhaseEstimate=>DisplayReading?.payload.GetValueOrDefault("_status_electrical_phase_estimate")==1;
    public string ElectricalPhaseNote=>ElectricalPhaseEstimate?Measurement.PhaseEstimateNote:"";
    /// <summary>Syöttövaiheen kuvaus käyttöliittymää varten.</summary>
    public string SupplyPhaseLabel=>SelectedProjectConfiguration?.SupplyPhase!=null
        ? $"{SelectedProjectConfiguration!.SupplyPhase} vaihetta (projektista)"
        : Settings.SupplyPhase!=null
            ? $"{Settings.SupplyPhase} vaihetta (paikallinen valinta)"
            : "syöttövaihetta ei ole asetettu";
    public string Manufacturer {get=>Settings.Compressor.Manufacturer;set{Settings.Compressor.Manufacturer=value;Save();Refresh();}}
    public string Model {get=>Settings.Compressor.Model;set{Settings.Compressor.Model=value;Save();Refresh();}}
    public string Displacement {get=>Settings.Compressor.DisplacementM3h?.ToString(System.Globalization.CultureInfo.GetCultureInfo("fi-FI"))??"";set{Settings.Compressor.DisplacementM3h=SensorRow.ParseNumber(value);Save();Refresh();}}
    /// <summary>Paikallisen kompressorin tyypin valinnat.</summary>
    public string[] CompressorTypeChoices=>CompressorTypes.Choices.Select(c=>c.Label).ToArray();
    /// <summary>Valittu kompressorityyppi valikon tekstinä.</summary>
    public string CompressorTypeChoice{
        get{
            var index=Array.FindIndex(CompressorTypes.Choices,c=>c.Value==Settings.Compressor.Type);
            return CompressorTypeChoices[index<0?CompressorTypes.Choices.Length-1:index];
        }
        set{
            var index=Array.IndexOf(CompressorTypeChoices,value);
            if(index<0)return;
            Settings.Compressor.Type=CompressorTypes.Choices[index].Value;Save();Refresh();
        }
    }
    /// <summary>Käytössä oleva volumetrinen hyötysuhde ja kompressorityyppi.</summary>
    public string VolumetricEfficiencyLabel=>Settings.Compressor.VolumetricEfficiency.ToString("0.00",System.Globalization.CultureInfo.GetCultureInfo("fi-FI"))+" · "+CompressorTypes.Label(Settings.Compressor.Type);
    public bool IsPaired=>!string.IsNullOrWhiteSpace(secrets.DeviceKey);
    public bool HasSourceData=>HasFreshSource;
    private bool HasFreshSource=>MeterFresh || EspPressureFresh || Rows.Any(r=>r.Channel.Value!=null && r.Link.Fresh(DateTimeOffset.UtcNow));
    /// <summary>
    /// Onko mittaus käynnissä.
    ///
    /// Käynnistystila tarkistetaan myös, jottei sovelluksen sulkeminen
    /// kysyisi mittauksen pysäyttämistä, kun mittaus ei ole alkanut.
    /// </summary>
    public bool Running=>started && !suspended && !diagnostics;
    /// <summary>
    /// Mittauksen tila yläpalkin tilariville.
    ///
    /// Näytteet jaetaan aina, kun sovellus on käynnissä ja projekti on
    /// valittu. Tallennusjakso on erillinen: se aloitetaan ja lopetetaan
    /// tallennuspainikkeella, ja tila näkyy selvästi.
    /// </summary>
    public string MeasurementStatus=>diagnostics ? "Diagnostiikka · ei tallennusta" : !ProjectReady ? "Odotetaan projektin asetuksia" : !HasFreshSource ? "Odotetaan anturidataa" : "Mittaus käynnissä · "+(recordingActive?"tallennus käynnissä":cloudSessionOpen?"ei tallenneta (jakso auki pilvessä)":"ei tallenneta")+" · "+(secrets.UserRemoved ? "pilvilähetys uloskirjauduttu" : !IsPaired ? "paritus puuttuu" : lastSuccessfulUpload is {} sent ? $"lähetetty {(int)(DateTimeOffset.UtcNow-sent).TotalSeconds} s sitten" : "automaattinen lähetys");
    /// <summary>
    /// Kertoo, jakaako PC tietoja juuri nyt.
    ///
    /// Tietoja jaetaan, kun viimeisin pilvilähetys onnistui alle kahden
    /// minuutin sisällä. Kohteen nimi on valitun projektin nimi, muuten
    /// PC:n oma laitetunnus.
    /// </summary>
    public string ShareStatus=>lastSuccessfulUpload is {} sent && DateTimeOffset.UtcNow-sent<TimeSpan.FromSeconds(120)
        ? "Jakaa tietoja nyt · "+(ChosenMeasurement?.Name ?? HardwareId)
        : "Ei jaa tietoja";
    public string TestoStatus=>lastTesto is {} t && DateTimeOffset.UtcNow-t<TimeSpan.FromSeconds(15) ? $"Yhdistetty · {Rows.Where(r=>r.Link.Fresh(DateTimeOffset.UtcNow)).Select(r=>r.Channel.Serial).Distinct().Count()} anturia" : "Ei tuoretta dataa";
    public string TestoDetail=>$"{activeHost}:54000 · "+(testoError ?? (testoVersion is {} v ? "Testo Smart "+v : "Odotetaan HTTP-vastausta"));
    private bool PowerFresh=>lastPower is {} p && DateTimeOffset.UtcNow-p<TimeSpan.FromSeconds(15);
    /// <summary>Shellyn osoite projektista (null, jos mittaria ei ole valittu).</summary>
    public string? ShellyHost=>SelectedProjectConfiguration?.ElectricalMeterHost;
    /// <summary>Onko Shellylta tuore lukema.</summary>
    private bool ShellyFresh=>lastShelly is {} s&&DateTimeOffset.UtcNow-s<TimeSpan.FromSeconds(15);
    /// <summary>Mittarin lukemat valitun mittarin mukaan. Testo ei käytä ESP32-pakettia.</summary>
    private PowerData? EffectivePower=>UseShelly?(ShellyFresh?shelly?.ToPowerData():null):UseEsp32?(PowerFresh?power:null):null;
    /// <summary>Onko käytössä olevalta sähkömittarilta tuore lukema.</summary>
    private bool MeterFresh=>UseShelly?ShellyFresh:UseEsp32&&PowerFresh;
    public string PowerStatus=>MeterFresh ? (MeterHasElectricalReading ? "Yhdistetty · "+(!HasSupplyPhase ? "syöttövaihetta ei ole asetettu" : IsThreePhase ? "3 vaihetta" : "L"+(SelectedProjectConfiguration?.ElectricalMeterChannel??1)) : "Yhdistetty · mittari lukee 0 A") : "Ei tuoretta mittausta";
    private string powerError="";
    // Mittarin lukema on raakaa mittaridataa, joten kojelauta näyttää sen
    // kertoimella skaalattuna: sama luku, jota laskenta käyttää.
    public string PowerDetail=>(UseShelly&&shellyError!="" ? shellyError! : !UseShelly&&powerError!="" ? powerError : MeterFresh ? (MeterHasElectricalReading ? $"Lähde {(UseShelly?(ShellyHost??"ei osoitetta"):(powerRemote??"ei lähdettä"))} · {Format(Measurement.DisplayElectricalPowerW(Current,SelectedProjectConfiguration?.ElectricalMeterFactor)/1000)} kW" : "Mittari lukee 0 A: laite on todennäköisesti pois päältä tai mittari ei ole asennettu mittaamaan. Syötä sähköteho käsin.") : UseShelly?"Odotetaan Shelly Pro 3EM:n HTTP-vastausta":EffectiveElectricalMeter=="testo"?"Odotetaan Teston pihtiamperimittaria":"Odotetaan ESP32:n broadcast-lähetystä")+(ElectricalPhaseEstimate?" · "+Measurement.PhaseEstimateNote:"");
    private string cloudStatus="Paritus puuttuu";public string CloudStatus {get=>cloudStatus;private set=>Set(ref cloudStatus,value);}
    private string cloudDetail="Kirjaudu tai syötä PC:n oma laiteavain";public string CloudDetail {get=>cloudDetail;private set=>Set(ref cloudDetail,value);}
    private string message="Valitse lämpötila-antureiden roolit ennen tulosten tulkintaa.";public string Message {get=>message;set=>Set(ref message,value);}
    private string hint="Ladataan anturitietoja…";public string Hint {get=>hint;private set=>Set(ref hint,value);}
    private string scanStatus="Haku tarkistaa vain valitun yksityisen /24-lähiverkon portin 54000.";public string ScanStatus {get=>scanStatus;set=>Set(ref scanStatus,value);}
    public bool NotScanning=>scan==null;
    public bool NotAuthenticating=>!authenticating;
    public string Clock=>TimeZoneInfo.ConvertTimeBySystemTimeZoneId(DateTimeOffset.UtcNow,"FLE Standard Time").ToString("dd.MM.yyyy HH:mm:ss")+" Kyiv";
    public string Low=>Value("p_low_barg");public string High=>Value("p_high_barg");public string Suction=>Value("t_suction_c");public string Liquid=>Value("t_liquid_c");
    // Payload sisältää raakan mittaridataa, joten kojelauta näyttää
    // skaalattu arvon: sama luku, jota laskenta käyttää (kerroin kerran
    // laskennassa ja näytössä, ei lähetettävässä datassa).
    public string Watts=>Format(Measurement.DisplayElectricalPowerW(DisplayReading,SelectedProjectConfiguration?.ElectricalMeterFactor)/1000);
    public string Cop{
        get {
            var value=DisplayReading?.calculated.GetValueOrDefault("cop");
            if(value==null) return Format(null);
            // Arviosta kerrotaan näkyvästi: käsinsyötetty virtaama tai
            // arvioitu/skaalattu sähköteho tekee COP:sta arvion.
            var hand=ManualRoles.Length>0;
            return Format(value)+(hand?" (käsin)":AirflowIsEstimated?" ARVIO":DisplayReading?.CopIsEstimate==true?" (arvio)":"");
        }
    }
    // Mittaus-välilehden tilarivi: samat arvot kuin tuloksissa, ei uutta laskentaa.
    // Teho on laskettu ilma- tai nestevirtaamasta; ilman virtaamaa se on "—".
    private bool LiveUsefulIsCooling {
        get {
            if(CanSelectHeatingMode)return !HeatingMode;
            return DisplayReading?.payload.GetValueOrDefault("evap_air_capacity_kw")!=null&&DisplayReading?.payload.GetValueOrDefault("cond_air_capacity_kw")==null;
        }
    }
    public bool ShowLiveStatusState=>CanSelectHeatingMode;
    public string LiveStatusState=>ilpOperatingState;
    public string LiveUsefulPowerLabel=>LiveUsefulIsCooling?"Jäähdytysteho":"Lämpöteho";
    public string LiveUsefulPower {
        get {
            var kw=DisplayReading?.payload.GetValueOrDefault(LiveUsefulIsCooling?"evap_air_capacity_kw":"cond_air_capacity_kw");
            if(kw==null)return "—";
            var hand=ManualRoles.Any(r=>r is "AirVolumeFlow" or "CondAirVolumeFlow" or "WaterFlow" or "CondWaterFlow");
            return Format(Math.Abs(kw.Value))+" kW"+(hand?" (käsin)":AirflowIsEstimated?" ARVIO":"");
        }
    }
    /// <summary>Arvion vaihteluväli (η 0,60–0,75) teholle ja COP:lle, tai syy, miksi arviota ei ole.</summary>
    public string LiveUsefulNote {
        get {
            var kw=DisplayReading?.payload.GetValueOrDefault(LiveUsefulIsCooling?"evap_air_capacity_kw":"cond_air_capacity_kw");
            if(AirflowEstimate is {} e&&kw!=null&&e.Value>0) {
                var power=Math.Abs(kw.Value);
                return "väli "+Format(power*e.Low/e.Value)+"–"+Format(power*e.High/e.Value)+" kW";
            }
            return kw==null&&AirflowEstimateReason is {} reason?"ei arviota: "+reason:"";
        }
    }
    public string LiveCopNote {
        get {
            var cop=DisplayReading?.calculated.GetValueOrDefault("cop");
            if(AirflowEstimate is {} e&&cop!=null&&e.Value>0)return "väli "+Format(cop*e.Low/e.Value)+"–"+Format(cop*e.High/e.Value);
            return cop==null&&AirflowEstimateReason is {} reason&&DisplayReading?.payload.GetValueOrDefault("electrical_power_w")!=null?"ei arviota: "+reason:"";
        }
    }
    public string LiveElectricalPower=>Watts=="—"?"—":Watts+" kW";
    public string CompressorCop{
        get {
            var value=DisplayReading?.calculated.GetValueOrDefault("compressor_cop");
            if(value==null)return Format(null);
            var hand=ManualRoles.Any(r=>r is "LowPressure" or "HighPressure" or "SuctionTemperature" or "DischargeTemperature" or "LiquidTemperature" or "ElectricalPower");
            return Format(value)+(hand?" (käsin)":"");
        }
    }
    public Dictionary<string,double?> LiveRoles {
        get {
            var values=Rows.Where(r=>r.Role!="None"&&IsRoleRelevant(r.Role)&&r.Link.Fresh(DateTimeOffset.UtcNow)).Select(r=>new KeyValuePair<string,double?>(r.Role,r.Channel.Value))
                .Concat(EspPressureInputs(DateTimeOffset.UtcNow).Select(i=>new KeyValuePair<string,double?>(i.Role,i.Channel.Value)))
                .Concat(projectInputs.Select(i=>new KeyValuePair<string,double?>(i.Role,i.Channel.Value)))
                .Concat(ActiveManualInputs.Select(m=>new KeyValuePair<string,double?>(m.Role.Id,m.Value)))
                .GroupBy(r=>r.Key).ToDictionary(g=>g.Key,g=>g.Last().Value);
        if(CurrentOutdoorAir() is {} outdoor)values["IlpOutdoorAmbientTemperature"]=outdoor.Value;
        return AlignIlpAirRoles(AlignIlpPressureRoles(values));
        }
    }
    private Dictionary<string,double?> AlignIlpAirRoles(Dictionary<string,double?> values) {
        if(!CanSelectHeatingMode||!HeatingMode)return values;
        var aligned=new Dictionary<string,double?>(values);
        foreach(var pair in new[]{("EvapAirInTemperature","CondAirInTemperature"),("EvapAirOutTemperature","CondAirOutTemperature"),("EvapAirInHumidity","CondAirInHumidity"),("EvapAirOutHumidity","CondAirOutHumidity")}) {
            var a=values.GetValueOrDefault(pair.Item1);var b=values.GetValueOrDefault(pair.Item2);
            aligned[pair.Item1]=b;aligned[pair.Item2]=a;
        }
        return aligned;
    }
    private Dictionary<string,double?> AlignIlpPressureRoles(Dictionary<string,double?> values) {
        if(SelectedProjectConfiguration?.IsAirHeatPump!=true)return values;
        if(!HeatingMode)return values;
        var aligned=new Dictionary<string,double?>(values);
        var low=values.GetValueOrDefault("LowPressure");var high=values.GetValueOrDefault("HighPressure");
        aligned["LowPressure"]=high;aligned["HighPressure"]=low;
        return aligned;
    }
    private Input[] AlignIlpAirInputs(IEnumerable<Input> inputs) {
        var list=inputs.ToArray();
        if(!CanSelectHeatingMode||!HeatingMode)return list;
        string Swap(string role)=>role switch {
            "EvapAirInTemperature"=>"CondAirInTemperature","EvapAirOutTemperature"=>"CondAirOutTemperature",
            "CondAirInTemperature"=>"EvapAirInTemperature","CondAirOutTemperature"=>"EvapAirOutTemperature",
            "EvapAirInHumidity"=>"CondAirInHumidity","EvapAirOutHumidity"=>"CondAirOutHumidity",
            "CondAirInHumidity"=>"EvapAirInHumidity","CondAirOutHumidity"=>"EvapAirOutHumidity",_=>role};
        return list.Select(i=>i with {Role=Swap(i.Role)}).ToArray();
    }
    private Input[] AlignIlpPipeInputs(IEnumerable<Input> inputs) {
        var list=inputs.ToArray();
        if(SelectedProjectConfiguration?.IsAirHeatPump!=true)return list;
        // Keep ESP32's raw T1–T4 channels stable in the outgoing sample.
        // Only this calculation copy changes semantic roles with the reversing valve.
        return list.Select(i=>i.Role switch {
            "SuctionTemperature" when HeatingMode=>i with {Role="DischargeTemperature"},
            "ExpansionOutTemperature" when HeatingMode=>i with {Role="LiquidTemperature"},
            "LiquidTemperature"=>i with {Role=HeatingMode?"EvapCoilTemperature":"CondCoilTemperature"},
            "DischargeTemperature"=>i with {Role=HeatingMode?"EvapAirOutTemperature":"CondAirOutTemperature"},
            _=>i
        }).ToArray();
    }
    private Input[] AlignIlpPressureInputs(IEnumerable<Input> inputs) {
        var list=inputs.ToArray();
        if(SelectedProjectConfiguration?.IsAirHeatPump!=true||!HeatingMode)return list;
        return list.Select(i=>i.Role switch {"LowPressure"=>i with {Role="HighPressure"},"HighPressure"=>i with {Role="LowPressure"},_=>i}).ToArray();
    }
    public PowerData? LivePower=>MeterFresh?EffectivePower:null;
    public int? SupplyPhase=>EffectiveSupplyPhase;
    public bool ElectricalEnabled=>SelectedProjectConfiguration?.ElectricalEnabled??true;
    public sealed record ResultLine(string Label,string Value);
    public IEnumerable<ResultLine> ResultLines {
        get {
            if(ElectricalEnabled){yield return new("Sähköteho",Watts+" kW");yield return new("COP",Cop);yield return new("Kompressorin COP",CompressorCop);}
            foreach(var metric in new[]{("Tulistus","superheat_c","K"),("Alijäähdytys","subcooling_c","K"),("Höyrystyminen","evap_saturation_c","°C"),("Lauhtuminen","cond_saturation_c","°C"),("Massavirta","mass_flow_kg_s","kg/s"),("Kylmäteho","cooling_capacity_kw","kW")})yield return new(metric.Item1,Format(DisplayReading?.calculated.GetValueOrDefault(metric.Item2),metric.Item2=="mass_flow_kg_s"?"0.0000":"0.00")+" "+metric.Item3);
            // Mittauksen luotettavuus: lähestymislämpötila, energiatasapainon
            // ristiintarkistus ja kylmäaineen määrän tila.
            var analysis=PerformanceAnalysis.Evaluate(DisplayReading,HeatingMode,EffectiveFluid);
            var evapMedium=AssessmentEngine.MediumLabel(SelectedProjectConfiguration?.EvapSide??"");
            var condMedium=AssessmentEngine.MediumLabel(SelectedProjectConfiguration?.CondSide??"");
            yield return new($"Lähestymislämpö höyrystin ({evapMedium})",Format(analysis.Approach.EvaporatorK)+" K");
            yield return new($"Lähestymislämpö lauhdutin ({condMedium})",Format(analysis.Approach.CondenserK)+" K");
            yield return new("Energiatasapainon poikkeama",analysis.Balance.DeviationPct is {} deviation?Format(deviation,"0.0")+" %":"—");
            yield return new("Kylmäaineen määrä",analysis.Charge.Undercharged?"vajaa":analysis.Charge.Overcharged?"ylitäyttynä":"tasossa");
        }
    }
    public string CalculationInfo=>DisplayReading is {} c ? $"Ylikuumeneminen {Format(c.calculated.GetValueOrDefault("superheat_c"))} K     Alijäähdytys {Format(c.calculated.GetValueOrDefault("subcooling_c"))} K\nMassavirta {Format(c.calculated.GetValueOrDefault("mass_flow_kg_s"),"0.0000")} kg/s     Kylmäteho {Format(c.calculated.GetValueOrDefault("cooling_capacity_kw"))} kW" : "Ei laskentatuloksia.";
    private string Value(string key)=>Format(DisplayReading?.payload.GetValueOrDefault(key));
    private static string Format(double? v,string pattern="0.00")=>v?.ToString(pattern,System.Globalization.CultureInfo.GetCultureInfo("fi-FI"))??"—";
    public Station(bool readOnlyDiagnostics=false) {
        diagnostics=readOnlyDiagnostics;
        Settings=Store.LoadSettings();Settings.SampleIntervalSeconds=Math.Clamp(Settings.SampleIntervalSeconds,.5,60);secrets=Store.LoadSecrets();pairedKeyAtStartup=secrets.DeviceKey;if(secrets.DeviceOwnerUserId=="" && secrets.UserId!="")secrets.DeviceOwnerUserId=secrets.UserId;intervalInput=new IntervalInput(Settings.SampleIntervalSeconds);measurementProvider=new UserOpenMeasurementProvider(cloud,()=>AccessToken());pending=Store.LoadQueue();HardwareId=Store.HardwareId;var crash=CrashRecovery.Read(Store.Root);if(crash.HasValue){CrashNotice="Edellinen käynnistys päättyi virheeseen"+(crash.Value.At is {} crashAt?" ("+crashAt.ToLocalTime().ToString("d.M.yyyy HH:mm")+")":"")+"."+(crash.Value.Message is {} crashMessage&&crashMessage!=""?" "+crashMessage:"")+" Mittaus jatkettiin automaattisesti.";CrashRecovery.Clear(Store.Root);}
        foreach(var role in Roles.All.Where(r=>r.Id!="None")){var id=role.Id;ManualInputs.Add(new ManualInput(role,()=>OnManualEdited(id)));}
        foreach(var value in ManualCalculated.All)ManualCalculatedInputs.Add(new ManualCalculatedInput(value,Refresh));
        activeHost=Settings.Host; roleStore=new LocalProbeRoleStore(Path.Combine(Store.Root,"probe-roles.json"));slotStore=new SlotStore(Path.Combine(Store.Root,"probe-slots.json"));measurementSelection=new LocalMeasurementSelectionStore(Path.Combine(Store.Root,"measurement-selection.json"));
        Subnets=TestoClient.LocalPrefixes();subnet=Subnets.FirstOrDefault(p=>Settings.Host.StartsWith(p+"."))??Subnets.FirstOrDefault()??"192.168.50";
        if(!Subnets.Contains(subnet)) Subnets=Subnets.Append(subnet).ToArray();
        if(IsPaired) {CloudStatus="Paritettu · automaattinen lähetys";CloudDetail=$"Jonossa {pending.Count} näytettä · mittaus alkaa anturidatasta";}
        timer.Tick+=async(_,_)=>await Tick();
        projectTimer.Tick+=async(_,_)=>await RefreshProject();
        assessmentTimer.Tick+=async(_,_)=>await RefreshServerAssessment();
    }
    public void Start() {if(started)return;started=true;timer.Start();projectTimer.Start();assessmentTimer.Start();_ = PollTesto();_ = ListenPower();_ = PollShelly();_ = CheckUpdateSilentlyAsync();_ = StartSessionAsync();}
    /// <summary>
    /// Käynnistyksen jälkeinen ketju: istunto, mittauslista ja mittausjakson jatko.
    /// </summary>
    private async Task StartSessionAsync() {
        if(diagnostics)return;
        try {
            if(HasUser)await RestoreSession();else await RefreshOpenMeasurements();
            await ResumeRecordingAfterRestart();
        } catch(Exception e){sessionError="Käynnistys: "+e.Message;Refresh();}
    }
    private void Save() {try{Store.SaveSettings(Settings);}catch(Exception e){Message="Asetusten tallennus epäonnistui: "+e.Message;}}
    public void ApplyHost() {activeHost=TestoClient.ValidateHost(Host);lastTesto=null;Save();Message="Testo-osoite vaihdettu: "+activeHost;}
    private async Task PollTesto() {
        while(!life.IsCancellationRequested) {
            var pollClock=System.Diagnostics.Stopwatch.StartNew();
            try {
                var host=activeHost;var live=await testo.Read(host,life.Token);
                if(host!=activeHost)continue;
                Observe(live);lastTesto=DateTimeOffset.UtcNow;testoVersion=live.AppVersion;testoError=null;
            } catch(OperationCanceledException) when(life.IsCancellationRequested){break;}
              catch(Exception e) {testoError=e is TaskCanceledException ? "HTTP-aikakatkaisu" : e is HttpRequestException ? "HTTP-yhteys epäonnistui" : e.Message;}
            try{await Task.Delay(TimeSpan.FromMilliseconds(Math.Max(0,1000-pollClock.Elapsed.TotalMilliseconds)),life.Token);}catch(OperationCanceledException){break;}
        }
    }
    /// <summary>
    /// Lukee Shelly Pro 3EM -mittarin lukemat lähiverkosta.
    ///
    /// Pollaus tehdään vain, kun projektissa on Shelly valittu sähkömittariksi
    /// ja sille on IP-osoite. Lukemat tulevat suoraan laitteelta, joten ne
    /// eivät riippu pilvipalvelusta.
    /// </summary>
    private async Task PollShelly() {
        while(!life.IsCancellationRequested) {
            var pollClock=System.Diagnostics.Stopwatch.StartNew();
            try {
                var host=UseShelly?ShellyHost:null;
                if(!string.IsNullOrWhiteSpace(host)) {
                    var data=await shellyClient.Read(host,life.Token);
                    if(host!=ShellyHost)continue;
                    shelly=data;lastShelly=data.HasMeasurement?DateTimeOffset.UtcNow:null;shellyError=data.HasMeasurement?null:"Sähkömittari vastaa, mutta kelvollisia mittausarvoja ei ole.";
                }
            } catch(OperationCanceledException) when(life.IsCancellationRequested){break;}
              catch(Exception e){shelly=null;lastShelly=null;shellyError=e is TaskCanceledException ? "HTTP-aikakatkaisu" : e is HttpRequestException ? "HTTP-yhteys epäonnistui" : e.Message;}
            try{await Task.Delay(TimeSpan.FromMilliseconds(Math.Max(0,1000-pollClock.Elapsed.TotalMilliseconds)),life.Token);}catch(OperationCanceledException){break;}
        }
    }
    /// <summary>Testo-mittarilla pihdin sähkökanava saa sähköroolin. Muuten null.</summary>
    private string? TestoElectricalRole(Channel channel)=>EffectiveElectricalMeter=="testo"?Channel.TestoElectricalRole(channel.Kind):null;
    private void Observe(LiveData live) {
        var now=DateTimeOffset.UtcNow;var seen=new HashSet<string>();
        foreach(var c in live.Channels) {
            seen.Add(c.Key);var row=Rows.FirstOrDefault(r=>r.Key==c.Key);
            if(row==null) {
                var stored=roleStore.RoleFor(c); var role=stored ?? c.DefaultRole; if(stored==null && role=="None") role=TestoElectricalRole(c)??"None"; if(stored==null && roleStore.IsRoleAssigned(role)) role="None";
                if(!Roles.All.Any(r=>r.Id==role && (r.Id=="None" || r.Kind==c.Kind)))role="None";
                if(role!="None" && Rows.Any(r=>r.Role==role)) { if(stored==null)role="None"; else {editing=true;try{foreach(var other in Rows.Where(r=>r.Role==role))other.Role="None";}finally{editing=false;}} }
                row=new SensorRow(c,role,Settings.Areas.GetValueOrDefault(c.Key,""),OnEdit){RoleAllowed=IsRoleRelevant};Rows.Add(row);
                // Default roles only fill unowned slots; never overwrite another serial.
                if(stored==null && role!="None")roleStore.Assign(c,role);
            } else if(row.Role=="None" && roleStore.RoleFor(c)==null) {
                var electrical=TestoElectricalRole(c);
                if(electrical!=null && !roleStore.IsRoleAssigned(electrical) && !Rows.Any(r=>r.Role==electrical)) row.Role=electrical;
            }
            row.Update(SensorRow.Normalize(c,row.Role),now);
        }
        foreach(var r in Rows.Where(r=>!seen.Contains(r.Key)))r.Link.Observe(false,now);
        // Taulukko päivitetään käyttöliittymän säikeellä, koska anturit
        // tulevat taustasäikeeltä.
        OnUiThread(SyncSlotRows);
    }
    /// <summary>
    /// Mittauspaikkojen taulukko kokoonpanon mukaan.
    ///
    /// Taulukko päivittyy, kun kokoonpano tai anturikanavat muuttuvat.
    /// Muuten taulukkoa ei kosketa, jottei käyttäjän valinta hyppää.
    /// </summary>
    private string slotRowsSignature="";
    private void SyncSlotRows() {
        var setup=SelectedProjectConfiguration?.Setup;
        var multi=setup is {IsMulti:true};
        var signature=(setup==null?"":setup.Mode+"|"+setup.Compressors+"|"+setup.Evaporators+"|"+string.Join(";",setup.Slots.Select(s=>s.Id+"="+s.Label+"="+s.Key)))+"#"+string.Join(";",Rows.Select(r=>r.Channel.Model+"|"+r.Channel.Serial+"|"+r.Channel.Name));
        if(signature==slotRowsSignature)return;
        slotRowsSignature=signature;
        SlotRows.Clear();
        if(!multi||setup==null)return;
        foreach(var slot in setup.Slots) {
            var options=new List<SlotChannelOption>{new("","Ei sidottu")};
            var kind=MeasurementSetup.KindFor(slot.Position);
            foreach(var row in Rows) {
                // Painepaikkaan sidotaan vain painekanava ja lämpötilapaikkaan
                // lämpötilakanava, jotta väärät mittarit eivät kelpaa.
                if(kind!=Kind.Unknown&&row.Channel.Kind!=kind)continue;
                options.Add(new(SlotStore.ChannelId(row.Channel),row.Source+" · "+row.Name));
            }
            var slotRow=new SlotRow(slot,options);
            if(slotStore.TryGet(slot.Id,out var bound)&&bound!=null) {
                var id=SlotStore.ChannelId(bound);
                if(options.Any(o=>o.Id==id))slotRow.SelectedChannelId=id;
            }
            slotRow.BindingChanged=OnSlotBindingChanged;
            SlotRows.Add(slotRow);
        }
    }
    /// <summary>Tallentaa käyttäjän valinnan sidontana heti.</summary>
    private void OnSlotBindingChanged(SlotRow row,string? channelId) {
        try {
            if(string.IsNullOrWhiteSpace(channelId))slotStore.Unbind(row.Id);
            else {
                var channel=Rows.Select(r=>r.Channel).FirstOrDefault(c=>SlotStore.ChannelId(c)==channelId);
                if(channel==null){slotStore.Unbind(row.Id);Message="Anturikanavaa ei löytynyt.";Refresh();return;}
                slotStore.Bind(row.Id,channel);
            }
            Message="Mittauspaikka "+row.Label+" sidottu.";
        } catch(Exception e){Message="Sidonnan tallennus epäonnistui: "+e.Message;}
        Refresh();
    }
    /// <summary>
    /// Monipisteisen kokoonpanon paikkojen arvot mittauspakettiin.
    ///
    /// Arvo otetaan sidotusta anturikanavasta. Jos sidontaa ei ole, kanava ei
    /// ole tuore tai arvoa ei ole, jää paikko arvottomaksi.
    /// </summary>
    private List<(SetupSlot Slot,double Value)> SlotValues(DateTimeOffset now) {
        var result=new List<(SetupSlot,double)>();
        var setup=SelectedProjectConfiguration?.Setup;
        if(setup is not {IsMulti:true} s)return result;
        foreach(var slot in s.Slots) {
            if(!slotStore.TryGet(slot.Id,out var bound)||bound==null)continue;
            var row=Rows.FirstOrDefault(r=>r.Channel.Model==bound.Model&&r.Channel.Serial==bound.Serial&&r.Channel.Name==bound.Name);
            if(row==null||!row.Link.Fresh(now)||row.Channel.Value is not {} value)continue;
            result.Add((slot,value));
        }
        return result;
    }
    /// <summary>Paikkojen mittausavaimet kanavakohtaisesti (pilven rooliraporttia varten).</summary>
    private Dictionary<string,string> SlotKeys() {
        var result=new Dictionary<string,string>();
        var setup=SelectedProjectConfiguration?.Setup;
        if(setup is not {IsMulti:true} s)return result;
        foreach(var slot in s.Slots) {
            if(!slotStore.TryGet(slot.Id,out var bound)||bound==null)continue;
            result[SlotStore.ChannelId(bound)]=slot.Key;
        }
        return result;
    }
    private void OnEdit(SensorRow row) {
        if(editing)return;editing=true;
        try {
            if(row.Role!="None")foreach(var other in Rows.Where(r=>r!=row && r.Role==row.Role)) {other.Role="None";}
            Settings.Areas[row.Key]=row.Area;roleStore.Assign(row.Channel,row.Role);
            // Rooli määrää yksikön: nestevirtaus on l/min, ilmavirtaus m3/h.
            row.NormalizeChannel();
            if(row.Area!="" && SensorRow.ParseNumber(row.Area) is not >0)Message="Ilmakanavan poikkipinta-alan on oltava positiivinen luku (m²).";
            Save();
        } finally{editing=false;}
    }
    /// Onko ESP32-pääyksikön data tuore ja käyttökelpoinen: paine tai pelkkä lämpötila riittää.
    private bool EspPressureFresh=>lastEspPressure is {} seen && DateTimeOffset.UtcNow-seen<TimeSpan.FromSeconds(15) && espPressure is {} parsed && parsed.HasEspValue;
    /// Teston painekanava tai sidottu painepaikka voittaa ESP32:n samalla puolella.
    private bool TestoPressureAssigned(string role) {
        if(Rows.Any(r=>r.Role==role && r.Channel.Kind==Kind.Pressure)) return true;
        var position=role=="LowPressure"?"pressure_low":role=="HighPressure"?"pressure_high":null;
        var setup=SelectedProjectConfiguration?.Setup;
        if(position==null||setup==null) return false;
        foreach(var slot in setup.Slots) {
            if(slot.Position!=position) continue;
            if(slotStore.TryGet(slot.Id,out var bound)&&bound!=null) return true;
        }
        return false;
    }
    /// Teston lämpötilakanava tai sidottu paikka voittaa ESP32:n samassa pisteessä.
    private bool TestoTemperatureAssigned(string role) {
        if(Rows.Any(r=>r.Role==role && r.Channel.Kind==Kind.Temperature)) return true;
        var positions=role switch {
            "SuctionTemperature"=>new[]{"suction_line","suction_header"},
            "DischargeTemperature"=>new[]{"discharge_line"},
            "LiquidTemperature"=>new[]{"liquid_line"},
            "EvapInTemperature" or "EvapAirInTemperature"=>new[]{"evap_in"},
            "EvapOutTemperature" or "EvapAirOutTemperature"=>new[]{"evap_out"},
            _=>Array.Empty<string>()
        };
        var setup=SelectedProjectConfiguration?.Setup;
        if(positions.Length==0||setup==null) return false;
        foreach(var slot in setup.Slots) {
            if(!positions.Contains(slot.Position)) continue;
            if(slotStore.TryGet(slot.Id,out var bound)&&bound!=null) return true;
        }
        return false;
    }
    /// ESP32:n paineet ja lämpötilat mittaukseksi, kun Testo ei mittaa kyseistä pistettä.
    private IEnumerable<Input> EspPressureInputs(DateTimeOffset now) {
        if(lastEspPressure is not {} seen || now-seen>TimeSpan.FromSeconds(15) || espPressure==null) return Array.Empty<Input>();
        var pressures=EspPressureRelay.Inputs(TestoPressureAssigned("LowPressure"),TestoPressureAssigned("HighPressure"),MeasuresHighPressure,espPressure.EspLowBarG,espPressure.EspHighBarG);
        var temps=EspPressureRelay.TemperatureInputs(TestoTemperatureAssigned,SelectedProjectConfiguration?.EvapSide,SelectedProjectConfiguration?.CondSide,espPressure.EspSuctionC,espPressure.EspDischargeC,espPressure.EspExpansionOutC,espPressure.EspLiquidC,espPressure.EspEvapInC,espPressure.EspEvapOutC,espPressure.EspCondInC,espPressure.EspCondOutC,SelectedProjectConfiguration?.IsAirHeatPump==true);
        return pressures.Concat(temps);
    }
    private async Task ListenPower() {
        try {
            udp=new UdpClient(AddressFamily.InterNetwork);udp.Client.SetSocketOption(SocketOptionLevel.Socket,SocketOptionName.ReuseAddress,true);udp.Client.Bind(new IPEndPoint(IPAddress.Any,47811));
            while(!life.IsCancellationRequested) {
                var packet=await udp.ReceiveAsync(life.Token);
                // Restrict the listener to private LAN/loopback senders and small telemetry packets.
                try {TestoClient.ValidateHost(packet.RemoteEndPoint.Address.ToString());}catch(FormatException){continue;}
                if(packet.Buffer.Length>8192)continue;
                try {
                    var parsed=PowerData.Parse(Encoding.UTF8.GetString(packet.Buffer));
                    // Sähkö ja paine voivat tulla eri lähettäjiltä samaan porttiin.
                    // Painepaketti ei korvaa tehomittarin lukemaa eikä päinvastoin.
                    if(parsed.HasElectrical){power=parsed;lastPower=DateTimeOffset.UtcNow;powerRemote=packet.RemoteEndPoint.Address.ToString();}
                    if(parsed.HasPressure){espPressure=parsed;lastEspPressure=DateTimeOffset.UtcNow;}
                    powerError="";
                }
                catch(Exception e) when(e is JsonException or FormatException){powerError="Virheellinen ESP32:n UDP-paketti; odotetaan uutta.";}
            }
        }catch(OperationCanceledException){}catch(ObjectDisposedException){}catch(Exception e){powerError="UDP-kuuntelu epäonnistui: "+e.Message;}
    }
    /// <summary>
    /// Mittauskierros: uudet lukemat, analyysi, tallennus ja lähetys.
    ///
    /// Yksittäinen virhe ei saa kaatautta sovellusta. Poikkeus näytetään
    /// käyttöliittymässä ja seuraava kierros jatkuu normaalisti.
    /// </summary>
    /// <summary>
    /// Seuraa käynnistystä ja arvojen vakautta.
    ///
    /// Ensimmäinen näyte, joka on jo käynnissä, ei käynnistä kolmen
    /// minuutin odotusta. Seisonta-käynti-siirtymä käynnistää sen.
    /// </summary>
    private void ObserveSettle(DateTimeOffset now) {
        var reading=DisplayReading;
        var suctionMeasured=reading!=null&&!ManualRoles.Contains("LowPressure");
        var compressor=EffectiveCompressor;
        var run=reading==null?UnitRunState.Unknown:UnitRun.Classify(reading.payload,reading.calculated,SelectedProjectConfiguration?.PumpDown??false,measuredSuction:suctionMeasured,ratedCurrentA:compressor.RatedCurrentA,ratedPowerW:compressor.NominalPowerW());
        var running=run==UnitRunState.Running;
        if(!settleSeen)settleSeen=true;
        else if(running&&!settleWasRunning){settleRequireRun=true;settleRunStarted=now;settlePoints.Clear();}
        else if(!running){settleRequireRun=false;settleRunStarted=null;settlePoints.Clear();}
        settleWasRunning=running;
        if(running&&reading!=null) {
            var payload=reading.payload;
            settlePoints.Add(new(now,payload.GetValueOrDefault("p_low_barg"),payload.GetValueOrDefault("p_high_barg"),payload.GetValueOrDefault("t_suction_c"),payload.GetValueOrDefault("t_liquid_c")));
            var keep=now-DiagnosisSettle.MaxWait;
            settlePoints.RemoveAll(p=>p.At<keep);
        }
        settle=DiagnosisSettle.Judge(settlePoints,now,running,settleRequireRun,settleRunStarted);
    }
    private async Task Tick() {
        try {await TickCore();}
        catch(Exception e) {Message="Mittaus päivittyi virheeseen: "+e.Message;try{Refresh();}catch{}}
    }
    private async Task TickCore() {
        var now=DateTimeOffset.UtcNow;
        if(!diagnostics && !refreshingSession && HasUser && (lastSessionCheck==null || now-lastSessionCheck>TimeSpan.FromMinutes(1)))_ = RestoreSession();
        // Laskennan väliaineet, korjausarvot ja sähkömittarin kerroin tulevat
        // projektista, joten COP on sama luku kuin verkkosovelluksessa.
        var evapMedium=SelectedProjectConfiguration?.EvapSide;
        var condMedium=SelectedProjectConfiguration?.CondSide;
        var mediumOverrides=SelectedProjectConfiguration?.MediumOverrides??MediumOverrides.Default;
        var meterFactor=SelectedProjectConfiguration?.ElectricalMeterFactor??1;
        foreach(var r in Rows){r.Link.Expire(now);r.Refresh();}
        var measured=Rows.Where(r=>(ElectricalEnabled || r.Role!="ElectricalPower")&&IsRoleRelevant(r.Role)).Select(r=>r.Input(now)).Concat(EspPressureInputs(now)).ToArray();
        DetectIlpOperatingState(measured);
        UpdateAirflowEstimate(measured,now);
        var alignedPressure=AlignIlpPressureInputs(measured);
        Current=engine.Build(HardwareId,measured,ElectricalEnabled && MeterFresh && (!HasProject || SelectedProjectConfiguration?.SupplyPhase!=null) ? EffectivePower : null,EffectiveThreePhase,EffectiveFluid,EffectiveCompressor,now,out var partial,MeasuresHighPressure,HeatingMode,EffectiveElectricalMeter,SlotValues(now),evapMedium,condMedium,mediumOverrides,meterFactor,SelectedProjectConfiguration?.ElectricalMeterChannel??1);
        if(CanSelectHeatingMode){Current.payload["_status_operating_mode"]=HeatingMode?1:0;Current.payload["_status_defrost"]=ilpOperatingState=="SULATUS"?1:0;}
        AttachVacuumPayload(Current,measured);
        analysisReading=engine.Build(HardwareId,WithOutdoorAirEstimate(alignedPressure,AlignIlpPipeInputs(AlignIlpAirInputs(alignedPressure))),ElectricalEnabled && MeterFresh && (!HasProject || SelectedProjectConfiguration?.SupplyPhase!=null) ? EffectivePower : null,EffectiveThreePhase,EffectiveFluid,EffectiveCompressor,now,out _,MeasuresHighPressure,HeatingMode,EffectiveElectricalMeter,SlotValues(now),evapMedium,condMedium,mediumOverrides,meterFactor,SelectedProjectConfiguration?.ElectricalMeterChannel??1);
        var manual=ActiveManualInputs.ToArray();var manualCalculated=ActiveManualCalculated.ToArray();
        // Käsinarvot koskevat vain analyysiä. Lähetettava näyte (Current) pidetään
        // puhtaana, jotta käsinarvo ei päätyisi anturimittauksena pilveen.
        // Projektin käsin tallennetut arvot täydentävät antureita: ne tulevat
        // ensin, joten käyttäjän sovellukseen syöttämä arvo voittaa ne.
        var projectManual=ProjectManualInputs(now);projectInputs=projectManual;
        if(manual.Length>0||manualCalculated.Length>0||projectManual.Count>0){
            var analysisInputs=alignedPressure.Concat(projectManual).Concat(manual.Select(m=>m.AsInput())).ToArray();
            analysisReading=engine.Build(HardwareId,WithOutdoorAirEstimate(analysisInputs,AlignIlpPipeInputs(AlignIlpAirInputs(analysisInputs))),ElectricalEnabled&&MeterFresh&&(!HasProject||SupplyPhase!=null)?EffectivePower:null,EffectiveThreePhase,EffectiveFluid,EffectiveCompressor,now,out _,MeasuresHighPressure,HeatingMode,EffectiveElectricalMeter,SlotValues(now),evapMedium,condMedium,mediumOverrides,meterFactor,SelectedProjectConfiguration?.ElectricalMeterChannel??1);
        }
        if(manualCalculated.Length>0)ManualCalculated.Apply(analysisReading,manualCalculated.ToDictionary(m=>m.Key,m=>m.Value));
        // Lähetettävä näyte ei saa käsinarvoja payloadiin, mutta lasketut
        // kentät tulevat samasta analyysistä. Muuten pilvi näkee tulistuksen
        // ja COP:n tyhjinä, vaikka kaavio laskee ne.
        if(!ReferenceEquals(analysisReading,Current))Current=Measurement.WithCalculatedFrom(Current,analysisReading);
        ObserveSettle(now);
        if(HasProject&&string.IsNullOrEmpty(EffectiveElectricalMeter))Measurement.HideElectricalCard(Current.payload);
        else Current.payload["_status_electrical_enabled"]=ElectricalEnabled?1:0;
        RecordPressureTestSample(now,Current);
        ObserveLiveTrend(now);
        Hint=partial;Refresh();
        if(RecordingActive&&LiveMeasurementPolicy.CanCapture(suspended,diagnostics,HasFreshSource && ProjectReady) && sampleCadence.IsDue(sampleClock.Elapsed)) {
            try {
                // Jono täyttyy vain, jos pilvi ei ole tavoitettavissa. Mittaus
                // jatkuu silti: vanhimmat odottavat lukemat hylätään, jotta
                // prosessin tappio ei katkaise mittausjaksoa.
                if(pending.Count>=50000) {
                    var excess=pending.Count-49000;
                    pending.RemoveRange(0,excess);
                    droppedSamples+=excess;
                }
                Store.Archive(Current);pending.Add(new PendingSample(ChosenMeasurement?.Id,Current));Store.SaveQueue(pending);lastCapture=now;sampleCadence.MarkCaptured(sampleClock.Elapsed,Settings.SampleIntervalSeconds);capturedSamples++;recentSamples.Enqueue(Current.recorded_at);while(recentSamples.Count>6)recentSamples.Dequeue();SampleCaptured?.Invoke(Current);
                Message=$"Mittaus tallennettu · jonossa {pending.Count} näytettä · "+(IsPaired ? "automaattinen lähetys" : "parita PC pilvilähetystä varten");
            } catch(Exception e){Message="Mittaus keskeytyi: "+e.Message;Refresh();return;}
        }
        if(!sending && !authenticating && (lastUpload==null || now-lastUpload>=TimeSpan.FromSeconds(UploadIntervalSeconds))) {
            // Tallennusjakson aikana näytteet lähetetään projektiin ja
            // tallennetaan historiaan. Jakson ulkopuolella lähetetään vain
            // live-lukema harvempin, eikä lukemia tallenneta projektiin.
            if(RecordingActive) {
                if(LiveMeasurementPolicy.CanUpload(suspended,diagnostics,IsPaired && !secrets.UserRemoved))await Flush();
            } else await SendLive(now);
        }
    }
    /// Live-lähetys tallennusjakson ulkopuolella.
    ///
    /// Lukema näkyy pilvessä, mutta sitä ei kopioida projektiin. Näin
    /// historiaan päätyvät vain ne lukemat, jotka käyttäjä on tallennanut.
    private async Task SendLive(DateTimeOffset now) {
        if(suspended||diagnostics||!IsPaired||secrets.UserRemoved)return;
        if(!LiveMeasurementPolicy.CanCapture(suspended,diagnostics,HasFreshSource && ProjectReady))return;
        if(lastLiveUpload!=null && now-lastLiveUpload<TimeSpan.FromSeconds(LiveIntervalSeconds))return;
        var reading=Current;if(reading==null)return;
        lastLiveUpload=now;lastUpload=now;sending=true;
        try {
            await IngestAsync(new List<Reading>{reading},ChosenMeasurement?.Id,null,true);
            lastSuccessfulUpload=DateTimeOffset.UtcNow;
            CloudStatus="Live-lähetys toimii";CloudDetail="Lukema lähetetään pilveen, mutta sitä ei tallenneta projektiin. Aloita tallennus, jotta historia syntyy.";
        } catch(Exception e){CloudStatus="Live-lähetys epäonnistui";CloudDetail=e.Message;}
        finally{sending=false;Refresh();}
    }
    /// Lähettää näytteet pilveen käyttäjän tunnuksella.
    ///
    /// Palvelin vaatii kirjautuneen käyttäjän: pelkkä laiteavain ei riitä.
    /// Hylätty tunnus (401) uudistetaan kerran ja lähetys yritetään uudelleen.
    private async Task<JsonElement> IngestAsync(List<Reading> readings,string? projectId,List<ProbeRoleReport>? probeRoles,bool liveOnly=false) {
        var token=await AccessToken();
        try {
            return await cloud.Ingest(HardwareId,secrets.DeviceKey,readings,life.Token,projectId,probeRoles,liveOnly,token);
        }
        catch(IngestHttpException rejected) when(rejected.StatusCode==System.Net.HttpStatusCode.Unauthorized) {
            var fresh=await AccessToken(forceRefresh:true);
            return await cloud.Ingest(HardwareId,secrets.DeviceKey,readings,life.Token,projectId,probeRoles,liveOnly,fresh);
        }
    }
    private void WriteIngestDiagnostics(bool success,string? error=null) {
        try {
            Store.WriteIngestDiagnostics(new {hardware_id=HardwareId,firmware_version=Measurement.Version,application_started_at=startedAt.ToString("O"),observed_at=DateTimeOffset.UtcNow.ToString("O"),automatic=true,paused=suspended,refrigerant=EffectiveFluid,project_selected=HasProject,project_ready=ProjectReady,has_saved_user=HasUser,pairing_unchanged=PairingUnchanged,sample_interval_seconds=Settings.SampleIntervalSeconds,upload_interval_seconds=UploadIntervalSeconds,testo_poll_seconds=1,captured_samples_this_run=capturedSamples,recent_sample_timestamps=recentSamples.ToArray(),success,http_status=cloud.LastIngestResponse?.Status,response_body=cloud.LastIngestResponse?.Body,error,successful_uploads_this_run=successfulUploads,accepted_samples_this_run=acceptedSamples,pending_samples=pending.Count});
        }catch(Exception e){Message="Lähetysdiagnostiikan tallennus epäonnistui: "+e.Message;}
    }
    private async Task Flush() {
        if(pending.Count==0)return;
        lastUpload=DateTimeOffset.UtcNow;
        if(!IsPaired){CloudStatus="Paritus puuttuu";CloudDetail="Näytteet säilyvät jonossa. Kirjaudu tai syötä PC:n oma avain.";return;}
        sending=true;
        try {
            var batch=pending.Take(100).ToList();
            // Anturiroolit mukana: pilvi näyttää saman roolin verkkokäyttöliittymässä
            // heti, kun rooli vaihtuu tässä ohjelmassa.
            var probeRoles=Measurement.ProbeRoleReports(Rows.Select(r=>r.Input(DateTimeOffset.UtcNow)),SlotKeys());
            // Näytteet lähetetään omaan projektiinsa: jokainen näyte tietää
            // mihin projektiin se kuului tallennushetkellä. Näin offline-
            // jonosta synkkitty näyte osuu oikeaan projektiin.
            var groups=batch.GroupBy(s=>s.ProjectId).ToList();
            var accepted=0;
            JsonElement res;
            foreach(var group in groups) {
            try {
                // Projektitunnus mukana: palvelin liittää tämän laitteen
                // valittuun projektiin ja kopioii lukemat projektin näkymään.
                res=await IngestAsync(group.Select(s=>s.Reading).ToList(),group.Key,probeRoles);
            }
            catch(IngestHttpException rejected) when(group.Key!=null&&(rejected.StatusCode==System.Net.HttpStatusCode.Forbidden||rejected.StatusCode==System.Net.HttpStatusCode.NotFound)) {
                // Projekti ei kuulu tälle laitteelle: lähetetään ilman sitä,
                // jottei näytteet jää jonoon turhaan.
                res=await IngestAsync(group.Select(s=>s.Reading).ToList(),null,probeRoles);
            }
            if(!res.TryGetProperty("accepted",out var count) || count.GetInt32()!=group.Count())throw new IOException("Palvelin ei vahvistanut kaikkia näytteitä; jono säilytetään.");
            accepted+=count.GetInt32();
            }
            pending.RemoveRange(0,batch.Count);Store.SaveQueue(pending);
            lastSuccessfulUpload=DateTimeOffset.UtcNow;successfulUploads++;acceptedSamples+=accepted;
            CloudStatus="Automaattinen lähetys toimii";CloudDetail=$"HTTP {cloud.LastIngestResponse?.Status} · {accepted} hyväksytty · jonossa {pending.Count}";
            WriteIngestDiagnostics(true);
        }catch(Exception e){CloudStatus="Lähetys epäonnistui";CloudDetail=e.Message+(e is IngestHttpException ingest ? " "+ingest.ResponseBody : "");WriteIngestDiagnostics(false,e.Message);}
        finally{sending=false;Refresh();}
    }
    public async Task Scan() {
        if(scan!=null)return;scan=CancellationTokenSource.CreateLinkedTokenSource(life.Token);FoundHosts.Clear();Refresh();
        try {
            ScanStatus="Haetaan Testo Smartia verkosta "+Subnet+".0/24…";
            var found=await testo.Scan(Subnet,scan.Token,new Progress<int>(n=>ScanStatus=$"Haetaan {Subnet}.0/24 · {n}/254 osoitetta"));
            foreach(var candidate in found)FoundHosts.Add(candidate);
            ScanStatus=found.Length==0
                ? "Testo Smartia ei löytynyt. Pidä sovellus auki ja tarkista Wi-Fi, lähiverkkolupa ja asiakaseristys."
                : found.Length==1
                    ? $"Löytyi Testo Smart -palvelin ({found[0].Label})."
                    : $"Löytyi {found.Length} Testo Smart -palvelinta. Valitse oikea anturien perusteella: samassa verkkossa voi olla useita Testo Smart -sovelluksia.";
        }catch(OperationCanceledException){ScanStatus="Verkkohaku peruttiin.";}catch(Exception e){ScanStatus=e.Message;}
        finally{scan.Dispose();scan=null;Refresh();}
    }
    public void CancelScan()=>scan?.Cancel();
    /// <summary>
    /// Kirjaa käyttäjän sisään ja parittaa PC:n bc-smartappiin.
    ///
    /// Kirjautuminen onnistuu myös käynnissä olevan mittauksen aikana:
    /// näytteiden ajoa ei tauoteta, joten käyttäjä ei tarvitse erillistä
    /// tauotuspainikkeita.
    /// </summary>
    public async Task Login(string email,string password) {
        if(sending)throw new InvalidOperationException("Lähetys on käynnissä. Yritä hetken kuluttua uudelleen.");
        authenticating=true;Refresh();
        try {
            JsonElement auth;
            try {
                auth=await cloud.Request(HttpMethod.Post,"/auth/v1/token?grant_type=password",new {email=email.Trim(),password},ct:life.Token);
            } catch(HttpRequestException e) when(e.StatusCode==System.Net.HttpStatusCode.BadRequest||e.StatusCode==System.Net.HttpStatusCode.Unauthorized) {
                throw new InvalidOperationException("Sähköposti tai salasana on väärin. Tarkista tunnukset ja yritä uudelleen.",e);
            }
            var user=auth.GetProperty("user").GetProperty("id").GetString()!;
            if(secrets.DeviceOwnerUserId!="" && secrets.DeviceOwnerUserId!=user && pending.Count>0)throw new InvalidOperationException("Jonossa on edellisen käyttäjän näytteitä. Lähetä ne vanhalla tilillä ensin.");
            var token=auth.GetProperty("access_token").GetString()!;
            if(secrets.DeviceKey!="" && secrets.DeviceOwnerUserId!="" && secrets.DeviceOwnerUserId!=user)throw new InvalidOperationException("PC on paritettu toiselle käyttäjälle. Nykyistä laiteavainta ei vaihdettu.");
            if(secrets.DeviceKey=="") {
                var reg=await cloud.Request(HttpMethod.Post,"/rest/v1/rpc/r1_register_device",new {p_hardware_id=HardwareId,p_name="R1 Mittari PC · "+Environment.MachineName,p_firmware_version=Measurement.Version},token:token,ct:life.Token);
                var key=reg.GetProperty("device_key").GetString()!;
                if(!System.Text.RegularExpressions.Regex.IsMatch(key,"^[a-fA-F0-9]{64}$"))throw new FormatException("Rekisteröinti ei palauttanut kelvollista laiteavainta.");
                secrets.DeviceKey=key;secrets.DeviceId=reg.GetProperty("device_id").GetString()!;
            }
            secrets.UserId=user;secrets.DeviceOwnerUserId=user;secrets.Email=email.Trim();secrets.UserRemoved=false;secrets.AccessToken=token;secrets.RefreshToken=auth.GetProperty("refresh_token").GetString()!;secrets.ExpiresAt=DateTimeOffset.UtcNow.AddSeconds(auth.GetProperty("expires_in").GetInt32()-60);
            Store.SaveSecrets(secrets);CloudStatus="PC paritettu · automaattinen lähetys";CloudDetail="Mittaus ja lähetys käynnistyvät anturidatasta automaattisesti.";lastUpload=null;EnsureAutoStart();
            await RefreshProjects();await RefreshOpenMeasurements();Message="Kirjautuminen ja PC:n paritus onnistuivat. Tabletin laiteidentiteettiä ei muutettu.";
        } finally{authenticating=false;Refresh();}
    }
    public void ManualKey(string key) {
        if(sending)throw new InvalidOperationException("Lähetys on käynnissä. Yritä hetken kuluttua uudelleen.");
        if(pending.Count>0 && secrets.DeviceKey!="" && secrets.DeviceKey!=key.Trim())throw new InvalidOperationException("Lähetä nykyinen jono ennen avaimen vaihtoa.");
        key=key.Trim();if(!System.Text.RegularExpressions.Regex.IsMatch(key,"^[a-fA-F0-9]{64}$"))throw new FormatException("Laiteavaimen on oltava 64 heksamerkkiä.");
        secrets.DeviceKey=key;Store.SaveSecrets(secrets);CloudStatus="Avain tallennettu · ei vielä testattu";CloudDetail="Automaattinen lähetys alkaa anturidatasta. PC:n laitetunnuksen on vastattava rekisteriä.";lastUpload=null;Refresh();
    }
    public async Task RePair() {
        if(sending)throw new InvalidOperationException("Lähetys on käynnissä. Yritä hetken kuluttua uudelleen.");
        var token=await AccessToken();
        var reg=await cloud.Request(HttpMethod.Post,"/rest/v1/rpc/r1_register_device",new {p_hardware_id=HardwareId,p_name="R1 Mittari PC · "+Environment.MachineName,p_firmware_version=Measurement.Version},token:token,ct:life.Token);
        var key=reg.GetProperty("device_key").GetString()!;
        if(!System.Text.RegularExpressions.Regex.IsMatch(key,"^[a-fA-F0-9]{64}$"))throw new FormatException("Palvelin ei palauttanut kelvollista laiteavainta.");
        secrets.DeviceKey=key;secrets.DeviceId=reg.GetProperty("device_id").GetString()!;Store.SaveSecrets(secrets);CloudStatus="PC paritettu uudelleen";CloudDetail="PC:n oma avain uusittiin. Poista mittauksen tauko jatkaaksesi lähetystä.";lastUpload=null;
    }
    private async Task<string> AccessToken(bool forceRefresh=false) {
        await sessionGate.WaitAsync(life.Token);
        try {
            if(!HasUser || secrets.RefreshToken=="")throw new InvalidOperationException("Tallennettu käyttäjä puuttuu. Kirjaudu kerran Asetukset-näkymässä.");
            if(!forceRefresh && secrets.AccessToken!="" && DateTimeOffset.UtcNow<secrets.ExpiresAt)return secrets.AccessToken;
            var auth=await cloud.Request(HttpMethod.Post,"/auth/v1/token?grant_type=refresh_token",new {refresh_token=secrets.RefreshToken},ct:life.Token);
            secrets.AccessToken=auth.GetProperty("access_token").GetString()!;secrets.RefreshToken=auth.GetProperty("refresh_token").GetString()!;secrets.ExpiresAt=DateTimeOffset.UtcNow.AddSeconds(auth.GetProperty("expires_in").GetInt32()-60);
            if(auth.TryGetProperty("user",out var user) && user.TryGetProperty("email",out var mail))secrets.Email=mail.GetString()??secrets.Email;
            Store.SaveSecrets(secrets);return secrets.AccessToken;
        }finally{sessionGate.Release();}
    }
    private async Task RestoreSession() {
        if(refreshingSession || !HasUser)return;var restoringUserId=secrets.UserId;refreshingSession=true;lastSessionCheck=DateTimeOffset.UtcNow;
        try {
            var token=await AccessToken();if(!HasUser||secrets.UserId!=restoringUserId)return;
            if(secrets.Email=="") {
                var user=await cloud.Request(HttpMethod.Get,"/auth/v1/user",token:token,ct:life.Token);
                if(!HasUser||secrets.UserId!=restoringUserId)return;if(user.TryGetProperty("email",out var email))secrets.Email=email.GetString()??"";
                Store.SaveSecrets(secrets);
            }
            sessionError="";if(OpenMeasurements.Count==0)await RefreshOpenMeasurements();
        }catch(Exception e){sessionError="Istunnon palautus: "+e.Message+" Tallennetut tunnukset säilytettiin.";}
        finally{refreshingSession=false;Refresh();}
    }
    public async Task<bool> VerifySessionRefresh() {
        if(!HasUser)return false;await AccessToken(true);sessionError="";Refresh();return PairingUnchanged;
    }
    /// <summary>
    /// Tarkistaa, onko tallennettu istunto yhä voimassa.
    ///
    /// Palauttaa true, kun istunto voidaan uusia. Kun palvelin hylkää
    /// vanhentuneen istunnon, tallennetut tunnukset poistetaan ja käyttäjän
    /// on kirjauduttava uudelleen. Verkkovirhe ei poista tunnuksia: silloin
    /// sovellus toimii ilman pilviyhteyttä.
    /// </summary>
    public async Task<bool> EnsureSessionAsync() {
        if(!HasUser)return false;
        if(string.IsNullOrWhiteSpace(secrets.RefreshToken))return false;
        try {
            await AccessToken(true);
            sessionError="";Refresh();
            return true;
        } catch(Exception e) {
            // Vain hylätty istunto vaatii uuden kirjautumisen. Verkkohäiriö
            // ei saa heittää käyttäjää ulos, koska mittaus toimii paikallisesti.
            if(e is HttpRequestException http && (http.StatusCode==System.Net.HttpStatusCode.Unauthorized||http.StatusCode==System.Net.HttpStatusCode.BadRequest)) {
                await RemoveSavedUser();
                return false;
            }
            sessionError="Pilvipalvelu ei ole tavoitettavissa: "+e.Message;Refresh();
            return true;
        }
    }
    public async Task<object> VerifySavedSessionAndProject() {
        var refreshed=await VerifySessionRefresh();await RefreshOpenMeasurements();
        if(OpenMeasurements.Count==0)return new {saved_user_available=HasUser,refresh_succeeded=refreshed,pairing_unchanged=PairingUnchanged,open_projects=0,project_read_succeeded=false};
        var token=await AccessToken();var rows=await cloud.Request(HttpMethod.Get,"/rest/v1/r1_projects?select=*&id=eq."+Uri.EscapeDataString(OpenMeasurements[0].Id)+"&limit=1",token:token,ct:life.Token);
        var row=rows[0];var project=ProjectConfiguration.Parse(row);
        return new {saved_user_available=HasUser,refresh_succeeded=refreshed,pairing_unchanged=PairingUnchanged,open_projects=OpenMeasurements.Count,project_read_succeeded=project.Fluid!="",circuit_column_present=row.TryGetProperty("circuit",out _),phase_column_present=row.TryGetProperty("supply_phase",out _),compressor_fields_present=row.TryGetProperty("compressor",out _)||row.TryGetProperty("compressor_manufacturer",out _)};
    }    public async Task RemoveSavedUser() {
        // Wait for an in-flight upload before removing its user context. Pairing is retained.
        var wasSuspended=suspended;suspended=true;Refresh();
        while(sending)await Task.Delay(50,life.Token);
        await sessionGate.WaitAsync(life.Token);
        try {
            secrets.AccessToken="";secrets.RefreshToken="";secrets.UserId="";secrets.Email="";secrets.ExpiresAt=default;secrets.UserRemoved=true;Store.SaveSecrets(secrets);
            Projects.Clear();Devices.Clear();OpenMeasurements.Clear();chosenMeasurement=null;SelectedProjectConfiguration=null;ApplyStoredManuals();sessionError="";CloudStatus="Käyttäjä poistettu · pilvilähetys tauolla";CloudDetail="PC:n paritus ja paikalliset mittaukset säilyivät. Kirjaudu jatkaaksesi pilvilähetystä.";
        }finally{sessionGate.Release();suspended=wasSuspended;Refresh();}
    }
    // Projektitunnus lähetetään ingest-pyynnön mukana (project_id). Palvelin
    // liittää laitteen valittuun projektiin ja kopioii lukemat projektin
    // mittaushistoriaan, joten web-näkymä saa saman datan kuin PC.
    public async Task RefreshOpenMeasurements() {
        if(!HasUser){OpenMeasurementStatus="Kirjaudu kerran Asetukset → Käyttäjä, jotta omat mittaukset löytyvät.";Refresh();return;}
        try {
            var userId=secrets.UserId;var selected=measurementSelection.ProjectId;var choices=await measurementProvider.ListAsync(HardwareId,life.Token);if(!HasUser||secrets.UserId!=userId)return;OpenMeasurements.Clear();foreach(var choice in choices)OpenMeasurements.Add(choice);
            // Tallennuksen aikana projektia ei vaihdeta, joten mittauslista
            // voidaan päivittää turvallisesti ilman että valinta katoaa.
            if(!recordingActive)chosenMeasurement=choices.FirstOrDefault(p=>p.Id==selected);
            if(chosenMeasurement!=null)await LoadProjectConfiguration(chosenMeasurement.Id);
            OpenMeasurementStatus=choices.Count==0 ? "Ei avoimia mittauksia. Luo mittaus bc-smartappissa." : "Valitse mittaus. Asetukset luetaan projektista, niitä ei muuteta PC:llä.";Refresh();
        }catch(Exception e){OpenMeasurementStatus="Mittauslistan haku: "+e.Message;Refresh();}
    }
    /// <summary>
    /// Projektin käsin tallennetut mittauspisteet analyysiin.
    ///
    /// Arvot täydentävät antureita: mitattua arvoa ei korvata, vaan arvo
    /// otetaan vain, kun mittarilta ei tule lukemaa. Näin esimerkiksi
    /// sähköteho voidaan ottaa projektista, jos mittaria ei ole yhdistetty.
    /// Avaimet ovat samat kuin verkkokäyttöliittymässä, joten lämpötilat,
    /// virtaamat ja lämmityspiirin arvot tulevat kaikki mukaan.
    /// </summary>
    /// <param name="now">nykyinen aika</param>
    /// <returns>mittauspisteet analyysia varten</returns>
    private List<Input> ProjectManualInputs(DateTimeOffset now) {
        var result=new List<Input>();
        var project=SelectedProjectConfiguration;
        var points=project?.ManualPoints;
        if(points==null||points.Count==0)return result;
        foreach(var point in points) {
            var role=Measurement.RoleForField(point.Key);
            if(role==null||!double.IsFinite(point.Value))continue;
            // Kohteen kokoonpanoon kuulumaton piste jätetään pois.
            if(!(project?.IsRelevantRole(role)??true))continue;
            // Anturin arvo on aina ensisijainen: Testo tai tuore ESP.
            if(Rows.Any(r=>r.Role==role&&r.Channel.Value!=null&&r.Link.Fresh(now)))continue;
            if(EspPressureRelay.HasRole(EspPressureInputs(now),role))continue;
            var unit=Measurement.FieldUnit(role);
            result.Add(new Input(new Channel("PROJEKTI-"+role,"Projekti",role,"1",Roles.Find(role).Kind,point.Value,unit),role,true));
        }
        return result;
    }

    /// <summary>
    /// Hakee mittausprojektin asetukset ja käsinsyötetyt arvot pilvestä.
    ///
    /// Päivitys tehdään noin viiden sekunnin välein, jotta verkkokäyttöliittymässä
    /// muutetut arvot näkyvät mittausasemassa ilman käyttäjän toimia. Verkkokäyttöliittymä
    /// ei voi pakottaa päivitystä, koska mittausasema avaa yhteyden ulospäin eikä
    /// palvelin lähetä sille käskyjä.
    /// </summary>
    private async Task RefreshProject() {
        var project=ChosenMeasurement;
        if(project==null||!HasUser||diagnostics||refreshingProject)return;
        refreshingProject=true;
        try {
            var token=await AccessToken();
            var rows=await cloud.Request(HttpMethod.Get,"/rest/v1/r1_projects?select=*&id=eq."+Uri.EscapeDataString(project.Id)+"&limit=1",token:token,ct:life.Token);
            if(rows.GetArrayLength()!=1)return;
            if(!HasUser||ChosenMeasurement?.Id!=project.Id)return;
            var configuration=ProjectConfiguration.Parse(rows[0]);
            var current=SelectedProjectConfiguration;
            // Kompressorin laskentatiedot haetaan katalogista vain, kun valinta muuttuu.
            if(current!=null&&current.CompressorModelId==configuration.CompressorModelId) {
                var compressor=current.Compressor;compressor.Refrigerant=configuration.Fluid;configuration.Compressor=compressor;
            } else await LoadProjectCompressor(configuration,token);
            SelectedProjectConfiguration=configuration;channelDraft=null;baselineDraft=null;ApplyStoredManuals();lastProjectSync=DateTimeOffset.UtcNow;projectError="";SyncSlotRows();Refresh();
        } catch(Exception e) {
            // Verkkohäiriö ei pysäytä mittausta: vanhat asetukset pysyvät voimassa.
            projectError=e.Message;
        } finally {refreshingProject=false;}
    }

    /// <summary>
    /// Hakee mittauksen analyysin palvelimelta.
    ///
    /// Analyysi lasketaan verkkokäyttöliittymän laskennalla, jossa on
    /// kompressorikatalogi ja kylmäaineen fyysiset ominaisuudet. Näin
    /// mittausasema, tabletti ja raportti näyttävät saman havainnon.
    /// </summary>
    private async Task RefreshServerAssessment() {
        var project=ChosenMeasurement;
        if(project==null||!HasUser||!IsPaired||diagnostics||assessing)return;
        assessing=true;
        try {
            var token=await AccessToken();
            var response=await cloud.Request(HttpMethod.Post,"/functions/v1/r1-monitor-assess",new{project_id=project.Id,hardware_id=HardwareId},token:token,deviceKey:secrets.DeviceKey,ct:life.Token);
            serverAssessments=Assessment.ParseServer(response);lastAssessmentSync=DateTimeOffset.UtcNow;assessmentError="";
        } catch(Exception e) {
            // Analyysin puuttuminen ei pysäytä mittausta: mittausasema näyttää
            // oman pikakartoituksen ja kertoo, ettei täydellistä analyysia ole.
            assessmentError=e.Message;
        } finally {assessing=false;Refresh();}
    }

    private void ApplyMeterDraft(ProjectConfiguration configuration) {
        if(meterDraftDirty&&meterDraftProjectId==configuration.Id)return;
        electricalMeterChoice=ProjectConfiguration.ElectricalMeterChoiceLabel(configuration.ElectricalMeter);
        shellyHostDraft=configuration.ElectricalMeterHost??"";meterChannelIndex=configuration.ElectricalMeterChannel-1;Changed(nameof(MeterChannelIndex));
        // Kylmäaine tulee projektista: se on projektin omistama asetus ja
        // valinta tallennetaan tähän samaan projektiin.
        refrigerantChoice=configuration.Fluid;
        meterDraftDirty=false;meterDraftProjectId=configuration.Id;
        Changed(nameof(ElectricalMeterChoice));Changed(nameof(ShellyHostDraft));Changed(nameof(ShellyHostEditorVisible));Changed(nameof(MeterChannelVisible));Changed(nameof(RefrigerantChoice));
    }
    /// <summary>Käyttäjän muokkaus tallennetaan projektiin, samaan kenttään kuin webissä.</summary>
    private void OnManualEdited(string roleId) {
        manualDirty.Add(roleId);
        Refresh();
        _=SaveManualPointsSoon();
    }
    private async Task SaveManualPointsSoon() {
        var generation=++manualSaveGeneration;
        try{await Task.Delay(400);}catch{return;}
        if(generation!=manualSaveGeneration)return;
        await SaveManualPoints();
    }
    /// <summary>
    /// Täyttää käsinkentät projektin manual_points- ja virtaamasarakkeista.
    ///
    /// Käyttäjän kesken olevaa muokkausta ei korvata. Projektin vaihtuessa
    /// vanhan projektin muokkaukset eivät siirry uuteen.
    /// </summary>
    private void ApplyStoredManuals() {
        var id=SelectedProjectConfiguration?.Id;
        if(id!=manualProjectId){manualDirty.Clear();manualSaveGeneration++;manualProjectId=id;}
        var points=SelectedProjectConfiguration?.ManualPoints;
        foreach(var entry in ManualInputs) {
            if(manualDirty.Contains(entry.Role.Id))continue;
            if(points!=null&&Measurement.Fields.TryGetValue(entry.Role.Id,out var key)&&points.TryGetValue(key,out var value))entry.LoadStored(value);
            else entry.LoadStored(null);
        }
    }
    /// <summary>
    /// Kirjoittaa käsinarvot projektiin samalla tavalla kuin sähkömittarin.
    ///
    /// Pisteet menevät manual_points-objektiin payload-avaimilla.
    /// Höyrystimen ja lauhduttimen virtaama kirjoitetaan myös
    /// evap_flow_l_min- ja cond_flow_l_min-sarakkeisiin. Mittausta ei
    /// korvata: lähetettävä näyte pysyy ilman käsinarvoa.
    /// </summary>
    public async Task SaveManualPoints() {
        var project=SelectedProjectConfiguration;
        var id=ChosenMeasurement?.Id;
        if(project==null||id==null||diagnostics||manualDirty.Count==0)return;
        var edits=ManualInputs.Where(m=>manualDirty.Contains(m.Role.Id)&&m.Error=="").Select(m=>(m.Role.Id,m.Value)).ToList();
        if(edits.Count==0)return;
        var patch=ProjectManual.Build(project.ManualPoints,edits);
        var saved=edits.Select(e=>e.Id).ToHashSet();
        var body=new Dictionary<string,object?>{["manual_points"]=patch.Points,["updated_at"]=DateTimeOffset.UtcNow.ToString("o")};
        if(patch.WriteEvapFlow)body[ProjectManual.EvapFlowColumn]=patch.EvapFlowLMin;
        if(patch.WriteCondFlow)body[ProjectManual.CondFlowColumn]=patch.CondFlowLMin;
        try {
            var token=await AccessToken();
            if(ChosenMeasurement?.Id!=id)return;
            await cloud.Request(HttpMethod.Patch,"/rest/v1/r1_projects?id=eq."+Uri.EscapeDataString(id),body,token,ct:life.Token);
            if(ChosenMeasurement?.Id!=id||!ReferenceEquals(SelectedProjectConfiguration,project))return;
            project.ManualPoints=patch.Points;
            foreach(var role in saved) {
                var entry=ManualInputs.First(m=>m.Role.Id==role);
                if(!manualDirty.Contains(role)||entry.Error!="")continue;
                var key=Measurement.Fields[role];
                var stored=patch.Points.TryGetValue(key,out var point)?point:(double?)null;
                var current=entry.Value;
                var flow=role is "WaterFlow" or "CondWaterFlow";
                if(current==stored||(flow&&current is not >0&&stored==null))manualDirty.Remove(role);
            }
            Message="Käsinarvot tallennettu projektiin.";
            Refresh();
        }catch(Exception e){Message="Käsinarvojen tallennus epäonnistui: "+e.Message;Refresh();}
    }
    /// <summary>Kirjoittaa mittarin ja Shellyn osoitteen projektiin. Syöttövaihetta ei muuteta.</summary>
    public async Task SaveElectricalMeter() {
        var project=ChosenMeasurement;
        if(project==null){Message="Valitse projekti ennen sähkömittarin tallennusta.";Refresh();return;}
        var meter=ProjectConfiguration.ElectricalMeterCode(ElectricalMeterChoice);
        string? host=null;
        if(meter=="shelly_pro_3em"){try{host=ShellyClient.ValidateHost(ShellyHostDraft);}catch(Exception e){Message=e.Message;Refresh();return;}}
        try {
            string? readWarning=null;
            // Yhteystesti ei estä tallennusta: uusi IP voi olla toisessa verkossa kuin PC tai laite vasta käynnistymässä.
            if(host!=null) { try{await shellyClient.Read(host,life.Token);}catch(Exception e) when(!life.IsCancellationRequested){readWarning=e is TaskCanceledException?"HTTP-aikakatkaisu":e is HttpRequestException?"HTTP-yhteys epäonnistui":e.Message;} }
            var token=await AccessToken();
            await cloud.Request(HttpMethod.Patch,"/rest/v1/r1_projects?id=eq."+Uri.EscapeDataString(project.Id),new Dictionary<string,object?>{["electrical_meter"]=meter,["electrical_meter_host"]=host,["electrical_meter_channel"]=MeterChannelIndex+1},token,ct:life.Token,writeNulls:true);
            meterDraftDirty=false;Message=readWarning==null?"Sähkömittari tallennettu projektiin.":"Sähkömittari tallennettu projektiin, mutta Shelly ei vastannut osoitteessa "+host+" ("+readWarning+").";
            await LoadProjectConfiguration(project.Id);
        }catch(Exception e){Message="Sähkömittarin tallennus epäonnistui: "+e.Message;Refresh();}
    }
    /// <summary>
    /// Kirjoittaa ILP:n toimintatilan projektiin samaan operating_mode-kenttään kuin web.
    ///
    /// auto = automaattinen tunnistus. heating ja cooling ovat käsin valittuja
    /// tiloja, jotka voittavat automaattisen tunnistuksen. Web lukee saman kentän.
    /// </summary>
    public async Task SaveOperatingMode(string mode) {
        var project=ChosenMeasurement;
        if(project==null){Message="Valitse projekti ennen toimintatilan tallennusta.";Refresh();return;}
        if(!CanSelectHeatingMode){Message="Toimintatila on vain ilmalämpöpumpulle.";Refresh();return;}
        if(mode is not "auto" and not "heating" and not "cooling"){Message="Valitse Auto, lämmitys tai jäähdytys.";Refresh();return;}
        try {
            var token=await AccessToken();
            await cloud.Request(HttpMethod.Patch,"/rest/v1/r1_projects?id=eq."+Uri.EscapeDataString(project.Id),new Dictionary<string,string?>{["operating_mode"]=mode},token,ct:life.Token);
            Message=mode=="auto"?"Toimintatila: automaattinen tunnistus.":mode=="heating"?"Toimintatila: lämmitys (käsin).":"Toimintatila: jäähdytys (käsin).";
            await LoadProjectConfiguration(project.Id);
        }catch(Exception e){Message="Toimintatilan tallennus epäonnistui: "+e.Message;Refresh();}
    }
    /// <summary>
    /// Kirjoittaa valitun kylmäaineen mittausprojektiin.
    ///
    /// Kylmäaine valitaan R1-sovelluksessa, mutta sen omistaja on projekti:
    /// tallennuksen jälkeen verkkokäyttöliittymä näyttää saman kylmäaineen.
    /// </summary>
    public async Task SaveRefrigerant() {
        var project=ChosenMeasurement;
        if(project==null){Message="Valitse projekti ennen kylmäaineen tallennusta.";Refresh();return;}
        var fluid=refrigerantChoice;
        if(string.IsNullOrWhiteSpace(fluid)||!Fluids.Contains(fluid)){Message="Valitse tuettu kylmäaine.";Refresh();return;}
        try {
            var token=await AccessToken();
            await cloud.Request(HttpMethod.Patch,"/rest/v1/r1_projects?id=eq."+Uri.EscapeDataString(project.Id),new Dictionary<string,string?>{["refrigerant"]=fluid},token,ct:life.Token);
            Message="Kylmäaine tallennettu projektiin.";
            await LoadProjectConfiguration(project.Id);
        }catch(Exception e){Message="Kylmäaineen tallennus epäonnistui: "+e.Message;Refresh();}
    }
    /// <summary>Etsii Shelly Pro 3EM:n valitusta lähiverkosta.</summary>
    public async Task ScanShelly() {
        shellyScan?.Cancel();shellyScan=CancellationTokenSource.CreateLinkedTokenSource(life.Token);
        var prefix=subnet;FoundShellyHosts.Clear();ShellyScanStatus="Haetaan Shelly Pro 3EM verkosta "+prefix+".0/24…";Refresh();
        try {
            var found=await shellyClient.Scan(prefix,shellyScan.Token);
            FoundShellyHosts.Clear();foreach(var host in found)FoundShellyHosts.Add(host);
            if(found.Length==1)ShellyHostDraft=found[0];
            ShellyScanStatus=found.Length==0?"Shellyä ei löytynyt. Kirjoita IP-osoite käsin.":"Löytyi "+found.Length+" Shellyä.";
        }catch(OperationCanceledException){ShellyScanStatus="Haku peruttiin.";}
        catch(Exception e){ShellyScanStatus=e.Message;}
        Refresh();
    }
    public void ChooseShellyHost(string? host){if(!string.IsNullOrWhiteSpace(host))ShellyHostDraft=host;}
    private async Task LoadProjectConfiguration(string id) {
        try {
            var token=await AccessToken();var rows=await cloud.Request(HttpMethod.Get,"/rest/v1/r1_projects?select=*&id=eq."+Uri.EscapeDataString(id)+"&limit=1",token:token,ct:life.Token);
            if(rows.GetArrayLength()!=1)throw new InvalidOperationException("Valittua projektia ei löytynyt omilla käyttöoikeuksilla.");
            if(!HasUser||ChosenMeasurement?.Id!=id)return;
            var configuration=ProjectConfiguration.Parse(rows[0]);
            await LoadProjectCompressor(configuration,token);
            SelectedProjectConfiguration=configuration;
            // Käsin valittu toimintatila otetaan heti käyttöön. Automaattisessa
            // tilassa tila tunnistetaan kylmäaineen ja ilman lämpötiloista.
            heatingMode=configuration.ManualOperatingMode==IlpOperatingMode.Heating;
            ilpDefrosting=false;ilpModeCandidateTicks=0;previousIndoorDelta=null;
            ilpModeKnown=configuration.ManualOperatingMode!=null;
            ilpOperatingState=configuration.ManualOperatingMode switch {IlpOperatingMode.Heating=>"LÄMMITYS",IlpOperatingMode.Cooling=>"JÄÄHDYTYS",_=>"TILAA EI VIELÄ TUNNISTETA"};
            Changed(nameof(IlpOperatingState));Changed(nameof(IlpOperatingStateLabel));channelDraft=null;baselineDraft=null;ApplyStoredManuals();ApplyMeterDraft(configuration);sampleCadence.Reset();SyncSlotRows();Refresh();
        }catch(Exception e){OpenMeasurementStatus="Projektin asetuksia ei voitu lukea: "+e.Message;Message=OpenMeasurementStatus;Refresh();}
    }

    /// <summary>
    /// Hakee projektin kompressorin tiedot katalogista.
    ///
    /// Katalogi on verkkokäyttöliittymän tietokannassa ja valinta tehdään
    /// siellä. Ilman kompressoria massavirtaa ei lasketa, joten puuttuva tai
    /// virheellisesti luettu katalogi ei estä mittausta.
    /// </summary>
    private async Task LoadProjectCompressor(ProjectConfiguration configuration,string token) {
        var modelId=configuration.CompressorModelId;
        if(string.IsNullOrWhiteSpace(modelId))return;
        try {
            var rows=await cloud.Request(HttpMethod.Get,"/rest/v1/compressor_models?id=eq."+Uri.EscapeDataString(modelId)+"&select=id,model,refrigerants,displacement_m3h_50hz,displacement_cm3_rev,polynomials,compressor_type,compressor_manufacturers(name)&limit=1",token:token,ct:life.Token);
            if(rows.GetArrayLength()!=1)return;
            var row=rows[0];
            var manufacturer=row.TryGetProperty("compressor_manufacturers",out var maker)&&maker.ValueKind==JsonValueKind.Object&&maker.TryGetProperty("name",out var makerName)?makerName.ToString():"";
            var model=row.TryGetProperty("model",out var modelValue)?modelValue.ToString():"";
            var compressorType=row.TryGetProperty("compressor_type",out var typeValue)&&typeValue.ValueKind==JsonValueKind.String?typeValue.ToString():"";
            double? displacement=row.TryGetProperty("displacement_m3h_50hz",out var volume)&&volume.ValueKind==JsonValueKind.Number?volume.GetDouble():null;
            if(displacement==null&&row.TryGetProperty("displacement_cm3_rev",out var perRevolution)&&perRevolution.ValueKind==JsonValueKind.Number)displacement=perRevolution.GetDouble()*2900.0*60.0/1_000_000.0;
            JsonElement? polynomials=row.TryGetProperty("polynomials",out var list)&&list.ValueKind==JsonValueKind.Array?list:null;
            configuration.Compressor=new Compressor{
                Manufacturer=manufacturer,
                Model=model,
                Refrigerant=configuration.Fluid,
                Type=compressorType,
                DisplacementM3h=displacement,
                MassFlowCoefficients=PolynomialCoefficients(polynomials,"mass_flow"),
                PowerCoefficients=PolynomialCoefficients(polynomials,"power"),
                CapacityCoefficients=PolynomialCoefficients(polynomials,"capacity"),
            };
        }catch(Exception) {
            // Katalogi ei ole välttämätön: mittaus jatkuu ilman kompressoria.
        }
    }

    /// <summary>
    /// Yhden polynomisarjan kertoimet katalogista.
    ///
    /// Massavirta on kg/h ja tehot kW: katalogin W-arvot jaetaan tuhannella,
    /// jotta ne eivät olisi sata kertaa liian suuria.
    /// </summary>
    private static double[]? PolynomialCoefficients(JsonElement? polynomials,string quantity) {
        if(polynomials==null||polynomials.Value.ValueKind!=JsonValueKind.Array)return null;
        foreach(var item in polynomials.Value.EnumerateArray()) {
            if(item.ValueKind!=JsonValueKind.Object)continue;
            if(!item.TryGetProperty("quantity",out var name)||name.ToString()!=quantity)continue;
            if(!item.TryGetProperty("coefficients",out var values)||values.ValueKind!=JsonValueKind.Array)return null;
            var coefficients=new List<double>();
            foreach(var value in values.EnumerateArray()) {
                if(value.ValueKind!=JsonValueKind.Number||!value.TryGetDouble(out var number)||!double.IsFinite(number))return null;
                coefficients.Add(number);
            }
            if(coefficients.Count<10)return null;
            if(quantity=="mass_flow")return coefficients.ToArray();
            var unit=item.TryGetProperty("unit",out var unitValue)?unitValue.ToString():"";
            return unit switch {
                "kW"=>coefficients.ToArray(),
                "W"=>coefficients.Select(value=>value/1000.0).ToArray(),
                _=>null,
            };
        }
        return null;
    }
    public async Task RefreshProjects() {
        var token=await AccessToken();
        var projects=await cloud.Request(HttpMethod.Get,"/rest/v1/r1_projects?select=id,name,device_id,refrigerant&order=updated_at.desc",token:token,ct:life.Token);
        var devices=await cloud.Request(HttpMethod.Get,"/rest/v1/r1_devices?select=id,hardware_id,name&order=name",token:token,ct:life.Token);
        Projects.Clear();Devices.Clear();
        foreach(var p in JsonSerializer.Deserialize<List<Project>>(projects.GetRawText())??new())Projects.Add(p);
        foreach(var d in JsonSerializer.Deserialize<List<Device>>(devices.GetRawText())??new())Devices.Add(d);
        SelectedDevice=Devices.FirstOrDefault(d=>d.hardware_id==HardwareId);
        if(SelectedDevice!=null && secrets.DeviceId!=SelectedDevice.id){secrets.DeviceId=SelectedDevice.id;Store.SaveSecrets(secrets);}
        var savedProject=measurementSelection.ProjectId;
        SelectedProject=string.IsNullOrWhiteSpace(savedProject)?null:Projects.FirstOrDefault(p=>p.id==savedProject);Refresh();
    }
    public void ImportCompressor(string path) {
        var c=JsonSerializer.Deserialize<Compressor>(File.ReadAllText(path),Storage.Json)??throw new FormatException("JSON ei sisällä kompressoria.");
        if(string.IsNullOrWhiteSpace(c.Manufacturer) || !Fluids.Contains(c.Refrigerant))throw new FormatException("Valmistaja tai tuettu kylmäaine puuttuu.");
        foreach(var x in new[]{c.MassFlowCoefficients,c.PowerCoefficients,c.CapacityCoefficients})if(x!=null && (x.Length!=10 || x.Any(v=>!double.IsFinite(v))))throw new FormatException("EN12900-sarjassa on oltava 10 äärellistä kerrointa.");
        Settings.Compressor=c;Settings.Fluid=c.Refrigerant;Save();Refresh();Message="Kompressorin tiedot tuotiin. Tarkista valmistajan mittausalue ja yksiköt.";
    }

    void ClearPressureTestDrafts() {
        channelDraft=null;baselineDraft=null;pressureTestSamples.Clear();pressureTestTrend.Clear();
    }
    void AttachVacuumPayload(Reading? reading,IEnumerable<Input> measured) {
        if(reading==null)return;
        var vacuum=measured.LastOrDefault(i=>i.Role=="VacuumPressure" && i.Channel.Value is {} value && double.IsFinite(value))?.Channel.Value;
        var mbar=PressureTest.VacuumMbarFromGauge(vacuum);
        if(mbar!=null)reading.payload["vacuum_mbar"]=mbar;
    }
    void RecordPressureTestSample(DateTimeOffset now,Reading? reading) {
        if(!IsPressureTestProject || reading==null)return;
        var sample=PressureTest.FromPayload(now.ToUnixTimeMilliseconds(),reading.payload);
        var last=pressureTestSamples.LastOrDefault();
        if(last!=null && last.PLowBarG==sample.PLowBarG && last.PHighBarG==sample.PHighBarG && last.VacuumMbar==sample.VacuumMbar && last.TSuctionC==sample.TSuctionC && last.TDischargeC==sample.TDischargeC && last.TExpansionOutC==sample.TExpansionOutC && last.TLiquidC==sample.TLiquidC)return;
        pressureTestSamples.Add(sample);
        var keep=now.ToUnixTimeMilliseconds()-TimeSpan.FromMinutes(45).TotalMilliseconds;
        pressureTestSamples.RemoveAll(s=>s.TMillis<keep);
        RebuildPressureTestTrend();
        if(recordingActive)_ = CaptureTestBaseline(false);
    }
    void RebuildPressureTestTrend() {
        pressureTestTrend.Clear();
        var kind=SelectedProjectConfiguration?.TestKind;
        if(kind==null)return;
        var channels=EffectiveTestChannels;
        void Add(string key,string label,string unit,Func<PressureTest.Sample,double?> read) {
            var points=pressureTestSamples.Select(s=>read(s) is {} v && double.IsFinite(v) ? new PressureTestTrendPoint(s.TMillis,v) : null).OfType<PressureTestTrendPoint>().ToList();
            if(points.Count>0)pressureTestTrend.Add(new(key,label,unit,points));
        }
        if(kind==PressureTest.Kind.Vacuum)Add("vacuum_mbar","Alipaine (Testo)","mbar",s=>s.VacuumMbar);
        else {
            if(channels.Low)Add("p_low_barg","Matalapaine","bar(g)",s=>s.PLowBarG);
            if(channels.High)Add("p_high_barg","Korkeapaine","bar(g)",s=>s.PHighBarG);
        }
        var labels=SelectedProjectConfiguration?.TestSensorLabels;
        Add("t_suction_c",PressureTest.LabelFor("t_suction_c",labels),"°C",s=>s.TSuctionC);
        Add("t_discharge_c",PressureTest.LabelFor("t_discharge_c",labels),"°C",s=>s.TDischargeC);
        Add("t_expansion_out_c",PressureTest.LabelFor("t_expansion_out_c",labels),"°C",s=>s.TExpansionOutC);
        Add("t_liquid_c",PressureTest.LabelFor("t_liquid_c",labels),"°C",s=>s.TLiquidC);
    }
    double? ChannelStart(string channel) {
        var baseline=EffectiveTestBaseline;
        var start=channel=="low"?baseline?.Low?.Pressure:baseline?.High?.Pressure;
        return start;
    }
    static string FormatPressure(double? value,string unit,int digits=2) {
        if(value==null || !double.IsFinite(value.Value))return "Ei mitattu";
        return value.Value.ToString("0."+new string('#',Math.Max(digits,0)),System.Globalization.CultureInfo.GetCultureInfo("fi-FI"))+" "+unit;
    }
    static string FormatDeviation(double? current,double? start,string unit) {
        if(current==null || start==null || !double.IsFinite(current.Value) || !double.IsFinite(start.Value))return "–";
        var delta=current.Value-start.Value;
        var text=delta.ToString("0.###",System.Globalization.CultureInfo.GetCultureInfo("fi-FI"));
        if(delta>0)text="+"+text;
        return text+" "+unit;
    }
    string FormatChannelChange(string channel,bool raw) {
        var item=CurrentPressureTest?.Channels.FirstOrDefault(c=>c.Channel==channel);
        var value=raw?item?.RawChangeBar:item?.CorrectedChangeBar;
        return value is {} v ? PressureTest.FormatChange(v,"mbar") : "–";
    }
    string FormatChannelRate(string channel) {
        var item=CurrentPressureTest?.Channels.FirstOrDefault(c=>c.Channel==channel);
        return item?.RateBarPerHour is {} v ? PressureTest.FormatChange(v,"mbar/h") : "–";
    }
    static string FormatDuration(double? seconds) {
        if(seconds==null)return "–";
        var total=(int)Math.Max(seconds.Value,0);
        var hours=total/3600;var minutes=(total%3600)/60;var secs=total%60;
        return hours>0 ? $"{hours} h {minutes} min {secs} s" : $"{minutes} min {secs} s";
    }
    /// <summary>Tallentaa tiiveys- tai tyhjiöintikokeen lähtöpisteen tallennuksen aloituksesta.</summary>
    async Task CaptureTestBaseline(bool replace) {
        var project=ChosenMeasurement;
        var kind=SelectedProjectConfiguration?.TestKind;
        if(project==null || kind==null || !recordingActive)return;
        var channels=EffectiveTestChannels;
        var existing=replace ? null : EffectiveTestBaseline;
        if(!replace && PressureTest.IsComplete(existing,kind.Value,channels))return;
        var payload=Current?.payload;
        var temps=new double?[]{payload?.GetValueOrDefault("t_suction_c"),payload?.GetValueOrDefault("t_discharge_c"),payload?.GetValueOrDefault("t_expansion_out_c"),payload?.GetValueOrDefault("t_liquid_c")}.Where(v=>v is double n && double.IsFinite(n)).Select(v=>v!.Value).ToList();
        double? mean=temps.Count==0?null:temps.Average();
        var at=existing?.At ?? DateTimeOffset.UtcNow.ToString("O");
        var baseline=PressureTest.MergeFirstReadings(existing,kind.Value,channels,at,payload?.GetValueOrDefault("p_low_barg"),payload?.GetValueOrDefault("p_high_barg"),payload?.GetValueOrDefault("vacuum_mbar"),mean);
        var parsed=PressureTest.ParseBaseline(JsonSerializer.SerializeToElement(baseline));
        if(!replace && existing?.At==parsed?.At && existing?.Low?.Pressure==parsed?.Low?.Pressure && existing?.High?.Pressure==parsed?.High?.Pressure)return;
        var body=new Dictionary<string,object?>{["test_baseline"]=baseline};
        baselineDraft=parsed;
        Refresh();
        try {
            var token=await AccessToken();
            await cloud.Request(HttpMethod.Patch,"/rest/v1/r1_projects?id=eq."+Uri.EscapeDataString(project.Id),body,token,ct:life.Token);
            await LoadProjectConfiguration(project.Id);
        } catch(Exception e) {
            Message="Lähtöpisteen tallennus epäonnistui: "+e.Message;
            Refresh();
        }
    }
    /// <summary>Tallentaa tiiveyskokeen painekanavat projektiin.</summary>
    public async Task SetTestPressureChannels(bool low,bool high) {
        var project=ChosenMeasurement;
        if(project==null || SelectedProjectConfiguration?.TestKind!=PressureTest.Kind.Tightness)return;
        var channels=!low && !high ? new PressureTest.Channels(true,false) : new PressureTest.Channels(low,high);
        channelDraft=channels;
        RebuildPressureTestTrend();
        Refresh();
        try {
            var token=await AccessToken();
            await cloud.Request(HttpMethod.Patch,"/rest/v1/r1_projects?id=eq."+Uri.EscapeDataString(project.Id),new Dictionary<string,object>{["test_pressure_channels"]=new Dictionary<string,bool>{["low"]=channels.Low,["high"]=channels.High}},token,ct:life.Token);
            await LoadProjectConfiguration(project.Id);
        } catch(Exception e) {
            Message="Painekanavien tallennus epäonnistui: "+e.Message;
            Refresh();
        }
    }

    public void Dispose() {life.Cancel();timer.Stop();scan?.Cancel();shellyScan?.Cancel();udp?.Dispose();testo.Dispose();shellyClient.Dispose();cloud.Dispose();updateClient.Dispose();life.Dispose();}
}
/// <summary>Anturikanava valikossa: tunnus ja näyttönimi.</summary>
public sealed record SlotChannelOption(string Id,string Label);
/// <summary>
/// Mittauspaikka ja siihen valittu anturikanava.
///
/// Valinta tallennetaan heti sidontatiedostoon, joten se säilyy
/// uudelleenkäynnistyksessä ja sama kanava löytää oman paikkansa.
/// </summary>
public sealed class SlotRow : Notify {
    private string selected="";
    public SetupSlot Slot {get;}
    public string Id=>Slot.Id;
    public string Label=>Slot.Label;
    public string Key=>Slot.Key;
    public string Unit=>MeasurementSetup.UnitFor(Slot.Position);
    public IReadOnlyList<SlotChannelOption> Options {get;}
    /// <summary>Kutsutaan, kun käyttäjä valitsee kanavan.</summary>
    public Action<SlotRow,string?>? BindingChanged;
    public string SelectedChannelId {get=>selected;set{if(Set(ref selected,value??""))BindingChanged?.Invoke(this,value);}}
    public SlotRow(SetupSlot slot,IReadOnlyList<SlotChannelOption> options){Slot=slot;Options=options;}
}
