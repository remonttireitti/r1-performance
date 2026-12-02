using System.Globalization;
using System.Text.Json;
namespace R1.Core;
public enum AssessmentLevel { Reference, Note, Limitation, Warning }
public sealed record Assessment(AssessmentLevel Level,string Title,string Explanation,string? Kind=null,string? Reference=null,string? Action=null) {
    public string Severity=>Level switch {AssessmentLevel.Warning=>"HUOMIO",AssessmentLevel.Limitation=>"RAJAUS",AssessmentLevel.Note=>"TIETO",_=>"VERTAILU"};
    public string Accent=>Level switch {AssessmentLevel.Warning=>"#D3A176",AssessmentLevel.Limitation=>"#92A4B1",AssessmentLevel.Note=>"#94BEB3",_=>"#7CA99C"};
    /// <summary>
    /// Ongelman luonne: mittausongelma, toiminnallinen vika tai tieto.
    ///
    /// Mittausongelma korjataan mittauksella, toiminnallinen vika laitteella
    /// tai asennuksella. Käyttöliittymä näyttää luonteen, jotta lukija tietää
    /// kumpaako on kyse.
    /// </summary>
    public string ProblemKind=>Kind switch {"measurement"=>"MITTAUSONGELMA","functional"=>"TOIMINNALLINEN VIKA",_=>""};
    /// <summary>
    /// Viitearvo omana rivinään, jos sitä ei ole jo selityksen tekstissä.
    ///
    /// Mittausaseman oma pikakartoitus liittää viitearvon selitykseen, mutta
    /// palvelimen analyysi välittää sen omana kenttänään. Näin molemmat
    /// näkyvät kerran eikä teksti toistu.
    /// </summary>
    public string ReferenceLine=>string.IsNullOrWhiteSpace(Reference)||(Explanation?.Contains(Reference)??false)?"":Reference;
    /// <summary>
    /// Korjausehdotus omana rivinään, jos sitä ei ole jo selityksen tekstissä.
    /// </summary>
    public string ActionLine=>string.IsNullOrWhiteSpace(Action)||(Explanation?.Contains(Action)??false)?"":Action;
    /// <summary>
    /// Tyhjä työkaluvihje, joka näyttää otsikon, selityksen, viitearvon ja
    /// korjausehdotuksen omilla riveillään.
    /// </summary>
    public string TooltipText=>string.Join("\n",new[]{Title,Explanation,ReferenceLine,ActionLine}.Where(s=>!string.IsNullOrWhiteSpace(s)));
    /// <summary>
    /// Lyhyt tiivistelmä näytölle.
    ///
    /// Kortti näyttää vain oleellisen alun, jotta huomautukset mahtuvat
    /// ruutuun. Koko teksti, viitearvo ja korjausehdotus näkyvät työkaluvihjeessä.
    /// </summary>
    public string ShortText {
        get {
            var text=(Explanation??"").Trim();
            if(text.Length<=150)return text;
            var cut=text.LastIndexOf(' ',Math.Min(150,text.Length)-1);
            if(cut<60)cut=Math.Min(150,text.Length);
            return text[..cut].TrimEnd()+'…';
        }
    }
    /// <summary>
    /// Palvelimen laskeman analyysin jäsennys.
    ///
    /// Palvelin käyttää samaa analyysikoodia kuin verkkokäyttöliittymä, joten
    /// mittausasema näyttää täsmälleen saman havainnon kuin raportti. Tämä on
    /// yksi totuus: analyysi lasketaan yhdessä paikassa.
    /// </summary>
    /// <param name="root">palvelimen vastaus</param>
    public static IReadOnlyList<Assessment> ParseServer(JsonElement root) {
        var result=new List<Assessment>();
        if(!root.TryGetProperty("assessment",out var list)||list.ValueKind!=JsonValueKind.Array)return result;
        foreach(var item in list.EnumerateArray()) {
            if(item.ValueKind!=JsonValueKind.Object)continue;
            var title=item.TryGetProperty("title",out var titleValue)?titleValue.ToString():"";
            var explanation=item.TryGetProperty("explanation",out var explanationValue)?explanationValue.ToString():"";
            if(title==""&&explanation=="")continue;
            var level=item.TryGetProperty("level",out var levelValue)?levelValue.ToString():"note";
            var severity=level switch {"warning"=>AssessmentLevel.Warning,"limitation"=>AssessmentLevel.Limitation,_=>AssessmentLevel.Note};
            var kind=item.TryGetProperty("kind",out var kindValue)?kindValue.ToString():null;
            var reference=item.TryGetProperty("reference",out var referenceValue)?referenceValue.ToString():null;
            var action=item.TryGetProperty("action",out var actionValue)?actionValue.ToString():null;
            result.Add(new(severity,title,explanation,kind,reference,action));
        }
        return result;
    }
}
public enum UnitRunState { Unknown, Running, Stopped, PumpDown }
/// <summary>Yksi käyntitunnistus. Järjestys on sama kuin webin r1UnitLikelyStopped.</summary>
public static class UnitRun {
    public const string StoppedText="Laite ei käy – diagnoosi odottaa käynnistystä";
    public const string PumpDownText="Laite pysähtynyt (pump down) – diagnoosi odottaa käynnistystä";
    public const string ManualIdleText="kone seisoo – ei arvioida";
    public static UnitRunState Classify(IReadOnlyDictionary<string,double?> payload,IReadOnlyDictionary<string,double?> calculated,bool pumpDownFlag,double? startLow=null,double? startHigh=null,bool measuredSuction=true,double? ratedCurrentA=null,double? ratedPowerW=null) {
        var connected=payload.GetValueOrDefault("_status_electrical_connected");
        var power=payload.GetValueOrDefault("electrical_power_w");
        var current=payload.GetValueOrDefault("electrical_current_a");
        // Pihtivirta tai yhden vaiheen arvio: teho on laskettu virrasta
        // (√3·400·I·cosφ), joten 0,1 A näyttää yli 50 W. Käynti luetaan virrasta.
        var clamp=current!=null && (payload.GetValueOrDefault("_status_electrical_phase_estimate")==1 || payload.GetValueOrDefault("_status_electrical_source")==2);
        var ratedCurrent=ratedCurrentA is >0 ? ratedCurrentA : null;
        var ratedPower=ratedPowerW is >0 ? ratedPowerW : null;
        var compressorKnown=ratedCurrent!=null||ratedPower!=null;
        // Pihti voi olla kiertopumpulla. Kompressori käy vasta, kun virta tai
        // teho ylittää noin 20 % nimellisestä. Ilman nimellisarvoa paine
        // ratkaisee, ja virta vain jos se on selvästi kompressorin luokkaa.
        bool clampSmall=false;
        bool? electric=null;
        if(clamp) {
            var amps=Math.Abs(current!.Value);
            var byCurrent=ratedCurrent!=null&&amps>ratedCurrent.Value*0.2;
            var byPower=ratedPower!=null&&power is {} watts&&watts>ratedPower.Value*0.2;
            if(compressorKnown) electric=byCurrent||byPower;
            else if(amps>5) electric=true;
            else clampSmall=true;
        } else if(connected==1||power!=null||current!=null) {
            if(power is >50||current is >0.5) electric=true;
            else if(power is <=50||current is <=0.5) electric=false;
        }
        // Käsin vakioitu imupaine ei ole mittaus. Käynti päätellään vain
        // mitatusta korkeapaineesta, sähköstä, lämpötilaeroista ja kuumakaasusta.
        var low=measuredSuction?payload.GetValueOrDefault("p_low_barg"):null;
        var high=payload.GetValueOrDefault("p_high_barg");
        var sh=measuredSuction?calculated.GetValueOrDefault("superheat_c"):null;
        var evap=measuredSuction?calculated.GetValueOrDefault("evap_saturation_c"):null;
        var suctionDrop=startLow is {} was&&low is {} now&&was-now>=0.8;
        var highFlat=startHigh==null||high==null||high<=startHigh+0.05;
        var highRose=startHigh is {} baseHigh&&high is {} nowHigh&&nowHigh-baseHigh>=0.4;
        var deltasCollapsed=SmallSide(payload,"evap")&&SmallSide(payload,"cond");
        var evapLow=evap is < -4;
        var pumpEvidence=electric==false&&suctionDrop&&highFlat&&(sh is >=8||deltasCollapsed||evapLow);
        var flagged=pumpDownFlag&&electric==false;
        if(electric==true) return UnitRunState.Running;
        if(pumpEvidence||flagged) return UnitRunState.PumpDown;
        var diff=low!=null&&high!=null?high-low:(double?)null;
        var grew=measuredSuction&&startLow!=null&&startHigh!=null&&low!=null&&high!=null&&(high-low)-(startHigh.Value-startLow.Value)>=0.4&&low>startLow-0.8;
        if(electric==false||diff is <1.5) return UnitRunState.Stopped;
        if(diff is >2||grew||highRose) return UnitRunState.Running;
        if(clampSmall) return UnitRunState.Stopped;
        return UnitRunState.Unknown;
    }
    private static bool SmallSide(IReadOnlyDictionary<string,double?> payload,string side) {
        var a=payload.GetValueOrDefault(side+"_in_c")??payload.GetValueOrDefault(side+"_air_in_c");
        var b=payload.GetValueOrDefault(side+"_out_c")??payload.GetValueOrDefault(side+"_air_out_c");
        return a!=null&&b!=null&&Math.Abs(a.Value-b.Value)<1.5;
    }
}
// Screening rules, not an OEM charging target or a diagnosis of a failed component.
public sealed class AssessmentEngine {
    private readonly Thermo thermo=new();private readonly Dictionary<string,(double Min,double Max)?> ranges=new();
    private static string F(double n)=>n.ToString("0.0",CultureInfo.GetCultureInfo("fi-FI"));
    private (double Min,double Max)? RatioRange(string fluid) {
        if(ranges.TryGetValue(fluid,out var cached))return cached;
        double? Pressure(double temperature,bool bubble){double lo=-1,hi=200;for(var i=0;i<45;i++){var mid=(lo+hi)/2;var t=thermo.SaturationAtGauge(fluid,mid,bubble);if(t==null){hi=mid;continue;}if(t<temperature)lo=mid;else hi=mid;}var value=thermo.SaturationAtGauge(fluid,(lo+hi)/2,bubble);return value is {} t2&&Math.Abs(t2-temperature)<.2?(lo+hi)/2+1.01325:null;}
        var values=new List<double>();foreach(var evap in new[]{0,3,5,7})foreach(var cond in new[]{35,40,45,50,55})if(Pressure(evap,false) is {} low&&Pressure(cond,true) is {} high&&low>0)values.Add(high/low);
        return ranges[fluid]=values.Count>0?(values.Min(),values.Max()):null;
    }
    public IReadOnlyList<Assessment> Evaluate(Reading? reading,string fluid,string expansion,Compressor compressor,IReadOnlyCollection<string> manualRoles,bool electricalEnabled=true,bool heatingMode=false,IReadOnlyCollection<(string Key,string Label)>? requiredMeasurements=null,string evapSide="",string condSide="",bool heatPump=false,double electricalMeterFactor=1.0,string equipmentType="",bool pumpDown=false,double? startLow=null,double? startHigh=null) {
        var result=new List<Assessment>();if(reading==null)return new[]{new Assessment(AssessmentLevel.Limitation,"Odotetaan mittausarvoja","Arvio muodostetaan käytettävissä olevista anturi- ja käsinarvoista.")};
        var p=reading.payload;var c=reading.calculated;
        var suctionMeasured=!manualRoles.Contains("LowPressure");
        var run=UnitRun.Classify(p,c,pumpDown,startLow,startHigh,suctionMeasured,compressor.RatedCurrentA,compressor.NominalPowerW());
        if(run==UnitRunState.PumpDown) result.Add(new(AssessmentLevel.Warning,"Laite pysähtynyt (pump down)",suctionMeasured?UnitRun.PumpDownText:UnitRun.ManualIdleText));
        else if(run==UnitRunState.Stopped) result.Add(new(AssessmentLevel.Warning,"Laite ei käy",suctionMeasured?UnitRun.StoppedText:UnitRun.ManualIdleText));
        var showFunctional=run is UnitRunState.Running or UnitRunState.Unknown;
        // Sähkömittarin kerroin (sääntö 5) sovelletaan täsmälleen kerran:
        // laskennassa ja näytössä. Mittausnäytteen payload sisältää raakan
        // mittaridataa, joten arvio käyttää samaa skaalattua tehoa kuin
        // COP-laskenta ja kojelauta. Käsinsyötetty teho on jo käyttäjän antama
        // oikea luku, joten sitä ei kerrota.
        var powerW=Measurement.DisplayElectricalPowerW(reading,electricalMeterFactor);
        var meterCurrentScaled=Measurement.DisplayElectricalCurrentA(reading,"electrical_current_a",electricalMeterFactor,manualRoles.Contains("ElectricalCurrent"));
        // Puuttuvat mittauspisteet luetellaan suoraan: analyysi on osittainen,
        // jos jokin näistä puuttuu. Oletuslista on kylmäainepuolen viisi lukemaa;
        // mittausasema antaa oman kokoonpanon mukaisen listan, johon kuuluvat
        // myös liuospuolen lämpötilat ja virtaama.
        var required=requiredMeasurements?.ToArray()??new[]{("p_low_barg","imupaine"),("p_high_barg","korkeapaine"),("t_suction_c","imukaasu"),("t_discharge_c","kuumakaasu"),("t_liquid_c","nestelinja")};
        var missing=required.Where(x=>p.GetValueOrDefault(x.Key)==null).Select(x=>x.Label).ToArray();
        if(missing.Length>0)result.Add(new(AssessmentLevel.Limitation,"Arvio on osittainen","Puuttuu: "+string.Join(", ",missing)+". Puuttuvaa lukemaa ei korvata nollalla eikä sen perusteella tehdä vikapäätelmää."));
        if(Refrigerants.IsKnown(fluid)&&!SaturationTables.Has(fluid)) result.Add(new(AssessmentLevel.Limitation,Refrigerants.MissingTable,"CoolPropissa ei ole tämän aineen kyllästysdataa. Lukuja ei arvioida."));
        else if(p.GetValueOrDefault("p_low_barg")!=null&&c.GetValueOrDefault("evap_saturation_c")==null||p.GetValueOrDefault("p_high_barg")!=null&&c.GetValueOrDefault("cond_saturation_c")==null)result.Add(new(AssessmentLevel.Warning,"Kyllästyslämpöä ei voida laskea","Paine on kylmäaineen taulukkoalueen ulkopuolella tai kylmäaine puuttuu. Tarkista valinta ja bar(g)/bar(a); arvoa ei ekstrapoloida."));
        if(manualRoles.Count>0)result.Add(new(AssessmentLevel.Note,$"Analyysissä {manualRoles.Count} käsinarvoa","Käsinarvot täydentävät vain puuttuvia anturiarvoja. Ne ovat tämän käynnistyskerran analyysiarvoja, eivät todiste anturiyhteydestä eikä niitä lähetetä anturidatana."));
        // Lähestymislämpötilat: pieni lämpötilaero kylläislämpötilaan tarkoittaa,
        // ettei mitattua lämpötilaa voi pitää luotettavana. Kumpikin lämmönvaihtimi
        // nimetään omalla nimellään ja väliaine mainitaan, jottei havainto jää
        // geneeriseksi: sama teksti löytyy verkkokäyttöliittymästä.
        var manualSuction=manualRoles.Contains("LowPressure");
        Assessment BySuction(Assessment item) {
            if(!manualSuction)return item;
            var level=item.Level==AssessmentLevel.Warning?AssessmentLevel.Note:item.Level;
            var title=item.Title.Contains("arvio – imupaine käsin",StringComparison.Ordinal)?item.Title:item.Title+" · arvio – imupaine käsin";
            return item with {Level=level,Title=title};
        }
        var analysis=PerformanceAnalysis.Evaluate(reading,heatingMode,fluid);
        var evapMedium=MediumLabel(evapSide);var condMedium=MediumLabel(condSide);
        if(analysis.Approach.EvaporatorTooSmall) {
            var outC=p.GetValueOrDefault("evap_out_c")??p.GetValueOrDefault("evap_air_out_c");
            var sat=c.GetValueOrDefault("evap_saturation_c");
            var reference=sat is {} s
                ?"Viitearvot: lähestymislämpö vähintään 3 K, eli höyrystimen lähtölämpötila vähintään "+F(s+3)+" °C (mitattu "+(outC is {} o?F(o):"—")+" °C)."
                :"";
            result.Add(BySuction(With(new(AssessmentLevel.Warning,"Höyrystimen lähestymislämpö on pieni",ApproachWarning(analysis.Approach.EvaporatorK!.Value,"höyrystimen",evapMedium,outC,sat,"höyrystymislämpö")),"measurement",reference,ApproachAction("höyrystimen"))));
        }
        if(analysis.Approach.CondenserTooSmall) {
            var outC=p.GetValueOrDefault("cond_out_c")??p.GetValueOrDefault("cond_air_out_c");
            var sat=c.GetValueOrDefault("cond_saturation_c");
            var reference=sat is {} s
                ?"Viitearvot: lähestymislämpö vähintään 3 K, eli lauhduttimen lähtölämpötila enintään "+F(s-3)+" °C (mitattu "+(outC is {} o?F(o):"—")+" °C)."
                :"";
            result.Add(With(new(AssessmentLevel.Warning,"Lauhduttimen lähestymislämpö on pieni",ApproachWarning(analysis.Approach.CondenserK!.Value,"lauhduttimen",condMedium,outC,sat,"lauhdumislämpö")),"measurement",reference,ApproachAction("lauhduttimen")));
        }
        // Liuospuolen lämpötilaerot: lämpöteho lasketaan näistä, joten pieni
        // lämpötilaero tekee lämpötehosta herkän yhden asteen mittausvirheelle.
        if(analysis.FluidDelta.EvaporatorTooSmall)result.Add(With(new(AssessmentLevel.Warning,"Höyrystimen lämpötilaero on pieni",FluidDeltaWarning(analysis.FluidDelta.EvaporatorK!.Value,"höyrystimen",evapMedium)),"measurement","Viitearvot: lämpötilaero vähintään 3 K (mitattu "+F(Math.Abs(analysis.FluidDelta.EvaporatorK!.Value))+" K).",FluidDeltaAction()));
        if(analysis.FluidDelta.CondenserTooSmall)result.Add(With(new(AssessmentLevel.Warning,"Lauhduttimen lämpötilaero on pieni",FluidDeltaWarning(analysis.FluidDelta.CondenserK!.Value,"lauhduttimen",condMedium)),"measurement","Viitearvot: lämpötilaero vähintään 3 K (mitattu "+F(Math.Abs(analysis.FluidDelta.CondenserK!.Value))+" K).",FluidDeltaAction()));
        // Energiatasapainon ristiintarkistus: kylmäainepuolen ja liuospuolen
        // lämpötehojen erotus.
        var balance=analysis.Balance;
        if(balance.DeviationPct is {} deviation&&balance.RefrigerantKw is {} refrigerantKw&&balance.FluidKw is {} fluidKw) {
            if(deviation>PerformanceAnalysis.BalanceWarningPct)
                result.Add(new(AssessmentLevel.Warning,"Energiatasapaino ei täsmää","Energiatasapaino ei täsmää: kylmäainepuolen ja liuospuolen lämpötehot eroavat "+F(deviation)+" % (kylmäaine "+F2(refrigerantKw)+" kW, liuos "+F2(fluidKw)+" kW). Tarkista käsin syötetty virtaama, liuosen tiheys ja lämpökapasiteetti sekä antureiden sijoitus."));
            else if(deviation>=PerformanceAnalysis.BalanceNotePct)
                result.Add(new(AssessmentLevel.Note,"Energiatasapainon poikkeama","Energiatasapainon poikkeama on "+F(deviation)+" % (kylmäaine "+F2(refrigerantKw)+" kW, liuos "+F2(fluidKw)+" kW). Pieni virtaama- tai anturivirhe selittää osan siitä."));
        } else if(balance.HeatingMode&&balance.SkippedReason!=null)
            result.Add(new(AssessmentLevel.Limitation,"Energiatasapainon tarkistus ei ole käytettävissä",balance.SkippedReason));
        // Kylmäaineen vajaus ja ylitäyttö.
        if(analysis.Charge.Undercharged)result.Add(BySuction(new(AssessmentLevel.Warning,"Kylmäainetta on liian vähän","Suuri tulistus ja pieni alijäähdytys: kylmäainetta on liian vähän. Tarkista kylmäainemäärä ja vuoto.")));
        // Ilmalauhduttimella suuri alijäähdytys ei ole ylitäyttö: nesteputki jäähtyy ulkona.
        if(analysis.Charge.Overcharged&&!EquipmentSides.IsAir(condSide))result.Add(new(AssessmentLevel.Warning,"Kylmäainetta on liikaa","Suuri alijäähdytys ja pieni tulistus: kylmäainetta on liikaa. Tarkista kylmäainemäärä."));
        // Alimitoitettu höyrystin kylmiö- ja pakastinkoneikossa: ilmahöyrystimellä
        // ilman ja höyrystymislämpötilan ero kertoo lämmönsiirron tehokkuudesta.
        // Split-laitteilla (ILP) on oma ilmapuolen diagnostiikka, jota tämä ei korvaa.
        if(evapSide=="direct") {
            var sizing=EvaporatorSizing.Evaluate(
                p.GetValueOrDefault("evap_air_out_c"),
                c.GetValueOrDefault("evap_saturation_c"),
                c.GetValueOrDefault("superheat_c"),
                c.GetValueOrDefault("subcooling_c"),
                equipmentType=="freezer",
                equipmentType is "cold_room" or "freezer");
            if(sizing!=null)result.Add(With(new(AssessmentLevel.Warning,sizing.Title,sizing.Explanation),"functional",sizing.Reference,sizing.Action));
        }
        if(c.GetValueOrDefault("superheat_c") is {} sh){var eev=expansion=="eev";var lo=eev?2.0:4;var hi=eev?8.0:12;var gap=sh<lo?lo-sh:sh>hi?sh-hi:0;var level=gap==0?AssessmentLevel.Reference:gap<2?AssessmentLevel.Note:AssessmentLevel.Warning;result.Add(BySuction(new(level,$"Tulistus {F(sh)} K · {(eev?"EEV":"TXV")}",sh<0?"Negatiivinen laskennallinen tulistus: tarkista kylmäaine, paine ja anturin mittauspaikka. Lukema ei yksin osoita venttiilivikaa.":$"Yleinen vertailu {lo}–{hi} K, ei säätöohje. "+(gap>0?"Arvo poikkeaa vertailusta: tarkista kuorma, anturipaikat ja valmistajan tavoite.":"Arvo on vertailualueella; varmista silti valmistajan tavoite ja käyttötila."))));}
        if(showFunctional&&p.GetValueOrDefault("p_high_barg")!=null&&c.GetValueOrDefault("cond_saturation_c") is {} condSat){var gap=Math.Max(35-condSat,condSat-45);if(gap>0){var level=gap<2?AssessmentLevel.Note:AssessmentLevel.Warning;result.Add(new(level,$"Lauhtumislämpö {F(condSat)} °C","Lauhtumislämpö on laskettu korkeapaineesta kuplapisteenä. Vertailualue 35–45 °C."+(gap<2?" Poikkeama on alle 2 K, joten kyse on tiedosta.":"")));}}
        if(c.GetValueOrDefault("subcooling_c") is {} sc)result.Add(SubcoolingNote(sc,EquipmentSides.IsAir(condSide),p.GetValueOrDefault("t_liquid_c"),OutdoorAirC(p,equipmentType)));
        if(p.GetValueOrDefault("p_low_barg") is {} low&&p.GetValueOrDefault("p_high_barg") is {} high&&low+1.01325>0){var ratio=(high+1.01325)/(low+1.01325);var range=RatioRange(fluid);var outside=ratio<1.15||range is {} r&&(ratio<r.Min*.8||ratio>r.Max*1.15);result.Add(BySuction(new(outside?AssessmentLevel.Warning:AssessmentLevel.Reference,$"Painesuhde {F(ratio)}",ratio<1.15?"Paine-ero on pieni: kompressori voi olla pysähtynyt tai järjestelmä tasaantumassa. Tarkista käyntitila ennen vian arviointia.":range is {} rr?$"{fluid}:n suuntaa-antava vertailu {F(rr.Min)}–{F(rr.Max)} (höyrystyminen 0–7 °C, lauhtuminen 35–55 °C). Käyttötila ja kuorma vaikuttavat.":"Painesuhde käyttää absoluuttipaineita. Kylmäaineelle ei ole tämän käyttöalueen vertailua.")));}
        if(electricalEnabled&&c.GetValueOrDefault("cop")==null){var meterCurrent=meterCurrentScaled;var meterIdle=p.GetValueOrDefault("_status_electrical_connected")==1&&meterCurrent is >=0&&meterCurrent<=0.5;var reason=reading.CopBlockReason??(meterIdle?"Sähkömittari on yhteydessä, mutta lukee 0 A: laite on todennäköisesti pois päältä tai mittari ei ole asennettu mittaamaan.":powerW is not >50?"Sähköteho puuttuu tai kuorma on liian pieni luotettavaan COP-arvioon.":string.IsNullOrWhiteSpace(compressor.Manufacturer)?"Projektin kompressori- ja suoritusarvot puuttuvat.":"Lämpötehon laskentaan tarvittavat mittaukset tai kompressorin suoritusarvot puuttuvat.");result.Add(new(AssessmentLevel.Limitation,"COP ei ole arvioitavissa",reason+" Puuttuva COP ei tarkoita nillahyötysuhdetta."));}
        // Lämpöpumpun COP:n peruste kerrotaan: hyödyllinen teho on lämmitystilassa
        // lämpöteho ja jäähdytystilassa jäähdytysteho. Sama peruste kuin
        // verkkokäyttöliittymässä.
        if(heatPump&&c.GetValueOrDefault("cop") is {} copValue) {
            // Sähköteho on skaalattu kertoimella: sama luku, jota COP-laskenta käytti.
            var power=powerW;
            var useful=power is >0?copValue*power.Value/1000:0;
            var basis=heatingMode?"lämpötehosta (lauhduttimen puolelta)":"jäähdytystehosta (höyrystimen puolelta)";
            result.Add(new(AssessmentLevel.Note,"Lämpöpumpun COP:n peruste",$"COP on laskettu {basis}: hyödyllinen teho {F2(useful)} kW ja sähköteho {F2((power??0)/1000)} kW ({F2(copValue)})."));
        }
        if(!showFunctional) result.RemoveAll(a=>a.Title.StartsWith("Tulistus")||a.Title.StartsWith("Alijäähdytys")||a.Title.StartsWith("COP")||a.Title.StartsWith("Höyrystimen")||a.Title.StartsWith("Lauhduttimen")||a.Title.StartsWith("Kylmäainetta")||a.Title.StartsWith("Lauhtumis")||a.Title.StartsWith("Energiatasapaino")||a.Title.StartsWith("Lämpöpumpun"));
        if(result.Count==0)result.Add(new(AssessmentLevel.Limitation,"Ei riittävästi vertailutietoja","Tarkista mittauspisteet, projektin kylmäaine ja laitteen käyttötila."));
        return result.OrderByDescending(a=>a.Level).Take(8).ToArray();
    }
    /// <summary>
    /// Alijäähdytyksen huomautus.
    ///
    /// Vesilauhduttimella vertailu on 3–10 K. Ilmalauhduttimella nesteputki
    /// jäähtyy ulkona, joten 4–8 K ei ole normaalialue. Nesteen ollessa
    /// 0–10 K ulkolämpötilan yläpuolella suuri alijäähdytys ei ole vika.
    /// Ilman ulkolämpötilaa korkea alijäähdytys on havainto. Alle 2 K voi
    /// silti tarkoittaa vajaata täyttöä.
    /// </summary>
    /// <summary>
    /// Ulkoilman lämpötila arviointiin.
    ///
    /// ILP:llä käytetään ilp_outdoor_ambient_c (mittaus, käsin tai kennon
    /// imupuolelta johdettu ARVIO). Lauhduttimen tuloilmaa ei käytetä, koska
    /// se voi olla sisäilma. Muilla ilmalauhduttimilla tuloilma on ulkoilma.
    /// </summary>
    private static double? OutdoorAirC(IReadOnlyDictionary<string,double?> payload,string equipmentType)=>
        equipmentType=="air_to_air_hp"
            ?payload.GetValueOrDefault("ilp_outdoor_ambient_c")
            :payload.GetValueOrDefault("ilp_outdoor_ambient_c")??payload.GetValueOrDefault("cond_air_in_c");

    private static Assessment SubcoolingNote(double sc,bool airCondenser,double? liquidC,double? outdoorC) {
        var title=$"Alijäähdytys {F(sc)} K";
        if(sc<0)return new(AssessmentLevel.Warning,title,"Negatiivinen alijäähdytys: tarkista nestelinjan mittauspaikka, kylmäaine ja paine. Tulos ei yksin osoita kylmäainevajetta.");
        if(!airCondenser) {
            var outside=sc<3||sc>10;
            return new(outside?AssessmentLevel.Warning:AssessmentLevel.Reference,title,"Yleinen tarkistusalue 3–10 K, ei täyttöohje. "+(outside?"Vertaa valmistajan tavoitearvoon ja käyntiolosuhteisiin.":"Arvo on vertailualueella; tämä ei yksin varmista oikeaa kylmäainetäyttöä."));
        }
        if(sc<2)return new(AssessmentLevel.Warning,title,"Pieni alijäähdytys voi viitata vajaaseen täyttöön. Ilmalauhduttimella suuri alijäähdytys kylmässä ulkoilmassa on normaali, mutta alle 2 K ei selity ulkolämpötilalla.");
        if(outdoorC is {} outdoor&&liquidC is {} liquid&&liquid>=outdoor&&liquid<=outdoor+10)
            return new(AssessmentLevel.Reference,title,"Nesteen lämpötila on 0–10 K ulkolämpötilan yläpuolella. Ilmalauhduttimella nesteputki jäähtyy ulkona mittauspisteen lähellä paisuntaventtiiliä, joten suuri alijäähdytys ei ole vika.");
        if(sc>10)return new(AssessmentLevel.Note,title,outdoorC==null
            ?"Ulkolämpötilaa ei ole mitattu. Ilmalauhduttimella korkea alijäähdytys on havainto, ei varoitus: nesteputki voi jäähtyä ulkona."
            :"Nesteen lämpötila ei ole 0–10 K ulkolämpötilan yläpuolella. Ilmalauhduttimella korkea alijäähdytys kirjataan havaintona, ei varoituksena.");
        return new(AssessmentLevel.Reference,title,"Ilmalauhduttimella ei käytetä 4–8 K normaalialuetta. Alle 10 K alijäähdytys ei ole vika.");
    }
    private static string F2(double n)=>n.ToString("0.00",CultureInfo.GetCultureInfo("fi-FI"));
    /// <summary>
    /// Lähestymislämpötilan varoitusteksti.
    ///
    /// Lähestymislämpötila on lämpönvaihtimen toisen puolen ja kylmäaineen
    /// kylläislämpötilan ero. Se ei esiinny lämpötehon laskennassa, joten siitä
    /// ei voi päätellä lämpötehon virheriskiä. Pieni ero tarkoittaa, että mitattu
    /// lämpötila on käytännössä kylmäaineen kylläislämpötila: yhden asteen virhe
    /// on moninkertainen itse lämpötilaeroon nähden.
    ///
    /// Teksti nimeää lämmönvaihtimen, väliaineen ja lämpötilaparin, jotta
    /// lukija tietää mistä lukemasta on kyse.
    /// </summary>
    /// <param name="deltaK">lähestymislämpö (K)</param>
    /// <param name="genitive">lämmönvaihtimen genetiivi (höyrystimen/lauhduttimen)</param>
    /// <param name="medium">väliaineen nimi</param>
    /// <param name="outC">mitattu lähtölämpötila (°C)</param>
    /// <param name="saturationC">kylmäaineen kylläislämpötila (°C)</param>
    /// <param name="saturationName">kylläislämpötilan nimi (höyrystymislämpö/lauhdumislämpö)</param>
    private static string ApproachWarning(double deltaK,string genitive,string medium,double? outC,double? saturationC,string saturationName) {
        var shown=RoundedDelta(deltaK);
        var impact=shown<1
            ? "on noin "+RoundPercent(1.0/shown)+"-kertainen"
            : "on noin "+RoundPercent(100.0/shown)+" %";
        return Capitalize(genitive)+" lähestymislämpö on pieni ("+DeltaText(shown)+" K): "
            +"mitattu lähtölämpötila "+(outC is {} o?F(o)+" °C":"—")+" ("+medium+") "
            +"ja kylmäaineen "+saturationName+" "+(saturationC is {} s?F(s)+" °C":"—")+". "
            +"Lähestymislämpö kertoo, kuinka lähellä lämmönvaihtimen toinen puoli pääsee kylmäaineen kylläispisteeseen. "
            +"Pieni arvo tarkoittaa, ettei mitattua lämpötilaa voi erottaa kylläislämpötilasta: yhden asteen mittausvirhe "
            +impact+" itse lämpötilaeroon nähden, joten "+genitive+" lämpötehoa ei voi pitää luotettavana. "
            +"Varmista antureiden eristäminen, asennus lämpötahnalla ja eristyksellä putken pinnalle sekä painemittauksen tarkkuus.";
    }

    /// <summary>
    /// Liuospuolen lämpötilaeron varoitusteksti.
    ///
    /// Lämpöteho lasketaan liuospuolelta lämpötilaeron kautta
    /// (Q = m_dot · cp · ΔT), joten yhden asteen mittausvirhe muuttaa lämpötehoa
    /// suhteellisesti noin 100 / ΔT prosenttia.
    /// </summary>
    /// <param name="deltaK">lämpötilaero (K)</param>
    /// <param name="genitive">lämmönvaihtimen genetiivi (höyrystimen/lauhduttimen)</param>
    /// <param name="medium">väliaineen nimi</param>
    private static string FluidDeltaWarning(double deltaK,string genitive,string medium) {
        var shown=RoundedDelta(deltaK);
        var percent=Math.Clamp(RoundPercent(100.0/shown),1,9999);
        return Capitalize(genitive)+" lämpötilaero on pieni ("+DeltaText(shown)+" K, "+medium+"): "
            +"lämpöteho lasketaan tästä lämpötilaerosta (Q = m_dot · cp · ΔT), joten yhden asteen "
            +"mittausvirhe muuttaa lämpötehoa noin "+percent+" %:lla. Varmista antureiden eristäminen ja asennus "
            +"lämpötahnalla ja eristyksellä putken pinnalle.";
    }

    /// <summary>
    /// Väliaineen nimi suomeksi.
    ///
    /// Sama nimitys kuin verkkokäyttöliittymässä, jotta havainnot lukevat
    /// samalla tavalla kaikilla alustoilla.
    /// </summary>
    public static string MediumLabel(string side)=>side switch {
        "water"=>"vesi",
        "glycol"=>"vesi/glykoli",
        "brine"=>"keruuliuos",
        "air"=>"ilma",
        "direct"=>"suora kylmäaine–ilma",
        _=>"väliaine",
    };

    /// <summary>
    /// Lisää havainnolle ongelman luonteen, viitearvon ja korjausehdotuksen.
    ///
    /// Sama rakenne kuin palvelimella, joten mittausaseman oma pikakartoitus
    /// ja palvelimen analyysi näyttävät tiedot samalla tavalla.
    /// </summary>
    private static Assessment With(Assessment item,string kind,string reference,string action)=>
        item with {Kind=kind,Reference=reference,Action=action,Explanation=(item.Explanation+" "+reference+" "+action).Trim()};

    /// <summary>Lähestymislämpötilan korjausehdotus.</summary>
    private static string ApproachAction(string genitive)=>
        "Korjaus: tarkista ensin mittaus - antureiden eristys ja asennus lämpötahnalla, "
        +"anturien mittauspaikka sekä painemittauksen tarkkuus. Jos lukemat ovat kunnossa, "
        +"tarkista kylmäaineen määrä ja "+genitive+" pinta: vajaus kasvattaa lähestymislämpöä.";

    /// <summary>Liuospuolen lämpötilaeron korjausehdotus.</summary>
    private static string FluidDeltaAction()=>
        "Korjaus: tarkista liuospuolen virtaama (putkisto, sulkuventtiilit, pumppu), liuoksen "
        +"pitoisuus ja lämmökapasiteetti sekä antureiden eristys ja asennus. Pieni lämpötilaero "
        +"voi myös tarkoittaa liian suurta virtaamaa suhteessa tehoon.";

    /// <summary>Iso alkkiraha suomalaiseen lauseeseen.</summary>
    private static string Capitalize(string value)=>value.Length>0?char.ToUpper(value[0])+value.Substring(1):value;

    /// <summary>
    /// Pyöristää luvun puolilukua ylöspäin samaan tapaa kuin Android ja web.
    /// </summary>
    private static int RoundPercent(double value) => (int)Math.Floor(value + 0.5);

    /// <summary>
    /// Pyöristetty lämpötilaero, jota käytetään suhteiden laskennassa.
    ///
    /// Pyöristys tehdään ennen suhteen laskentaa, jotta luku, joka näytetään,
    /// vastaa myös sitä, mitä lukija laskee käsin.
    /// </summary>
    private static double RoundedDelta(double deltaK) {
        var magnitude=Math.Abs(deltaK);
        return magnitude<1 ? Math.Floor(magnitude*100.0+0.5)/100.0 : Math.Floor(magnitude*10.0+0.5)/10.0;
    }

    /// <summary>
    /// Muotoilee lämpötilaeron suomalaisella desimaalipilkulla.
    ///
    /// Alle yhden kelvinin ero näytetään kahdella desimaalilla, jotta se vastaa
    /// käsin laskettavaa suhdetta.
    /// </summary>
    private static string DeltaText(double magnitude) =>
        magnitude<1 ? magnitude.ToString("0.00",CultureInfo.GetCultureInfo("fi-FI")) : F(magnitude);
}
