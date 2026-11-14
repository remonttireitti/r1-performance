using System.Text.Json;
namespace R1.Core;
/// <summary>Kaavion symboli omassa koordinaatistossa (vasen yläkulma).</summary>
public sealed record LayoutSymbol(string Id,string Kind,string? Variant,double X,double Y);
/// <summary>Putken suora osa. Tonit: low, high, liquid, secondary.</summary>
public sealed record LayoutSegment(double X1,double Y1,double X2,double Y2,string Tone,string? Side);
/// <summary>
/// Mittarin paikka ja siinä näytettävä mittausavain.
///
/// Place kertoo, onko arvolaatikko mittaripisteen yläpuolella ("above") vai
/// alapuolella ("below"). Sama tieto on webissä, joten kaavio on mittakaavassa
/// sama molemmilla alustoilla.
/// </summary>
public sealed record LayoutInstrument(string Id,string Kind,string MetricKey,double X,double Y,string Tone,string? Place);
/// <summary>
/// Siirrettävä kaavion sijoittelu: sama data webissä ja Windowsilla.
///
/// Web tallentaa sijainnit piiridokumenttiin, joten mittausasema piirtää
/// saman kaavion samoilla koordinaateilla. Puuttuva tai virheellinen
/// sijoittelu ei kaada kaaviota: silloin käytetään vanhaa yhden silmukan
/// piirustusta.
/// </summary>
public sealed class PortableLayout {
    /// <summary>Kaavion leveys.</summary>
    public double Width {get;init;}
    /// <summary>Kaavion korkeus.</summary>
    public double Height {get;init;}
    /// <summary>Symbolit (kompressori, höyrystin, lauhdutin, ...).</summary>
    public IReadOnlyList<LayoutSymbol> Symbols {get;init;}=Array.Empty<LayoutSymbol>();
    /// <summary>Putkiosat.</summary>
    public IReadOnlyList<LayoutSegment> Segments {get;init;}=Array.Empty<LayoutSegment>();
    /// <summary>Mittarit (paine- ja lämpötilamittarit).</summary>
    public IReadOnlyList<LayoutInstrument> Instruments {get;init;}=Array.Empty<LayoutInstrument>();
    /// <summary>
    /// Symbolin koko. Sama kuin webissä, joten kaavio on mittakaavassa
    /// sama molemmilla alustoilla.
    /// </summary>
    public static (double W,double H) SymbolSize(string kind)=>kind switch {
        "compressor"=>(72,72),"evaporator"=>(136,156),"condenser"=>(136,156),"expansion_valve"=>(68,52),
        "solenoid"=>(64,58),"receiver"=>(52,86),"filter_drier"=>(74,40),"suction_filter"=>(68,36),_=>(0,0)};
    /// <summary>
    /// Lukee piiridokumentin sijaintiedot. Palauttaa null, jos sijoittelua ei
    /// ole tai se on virheellinen.
    /// </summary>
    public static PortableLayout? Parse(JsonElement? circuit) {
        if(circuit is not {} value || value.ValueKind!=JsonValueKind.Object)return null;
        if(!value.TryGetProperty("layout",out var layout) || layout.ValueKind!=JsonValueKind.Object)return null;
        if(!Number(layout,"width",out var width)||!Number(layout,"height",out var height))return null;
        var symbols=new List<LayoutSymbol>();
        if(layout.TryGetProperty("symbols",out var symbolRows)&&symbolRows.ValueKind==JsonValueKind.Array)foreach(var item in symbolRows.EnumerateArray()) {
            if(item.ValueKind!=JsonValueKind.Object)continue;
            var kind=Text(item,"kind");
            if(SymbolSize(kind).W<=0)continue;
            if(!Number(item,"x",out var x)||!Number(item,"y",out var y))continue;
            var id=Text(item,"id");
            var variant=Text(item,"variant");
            symbols.Add(new(id==""?kind:id,kind,variant==""?null:variant,x,y));
        }
        // Ilman symbolia kaavio olisi tyhjä: silloin käytetään vanhaa piirustusta.
        if(symbols.Count==0)return null;
        var segments=new List<LayoutSegment>();
        if(layout.TryGetProperty("segments",out var segmentRows)&&segmentRows.ValueKind==JsonValueKind.Array)foreach(var item in segmentRows.EnumerateArray()) {
            if(item.ValueKind!=JsonValueKind.Object)continue;
            if(!Number(item,"x1",out var x1)||!Number(item,"y1",out var y1)||!Number(item,"x2",out var x2)||!Number(item,"y2",out var y2))continue;
            var tone=Text(item,"tone");
            if(tone!="low"&&tone!="high"&&tone!="liquid"&&tone!="secondary")continue;
            var side=Text(item,"side");
            segments.Add(new(x1,y1,x2,y2,tone,side==""?null:side));
        }
        var instruments=new List<LayoutInstrument>();
        if(layout.TryGetProperty("instruments",out var instrumentRows)&&instrumentRows.ValueKind==JsonValueKind.Array)foreach(var item in instrumentRows.EnumerateArray()) {
            if(item.ValueKind!=JsonValueKind.Object)continue;
            var metricKey=Text(item,"metricKey");
            if(metricKey=="")continue;
            if(!Number(item,"x",out var x)||!Number(item,"y",out var y))continue;
            var id=Text(item,"id");
            var tone=Text(item,"tone");
            // Paikka: "above" nostaa laatikon ylös, "below" laskee sen alas.
            // Tuntematon arvo jätetään nulliksi, jolloin piirros käyttää
            // vanhaa keskitettyä sijaintia.
            var place=Text(item,"place");
            instruments.Add(new(id==""?metricKey:id,Text(item,"kind")=="pressure"?"pressure":"temperature",metricKey,x,y,tone=="high"||tone=="liquid"?tone:"low",place=="above"||place=="below"?place:null));
        }
        return new(){Width=width,Height=height,Symbols=symbols,Segments=segments,Instruments=instruments};
    }
    /// <summary>Tekstikenttä: muu kuin merkkijono on tyhjä.</summary>
    private static string Text(JsonElement item,string key)=>item.TryGetProperty(key,out var x)&&x.ValueKind==JsonValueKind.String?x.GetString()??"":"";
    /// <summary>Lukuarvo: virheellinen luku hylätään.</summary>
    private static bool Number(JsonElement item,string key,out double value){
        value=0;
        if(!item.TryGetProperty(key,out var x)||x.ValueKind!=JsonValueKind.Number)return false;
        if(!x.TryGetDouble(out value)||!double.IsFinite(value))return false;
        return true;
    }
}
