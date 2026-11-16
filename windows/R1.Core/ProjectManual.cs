namespace R1.Core;

/// <summary>
/// Projektin käsinarvot, sama muoto kuin webissä.
///
/// <c>manual_points</c> on payload-avaimista koostuva objekti
/// (<c>p_low_barg</c>, <c>evap_flow</c>, <c>electrical_power_w</c>).
/// Nestevirtaama kirjoitetaan lisäksi sarakkeisiin
/// <c>evap_flow_l_min</c> ja <c>cond_flow_l_min</c>. Nolla sarakkeessa
/// tarkoittaa, ettei virtaamaa ole. Mitattu luku voittaa aina käsinarvon.
/// </summary>
public static class ProjectManual {
    public const string EvapFlowColumn="evap_flow_l_min";
    public const string CondFlowColumn="cond_flow_l_min";
    public readonly record struct Choice(double? Value,bool Manual);
    /// <summary>Mitattu arvo voittaa. Käsinarvoa käytetään vain, kun mittausta ei ole.</summary>
    public static Choice Select(double? measured,double? manual) {
        if(measured is {} value&&double.IsFinite(value))return new(value,false);
        if(manual is {} stored&&double.IsFinite(stored))return new(stored,true);
        return new(null,false);
    }
    /// <summary>
    /// Vanha sarakkeen virtaama täydentää puuttuvan <c>manual_points</c>-avaimen.
    /// Nolla ei ole virtaama. Avain, joka on jo objektissa, voittaa sarakkeen.
    /// </summary>
    public static void ApplyLegacyFlows(Dictionary<string,double> points,double? evapFlowLMin,double? condFlowLMin) {
        Adopt(points,"evap_flow",evapFlowLMin);
        Adopt(points,"cond_flow",condFlowLMin);
    }
    private static void Adopt(Dictionary<string,double> points,string key,double? legacy) {
        if(points.ContainsKey(key))return;
        if(legacy is {} value&&double.IsFinite(value)&&value>0)points[key]=value;
    }
    /// <param name="Points">Koko manual_points-objekti kirjoitettavaksi.</param>
    /// <param name="WriteEvapFlow">Kirjoitetaanko evap_flow_l_min.</param>
    /// <param name="EvapFlowLMin">Sarakkeen arvo. 0 tyhjentää.</param>
    /// <param name="WriteCondFlow">Kirjoitetaanko cond_flow_l_min.</param>
    /// <param name="CondFlowLMin">Sarakkeen arvo. 0 tyhjentää.</param>
    public sealed record Patch(Dictionary<string,double> Points,bool WriteEvapFlow,double EvapFlowLMin,bool WriteCondFlow,double CondFlowLMin);
    /// <summary>
    /// Yhdistää PC:n muokatut roolit nykyiseen objektiin.
    ///
    /// Muut avaimet säilyvät, jotta webin samalla hetkellä tallentama piste
    /// ei katoa. Virtaama 0 tai negatiivinen poistetaan objektista ja
    /// sarakkeeseen kirjoitetaan 0.
    /// </summary>
    public static Patch Build(IReadOnlyDictionary<string,double> current,IEnumerable<(string Role,double? Value)> edits) {
        var points=new Dictionary<string,double>(current);
        var writeEvap=false;var writeCond=false;double evap=0,cond=0;
        foreach(var (role,value) in edits) {
            if(!Measurement.Fields.TryGetValue(role,out var key))continue;
            var flow=role is "WaterFlow" or "CondWaterFlow";
            var keep=value is {} number&&double.IsFinite(number)&&(!flow||number>0)?number:(double?)null;
            if(keep is {} stored)points[key]=stored;else points.Remove(key);
            if(role=="WaterFlow"){writeEvap=true;evap=keep??0;}
            if(role=="CondWaterFlow"){writeCond=true;cond=keep??0;}
        }
        return new(points,writeEvap,evap,writeCond,cond);
    }
}
