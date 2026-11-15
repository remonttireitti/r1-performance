using System.Text.Json;
namespace R1.Core;
/// <summary>
/// Mittauspaikka: tehtävä, järjestysnumero, käyttäjän nimi ja mittausavain.
///
/// Mittausavain on sama kuin verkkokäyttöliittymässä ja Androidilla, jotta
/// sama arvo löytyy kaikilta aloilta. Ensimmäinen instanssi käyttää vanhaa
/// avainta (t_suction_c), joten yksipiiriset projektit jatkavat ennallaan.
/// </summary>
public sealed record SetupSlot(string Id,string Position,int Index,string Label,string Key);
/// <summary>Piirin laite: kompressori tai höyrystin.</summary>
public sealed record SetupUnit(int Index,string Kind,string? ModelId,bool IsEstimate,string? EstimateNote);
/// <summary>
/// Mittauskokoonpano: projektin mittauspaikat ja piirin rakenne.
///
/// Kokoonpano määritellään verkkokäyttöliittymässä ja se tallennetaan
/// projektin `measurement_setup`-sarakkeeseen. Mittausasema käyttää sitä
/// sidonnassa, mittausavainten nimissä ja kaavion piirrossa.
/// </summary>
public sealed class MeasurementSetup {
    /// <summary>Piirin tila: "single" (yksi piiri) tai "rack" (keskuskoneikko).</summary>
    public string Mode {get;init;}="single";
    /// <summary>Kompressorien määrä piirissä.</summary>
    public int Compressors {get;init;}=1;
    /// <summary>Höyrystimien määrä piirissä.</summary>
    public int Evaporators {get;init;}=1;
    /// <summary>Mittauspaikat.</summary>
    public IReadOnlyList<SetupSlot> Slots {get;init;}=Array.Empty<SetupSlot>();
    /// <summary>Piirin laitteet (kompressorit ja höyrystimet).</summary>
    public IReadOnlyList<SetupUnit> Units {get;init;}=Array.Empty<SetupUnit>();
    /// <summary>
    /// Onko kokoonpano monipisteinen. Monipisteisessä kokoonpanossa sidonta
    /// tehdään mittauspaikan, ei klassisen roolin mukaan.
    /// </summary>
    public bool IsMulti=>Mode=="rack"||Compressors>1||Evaporators>1;
    /// <summary>Oletuskokoonpano: yksi piiri ilman paikkoja (vanha toiminta).</summary>
    public static MeasurementSetup Default=>new();
    /// <summary>Suurin kompressorien määrä (sama raja kuin webissä).</summary>
    public const int MaxCompressors=4;
    /// <summary>Suurin höyrystimien määrä (sama raja kuin webissä).</summary>
    public const int MaxEvaporators=6;
    /// <summary>Mittauspaikan tehtävä ja sen mittausavain.</summary>
    private sealed record Position(string Id,string Label,string Unit,int Max,Func<int,string> Key,Kind Kind);
    /// <summary>
    /// Tehtävät ja niiden mittausavaimet. Avainten nimetys on sama kuin
    /// webissä (r1MeasurementSetup.ts), joten sama arvo löytyy molemmilta
    /// aloilta.
    /// </summary>
    private static readonly Position[] Positions={
        new("pressure_low","Matalapaine (imukollektori)","bar(g)",1,_=>"p_low_barg",Kind.Pressure),
        new("pressure_high","Korkeapaine (lauhdutin)","bar(g)",1,_=>"p_high_barg",Kind.Pressure),
        new("suction_header","Yhteinen imuputki (konehuone)","°C",1,_=>"t_suction_header_c",Kind.Temperature),
        new("suction_line","Höyrystimen imuputki","°C",6,index=>TempKey("t_suction",index),Kind.Temperature),
        new("discharge_line","Kompressorin kuumakaasu","°C",4,index=>TempKey("t_discharge",index),Kind.Temperature),
        new("liquid_line","Nestelinja","°C",1,_=>"t_liquid_c",Kind.Temperature),
        new("evap_outlet","Höyrystimen ulostuloputki","°C",6,index=>$"evap_outlet_{index}_c",Kind.Temperature),
        new("evap_coil","Höyrystimen kenno","°C",6,index=>TempKey("evap_coil",index),Kind.Temperature),
        new("cond_coil","Lauhduttimen kenno","°C",4,index=>TempKey("cond_coil",index),Kind.Temperature),
        new("evap_in","Höyrystimen ilma tai vesi sisään","°C",1,_=>"evap_in_c",Kind.Temperature),
        new("evap_out","Höyrystimen ilma tai vesi ulos","°C",1,_=>"evap_out_c",Kind.Temperature),
    };
    /// <summary>
    /// Lämpötilan mittausavain: ensimmäinen instanssi käyttää vanhaa avainta,
    /// myöhemmät saavat järjenumeron avaimen perään.
    /// </summary>
    private static string TempKey(string name,int index)=>index<=1?name+"_c":name+"_"+index+"_c";
    /// <summary>Mittausavain tehtävän ja järjestysnumeron perusteella.</summary>
    public static string? KeyFor(string position,int index){
        var meta=Positions.FirstOrDefault(p=>p.Id==position);
        if(meta==null)return null;
        var safe=Math.Clamp(index,1,meta.Max);
        return meta.Key(safe);
    }
    /// <summary>Tehtävän suomenkielinen nimi.</summary>
    public static string LabelFor(string position)=>Positions.FirstOrDefault(p=>p.Id==position)?.Label??position;
    /// <summary>Tehtävän mittayksikkö.</summary>
    public static string UnitFor(string position)=>Positions.FirstOrDefault(p=>p.Id==position)?.Unit??"";
    /// <summary>Onko tehtävän mittauskanava paine- vai lämpötilakanava.</summary>
    public static Kind KindFor(string position)=>Positions.FirstOrDefault(p=>p.Id==position)?.Kind??Kind.Unknown;
    /// <summary>
    /// Lukee projektin mittauskokoonpanon.
    ///
    /// Puuttuva tai tyhjä sarake ei saa kaata projektin lukea: silloin
    /// palataan oletukseen, joka on yksi piiri ilman paikkoja (vanha
    /// toiminta).
    /// </summary>
    public static MeasurementSetup Parse(JsonElement? row) {
        if(row is not {} value || value.ValueKind!=JsonValueKind.Object)return Default;
        // Tyhjä objekti on sama asia kuin puuttuva sarake.
        if(!value.EnumerateObject().Any())return Default;
        string S(JsonElement item,string key){
            if(!item.TryGetProperty(key,out var x))return "";
            return x.ValueKind switch {
                JsonValueKind.String=>x.GetString()??"",
                JsonValueKind.Number=>x.ToString(),
                JsonValueKind.True=>"true",
                JsonValueKind.False=>"false",
                _=>""
            };
        }
        var mode=S(value,"mode")=="rack"?"rack":"single";
        var compressors=Count(S(value,"compressors"),MaxCompressors);
        var evaporators=Count(S(value,"evaporators"),MaxEvaporators);
        var slots=new List<SetupSlot>();
        if(value.TryGetProperty("slots",out var rows)&&rows.ValueKind==JsonValueKind.Array)foreach(var item in rows.EnumerateArray()) {
            if(item.ValueKind!=JsonValueKind.Object)continue;
            var meta=Positions.FirstOrDefault(p=>p.Id==S(item,"position"));
            if(meta==null)continue;
            // Keskuskoneikossa on yksi yhteinen imuputki. Vanhat tallennukset,
            // joissa höyrystimillä oli omat imuputket, pudotetaan.
            if(mode=="rack"&&meta.Id=="suction_line")continue;
            var index=Math.Clamp(Number(S(item,"index"),1),1,meta.Max);
            var id=meta.Id+"_"+index;
            if(slots.Any(s=>s.Id==id))continue;
            var label=S(item,"label").Trim();
            if(label=="")label=meta.Label;
            slots.Add(new(id,meta.Id,index,label,meta.Key(index)));
        }
        var units=new List<SetupUnit>();
        if(value.TryGetProperty("units",out var unitRows)&&unitRows.ValueKind==JsonValueKind.Array)foreach(var item in unitRows.EnumerateArray()) {
            if(item.ValueKind!=JsonValueKind.Object)continue;
            var kind=S(item,"kind");
            if(kind!="compressor"&&kind!="evaporator")continue;
            var index=Math.Max(1,Number(S(item,"index"),1));
            var modelId=S(item,"modelId").Trim();
            var note=S(item,"estimateNote").Trim();
            units.Add(new(index,kind,modelId==""?null:modelId,S(item,"isEstimate")=="true",note==""?null:note));
        }
        // Monipisteisessä kokoonpanossa paikat tarvitaan. Jos web on jättänyt
        // ne pois, ne luodaan piirin määrän mukaan (sama jako kuin webissä).
        if(mode=="rack"||compressors>1||evaporators>1) {
            if(slots.Count==0)slots=SlotsFor(mode,compressors,evaporators).ToList();
            if(units.Count==0)units=UnitsFor(mode,compressors,evaporators).ToList();
        }
        return new(){Mode=mode,Compressors=compressors,Evaporators=evaporators,Slots=slots,Units=units};
    }
    /// <summary>Mittauspaikat piirin kokoonpanon mukaan (sama jako kuin webissä).</summary>
    public static IReadOnlyList<SetupSlot> SlotsFor(string mode,int compressors,int evaporators) {
        var comps=Math.Clamp(compressors,1,MaxCompressors);var evaps=Math.Clamp(evaporators,1,MaxEvaporators);
        var slots=new List<SetupSlot>();
        void Add(string position,int index,string label){
            var meta=Positions.First(p=>p.Id==position);
            slots.Add(new(position+"_"+index,position,index,label,meta.Key(index)));
        }
        Add("pressure_low",1,"Matalapaine");
        Add("pressure_high",1,"Korkeapaine");
        Add("liquid_line",1,"Nestelinja");
        if(mode=="rack") {
            Add("suction_header",1,"Yhteinen imuputki (konehuone)");
            // Keskuskoneikossa on yksi yhteinen imuputki, joten höyrystimillä
            // ei ole omia imuputkia. Tulistus lasketaan ulostuloputkesta.
            for(var index=1;index<=evaps;index++) {
                Add("evap_outlet",index,$"Höyrystin {index} ulostulo");
                Add("evap_coil",index,$"Höyrystin {index} kenno");
            }
            for(var index=1;index<=comps;index++) Add("discharge_line",index,$"Kompressori {index} kuumakaasu");
            Add("cond_coil",1,"Lauhduttimen kenno");
            return slots;
        }
        Add("suction_line",1,"Imuputki");
        Add("discharge_line",1,"Kuumakaasu");
        Add("evap_coil",1,"Höyrystimen kenno");
        Add("cond_coil",1,"Lauhduttimen kenno");
        return slots;
    }
    /// <summary>Piirin laitteet kokoonpanon mukaan.</summary>
    public static IReadOnlyList<SetupUnit> UnitsFor(string mode,int compressors,int evaporators) {
        if(mode!="rack")return Array.Empty<SetupUnit>();
        var units=new List<SetupUnit>();
        for(var index=1;index<=Math.Clamp(compressors,1,MaxCompressors);index++)units.Add(new(index,"compressor",null,false,null));
        for(var index=1;index<=Math.Clamp(evaporators,1,MaxEvaporators);index++)units.Add(new(index,"evaporator",null,false,null));
        return units;
    }
    /// <summary>Lukuarvo: virheellinen luku ei kaada kokoonpanon lukea.</summary>
    private static int Number(string text,int fallback)=>int.TryParse(text,System.Globalization.NumberStyles.Integer,System.Globalization.CultureInfo.InvariantCulture,out var number)&&number>0?number:fallback;
    /// <summary>Määrä: virheellinen arvo käyttää vähintään yhtä.</summary>
    private static int Count(string text,int max)=>Math.Clamp(Number(text,1),1,max);
}
