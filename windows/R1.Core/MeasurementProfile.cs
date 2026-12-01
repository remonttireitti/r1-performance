namespace R1.Core;

/// <summary>
/// Mittausprofiili: mitä mittauspisteitä mittaustapa käyttää.
///
/// Samalla laiteella mitataan eri tavalla. Maalämpöpumpussa molemmat piirit
/// ovat nesteitä, joten energiatasapaino lasketaan tarkasti. Kylmiö- ja
/// pakastekoneikossa riittää kylmäainepuolen mittaukset ja profiilikohtaiset
/// tulistusrajat. Ilma-ilmalämpöpumpussa korkeapaine jää mittaamatta ja
/// teho lasketaan ilman kosteudesta.
///
/// Profiili on sama kuin verkkokäyttöliittymän mittausprofiili, jotta
/// kaikki alustat näyttävät saman mittaussuunnitelman.
/// </summary>
/// <param name="Id">profiilin tunnus</param>
/// <param name="Label">nimi suomeksi</param>
/// <param name="Requirements">mitä profiili tarvitsee</param>
/// <param name="HighPressure">mitataanko korkeapaine</param>
/// <param name="Roles">mittausroolit, joita profiili käyttää</param>
/// <param name="Points">mittauspisteet (mittausarvon avaimet), joita profiili käyttää</param>
public sealed record MeasurementProfile(
    string Id,
    string Label,
    string Requirements,
    bool HighPressure,
    IReadOnlyList<string> Roles,
    IReadOnlyList<string> Points) {
    /// <summary>Kuuluuko rooli tähän profiiliin.</summary>
    public bool Includes(string role)=>Roles.Contains(role);
    /// <summary>
    /// Näytettävä nimi.
    ///
    /// Valikossa profiili näytetään nimellä, ei koko tietueena.
    /// </summary>
    public override string ToString()=>Label;
}

public static class MeasurementProfiles {
    /// <summary>Täysi kylmäpiiri + nesteet (MLP, VILP, Chiller).</summary>
    public static readonly MeasurementProfile FullCircuit=new(
        "full_circuit",
        "Täysi kylmäpiiri + nesteet",
        "2 painetta + 6–8 PT1000-anturia + nesteiden virtaamat. Piirtää täyden log p, h -kaavion ja tekee energiatasapainon ristiintarkastuksen.",
        true,
        new[]{
            "LowPressure","HighPressure","SuctionTemperature","DischargeTemperature","LiquidTemperature",
            "EvapInTemperature","EvapOutTemperature","CondInTemperature","CondOutTemperature",
            "WaterFlow","CondWaterFlow","HeatSupplyTemperature","HeatReturnTemperature",
            "HeatCircuitFlow","HeatFlow","DhwSupplyTemperature","ElectricalPower"},
        new[]{
            "p_low_barg","p_high_barg","t_suction_c","t_discharge_c","t_liquid_c",
            "evap_in_c","evap_out_c","evap_flow","cond_in_c","cond_out_c","cond_flow",
            "electrical_power_w"});

    /// <summary>Kylmä- ja pakastekoneikot.</summary>
    public static readonly MeasurementProfile RefrigerationPlant=new(
        "refrigeration_plant",
        "Kylmä- ja pakastekoneikot",
        "2 painetta + kompressorin ja nesteiden lämpötiloja. Piirtää log p, h -kaavion ja käyttää profiilikohtaisia tulistusrajoja.",
        true,
        new[]{
            "LowPressure","HighPressure","SuctionTemperature","DischargeTemperature","LiquidTemperature",
            "CoilTemperature","EvapCoilTemperature","CondCoilTemperature",
            "CondAirInTemperature","CondAirOutTemperature","CondAirVelocity","CondAirVolumeFlow",
            "ElectricalPower"},
        new[]{
            "p_low_barg","p_high_barg","t_suction_c","t_discharge_c","t_liquid_c",
            "t_coil_c","evap_coil_c","cond_coil_c","cond_air_in_c","cond_air_out_c",
            "cond_airflow_m3h","electrical_power_w"});

    /// <summary>Ilma-ilmalämpöpumppu jäähdytystilassa.</summary>
    public static readonly MeasurementProfile SplitCooling=new(
        "split_cooling",
        "Ilma-ilmalämpöpumppu (jäähdytys)",
        "Yksi paine: imupaine. Kylmäaineen putkien lämpötilat, sisäyksikön imu- ja puhallusilma sekä ulkoyksikön kenno ja puhallus. Ulkoilma syötetään tarvittaessa erikseen.",
        false,
        new[]{
            "LowPressure","SuctionTemperature","DischargeTemperature","LiquidTemperature",
            "EvapAirInTemperature","EvapAirOutTemperature","EvapAirInHumidity","EvapAirOutHumidity",
            "AirVelocity","AirVolumeFlow","CondAirInTemperature","CondAirOutTemperature",
            "ElectricalPower"},
        new[]{
            "p_low_barg","t_suction_c","t_discharge_c","t_liquid_c",
            "evap_air_in_c","evap_air_out_c","evap_air_humidity_in_pct","evap_air_humidity_out_pct",
            "evap_airflow_m3h","cond_air_in_c","cond_air_out_c","electrical_power_w"});

    public static readonly MeasurementProfile SplitHeating=new(
        "split_heating",
        "Ilma-ilmalämpöpumppu (lämmitys)",
        "Yksi paine: korkeapaine. Kylmäaineen putkien lämpötilat, sisäyksikön imu- ja puhallusilma sekä ulkoyksikön kenno ja puhallus. Ulkoilma syötetään tarvittaessa erikseen.",
        true,
        new[]{"HighPressure","DischargeTemperature","LiquidTemperature","EvapAirInTemperature","EvapAirOutTemperature","CondAirInTemperature","CondAirOutTemperature","CondAirVolumeFlow","ElectricalPower"},
        new[]{"p_high_barg","t_discharge_c","t_liquid_c","evap_air_in_c","evap_air_out_c","cond_air_in_c","cond_air_out_c","cond_airflow_m3h","electrical_power_w"});

    /// <summary>Kaikki profiilit.</summary>
    public static readonly MeasurementProfile[] All={FullCircuit,RefrigerationPlant,SplitCooling,SplitHeating};

    /// <summary>Mittauspisteen nimet suomeksi.</summary>
    public static readonly Dictionary<string,string> PointLabels=new(){
        ["p_low_barg"]="imupaine",
        ["p_high_barg"]="korkeapaine",
        ["t_suction_c"]="imukaasu",
        ["t_discharge_c"]="kuumakaasu",
        ["t_liquid_c"]="nestelinja",
        ["t_coil_c"]="kenno",
        ["ilp_outdoor_ambient_c"]="ILP: ulkoilma",
        ["evap_coil_c"]="höyrystimen kenno",
        ["cond_coil_c"]="lauhduttimen kenno",
        ["evap_in_c"]="höyrystimen neste sisään",
        ["evap_out_c"]="höyrystimen neste ulos",
        ["evap_flow"]="höyrystimen virtaama",
        ["cond_in_c"]="lauhduttimen neste sisään",
        ["cond_out_c"]="lauhduttimen neste ulos",
        ["cond_flow"]="lauhduttimen virtaama",
        ["evap_air_in_c"]="höyrystimen ilma sisään",
        ["evap_air_out_c"]="höyrystimen ilma ulos",
        ["evap_airflow_m3h"]="höyrystimen ilmavirtaus",
        ["evap_air_humidity_in_pct"]="höyrystimen ilma sisään (kosteus)",
        ["evap_air_humidity_out_pct"]="höyrystimen ilma ulos (kosteus)",
        ["cond_air_in_c"]="lauhduttimen ilma sisään",
        ["cond_air_out_c"]="lauhduttimen ilma ulos",
        ["cond_airflow_m3h"]="lauhduttimen ilmavirtaus",
        ["electrical_power_w"]="sähköteho",
    };

    /// <summary>Mittauspisteen yksikkö.</summary>
    public static readonly Dictionary<string,string> PointUnits=new(){
        ["p_low_barg"]="bar(g)",["p_high_barg"]="bar(g)",
        ["t_suction_c"]="°C",["t_discharge_c"]="°C",["t_liquid_c"]="°C",["t_coil_c"]="°C",
        ["ilp_outdoor_ambient_c"]="°C",
        ["evap_coil_c"]="°C",["cond_coil_c"]="°C",
        ["evap_in_c"]="°C",["evap_out_c"]="°C",["evap_flow"]="l/min",
        ["cond_in_c"]="°C",["cond_out_c"]="°C",["cond_flow"]="l/min",
        ["evap_air_in_c"]="°C",["evap_air_out_c"]="°C",["evap_airflow_m3h"]="m³/h",
        ["evap_air_humidity_in_pct"]="%",["evap_air_humidity_out_pct"]="%",
        ["cond_air_in_c"]="°C",["cond_air_out_c"]="°C",["cond_airflow_m3h"]="m³/h",
        ["electrical_power_w"]="W",
    };

    /// <summary>
    /// Profiili tunnuksella.
    /// </summary>
    public static MeasurementProfile Find(string id)=>All.FirstOrDefault(p=>p.Id==id)??FullCircuit;

    /// <summary>
    /// Laitteen kokoonpanosta johdettu profiili.
    ///
    /// Sama sääntö kuin verkkokäyttöliittymässä: kylmiö- ja pakastekoneikot
    /// käyttävät koneikkoprofiilia, ilma-ilmalämpöpumppu jäähdytysprofiilia ja
    /// muut lämpöpumput täyden piirin profiilia.
    /// </summary>
    /// <param name="equipment">laitetyyppi</param>
    /// <param name="highPressure">mitataanko korkeapaine projektissa</param>
    /// <param name="profileId">verkkokäyttöliittymässä valittu profiili</param>
    public static MeasurementProfile For(string equipment,bool? highPressure,string? profileId=null,string? operatingMode=null){
        if(equipment=="air_to_air_hp") {
            // Käsin valittu tila määrää profiilin. Automaattisessa tilassa
            // profiili pysyy entisellään: mittauspisteet eivät vaihdu tilan
            // mukaan, vaan tila ratkaistaan joka lukemalla.
            if(operatingMode=="heating")return SplitHeating;
            if(operatingMode=="cooling")return SplitCooling;
            var stored=All.FirstOrDefault(p=>p.Id==profileId);
            return stored??SplitCooling;
        }
        if(!string.IsNullOrWhiteSpace(profileId)){
            var stored=All.FirstOrDefault(p=>p.Id==profileId);
            if(stored!=null)return stored;
        }
        if(equipment is "cold_room" or "freezer" or "air_conditioner")return RefrigerationPlant;
        if(highPressure==false)return SplitCooling;
        return FullCircuit;
    }
}
