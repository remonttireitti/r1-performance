namespace R1.Core;
/// <summary>
/// Lämmitys- ja lähtevän piirin osat piirikaavioon.
/// </summary>
/// <remarks>
/// Maalämpöpumpulla ja vesi-ilmalämpöpumpulla on lämmityspiiri: lähtö,
/// 3-tie venttiili, käyttöveden varaaja, kiertopumppu, läpivirtausvastus ja
/// nestelasi. Lähtevässä piirissä (keruupiiri tai jäähdytys) on kiertopumppu,
/// läpivirtausvastus ja nestelasi.
/// </remarks>
public sealed record HydronicSymbol(string Kind,string Label,double X,double Y,double W,double H,bool LabelAbove);
public sealed record HydronicCircuit(
    string Id,string Title,string Medium,string SupplyLabel,string ReturnLabel,
    double Top,double TitleX,double SupplyY,double ReturnY,
    double SupplyStartX,double SupplyEndX,double ReturnStartX,double ReturnEndX,
    string EndLabel,double EndLabelX,List<HydronicSymbol> Symbols);
public static class Hydronic {
    public const double BlockHeight=190,TitleY=22,SupplyY=64,ReturnY=140,LeftMargin=26,RightMargin=26,Gap=30,PortWidth=150;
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
        _=>"NESTELASI",
    };
    /// <summary>
    /// Piirit, jotka näytetään kaavion alalaidassa.
    /// </summary>
    public static List<HydronicCircuit> Build(string? evapSide,string? condSide,double width) {
        var circuits=new List<HydronicCircuit>();
        if(IsLiquid(condSide))circuits.Add(new("heating","LÄMMITYSPIIRI","lämmitysvesi","LÄMMITYSPIIRIN LÄHTÖ","LÄMMITYSPIIRIN PULU",0,0,0,0,0,0,0,0,"LÄMMITYSPIRI",0,new List<HydronicSymbol>()));
        if(IsLiquid(evapSide))circuits.Add(new("source",evapSide=="brine"?"KERUUPIIRI":"LÄHDE- JA JÄÄHDYTYSPIIRI",evapSide=="brine"?"keruuliuos":evapSide??"vesi","LÄHDEPUOLEN LÄHTÖ","LÄHDEPUOLEN PULU",0,0,0,0,0,0,0,0,"KERUUPIIRI",0,new List<HydronicSymbol>()));
        var placed=new List<HydronicCircuit>();
        for(var index=0;index<circuits.Count;index++) {
            var circuit=circuits[index];
            var top=index*BlockHeight;
            var supplyKinds=index==0
                ?new[]{"three_way_valve","dhw_tank","circulation_pump","flow_resistance"}
                :new[]{"circulation_pump","flow_resistance"};
            var returnKinds=new[]{"buffer_tank"};
            var sum=supplyKinds.Sum(kind=>Size(kind).W);
            var startX=LeftMargin+PortWidth;
            var available=Math.Max(240,width-startX-RightMargin-150);
            var gap=supplyKinds.Length>1?Math.Max(18,Math.Min(70,(available-sum)/(supplyKinds.Length-1))):Gap;
            var cursor=startX;var symbols=new List<HydronicSymbol>();
            foreach(var kind in supplyKinds) {
                var size=Size(kind);
                symbols.Add(new(kind,Label(kind),cursor,top+SupplyY-size.H/2,size.W,size.H,false));
                cursor+=size.W+gap;
            }
            var supplyEndX=cursor-gap;
            foreach(var kind in returnKinds) {
                var size=Size(kind);
                symbols.Add(new(kind,Label(kind),LeftMargin+80,top+ReturnY-size.H/2,size.W,size.H,true));
            }
            placed.Add(circuit with {
                Top=top+TitleY,TitleX=LeftMargin,SupplyY=top+SupplyY,ReturnY=top+ReturnY,
                SupplyStartX=LeftMargin,SupplyEndX=supplyEndX,ReturnStartX=LeftMargin,ReturnEndX=supplyEndX,
                EndLabelX=supplyEndX+16,Symbols=symbols,
            });
        }
        return placed;
    }
}
