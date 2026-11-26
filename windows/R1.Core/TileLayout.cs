using System.Text.Json;
using System.Text.Json.Serialization;
namespace R1.Core;

/// <summary>Mittausnäkymän ruututyyppi (Molaplanin Dashboard → TileConfig -periaate).</summary>
[JsonConverter(typeof(JsonStringEnumConverter))]
public enum TileType {
    /// <summary>Piirikaavio (prosessikaavio) painikkeineen.</summary>
    Schematic,
    /// <summary>Yksittäinen arvo, esimerkiksi matalapaine tai COP.</summary>
    Value,
    /// <summary>Valitun arvon trendi tämän ajon ajalta.</summary>
    Trend,
}

/// <summary>Ruudun koko: tavallinen, koko rivin levyinen tai korkea (venyy pystysuunnassa).</summary>
[JsonConverter(typeof(JsonStringEnumConverter))]
public enum TileSize {Normal,Wide,Tall}

/// <summary>Ruudun korostusväri (reunaviiva).</summary>
[JsonConverter(typeof(JsonStringEnumConverter))]
public enum TileColor {Default,Blue,Green,Orange,Red}

/// <summary>Yksi ruutu: tyyppi, tietolähde ja ulkoasu.</summary>
public sealed record TileConfig(string Id,TileType Type,string? Source=null,TileSize Size=TileSize.Normal,TileColor Color=TileColor.Default);

/// <summary>Projektin mittausnäkymä: järjestetty lista ruutuja. Paikkoja ei tallenneta.</summary>
public sealed record ProjectLayout(int Version,IReadOnlyList<TileConfig> Tiles);

/// <summary>
/// Ruutunäkymän muokkaus, oletusnäkymä ja tallennus.
///
/// Asettelu tallennetaan paikallisesti tiedostoon tile-layouts.json
/// (projektin tunniste → asettelu). Pilveen ei lähetetä mitään.
/// </summary>
public static class TileLayouts {
    static readonly JsonSerializerOptions Json=new(){PropertyNameCaseInsensitive=true,WriteIndented=true};
    public const string NoProject="none";

    /// <summary>Arvoruutujen lähteet: (avain, nimi, yksikkö). Avaimet ovat lukeman payload/calculated-avaimia.</summary>
    public static readonly IReadOnlyList<(string Key,string Label,string Unit)> ValueSources=new[]{
        ("p_low_barg","Matalapaine","bar(g)"),
        ("p_high_barg","Korkeapaine","bar(g)"),
        ("t_suction_c","Imuputki","°C"),
        ("t_discharge_c","Kuumakaasu","°C"),
        ("t_expansion_out_c","Paisuntaventtiilin jälkeen","°C"),
        ("t_liquid_c","Nestelinja","°C"),
        ("superheat_c","Tulistus","K"),
        ("subcooling_c","Alijäähdytys","K"),
        ("electrical_current_a","Sähkövirta","A"),
        ("power_kw","Sähköteho","kW"),
        ("cop","COP",""),
    };

    public static string SourceLabel(string? key)=>ValueSources.FirstOrDefault(s=>s.Key==key).Label??key??"";
    public static string SourceUnit(string? key)=>ValueSources.FirstOrDefault(s=>s.Key==key).Unit??"";

    /// <summary>Oletusnäkymä: aiempi mittausnäkymä eli koko leveyden piirikaavio.</summary>
    public static ProjectLayout Default()=>new(1,new[]{new TileConfig("schematic",TileType.Schematic,null,TileSize.Wide)});

    public static string Encode(ProjectLayout layout)=>JsonSerializer.Serialize(layout,Json);
    public static ProjectLayout Decode(string? text) {
        if(string.IsNullOrWhiteSpace(text))return Default();
        try{var layout=JsonSerializer.Deserialize<ProjectLayout>(text,Json);return layout is {Tiles.Count:>0} ? layout : Default();}
        catch(JsonException){return Default();}
    }

    public static ProjectLayout Add(ProjectLayout layout,TileType type,string? source=null) {
        var size=type==TileType.Value?TileSize.Normal:TileSize.Wide;
        var id=type.ToString().ToLowerInvariant()+"-"+Guid.NewGuid().ToString("N")[..8];
        return layout with {Tiles=layout.Tiles.Append(new TileConfig(id,type,source,size)).ToArray()};
    }
    public static ProjectLayout Remove(ProjectLayout layout,string id)=>layout with {Tiles=layout.Tiles.Where(t=>t.Id!=id).ToArray()};
    /// <summary>Siirtää ruutua delta paikkaa (negatiivinen = aiemmaksi).</summary>
    public static ProjectLayout Move(ProjectLayout layout,string id,int delta) {
        var list=layout.Tiles.ToList();var from=list.FindIndex(t=>t.Id==id);
        if(from<0)return layout;
        var to=Math.Clamp(from+delta,0,list.Count-1);
        if(to==from)return layout;
        var tile=list[from];list.RemoveAt(from);list.Insert(to,tile);
        return layout with {Tiles=list};
    }
    /// <summary>Koko vaihtuu: normaali → leveä → korkea → normaali.</summary>
    public static ProjectLayout CycleSize(ProjectLayout layout,string id)=>Update(layout,id,t=>t with {Size=(TileSize)(((int)t.Size+1)%3)});
    public static ProjectLayout CycleColor(ProjectLayout layout,string id)=>Update(layout,id,t=>t with {Color=(TileColor)(((int)t.Color+1)%5)});
    static ProjectLayout Update(ProjectLayout layout,string id,Func<TileConfig,TileConfig> change)=>layout with {Tiles=layout.Tiles.Select(t=>t.Id==id?change(t):t).ToArray()};

    /// <summary>
    /// Asettelee ruudut riveihin ilman koordinaatteja: leveä ruutu vie oman
    /// rivinsä, normaalit ja korkeat täyttävät rivin columns saraketta kerrallaan.
    /// </summary>
    public static List<List<TileConfig>> Rows(IEnumerable<TileConfig> tiles,int columns) {
        var cols=Math.Max(1,columns);var rows=new List<List<TileConfig>>();var current=new List<TileConfig>();
        foreach(var tile in tiles) {
            if(tile.Size==TileSize.Wide){if(current.Count>0){rows.Add(current);current=new();}rows.Add(new(){tile});}
            else{current.Add(tile);if(current.Count==cols){rows.Add(current);current=new();}}
        }
        if(current.Count>0)rows.Add(current);
        return rows;
    }
    /// <summary>Rivi venyy pystysuunnassa, jos siinä on korkea ruutu, kaavio tai trendi.</summary>
    public static bool RowStretches(IEnumerable<TileConfig> row)=>row.Any(t=>t.Size==TileSize.Tall||t.Type!=TileType.Value);

    public static ProjectLayout Load(string root,string? projectId)=>ReadAll(root).TryGetValue(Key(projectId),out var text)?Decode(text):Default();
    public static void Save(string root,string? projectId,ProjectLayout? layout) {
        var all=ReadAll(root);
        if(layout==null)all.Remove(Key(projectId));else all[Key(projectId)]=Encode(layout);
        var path=Path.Combine(root,"tile-layouts.json");
        File.WriteAllText(path+".tmp",JsonSerializer.Serialize(all,Json));File.Move(path+".tmp",path,true);
    }
    static Dictionary<string,string> ReadAll(string root) {
        var path=Path.Combine(root,"tile-layouts.json");
        try{return File.Exists(path)?JsonSerializer.Deserialize<Dictionary<string,string>>(File.ReadAllText(path))??new():new();}
        catch(JsonException){return new();}
    }
    static string Key(string? projectId)=>string.IsNullOrWhiteSpace(projectId)?NoProject:projectId;
}
