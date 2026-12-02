namespace R1.Core;

/// <summary>
/// ILP:n (ilma-ilmalämpöpumpun) toimintatilan säännöt.
///
/// Portattu verkkokäyttöliittymästä (bc-smartapp: src/lib/r1Ilp.ts), jotta
/// mittausasema, tabletti ja verkko tunnistavat tilan samalla tavalla.
/// </summary>
public static class IlpOperatingMode {
    /// <summary>Jäähdytystila.</summary>
    public const string Cooling="cooling";
    /// <summary>Lämmitystila.</summary>
    public const string Heating="heating";
    /// <summary>Automaattinen tunnistus: tila ratkaistaan lukemista.</summary>
    public const string Auto="auto";
    /// <summary>Sulatus: tilaa ei voi valita, mutta kylmäainekierto on lämmityksen.</summary>
    public const string Defrost="defrost";
    /// <summary>Sisäilman lämpötilaero, jolla tila erottuu (K).</summary>
    public const double AirDeltaK=1.5;
    /// <summary>Kylmäaineen lämpötilaero, jolla tila erottuu (K).</summary>
    public const double RefrigerantDeltaK=1.0;

    /// <summary>
    /// Käsin valittu tila projektista.
    ///
    /// Tyhjä arvo tarkoittaa automaattista tunnistusta: tila ratkaistaan
    /// kylmäaineen ja ilman lämpötiloista. Käsin valittu tila ohjaa laskennan
    /// ja voittaa automaattisen tunnistuksen.
    /// </summary>
    public static string? Manual(string? operatingMode)=>operatingMode is Cooling or Heating?operatingMode:null;
    /// <summary>Onko tila automaattisesti tunnistettava.</summary>
    public static bool IsAuto(string? operatingMode)=>Manual(operatingMode)==null;

    /// <summary>
    /// Tila kylmäaineen lämpötiloista.
    ///
    /// ILP:n 4-tieventtiili kääntää saman putken suunnan, joten paksu putki (T1)
    /// on jäähdytyksessä imukaasu (viileä) ja lämmityksessä kuumakaasu (kuuma.
    /// Ulkoyksikön kennon anturi (T3) on imupuolella: lukema ei ole kennon
    /// todellinen haihtumis- tai lauhtumislämpötila, vaan lähellä ulkoilmaa.
    /// Tunnistus vertaa silti T1:n ja T3:n eroa, koska paksun putken lämpötila
    /// erottuu ulkoilman läheisestä lukemasta. T3:a ei käytetä haihtumislämpönä.
    /// </summary>
    public static string? FromRefrigerant(double? thickPipeC,double? outdoorCoilC) {
        if(thickPipeC is not {} thick||outdoorCoilC is not {} coil)return null;
        if(!double.IsFinite(thick)||!double.IsFinite(coil))return null;
        // Alle yhden asteen ero ei erota tiloja.
        if(Math.Abs(thick-coil)<RefrigerantDeltaK)return null;
        return thick>coil?Heating:Cooling;
    }

    /// <summary>
    /// Tila sisäyksikön ilman lämpötilaerosta.
    /// </summary>
    public static string? FromAirDelta(double? airInC,double? airOutC) {
        if(airInC is not {} airIn||airOutC is not {} airOut)return null;
        if(!double.IsFinite(airIn)||!double.IsFinite(airOut))return null;
        return FromAirDeltaK(airOut-airIn);
    }

    /// <summary>
    /// Tila sisäyksikön ilman lämpötilaerosta, kun ero on jo laskettu.
    /// </summary>
    public static string? FromAirDeltaK(double delta) {
        if(!double.IsFinite(delta))return null;
        if(delta>=AirDeltaK)return Heating;
        if(delta<=-AirDeltaK)return Cooling;
        return null;
    }

    /// <summary>
    /// Sisäyksikön puoli: se puoli, jossa on sekä tulo- että lähtölämpötila.
    ///
    /// Mittausasema lähettää T5/T6 aina höyrystimen avaimissa, mutta tabletti on
    /// joissakin versioissa siirtänyt ne lämmityksellä lauhduttimen avaimiin.
    /// Siksi puoli ratkaistaan ilman olemassaolon perusteella, ei avaimen nimen.
    /// </summary>
    public static string? IndoorSide(bool evapHasAir,bool condHasAir)=>evapHasAir&&!condHasAir?"evap":condHasAir&&!evapHasAir?"cond":null;

    /// <summary>Sisäyksikön puoli toimintatilan mukaan.</summary>
    public static string IndoorSide(string mode)=>mode==Heating?"cond":"evap";

    /// <summary>
    /// Ilmapuolen kosteuspisteiden näkyvyys piirikaavion sivupaneelissa.
    ///
    /// ILP:lla sääntö on oma: jäähdytyksessä kosteus kuuluu sisäilmaan (tulo ja
    /// lähtö), lämmityksessä sisäyksikko lämpiää kennon lämmöstä, joten siinä ei
    /// ole RH:ta. Muilla ilmapuolilla ilmaa mitataan ilman kosteusanturia, joten
    /// kaavioon näytetään vain ne pisteet, joista on arvo. Tyhjä RH-rivi ei vie
    /// turhaan tilaa lämmönvaihtimen paneelista.
    /// </summary>
    public static (bool Inlet,bool Outlet) AirHumidityVisible(string side,string? ilpMode,double? inletValue,double? outletValue) {
        if(ilpMode==null)return (inletValue!=null,outletValue!=null);
        if(ilpMode==Heating||side!=IndoorSide(ilpMode))return (false,false);
        return (true,true);
    }

    /// <summary>ILP:n kosteusantureiden tunnukset: RH1 on tuloilman ja RH2 lähtöilman anturi.</summary>
    public static string? HumiditySensorId(string side,bool inlet)=>inlet?(side=="evap"?"RH1":"RH2"):(side=="evap"?"RH2":null);

    /// <summary>
    /// Sisäkennon pinnan lämpötilan ero puhallusilmaan (K).
    ///
    /// Jäähdytyksessä kenno on puhallusilmaa kylmämpi ja lämmityksessä
    /// lämpimämpi. Käyttäjän antama sääntö: 1–2 K, joista käytetään keskiarvo.
    /// </summary>
    public const double CoilSurfaceDeltaK=1.5;

    /// <summary>
    /// Sulatustunnus: puhallusilma lämpeni ennen vähintään 3 K ja nyt ei
    /// lämpene enää lainkaan.
    ///
    /// Sisäkennolla ei ole luotettavaa lämpötila-anturia, joten sulatus
    /// tunnistetaan yksin sisäilman lämpötilaeron romahtamisesta.
    /// </summary>
    public static bool SupplyCollapsed(double? previousAirDelta,double? airDelta) {
        if(previousAirDelta is not {} previous||airDelta is not {} current)return false;
        if(!double.IsFinite(previous)||!double.IsFinite(current))return false;
        return previous>=3&&current<=0;
    }

    /// <summary>
    /// Sisäyksikön kennon pinnan lämpötila johdettuna puhallusilman lämpötilasta.
    ///
    /// Sisäkennolla ei ole luotettavaa lämpötila-anturia, joten kennon
    /// lämpötila arvioidaan puhallusilmasta: jäähdytyksessä kenno on
    /// puhallusilmaa 1,5 K kylmämpi ja lämmityksessä 1,5 K lämpimämpi.
    /// Epäselvässä tilassa arvoa ei näytetä.
    /// </summary>
    public static double? IndoorCoilTemperature(string? mode,double? outletAirC) {
        if(outletAirC is not {} outlet||!double.IsFinite(outlet))return null;
        if(mode==Cooling)return outlet-CoilSurfaceDeltaK;
        if(mode==Heating)return outlet+CoilSurfaceDeltaK;
        return null;
    }

    /// <summary>Tilan tunnistusjärjestystä kuvaavat syötteet.</summary>
    /// <param name="Defrost">Onko laite sulatuksessa.</param>
    /// <param name="ProjectOperatingMode">Projektin toimintatila: cooling, heating, auto tai tyhjä.</param>
    /// <param name="ReportedMode">Laitteen ilmoittama tila: 1 = lämmitys, 0 = jäähdytys.</param>
    /// <param name="ThickPipeC">Paksun putken lämpötila (T1).</param>
    /// <param name="OutdoorCoilC">Ulkoyksikön kennon lämpötila (T3).</param>
    /// <param name="ConfirmedAirMode">Sisäilman lämpötilaerosta vahvistettu tila (vahvistus on mittausaseman vastuulla).</param>
    public sealed record StateInput(
        bool Defrost=false,
        string? ProjectOperatingMode=null,
        double? ReportedMode=null,
        double? ThickPipeC=null,
        double? OutdoorCoilC=null,
        string? ConfirmedAirMode=null);

    /// <summary>
    /// ILP:n toimintatila.
    ///
    /// Tila ratkaistaan näin:
    /// 1. Laitteen sulatustila.
    /// 2. Käsin valittu tila projektista.
    /// 3. Laitteen ilmoittama tila.
    /// 4. Kylmäaineen lämpötilat (T1 ja T3).
    /// 5. Sisäyksikön ilman lämpötilaero, vahvistettu ennen käyttöä.
    /// </summary>
    public static string? Resolve(StateInput input) {
        if(input.Defrost)return Defrost;
        var manual=Manual(input.ProjectOperatingMode);
        if(manual!=null)return manual;
        if(input.ReportedMode is {} reported&&double.IsFinite(reported))return reported>0?Heating:Cooling;
        var refrigerant=FromRefrigerant(input.ThickPipeC,input.OutdoorCoilC);
        if(refrigerant!=null)return refrigerant;
        return input.ConfirmedAirMode is Cooling or Heating?input.ConfirmedAirMode:null;
    }

    /// <summary>
    /// Näytetäänkö ILP-kaavion painemittari.
    ///
    /// Molemmat mittarit piirretään aina, myös kun lukema puuttuu tai on
    /// virheellinen. Näkyvyyttä ei sidota nykyiseen arvoon, jotta mittari ei
    /// vaihda paikkaa eikä katoa, kun paine vilkkuu vikatilan rajalla.
    /// </summary>
    public static bool ShowPressureGauge(string metricKey)=>metricKey is "p_low_barg" or "p_high_barg";
}
