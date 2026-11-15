using System.Text.Json;
namespace R1.Core;

/// <summary>
/// Lämmitys- ja keruupiirin valinnat projektista.
///
/// Sama lähde kuin verkkokäyttöliittymässä: projektin `hydronic`-sarake.
/// </summary>
public sealed record HydronicOptions(bool HeatingPump,bool FlowHeater,bool DhwTank,string DhwMode,string Buffer) {
    /// <summary>
    /// Oletukset kuten verkkokäyttöliittymässä: kiertopumppu on, käyttövesi-
    /// varaaja on ja puskurivaraajaa ei ole.
    /// </summary>
    public static HydronicOptions Default=>new(true,false,true,"stored_potable","none");
    /// <summary>Onko lämmityspiiri neliporainen puskurivaraaja.</summary>
    public bool FourPortBuffer=>Buffer=="four_port";
}
public sealed record HydronicPoint(double X,double Y);
/// <summary>Putken kappale: suora osuus kahden pisteen välillä.</summary>
public sealed record HydronicPipe(double X1,double Y1,double X2,double Y2,string Tone);
/// <summary>Virtaussuunnan nuoli.</summary>
public sealed record HydronicArrow(double X,double Y,string Dir,string Tone);
/// <summary>Tee: piste, jossa putki haarautuu.</summary>
public sealed record HydronicJoint(double X,double Y);
public sealed record HydronicSymbol(string Kind,string Role,string Label,double X,double Y,double W,double H,double LabelX,double LabelY,string LabelAnchor,IReadOnlyList<string>? LabelLines,string Facing,string? DhwMode);
/// <summary>Arvolaatikko: mittauspisteen kuvaus ja arvo.</summary>
public sealed record HydronicBox(string Key,string Caption,string Unit,double X,double Y,double W,double H);
public sealed record HydronicText(string Text,double X,double Y,string Anchor,double Size,double Weight);
public sealed record HydronicDrawing(bool Heating,bool Collection,List<HydronicPipe> Pipes,List<HydronicSymbol> Symbols,List<HydronicBox> Boxes,List<HydronicText> Texts,List<HydronicArrow> Arrows,List<HydronicJoint> Joints,double MinX,double MaxX,double MaxY);
/// <summary>Lämmitys- ja keruupiirin kiinnitys kylmäainepiiriin.</summary>
public sealed record HydronicLayoutInput(
    bool Heating,bool Collection,HydronicOptions Options,
    HydronicPoint EvapOut,HydronicPoint EvapIn,double EvapFaceX,
    HydronicPoint CondOut,HydronicPoint CondIn,double CondFaceX,
    string HeatingMedium,string CollectionMedium,
    /// <summary>Lämmin lähtölinjan korkeus kaavion koordinaateissa.</summary>
    double? SupplyY=null,
    /// <summary>Viileä paluulinjan korkeus kaavion koordinaateissa.</summary>
    double? ReturnY=null);

/// <summary>
/// Lämmitys- ja keruupiiri kiinni lauhduttimessa ja höyrystimessä.
///
/// Portattu verkkokäyttöliittymästä (bc-smartapp: src/lib/r1Hydronic.ts,
/// layoutAnchoredHydronic) samaan koordinaatistoon kuin kylmäainepiiri.
/// Lämmitys lähtee lauhduttimen alemmasta vesiputkesta ja palaa ylempään.
/// Käyttövesivaraaja ja lämmityshaara ovat rinnan: tee jakaa menoveden,
/// 3-tieventtiili yhdistää paluut (A lämmitys, B käyttövesi, AB lauhduttimelle).
/// Keruu lähtee höyrystimen alemmasta liitoksesta ja palaa ylempään.
/// </summary>
public static class HydronicAnchored {
    /// <summary>Arvolaatikon koko.</summary>
    public const double ValueW=126,ValueH=35;
    /// <summary>Lämmityspiiri MLP:llä, VILP:llä ja PILP:llä. Keruupiiri vain MLP:llä.</summary>
    public static (bool Heating,bool Collection) Policy(string? equipment)=>equipment switch {
        "ground_source_hp"=>(true,true),
        // Vanha tallennusarvo "ilma-vesi" on sama laite kuin VILP.
        "air_to_water_hp" or "water_to_air_hp" or "exhaust_air_hp"=>(true,false),
        _=>(false,false),
    };
    /// <summary>
    /// Piirin valinnat projektin `hydronic`-sarakkeesta.
    /// </summary>
    public static HydronicOptions ParseOptions(JsonElement element) {
        if(element.ValueKind!=JsonValueKind.Object)return HydronicOptions.Default;
        bool Flag(string key,bool fallback)=>element.TryGetProperty(key,out var value)&&value.ValueKind==JsonValueKind.True?true:value.ValueKind==JsonValueKind.False?false:fallback;
        // Valinnat ovat samat kuin verkkokäyttöliittymässä: puuttuva arvo
        // pitää kiertopumpun ja käyttövesivaraajan päällä. Puskurivaraajan
        // valinta kunnioitetaan: "none" tarkoittaa, ettei kaaviossa piirrä
        // puskuria.
        var buffer=element.TryGetProperty("buffer",out var b)&&b.ValueKind==JsonValueKind.String
            ?b.ToString()=="four_port"?"four_port":b.ToString()=="series"?"series":"none"
            :"none";
        var mode=element.TryGetProperty("dhw_mode",out var m)&&m.ValueKind==JsonValueKind.String&&m.ToString()=="fresh_water_coil"?"fresh_water_coil":"stored_potable";
        return new HydronicOptions(Flag("heating_pump",true),Flag("flow_heater",false),Flag("dhw_tank",true),mode,buffer);
    }
    /// <summary>
    /// Piirikaavion lämmitys- ja keruuosuus.
    /// </summary>
    public static HydronicDrawing? Layout(HydronicLayoutInput input) {
        if(!input.Heating&&!input.Collection)return null;
        var opt=input.Options;
        var pipes=new List<HydronicPipe>();var symbols=new List<HydronicSymbol>();var boxes=new List<HydronicBox>();var texts=new List<HydronicText>();var arrows=new List<HydronicArrow>();var joints=new List<HydronicJoint>();
        var minX=double.PositiveInfinity;var maxX=double.NegativeInfinity;var maxY=0.0;
        int N(double value)=>(int)Math.Round(value,MidpointRounding.AwayFromZero);
        void Bound(double x,double y,double w=0,double h=0){minX=Math.Min(minX,x);maxX=Math.Max(maxX,x+w);maxY=Math.Max(maxY,y+h);}
        void Seg(string tone,double x1,double y1,double x2,double y2){
            var a=N(x1);var b=N(y1);var c=N(x2);var d=N(y2);
            if(a==c&&b==d)return;
            pipes.Add(new HydronicPipe(a,b,c,d,tone));
            Bound(Math.Min(a,c),Math.Min(b,d),Math.Abs(c-a),Math.Abs(d-b));
        }
        void AddText(string text,double x,double y,string anchor,double size=8.5,double weight=400){
            var width=text.Length*size*0.56;
            var left=anchor=="middle"?x-width/2:anchor=="end"?x-width:x;
            texts.Add(new HydronicText(text,N(x),N(y),anchor,size,weight));
            Bound(left,y-size,width,size+3);
        }
        HydronicBox AddBox(string key,string caption,string unit,double x,double y){
            var item=new HydronicBox(key,caption,unit,N(x),N(y),ValueW,ValueH);
            boxes.Add(item);Bound(item.X,item.Y,item.W,item.H);return item;
        }
        void AddSymbol(HydronicSymbol symbol){
            symbols.Add(symbol);Bound(symbol.X,symbol.Y,symbol.W,symbol.H);
            if(symbol.LabelLines is {Count:>0} lines){
                var width=lines.Max(l=>l.Length)*8*0.56;
                var left=symbol.LabelAnchor=="middle"?symbol.LabelX-width/2:symbol.LabelX;
                Bound(left,symbol.LabelY-12,width,lines.Count*11);
            }else if(!string.IsNullOrEmpty(symbol.Label)){
                var width=symbol.Label.Length*8.5*0.56;
                var left=symbol.LabelAnchor=="middle"?symbol.LabelX-width/2:symbol.LabelAnchor=="end"?symbol.LabelX-width:symbol.LabelX;
                Bound(left,symbol.LabelY-9,width,12);
            }
        }
        var outY=Math.Max(input.Heating?input.CondOut.Y:0,input.Collection?input.EvapOut.Y:0);
        // Lähtö- ja paluulinjan korkeus tulee kaavion layoutista, jolloin piirit
        // istuvat kylmäainepiirin alla eivätkä leikkaa sitä.
        var supplyY=N(input.SupplyY??(outY+230));var returnY=N(input.ReturnY??(supplyY+168));

        if(input.Heating){
            var face=input.CondFaceX;var outp=input.CondOut;var inn=input.CondIn;
            var boxX=outp.X+14;
            AddBox("cond_out_c","ULOS","°C",boxX,outp.Y-ValueH/2);
            AddBox("cond_in_c","SISÄÄN","°C",boxX,inn.Y-ValueH/2);
            AddText(input.HeatingMedium,boxX+ValueW/2,inn.Y-ValueH/2-16,"middle",10,600);
            var supplyDropX=boxX+ValueW+18;var returnRiserX=supplyDropX+48;
            Seg("supply",face,outp.Y,boxX,outp.Y);
            Seg("supply",boxX+ValueW,outp.Y,supplyDropX,outp.Y);
            Seg("supply",supplyDropX,outp.Y,supplyDropX,supplyY);
            Seg("return",face,inn.Y,boxX,inn.Y);
            Seg("return",boxX+ValueW,inn.Y,returnRiserX,inn.Y);
            Seg("return",returnRiserX,inn.Y,returnRiserX,returnY);
            arrows.Add(new HydronicArrow(face+16,outp.Y,"right","supply"));
            arrows.Add(new HydronicArrow(face+16,inn.Y,"left","return"));

            // Virtaus kulkee pudotuksesta vasemmalle: virtaama, pumppu, vastus, haara.
            var cursor=supplyDropX-14;
            var flowX=cursor-ValueW;
            AddBox("cond_flow","VIRTAAMA","l/min",flowX,supplyY-ValueH/2);
            Seg("supply",supplyDropX,supplyY,flowX+ValueW,supplyY);
            cursor=flowX;

            if(opt.HeatingPump){
                var pumpW=36.0;var pumpX=cursor-18-pumpW;
                AddSymbol(new HydronicSymbol("circulation_pump","heating-pump","Kiertopumppu",pumpX,supplyY-pumpW/2,pumpW,pumpW,pumpX+pumpW/2,supplyY-pumpW/2-6,"middle",null,"left",null));
                Seg("supply",cursor,supplyY,pumpX+pumpW,supplyY);
                cursor=pumpX;
            }
            if(opt.FlowHeater){
                var heaterW=64.0;var heaterH=28.0;var heaterX=cursor-32-heaterW;
                AddSymbol(new HydronicSymbol("flow_resistance","heater","Läpivirtausvastus",heaterX,supplyY-heaterH/2,heaterW,heaterH,heaterX+heaterW/2,supplyY-heaterH/2-6,"middle",null,"left",null));
                Seg("supply",cursor,supplyY,heaterX+heaterW,supplyY);
                cursor=heaterX;
            }
            if(!opt.DhwTank){
                PlaceHeatingBranch(cursor,null);
            }else{
                var teeX=cursor-32;
                Seg("supply",cursor,supplyY,teeX,supplyY);
                joints.Add(new HydronicJoint(teeX,supplyY));
                var tankW=72.0;var tankH=90.0;var tankX=teeX-tankW/2;var tankY=supplyY+26;
                AddSymbol(new HydronicSymbol("dhw_tank","dhw","Käyttövesivaraaja",tankX,tankY,tankW,tankH,tankX+tankW/2,tankY-9,"middle",null,"right",opt.DhwMode));
                var coilX=tankX+3;
                Seg("supply",teeX,supplyY,tankX-12,supplyY);
                Seg("supply",tankX-12,supplyY,tankX-12,tankY+tankH*0.58);
                Seg("supply",tankX-12,tankY+tankH*0.58,coilX,tankY+tankH*0.58);
                var valveW=46.0;var valveH=32.0;var valveX=teeX-valveW/2;var valveY=returnY-valveH/2;
                AddSymbol(new HydronicSymbol("three_way_valve","valve","3-tieventtiili",valveX,valveY,valveW,valveH,teeX,returnY+valveH/2+14,"middle",null,"right",null));
                Seg("return",coilX,tankY+tankH*0.82,tankX-12,tankY+tankH*0.82);
                Seg("return",tankX-12,tankY+tankH*0.82,tankX-12,tankY+tankH+8);
                Seg("return",tankX-12,tankY+tankH+8,teeX,tankY+tankH+8);
                Seg("return",teeX,tankY+tankH+8,teeX,valveY);
                var tapX=tankX+tankW+48;var hotY=tankY+12;var coldY=tankY+tankH-12;
                Seg("supply",tankX+tankW-3,hotY,tapX,hotY);
                Seg("return",tapX,coldY,tankX+tankW-3,coldY);
                AddText("Suihku / lämmin käyttövesi",tapX+6,hotY+3,"start",8);
                AddText("Kylmä käyttövesi",tapX+6,coldY+3,"start",8);
                arrows.Add(new HydronicArrow(tapX-8,hotY,"right","supply"));
                arrows.Add(new HydronicArrow(tapX-8,coldY,"left","return"));
                Seg("return",valveX+valveW,returnY,returnRiserX,returnY);
                AddText("A",valveX-6,returnY-8,"end",8,600);
                AddText("B",teeX+8,valveY-2,"start",8,600);
                AddText("AB",valveX+valveW+6,returnY-8,"start",8,600);
                var dhwBoxX=tankX+tankW+12;
                AddBox("dhw_supply_c","KÄYTTÖVESI","°C",dhwBoxX,tankY+32);
                PlaceHeatingBranch(teeX,valveX);
            }

            double PlaceHeatingBranch(double fromX,double? valveLeft){
                if(opt.Buffer=="four_port"){
                    var bufW=58.0;var bufH=112.0;var bufX=fromX-56-bufW;var bufY=supplyY+22;
                    AddSymbol(new HydronicSymbol("buffer_tank","buffer-four","Puskurivaraaja",bufX,bufY,bufW,bufH,bufX+bufW/2,bufY+36,"middle",new[]{"Puskuri","varaaja"},"right",null));
                    // Ensiö kulkee puskurin oikeisiin portteihin, toisiopiiri vasempiin.
                    var primaryX=bufX+bufW-12;var secondaryX=bufX+12;
                    Seg("supply",fromX,supplyY,primaryX,supplyY);
                    Seg("supply",primaryX,supplyY,primaryX,bufY);
                    var primaryBottom=bufY+bufH;var primaryTarget=valveLeft??returnRiserX;
                    Seg("return",primaryX,primaryBottom,primaryX,returnY);
                    Seg("return",primaryX,returnY,primaryTarget,returnY);
                    var pumpW=36.0;var pumpRight=secondaryX-22;var pumpX=pumpRight-pumpW;
                    AddSymbol(new HydronicSymbol("circulation_pump","secondary-pump","Kiertopumppu",pumpX,supplyY-pumpW/2,pumpW,pumpW,pumpX+pumpW/2,supplyY+pumpW/2+14,"middle",null,"left",null));
                    Seg("supply",secondaryX,bufY,secondaryX,supplyY);
                    Seg("supply",secondaryX,supplyY,pumpX+pumpW,supplyY);
                    var flowLeft=pumpX-16-ValueW;
                    AddBox("heat_circuit_flow","LÄMMITYS","l/min",flowLeft,supplyY-ValueH/2);
                    Seg("supply",pumpX,supplyY,flowLeft+ValueW,supplyY);
                    var emitterW=74.0;var emitterH=36.0;var emitterX=flowLeft-22-emitterW;
                    AddSymbol(new HydronicSymbol("heat_emitter","emitter","Lämmityspiiri",emitterX,supplyY-emitterH/2,emitterW,emitterH,emitterX+emitterW/2,supplyY-emitterH/2-6,"middle",null,"left",null));
                    Seg("supply",flowLeft,supplyY,emitterX+emitterW,supplyY);
                    var drop=emitterX-16;
                    Seg("supply",emitterX,supplyY,drop,supplyY);
                    Seg("supply",drop,supplyY,drop,returnY);
                    Seg("return",drop,returnY,secondaryX,returnY);
                    Seg("return",secondaryX,returnY,secondaryX,primaryBottom);
                    return primaryX;
                }
                var branch=fromX;
                if(opt.Buffer=="series"){
                    var bufW=58.0;var bufH=78.0;var bufX=branch-52-bufW;
                    AddSymbol(new HydronicSymbol("buffer_tank","buffer-series","Puskurivaraaja",bufX,supplyY-bufH/2,bufW,bufH,bufX+bufW/2,supplyY+bufH/2+16,"middle",new[]{"Puskuri","varaaja"},"left",null));
                    Seg("supply",branch,supplyY,bufX+bufW,supplyY);
                    branch=bufX;
                }
                var emitterWidth=74.0;var emitterHeight=36.0;var emitterLeft=branch-28-emitterWidth;
                AddSymbol(new HydronicSymbol("heat_emitter","emitter","Lämmityspiiri",emitterLeft,supplyY-emitterHeight/2,emitterWidth,emitterHeight,emitterLeft+emitterWidth/2,supplyY-emitterHeight/2-6,"middle",null,"left",null));
                Seg("supply",branch,supplyY,emitterLeft+emitterWidth,supplyY);
                var emitterDrop=emitterLeft-16;
                Seg("supply",emitterLeft,supplyY,emitterDrop,supplyY);
                Seg("supply",emitterDrop,supplyY,emitterDrop,returnY);
                var target=valveLeft??returnRiserX;
                Seg("return",emitterDrop,returnY,target,returnY);
                return emitterDrop;
            }
        }

        if(input.Collection){
            var face=input.EvapFaceX;var outp=input.EvapOut;var inn=input.EvapIn;
            var boxRight=outp.X-14;var boxX=boxRight-ValueW;
            AddBox("evap_out_c","ULOS","°C",boxX,outp.Y-ValueH/2);
            AddBox("evap_in_c","SISÄÄN","°C",boxX,inn.Y-ValueH/2);
            AddText(input.CollectionMedium,boxX+ValueW/2,inn.Y-ValueH/2-16,"middle",10,600);
            var supplyDropX=boxX-18;var returnRiserX=supplyDropX-48;
            Seg("ground_supply",face,outp.Y,boxRight,outp.Y);
            Seg("ground_supply",boxX,outp.Y,supplyDropX,outp.Y);
            Seg("ground_supply",supplyDropX,outp.Y,supplyDropX,supplyY);
            Seg("ground_return",face,inn.Y,boxRight,inn.Y);
            Seg("ground_return",boxX,inn.Y,returnRiserX,inn.Y);
            Seg("ground_return",returnRiserX,inn.Y,returnRiserX,returnY);
            arrows.Add(new HydronicArrow(face-16,outp.Y,"left","ground_supply"));
            arrows.Add(new HydronicArrow(face-16,inn.Y,"right","ground_return"));

            var flowX=supplyDropX+16;
            AddBox("evap_flow","VIRTAAMA","l/min",flowX,supplyY-ValueH/2);
            Seg("ground_supply",supplyDropX,supplyY,flowX,supplyY);
            var pumpW=36.0;var pumpX=flowX+ValueW+18;
            AddSymbol(new HydronicSymbol("circulation_pump","brine-pump","Kiertopumppu",pumpX,supplyY-pumpW/2,pumpW,pumpW,pumpX+pumpW/2,supplyY+pumpW/2+12,"middle",null,"right",null));
            Seg("ground_supply",flowX+ValueW,supplyY,pumpX,supplyY);
            var groundW=46.0;var groundX=pumpX+pumpW+26;var groundH=returnY-supplyY;
            AddSymbol(new HydronicSymbol("ground_collector","ground","Keruupiiri",groundX,supplyY,groundW,groundH,groundX+groundW/2,supplyY-8,"middle",null,"right",null));
            Seg("ground_supply",pumpX+pumpW,supplyY,groundX+groundW/2-7,supplyY);
            var returnTop=supplyY-28;var returnX=groundX+groundW+18;
            Seg("ground_return",groundX+groundW/2+7,supplyY,groundX+groundW/2+7,returnTop);
            Seg("ground_return",groundX+groundW/2+7,returnTop,returnX,returnTop);
            Seg("ground_return",returnX,returnTop,returnX,returnY);
            Seg("ground_return",returnX,returnY,returnRiserX,returnY);
        }

        if(!double.IsFinite(minX))return null;
        return new HydronicDrawing(input.Heating,input.Collection,pipes,symbols,boxes,texts,arrows,joints,N(minX-18),N(maxX+22),N(maxY+16));
    }
}
