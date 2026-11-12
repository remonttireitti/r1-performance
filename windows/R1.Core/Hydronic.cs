namespace R1.Core;
/// <summary>
/// Lämmitys- ja lähtevän piirin osat piirikaavioon.
/// </summary>
/// <remarks>
/// Maalämpöpumpulla ja vesi-ilmalämpöpumpulla on lämmityspiiri: lähtö,
/// 3-tie venttiili, käyttöveden varaaja, kiertopumppu, läpivirtausvastus ja
/// paisuntunesäiliö. Lähtevässä piirissä (keruupiiri tai jäähdytys) on vain
/// kiertopumppu: nestelasi kuuluu kylmäaineputkeen, eikä lähtevään piiriin
/// asenneta läpivirtausvastusta.
/// </remarks>
public sealed record HydronicSymbol(string Kind,string Label,double X,double Y,double W,double H,string Line,bool LabelAbove);
public sealed record HydronicCircuit(
    string Id,string Title,string Medium,string SupplyLabel,string ReturnLabel,
    double Top,double TitleX,double SupplyY,double ReturnY,
    double SupplyStartX,double SupplyEndX,double ReturnStartX,double ReturnEndX,
    string EndLabel,double EndLabelX,double Width,double BandTop,double BandHeight,List<HydronicSymbol> Symbols);
public static class Hydronic {
    public const double BlockHeight=210,TitleY=22,SupplyY=70,ReturnY=146,LeftMargin=26,RightMargin=26,Gap=30,PortWidth=150,TankX=146;
    /// <summary>Onko puolella nestettä (vesi, glykoli tai keruuliuos).</summary>
    public static bool IsLiquid(string? side)=>side is "water" or "glycol" or "brine";
    /// <summary>Symbolin koko omassa koordinaatistossa.</summary>
    public static (double W,double H) Size(string kind)=>kind switch {
        "three_way_valve"=>(48,30),
        "dhw_tank"=>(54,80),
        "circulation_pump"=>(38,38),
        "flow_resistance"=>(48,30),
        _=>(54,80),
    };
    /// <summary>Symbolin suomalainen nimi.</summary>
    public static string Label(string kind)=>kind switch {
        "three_way_valve"=>"3-TIE VENTTIILI",
        "dhw_tank"=>"KÄYTTÖVEDEN VARAJA",
        "circulation_pump"=>"KIERTOPUMPPU",
        "flow_resistance"=>"LÄPIVIRTAUSVASTUS",
        _=>"PAISUNTUNESÄILIÖ",
    };
    /// <summary>
    /// Piirit päätetään laitetyypistä samalla tavalla kuin verkkokäyttöliittymässä.
    /// </summary>
    /// <param name="equipment">laitetyyppi</param>
    /// <returns>lämmityspiiri ja keruupiiri</returns>
    public static (bool Heating,bool Collection) Policy(string? equipment)=>equipment switch {
        "ground_source_hp"=>(true,true),
        "air_to_water_hp" or "exhaust_air_hp"=>(true,false),
        _=>(false,false),
    };
    /// <summary>
    /// Piirit, jotka näytetään kaavion alalaidassa.
    ///
    /// Piirit päätetään laitetyypistä samalla tavalla kuin verkkokäyttöliittymässä,
    /// jotta kaavio on kaikissa sovelluksissa samanlainen: maalämpöpumpulla on
    /// lämmitys- ja keruupiiri, ilma- ja poistoilmalämpöpumpulla vain
    /// lämmityspiiri. Jos laitetyyppi ei ole tiedossa, piirit päätetään
    /// puolten väliaineen mukaan.
    /// </summary>
    /// <param name="equipment">laitetyyppi (ground_source_hp, air_to_water_hp…)</param>
    /// <param name="evapSide">höyrystinpuolen väliaine</param>
    /// <param name="condSide">lauhdutinpuolen väliaine</param>
    /// <param name="width">kaavion leveys</param>
    public static List<HydronicCircuit> Build(string? equipment,string? evapSide,string? condSide,double width) {
        var circuits=new List<HydronicCircuit>();
        var hasEquipment=!string.IsNullOrWhiteSpace(equipment);
        var heating=hasEquipment?Policy(equipment).Heating:IsLiquid(condSide);
        var collection=hasEquipment?Policy(equipment).Collection:(IsLiquid(evapSide)&&evapSide=="brine");
        if(heating)circuits.Add(new("heating","LÄMMITYSPIIRI","lämmitysvesi","LÄMMITYSPIRIN LÄHTÖ","LÄMMITYSPIRIN PULU",0,0,0,0,0,0,0,0,"LÄMMITYSPIRI",0,0,0,0,new List<HydronicSymbol>()));
        if(collection)circuits.Add(new("source","KERUUPIIRI","keruuliuos","LÄHDEPUOLEN LÄHTÖ","LÄHDEPUOLEN PULU",0,0,0,0,0,0,0,0,"KERUUPIIRI",0,0,0,0,new List<HydronicSymbol>()));
        var placed=new List<HydronicCircuit>();
        for(var index=0;index<circuits.Count;index++) {
            var circuit=circuits[index];
            var top=index*BlockHeight;
            // Lämmityspiirissä on lähtö- ja paluuosat; lähtevässä piirissä vain kiertopumppu.
            var supplyKinds=index==0
                ?new[]{"three_way_valve","dhw_tank","circulation_pump","flow_resistance"}
                :new[]{"circulation_pump"};
            var returnKinds=index==0?new[]{"buffer_tank"}:Array.Empty<string>();
            var sum=supplyKinds.Sum(kind=>Size(kind).W);
            var startX=LeftMargin+PortWidth;
            var available=Math.Max(240,width-startX-RightMargin-150);
            var gap=supplyKinds.Length>1?Math.Max(18,Math.Min(70,(available-sum)/(supplyKinds.Length-1))):Gap;
            // Yksi osa piirin keskelle: tyhjä putki näyttää liian lyhyeltä.
            var cursor=supplyKinds.Length==1?startX+Math.Max(0,(available-sum)/2):startX;
            var symbols=new List<HydronicSymbol>();
            foreach(var kind in supplyKinds) {
                var size=Size(kind);
                symbols.Add(new(kind,Label(kind),cursor,top+SupplyY-size.H/2,size.W,size.H,"supply",false));
                cursor+=size.W+gap;
            }
            var supplyEndX=cursor-gap;
            foreach(var kind in returnKinds) {
                var size=Size(kind);
                symbols.Add(new(kind,Label(kind),TankX,top+ReturnY-size.H/2,size.W,size.H,"return",false));
            }
            placed.Add(circuit with {
                Top=top+TitleY,TitleX=LeftMargin,SupplyY=top+SupplyY,ReturnY=top+ReturnY,
                SupplyStartX=LeftMargin,SupplyEndX=supplyEndX,ReturnStartX=LeftMargin,ReturnEndX=supplyEndX,
                EndLabelX=supplyEndX+16,Width=width,BandTop=top+6,BandHeight=BlockHeight-16,Symbols=symbols,
            });
        }
        return placed;
    }
    /// <summary>
    /// Putken kappaleet: osien väliin jäävat osuudet.
    /// </summary>
    public static List<(double X1,double X2)> PipeSegments(double start,double end,List<HydronicSymbol> symbols) {
        var segments=new List<(double,double)>();
        var cursor=start;
        foreach(var symbol in symbols.OrderBy(s=>s.X)) {
            var x1=Math.Max(cursor,symbol.X);
            var x2=Math.Min(end,symbol.X+symbol.W);
            if(x2<=x1)continue;
            if(x1>cursor)segments.Add((cursor,x1));
            cursor=Math.Max(cursor,x2);
        }
        if(end>cursor)segments.Add((cursor,end));
        return segments;
    }
}
