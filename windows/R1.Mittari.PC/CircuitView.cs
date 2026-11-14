using System.Globalization;
using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
using R1.Core;
namespace R1.PC;
// Native vector port of bc-smartapp src/components/r1Schematic and r1Circuit.
// Values are the same role-keyed, freshness-filtered reading used for upload.
public sealed class CircuitView : FrameworkElement {
    public CircuitView(){SizeChanged+=(_,_)=>UpdateContentHeight();}
    public static readonly DependencyProperty ReadingProperty=DependencyProperty.Register(nameof(Reading),typeof(Reading),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public static readonly DependencyProperty ProjectProperty=DependencyProperty.Register(nameof(Project),typeof(ProjectConfiguration),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender,OnProjectChanged));
    /// <summary>Näytetäänkö lämmitys- ja lähtevä piiri kaavion alalaidassa.</summary>
    public static readonly DependencyProperty ShowHydronicProperty=DependencyProperty.Register(nameof(ShowHydronic),typeof(bool),typeof(CircuitView),new FrameworkPropertyMetadata(false,FrameworkPropertyMetadataOptions.AffectsRender,OnShowHydronicChanged));
    public bool ShowHydronic {get=>(bool)GetValue(ShowHydronicProperty);set=>SetValue(ShowHydronicProperty,value);}
    /// <summary>Piirikaavio täyttää ikkunan (kokonäyttönäkymä).</summary>
    public static readonly DependencyProperty FillViewProperty=DependencyProperty.Register(nameof(FillView),typeof(bool),typeof(CircuitView),new FrameworkPropertyMetadata(false,FrameworkPropertyMetadataOptions.AffectsRender,OnShowHydronicChanged));
    public bool FillView {get=>(bool)GetValue(FillViewProperty);set=>SetValue(FillViewProperty,value);}
    /// <summary>Projektin vaihtuessa piirikaavon korkeus kasvaa lämmityspiirin vuoksi.</summary>
    private static void OnProjectChanged(DependencyObject d,DependencyPropertyChangedEventArgs e){if(d is CircuitView view)view.UpdateContentHeight();}
    private static void OnShowHydronicChanged(DependencyObject d,DependencyPropertyChangedEventArgs e){if(d is CircuitView view)view.UpdateContentHeight();}
    private void UpdateContentHeight(){
        if(FillView) { if(!double.IsNaN(Height))Height=double.NaN; return; }
        // Webin tallentaman sijoittelun korkeus tulee suoraan kaaviosta, joten
        // mittakaava on sama kuin webissä.
        if(Project?.Layout is {} layout && layout.Width>0 && layout.Height>0) {
            var layoutHeight=layout.Height*(ActualWidth/layout.Width);
            if(double.IsNaN(Height)||Math.Abs(Height-layoutHeight)>0.5)Height=layoutHeight;
            return;
        }
        var scene=BuildScene();var total=scene.MaxX-scene.MinX;
        if(total<=0||ActualWidth<=0)return;
        // Kaavio skaalataan leveydelle kuten verkkosovelluksessa: korkeus
        // kasvaa suhteessa, jolloin piiri mahtuu näkyviin eikä pieneene.
        var height=scene.ContentHeight*(ActualWidth/total);
        // Height on aluksi NaN (automaattinen), joten vertailu on tehtävä erikseen.
        if(double.IsNaN(Height)||Math.Abs(Height-height)>0.5)Height=height;
    }
    public static readonly DependencyProperty FluidProperty=DependencyProperty.Register(nameof(Fluid),typeof(string),typeof(CircuitView),new FrameworkPropertyMetadata("R410A",FrameworkPropertyMetadataOptions.AffectsRender));
    public Reading? Reading {get=>(Reading?)GetValue(ReadingProperty);set=>SetValue(ReadingProperty,value);}
    public ProjectConfiguration? Project {get=>(ProjectConfiguration?)GetValue(ProjectProperty);set=>SetValue(ProjectProperty,value);}
    public string Fluid {get=>(string)GetValue(FluidProperty);set=>SetValue(FluidProperty,value);}
    public static readonly DependencyProperty LiveRolesProperty=DependencyProperty.Register(nameof(LiveRoles),typeof(Dictionary<string,double?>),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public static readonly DependencyProperty PowerProperty=DependencyProperty.Register(nameof(Power),typeof(PowerData),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public static readonly DependencyProperty SupplyPhaseProperty=DependencyProperty.Register(nameof(SupplyPhase),typeof(int?),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    /// <summary>Mitataanko lämmitystoimintoa: lämmityksessä lämpöteho mitataan lauhduttimen puolelta.</summary>
    public static readonly DependencyProperty HeatingModeProperty=DependencyProperty.Register(nameof(HeatingMode),typeof(bool),typeof(CircuitView),new FrameworkPropertyMetadata(false,FrameworkPropertyMetadataOptions.AffectsRender));
    public bool HeatingMode {get=>(bool)GetValue(HeatingModeProperty);set=>SetValue(HeatingModeProperty,value);}
    public Dictionary<string,double?>? LiveRoles {get=>(Dictionary<string,double?>?)GetValue(LiveRolesProperty);set=>SetValue(LiveRolesProperty,value);}
    public PowerData? Power {get=>(PowerData?)GetValue(PowerProperty);set=>SetValue(PowerProperty,value);}
    public int? SupplyPhase {get=>(int?)GetValue(SupplyPhaseProperty);set=>SetValue(SupplyPhaseProperty,value);}
    /// <summary>Onko tallennusjakso käynnissä: lukemat tallentuvat pilveen.</summary>
    public static readonly DependencyProperty RecordingActiveProperty=DependencyProperty.Register(nameof(RecordingActive),typeof(bool),typeof(CircuitView),new FrameworkPropertyMetadata(false,FrameworkPropertyMetadataOptions.AffectsRender));
    public bool RecordingActive {get=>(bool)GetValue(RecordingActiveProperty);set=>SetValue(RecordingActiveProperty,value);}
    private double? Role(string role)=>LiveRoles?.GetValueOrDefault(role);
    public static readonly DependencyProperty ManualRolesProperty=DependencyProperty.Register(nameof(ManualRoles),typeof(string[]),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public string[]? ManualRoles {get=>(string[]?)GetValue(ManualRolesProperty);set=>SetValue(ManualRolesProperty,value);}
    private string SourceLabel(string label,string role)=>ManualRoles?.Contains(role)==true?label+" *":label;
    private static Brush B(string s)=>new SolidColorBrush((Color)ColorConverter.ConvertFromString(s));
    /// <summary>
    /// Kaavion tumma teema (SCADA-tyylinen).
    ///
    /// Tausta #12151C, komponenttilaatikot #1C212B, pääteksti valkoinen ja
    /// matalapaine sininen / korkeapaine oranssi, jotta kaavio sulautuu
    /// mittausaseman tummaan käyttöliittymään ja lukemat erottuvat myös
    /// kirkkaassa valossa kenttäkäytössä.
    /// </summary>
    private static readonly Brush Ink=B("#FFFFFF"),Background=B("#12151C"),Surface=B("#1C212B"),Readout=B("#0F172A"),Muted=B("#A0AAB8"),Line=B("#475569"),LineSoft=B("#334155"),Low=B("#38BDF8"),High=B("#F97316"),Liquid=B("#E0B252"),Secondary=B("#2DD4BF"),Supply=B("#EF4444"),Return=B("#38BDF8"),Faint=B("#64748B"),Recording=B("#34D399");
    private static readonly Pen Outline=new(B("#64748B"),1.15);
    private readonly Thermo thermo=new();
    /// <summary>Onko sähkön vaihetiedot avattu.</summary>
    private bool electricalExpanded;
    /// <summary>Yhteenveton ja avatun laatikon paikka kaavion koordinaateissa (napsautus).</summary>
    private Rect stripRect,panelRect;
    /// <summary>Viimeisimmän piirroksen muunnokset, joilla napsautus muunnetaan kaavion koordinaateiksi.</summary>
    private double renderScale,renderTx,renderTy;
    /// <summary>
    /// Onko sähkön vaihetiedot avattu. Käytetään myös automaattisessa kuvatestissä.
    /// </summary>
    public bool ElectricalExpanded {get=>electricalExpanded;set=>SetElectricalExpanded(value);}
    private sealed record Box(double W,double H,double InX,double InY,double OutX,double OutY);
    private static readonly Dictionary<string,Box> Boxes=new(){["compressor"]=new(72,72,0,36,72,36),["evaporator"]=new(136,156,68,156,136,78),["condenser"]=new(136,156,0,78,68,156),["expansion_valve"]=new(68,52,0,26,68,26),["solenoid"]=new(64,58,0,40,64,40),["receiver"]=new(52,86,0,43,52,43),["filter_drier"]=new(74,40,0,20,74,20),["suction_filter"]=new(68,36,0,18,68,18)};
    private sealed record Placed(CircuitNode Node,double X,double Y);
    /// <summary>Kaavion mitat ja lämmityspiiri yhdessä paikassa.</summary>
    private sealed record Scene(List<CircuitNode> Document,double EvapX,double CompX,double CondX,double Width,double PipeY,double BottomY,HydronicDrawing? Anchored,double ContentHeight,double MinX,double MaxX,double BaseHeight);
    /// <summary>Sähkömittauksen sisältö: kokonaisteho ja vaihekohtaiset tiedot.</summary>
    private sealed record ElectricalContent(double? Kw,string Source,List<(string Text,double Size,Brush Brush,bool Mono,bool Bold)> Lines,double Height);
    private static Point Polar(double x,double y,double radius,double ratio){var a=(225-270*ratio)*Math.PI/180;return new(x+radius*Math.Cos(a),y-radius*Math.Sin(a));}
    private static string F(double? value,int digits=1)=>value is {} n && double.IsFinite(n)?n.ToString("F"+digits,CultureInfo.GetCultureInfo("fi-FI")):"—";
    private double? V(string key)=>Reading?.payload.GetValueOrDefault(key);
    /// <summary>Laskettu arvo mittauksen laskennasta.</summary>
    private double? C(string key)=>Reading?.calculated?.GetValueOrDefault(key);
    private static FormattedText Format(string text,double size,Brush brush,bool mono,bool bold)=>new(text,CultureInfo.GetCultureInfo("fi-FI"),FlowDirection.LeftToRight,new Typeface(new FontFamily(mono?"Consolas":"Segoe UI"),FontStyles.Normal,bold?FontWeights.SemiBold:FontWeights.Normal,FontStretches.Normal),size,brush,1);
    private static void Text(DrawingContext dc,string text,double x,double y,double size,Brush brush,bool mono=false,bool bold=false){var f=Format(text,size,brush,mono,bold);dc.DrawText(f,new(x-f.Width/2,y-f.Height/2));}
    /// <summary>Teksti vasemman reunan mukaan.</summary>
    private static void TextLeft(DrawingContext dc,string text,double x,double y,double size,Brush brush,bool mono=false,bool bold=false){var f=Format(text,size,brush,mono,bold);dc.DrawText(f,new(x,y-f.Height/2));}
    /// <summary>Teksti ankkurin mukaan (keskitys vasen tai oikea).</summary>
    private static void TextAt(DrawingContext dc,string text,double x,double y,double size,Brush brush,string anchor,bool bold=false){var f=Format(text,size,brush,false,bold);var dx=anchor=="middle"?-f.Width/2:anchor=="end"?-f.Width:0;dc.DrawText(f,new(x+dx,y-f.Height/2));}
    private static void Segment(DrawingContext dc,double x,double y,double xx,double yy,Brush brush,double width=1.5)=>dc.DrawLine(new Pen(brush,width),new(x,y),new(xx,yy));
    private static void Shape(DrawingContext dc,string path,Brush? fill=null)=>dc.DrawGeometry(fill,Outline,Geometry.Parse(path));
    private static void Shape(DrawingContext dc,string path,Brush? fill,Pen? pen)=>dc.DrawGeometry(fill,pen,Geometry.Parse(path));
    /// <summary>Pathin luku aina pisteellä: WPF:n geometri-parseri odottaa pistemerkiä.</summary>
    private static string Num(double value)=>value.ToString("0.###",CultureInfo.InvariantCulture);
    private static void Arrow(DrawingContext dc,double x,double y,Brush brush,bool left=false){var g=new StreamGeometry();using(var c=g.Open()){c.BeginFigure(new(x+(left?5:-5),y-3),true,true);c.LineTo(new(x+(left?-5:5),y),true,false);c.LineTo(new(x+(left?5:-5),y+3),true,false);}dc.DrawGeometry(brush,null,g);}
    /// <summary>Nuoli neljään suuntaan (lämmityspiirin virtaussuunta).</summary>
    private static void ArrowGlyph(DrawingContext dc,double x,double y,Brush brush,string dir) {
        var path=dir switch {
            "right"=>"M -5 -3.2 L 4 0 L -5 3.2 Z",
            "left"=>"M 5 -3.2 L -4 0 L 5 3.2 Z",
            "down"=>"M -3.2 -5 L 0 4 L 3.2 -5 Z",
            _=>"M -3.2 5 L 0 -4 L 3.2 5 Z",
        };
        dc.PushTransform(new TranslateTransform(x,y));dc.DrawGeometry(brush,null,Geometry.Parse(path));dc.Pop();
    }
    /// <summary>
    /// Kaavion mitat: kylmäainepiiri ja siihen kiinnitetty lämmitys- ja keruupiiri.
    /// </summary>
    private Scene BuildScene(){
        var document=Project?.Nodes??CircuitDocument.Defaults();
        var suction=document.Where(n=>n.Leg=="suction"&&n.Kind!="compressor").OrderBy(n=>n.Order).ThenBy(n=>n.Id).ToList();var liquid=document.Where(n=>n.Leg=="liquid").OrderBy(n=>n.Order).ThenBy(n=>n.Id).ToList();
        double Slot(List<CircuitNode> ns)=>64+ns.Sum(n=>Boxes[n.Kind].W+56);
        double evapX=168,pipeY=318,bottomY=494,compX=304+Math.Max(suction.Count>0?250:168,Slot(suction)),condX=compX+72+156;
        var extra=Math.Max(0,Math.Max(300,Slot(liquid)+48)-(condX+68-(evapX+68)));compX+=extra/2;condX+=extra;
        var width=condX+136+168;
        HydronicDrawing? anchored=null;
        if(ShowHydronic){
            // Sama politiikka kuin verkkokäyttöliittymässä: lämmityspiiri
            // MLP:llä, ILP:llä ja PILP:llä, keruupiiri vain MLP:llä.
            var policy=HydronicAnchored.Policy(Project?.Equipment);
            anchored=HydronicAnchored.Layout(new HydronicLayoutInput(
                policy.Heating,policy.Collection,Project?.Hydronic??HydronicOptions.Default,
                new HydronicPoint(evapX-34,348),new HydronicPoint(evapX-34,292),evapX,
                new HydronicPoint(condX+136+34,348),new HydronicPoint(condX+136+34,292),condX+136,
                "VESI",Project?.EvapSide=="brine"?"KERUULIUOS":"VESI"));
        }
        var baseHeight=anchored==null?590:Math.Max(590,anchored.MaxY+92);
        // Sähkön vaihetiedot avataan tarvittaessaan. Avattu laatikko piirretään
        // kaavion alle varattuun tilaan, joten se ei peitä piiriä.
        var contentHeight=baseHeight;
        if(electricalExpanded)contentHeight=baseHeight+ReadElectrical().Height+26+40;
        var minX=Math.Min(0,anchored?.MinX??0);var maxX=Math.Max(width,anchored?.MaxX??0);
        return new Scene(document,evapX,compX,condX,width,pipeY,bottomY,anchored,contentHeight,minX,maxX,baseHeight);
    }
    protected override void OnRender(DrawingContext dc) {
        base.OnRender(dc);
        // Webin tallentama sijoittelu piirtää saman kaavion kuin webissä.
        // Ilman sitä käytetään vanhaa yhden silmukan piirustusta.
        if(Project?.Layout is {} layout){RenderLayout(dc,layout);return;}
        var scene=BuildScene();var document=scene.Document;
        var evap=document.First(n=>n.Kind=="evaporator");var comp=document.First(n=>n.Kind=="compressor");var cond=document.First(n=>n.Kind=="condenser");
        var suction=document.Where(n=>n.Leg=="suction"&&n.Kind!="compressor").OrderBy(n=>n.Order).ThenBy(n=>n.Id).ToList();var liquid=document.Where(n=>n.Leg=="liquid").OrderBy(n=>n.Order).ThenBy(n=>n.Id).ToList();
        var evapX=scene.EvapX;var compX=scene.CompX;var condX=scene.CondX;var pipeY=scene.PipeY;var bottomY=scene.BottomY;var width=scene.Width;
        var totalWidth=scene.MaxX-scene.MinX;
        var scale=FillView?Math.Min(ActualWidth/totalWidth,ActualHeight/scene.ContentHeight):ActualWidth/totalWidth;if(!double.IsFinite(scale)||scale<=0)return;
        // Muunnosta säilytetään, jotta napsautus osuu oikeaan kohtaan.
        var tx=(ActualWidth-totalWidth*scale)/2-scene.MinX*scale;var ty=(ActualHeight-scene.ContentHeight*scale)/2;
        renderScale=scale;renderTx=tx;renderTy=ty;
        dc.DrawRectangle(Background,null,new Rect(0,0,ActualWidth,ActualHeight));dc.PushTransform(new TranslateTransform(tx,ty));dc.PushTransform(new ScaleTransform(scale,scale));
        var placed=new List<Placed>{new(evap,evapX,240),new(comp,compX,282),new(cond,condX,240)};
        void Place(List<CircuitNode> ns,double x0,double x1,double y){if(ns.Count==0)return;var step=(x1-x0)/ns.Count;for(var i=0;i<ns.Count;i++){var box=Boxes[ns[i].Kind];placed.Add(new(ns[i],x0+step*(i+.5)-box.W/2,y-box.InY));}}
        Place(suction,320,compX-16,pipeY);Place(liquid.AsEnumerable().Reverse().ToList(),264,condX+40,bottomY);
        Segment(dc,304,pipeY,compX,pipeY,Low,2);Segment(dc,compX+72,pipeY,condX,pipeY,High,2);
        Segment(dc,condX+68,396,condX+68,bottomY,Liquid,2);Segment(dc,condX+68,bottomY,236,bottomY,Liquid,2);Segment(dc,236,bottomY,236,396,Liquid,2);
        Segment(dc,134,292,168,292,Line);Segment(dc,168,348,134,348,Line);Segment(dc,condX+170,292,condX+136,292,Line);Segment(dc,condX+136,348,condX+170,348,Line);
        Arrow(dc,326,pipeY,Low);Arrow(dc,compX+94,pipeY,High);Arrow(dc,condX+68,bottomY,Liquid,true);
        foreach(var p in placed){dc.PushTransform(new TranslateTransform(p.X,p.Y));Symbol(dc,p.Node);dc.Pop();var caption=p.Node.Kind switch{"compressor"=>"Kompressori","expansion_valve"=>p.Node.Variant=="eev"?"EEV":"TXV","receiver"=>"Nestesäiliö","filter_drier"=>"Kuivain","solenoid"=>"Magneettiventtiili","suction_filter"=>"Imusuodatin",_=>""};if(caption!="")Text(dc,caption,p.X+Boxes[p.Node.Kind].W/2,p.Y+Boxes[p.Node.Kind].H+15,10,Muted);}
        var center=compX+36;Gauge(dc,center-168,112,SourceLabel("IMUPAINE","LowPressure"),V("p_low_barg"),false);Gauge(dc,center+168,112,SourceLabel("KORKEAPAINE","HighPressure"),V("p_high_barg"),true);
        var filter=placed.FirstOrDefault(p=>p.Node.Kind=="suction_filter");
        // Mitattu imuputken lämpötila piirretään mahdollisimman lähelle
        // höyrystintä: mitä lähempänä anturi on, sitä tarkempi on tulistus.
        var sx=filter==null?evapX+136+58:Math.Min(compX-46,filter.X+Boxes["suction_filter"].W+34);
        Probe(dc,sx,pipeY,SourceLabel("IMUPUTKI","SuctionTemperature"),V("t_suction_c"),Low,false);Probe(dc,(compX+72+condX)/2,pipeY,SourceLabel("KUUMAKAASU","DischargeTemperature"),V("t_discharge_c"),High,false);
        var valve=placed.First(p=>p.Node.Kind=="expansion_valve");var upstream=placed.Where(p=>liquid.Any(n=>n.Id==p.Node.Id)&&p.X>valve.X).OrderBy(p=>p.X).FirstOrDefault();var lx=upstream==null?valve.X+110:(valve.X+68+upstream.X)/2;
        Probe(dc,lx,bottomY,SourceLabel("NESTELINJA","LiquidTemperature"),V("t_liquid_c"),Liquid,true);
        // Uudet kylmäpiirin pisteet: paisuntaventtiilin jälkeen.
        Probe(dc,valve.X-118,bottomY,SourceLabel("TXV JÄLKEEN","ExpansionOutTemperature"),V("t_expansion_out_c"),Liquid,true);
        // Kun lämmitys- tai keruupiiri on kiinnitetty lämpönvaihdimeen, sen
        // puolen lämpötilat näytetään piirin arvolaatikoissa. Verkkokäyttöliittymän
        // mukaisesti sivupaneeli jätetään silloin pois.
        var anchoredHydronic=scene.Anchored;
        Side(dc,80,"Evap",Project?.EvapSide??"air",anchoredHydronic?.Collection==true,evapX-111);
        Side(dc,condX+218,"Cond",Project?.CondSide??"water",anchoredHydronic?.Heating==true,condX+247);
        Electrical(dc,center,scene);
        // Tallennuksen tila näkyy kaaviossa. Lukemat tallentuvat pilveen vain
        // tallennusjakson aikana, muuten ne näkyvät vain livenä. Merkki on
        // kaavion vasemmassa yläkulmassa, joka on näkyvissä myös vieritetyssä
        // näkymässä.
        var badgeLabel=RecordingActive?"TALLENNUS ●":"EI TALLENNETA";
        dc.DrawRectangle(Surface,new Pen(Line,.8),new(scene.MinX+28,8,144,26));
        TextAt(dc,badgeLabel,scene.MinX+100,21,11,RecordingActive?Recording:Faint,"middle",true);
        // Lämmitystoiminnossa siseyksikkö on lauhdutin ja ulkoyksikkö
        // höyrystin: hyödyllinen lämpöteho mitataan siseyksikön puolelta.
        if(HeatingMode){Text(dc,"LÄMMITYSTOIMINTO",width/2,42,11,High,false,true);Text(dc,"Lämpöteho mitataan lauhduttimen puolelta",width/2,58,9.5,Muted);}
        if(anchoredHydronic!=null)HydronicView(dc,anchoredHydronic);
        var footer=scene.ContentHeight;
        var extras=new List<string>();foreach(var pair in new[]{("Humidity","Kosteus","%"),("DewPoint","Kastepiste","°C"),("CoilTemperature","Kenno CH4","°C")})if(Role(pair.Item1) is {} extraValue)extras.Add(pair.Item2+" "+F(extraValue)+" "+pair.Item3);if(extras.Count>0)Text(dc,string.Join("     ·     ",extras),width/2,footer-38,11,Muted);
        // Vihje: kaikki puuttuvat arvot voi täydentää käsin.
        Text(dc,"Puuttuvat arvot (ei mitattu) voi syöttää käsin: MITTAUS → Käsinarvot"+(ManualRoles?.Length>0?"   ·   käsinarvot merkitty *":""),width/2,footer-18,10,Muted);
        Text(dc,Fluid+" · bar(g) / °C"+(ManualRoles?.Length>0?" · * käsinarvo":""),width/2,21,11,Muted,false,true);dc.Pop();dc.Pop();
    }
    /// <summary>
    /// Piirtää webin tallentaman kaavion sijainnin mukaan.
    ///
    /// Symbolit, putket ja mittarit ovat samoissa koordinaateissa kuin
    /// webissä, joten kaavio näyttää molemmilla alustoilla samalta. Putkien
    /// värit ovat samat kuin yhden silmukan kaaviossa.
    /// </summary>
    private void RenderLayout(DrawingContext dc,PortableLayout layout) {
        dc.DrawRectangle(Background,null,new Rect(0,0,ActualWidth,ActualHeight));
        var width=layout.Width<=0?1:layout.Width;var height=layout.Height<=0?1:layout.Height;
        var scale=FillView?Math.Min(ActualWidth/width,ActualHeight/height):ActualWidth/width;
        if(!double.IsFinite(scale)||scale<=0)return;
        var tx=(ActualWidth-width*scale)/2;var ty=(ActualHeight-height*scale)/2;
        renderScale=scale;renderTx=tx;renderTy=ty;
        dc.PushTransform(new TranslateTransform(tx,ty));dc.PushTransform(new ScaleTransform(scale,scale));
        foreach(var segment in layout.Segments)Segment(dc,segment.X1,segment.Y1,segment.X2,segment.Y2,Tone(segment.Tone),2);
        foreach(var symbol in layout.Symbols) {
            var node=new CircuitNode(symbol.Id,symbol.Kind,"suction",0,symbol.Variant);
            dc.PushTransform(new TranslateTransform(symbol.X,symbol.Y));
            Symbol(dc,node);
            dc.Pop();
            var caption=Caption(symbol);
            var (w,h)=PortableLayout.SymbolSize(symbol.Kind);
            if(caption!=""&&w>0)Text(dc,caption,symbol.X+w/2,symbol.Y+h+15,10,Muted);
        }
        foreach(var instrument in layout.Instruments)Instrument(dc,instrument);
        // Tallennuksen tila näkyy kaaviossa kuten yhden silmukan kaaviossa.
        var badgeLabel=RecordingActive?"TALLENNUS ●":"EI TALLENNETA";
        dc.DrawRectangle(Surface,new Pen(Line,.8),new(28,8,144,26));
        TextAt(dc,badgeLabel,100,21,11,RecordingActive?Recording:Faint,"middle",true);
        // Otsikko on sama kuin yhden silmukan kaaviossa.
        Text(dc,Fluid+" · bar(g) / °C",width/2,21,11,Muted,false,true);
        dc.Pop();dc.Pop();
    }
    /// <summary>Putken väri tonin mukaan (sama jako kuin webissä).</summary>
    private static Brush Tone(string tone)=>tone switch {
        "low"=>Low,"high"=>High,"liquid"=>Liquid,"secondary"=>Secondary,_=>Line};
    /// <summary>Symbolin nimi. Keskuskoneikossa järjestysnumero näkyy nimen perässä.</summary>
    private static string Caption(LayoutSymbol symbol) {
        var label=symbol.Kind switch {
            "compressor"=>"Kompressori","evaporator"=>"Höyrystin","condenser"=>"Lauhdutin",
            "expansion_valve"=>symbol.Variant=="eev"?"EEV":"TXV","receiver"=>"Nestesäiliö",
            "filter_drier"=>"Kuivain","solenoid"=>"Magneettiventtiili","suction_filter"=>"Imusuodatin",_=>""};
        if(label=="")return "";
        var digits=new string(symbol.Id.Where(char.IsDigit).ToArray());
        return digits.Length>0?label+" "+digits:label;
    }
    /// <summary>
    /// Mittarin arvolaatikko: käyttäjän antama paikan nimi tai mittausavain
    /// sekä mitattu arvo.
    ///
    /// Laatikon paikka tulee tallennetusta sijainnista: "above" nostaa
    /// laatikon mittaripisteen yläpuolelle ja "below" laskee sen alle. Näin
    /// laatikko ei osu painemittareihin eikä toisiin laatikkoihin, ja
    /// kaavio on mittakaavassa sama kuin webissä.
    /// </summary>
    private void Instrument(DrawingContext dc,LayoutInstrument instrument) {
        var value=V(instrument.MetricKey);
        if(instrument.Kind=="pressure") {
            // Painemittarit piirtyvät omana vyöhykkeenään kaavion yläosassa.
            var low=instrument.MetricKey=="p_low_barg";
            Gauge(dc,instrument.X,instrument.Y,low?"IMUPAINE":"KORKEAPAINE",value,!low);
            return;
        }
        var slot=Project?.Setup.Slots.FirstOrDefault(s=>s.Key==instrument.MetricKey);
        var label=slot?.Label??MeasurementProfiles.PointLabels.GetValueOrDefault(instrument.MetricKey,InstrumentLabel(instrument.MetricKey));
        if(instrument.Place is null) {
            // Vanha tallennus: laatikko oli keskitetty mittaripisteen päälle.
            const double w=110,h=36;
            dc.DrawRectangle(Surface,new Pen(Tone(instrument.Tone),1),new(instrument.X-w/2,instrument.Y-h/2,w,h));
            Text(dc,label.ToUpper(),instrument.X,instrument.Y-9,9.5,Muted);
            Text(dc,value==null?"ei mitattu":F(value,2)+" °C",instrument.X,instrument.Y+7,value==null?10:13,value==null?Faint:Ink,true);
            return;
        }
        var below=instrument.Place=="below";
        var tone=instrument.Tone=="high"?High:instrument.Tone=="liquid"?Liquid:Low;
        // Laatikko on mittaripisteen ylä- tai alapuolella: putken viiva jatkuu
        // pisteestä laatikkoon, joten mittarin kohta näkyy selvästi. Laatikon
        // mitat ovat samat kuin webissä, joten kaaviot osuvat päällekkäin
        // täsmälleen samalla tavalla.
        var tagY=below?instrument.Y+22:instrument.Y-62;
        Segment(dc,instrument.X,instrument.Y,instrument.X,below?tagY:tagY+16,tone,1);
        dc.DrawEllipse(Surface,Outline,new(instrument.X,below?instrument.Y+8:instrument.Y-8),3.4,3.4);
        dc.DrawRectangle(Surface,new Pen(tone,1),new(instrument.X-40,tagY,80,28));
        Text(dc,label.ToUpper(),instrument.X,tagY+8,8,Muted);
        Text(dc,value==null?"ei mitattu":F(value,1)+" °C",instrument.X,tagY+19,value==null?10:12,value==null?Faint:Ink,true);
    }
    /// <summary>
    /// Mittarilaatikon nimi, kun käyttäjä ei ole antanut omaa nimeä eikä
    /// avain ole ennestään tunnettu. Sama nimi kuin verkkokäyttöliittymässä.
    /// </summary>
    private static string InstrumentLabel(string metricKey) {
        var numbered=System.Text.RegularExpressions.Regex.Match(metricKey,@"^(t_suction|t_discharge|evap_outlet|evap_coil|cond_coil)_(\d+)_c$");
        if(numbered.Success) {
            var name=numbered.Groups[1].Value switch {
                "t_suction"=>"imuputki","t_discharge"=>"kuumakaasu","evap_outlet"=>"ulostulo",
                "evap_coil"=>"kenno",_=>"kenno"};
            return name+" "+numbered.Groups[2].Value;
        }
        return metricKey switch {
            "t_suction_header_c"=>"yhteinen imuputki",
            "t_liquid_c"=>"nestelinja",
            _=>metricKey};
    }
    private static void Symbol(DrawingContext dc,CircuitNode n) {
        switch(n.Kind) {
            case "compressor":dc.DrawEllipse(Surface,Outline,new(36,36),26,26);Shape(dc,"M 24 22 L 52 36 L 24 50 Z");break;
            case "evaporator":case "condenser":dc.DrawRectangle(Surface,Outline,new(1,1,134,154));Shape(dc,"M 18 36 H 118 V 52 H 18 V 68 H 118 V 84 H 18 V 100 H 118");Text(dc,n.Kind=="evaporator"?"Höyrystin":"Lauhdutin",68,23,11,Muted);break;
            case "expansion_valve":Shape(dc,"M 8 16 L 34 26 L 8 36 Z M 60 16 L 34 26 L 60 36 Z",Surface);if(n.Variant=="eev"){Shape(dc,"M 34 16 V 8");dc.DrawRectangle(Surface,Outline,new(22,0,24,8));Shape(dc,"M 26 4 H 30 M 36 2.5 Q 39 4 36 5.5 Q 33 7 36 8");}else{Shape(dc,"M 34 36 V 46");dc.DrawEllipse(Surface,Outline,new(34,49),3.2,3.2);}break;
            case "solenoid":Shape(dc,"M 6 30 L 32 40 L 6 50 Z M 58 30 L 32 40 L 58 50 Z",Surface);Shape(dc,"M 32 30 V 16");dc.DrawRectangle(Surface,Outline,new(18,2,28,14));Shape(dc,"M 23 9 H 29 M 35 5.5 V 12.5 M 39 5.5 V 12.5 M 35 9 H 39");break;
            case "receiver":dc.DrawRoundedRectangle(Surface,Outline,new(10,6,32,74),16,16);Shape(dc,"M 12 48 H 40 M 0 43 H 10 M 42 43 H 52");break;
            case "filter_drier":dc.DrawRectangle(Surface,Outline,new(4,6,66,28));Shape(dc,"M 22 6 L 34 34 M 30 6 L 42 34 M 38 6 L 50 34");dc.DrawEllipse(null,Outline,new(56,20),4,4);break;
            case "suction_filter":dc.DrawRectangle(Surface,Outline,new(4,6,60,24));Shape(dc,"M 16 6 L 28 30 M 26 6 L 38 30 M 36 6 L 48 30");break;
        }
    }
    private void Side(DrawingContext dc,double x,string prefix,string side,bool owned,double ownedX) {
        var air=EquipmentSides.IsAir(side);var medium=air?"ILMA":side=="brine"?"KERUULIUOS":side=="glycol"?"GLYKOLI":"VESI";
        var coil=Role(prefix+"CoilTemperature");
        if(owned){
            // Piiri on kiinnitetty lämpönvaihdimeen: näytetään vain kennon lämpötila.
            Text(dc,"KENNON LÄMPÖTILA",ownedX,376,8.5,Muted);
            Text(dc,coil==null?"ei mitattu":F(coil)+" °C",ownedX,392,coil==null?10:13,coil==null?Faint:Ink);
            return;
        }
        Text(dc,medium,x,243,10,Muted,false,true);
        foreach(var port in new[]{("In",292d,"SISÄÄN"),("Out",348d,"ULOS")}) {
            var temperature=Role(prefix+(air?"Air":"")+port.Item1+"Temperature");var humidity=Role(prefix+"Air"+port.Item1+"Humidity");var dew=Role(prefix+"Air"+port.Item1+"DewPoint");var top=port.Item2-20;
            dc.DrawRectangle(Surface,new Pen(Line,.8),new(x-63,top,126,air?53:35));Text(dc,SourceLabel(port.Item3,prefix+(air?"Air":"")+port.Item1+"Temperature"),x,top+8,10,Muted);Text(dc,temperature==null?"ei mitattu":F(temperature)+" °C",x,top+22,temperature==null?12:15,temperature==null?Muted:Ink,true);
            if(air){Text(dc,"RH "+(humidity==null?"ei mitattu":F(humidity)+" %"),x,top+36,10,Muted);Text(dc,"Kaste "+(dew==null?"ei mitattu":F(dew)+" °C"),x,top+47,10,Muted);}
        }
        Text(dc,SourceLabel("KENNON LÄMPÖTILA",prefix+"CoilTemperature"),x,414,10,Muted);Text(dc,coil==null?"ei mitattu":F(coil)+" °C",x,430,coil==null?12:15,coil==null?Muted:Ink,true);
        var velocity=Role(prefix=="Evap"?"AirVelocity":"CondAirVelocity");var flow=air?V(prefix=="Evap"?"evap_airflow_m3h":"cond_airflow_m3h"):Role(prefix=="Evap"?"WaterFlow":"CondWaterFlow");
        if(air)Text(dc,"v  "+(velocity==null?"ei mitattu":F(velocity,2)+" m/s"),x,463,12,velocity==null?Muted:Ink,true);
        Text(dc,"qv  "+(flow==null?"ei mitattu":F(flow)+" "+(air?"m³/h":"l/min")),x,air?482:463,12,flow==null?Muted:Ink,true);
    }
    /// <summary>
    /// Lämmitys- ja keruupiiri kiinni lauhduttimessa ja höyrystimessä.
    ///
    /// Portattu verkkokäyttöliittymästä (bc-smartapp: r1Schematic/hydronic.tsx,
    /// AnchoredHydronic): putket, virtaussuunnat, osien symbolit ja mittaus-
    /// arvojen laatikot samalla ulkoasulla.
    /// </summary>
    private void HydronicView(DrawingContext dc,HydronicDrawing drawing) {
        foreach(var pipe in drawing.Pipes)Segment(dc,pipe.X1,pipe.Y1,pipe.X2,pipe.Y2,pipe.Tone=="supply"?Supply:Return,1.6);
        foreach(var arrow in drawing.Arrows)ArrowGlyph(dc,arrow.X,arrow.Y,arrow.Tone=="supply"?Supply:Return,arrow.Dir);
        foreach(var joint in drawing.Joints)dc.DrawEllipse(Supply,new Pen(Ink,.6),new(joint.X,joint.Y),3.4,3.4);
        foreach(var symbol in drawing.Symbols) {
            dc.PushTransform(new TranslateTransform(symbol.X,symbol.Y));
            HydronicGlyph(dc,symbol);
            dc.Pop();
            if(symbol.LabelLines is {Count:>0} lines){
                for(var i=0;i<lines.Count;i++)TextAt(dc,lines[i],symbol.LabelX,symbol.LabelY+i*11,8,Muted,symbol.LabelAnchor);
            }else if(!string.IsNullOrEmpty(symbol.Label)){
                TextAt(dc,symbol.Label,symbol.LabelX,symbol.LabelY,8.5,Muted,symbol.LabelAnchor);
            }
        }
        foreach(var box in drawing.Boxes) {
            var value=BoxValue(box.Key);var manual=IsManualBox(box.Key);
            dc.DrawRectangle(Surface,new Pen(Line,.8),new(box.X,box.Y,box.W,box.H));
            Text(dc,manual?box.Caption+" · KÄSIN":box.Caption,box.X+box.W/2,box.Y+12,9.5,Muted);
            Text(dc,value==null?"ei mitattu":F(value)+" "+box.Unit,box.X+box.W/2,box.Y+28,value==null?10:14,value==null?Faint:Ink);
        }
        foreach(var text in drawing.Texts)TextAt(dc,text.Text,text.X,text.Y,text.Size,text.Size>=10?Muted:Ink,text.Anchor,text.Weight>=600);
    }
    /// <summary>Piirin osan symboli omassa koordinaatistossa (webin AnchoredGlyph).</summary>
    private static void HydronicGlyph(DrawingContext dc,HydronicSymbol symbol) {
        var w=symbol.W;var h=symbol.H;
        switch(symbol.Kind) {
            case "circulation_pump":{
                var cx=w/2;var cy=h/2;
                dc.DrawEllipse(Surface,Outline,new(cx,cy),w/2-2,w/2-2);
                if(symbol.Facing=="left"){dc.PushTransform(new TranslateTransform(w,0));dc.PushTransform(new ScaleTransform(-1,1));}
                Shape(dc,$"M {Num(cx-7)} {Num(cy-8)} L {Num(cx+8)} {Num(cy)} L {Num(cx-7)} {Num(cy+8)} Z",null,new Pen(Ink,1.15));
                if(symbol.Facing=="left"){dc.Pop();dc.Pop();}
                break;
            }
            case "three_way_valve":{
                var cy=h/2;var cx=w/2;
                Shape(dc,$"M 2 {Num(cy-9)} L {Num(cx)} {Num(cy)} L 2 {Num(cy+9)} Z",Surface,Outline);
                Shape(dc,$"M {Num(w-2)} {Num(cy-9)} L {Num(cx)} {Num(cy)} L {Num(w-2)} {Num(cy+9)} Z",Surface,Outline);
                Segment(dc,cx,cy,cx,1,Ink,1.15);
                break;
            }
            case "flow_resistance":{
                var top=h/2-11;var steps=5;var left=10;var right=w-10;var span=(right-left)/steps;
                var d=$"M {Num(left)} {Num(h/2)}";
                for(var i=0;i<steps;i++){var x=left+span*(i+.5);var y=h/2+(i%2==0?-6:6);d+=$" L {Num(x)} {Num(y)}";}
                d+=$" L {Num(right)} {Num(h/2)}";
                dc.DrawRectangle(Surface,Outline,new(1,top,w-2,22));
                Shape(dc,d,null,new Pen(Ink,1.05));
                Shape(dc,$"M {Num(w-16)} 5 l 5 -3 l 0 6",null,new Pen(Ink,.9));
                break;
            }
            case "heat_emitter":{
                dc.DrawRectangle(Surface,Outline,new(1,4,w-2,h-8));
                foreach(var ratio in new[]{.28,.46,.64})Segment(dc,w*ratio,8,w*ratio,h-8,Ink,.9);
                break;
            }
            case "ground_collector":{
                var mid=w/2;
                dc.DrawRectangle(Surface,Outline,new(3,8,w-6,h-16));
                Shape(dc,$"M {Num(mid-7)} 0 V {Num(h-18)} H {Num(mid+7)} V 0",null,Outline);
                break;
            }
            default:{
                // Käyttöveden varaaja ja puskurivaraaja.
                dc.DrawRoundedRectangle(Surface,Outline,new(3,3,w-6,h-6),10,10);
                if(symbol.Kind=="dhw_tank"){
                    if(symbol.DhwMode=="fresh_water_coil"){
                        Shape(dc,$"M {Num(w-3)} {Num(h-12)} H {Num(w-16)} V {Num(h*.8)} H 20 V {Num(h*.65)} H {Num(w-20)} V {Num(h*.5)} H 20 V {Num(h*.35)} H {Num(w-16)} V 12 H {Num(w-3)}",null,new Pen(Return,1.5));
                        Segment(dc,3,h*.58,10,h*.58,Supply,1.5);Segment(dc,3,h*.82,10,h*.82,Supply,1.5);
                    }else{
                        Shape(dc,$"M 3 {Num(h*.58)} H {Num(w-18)} Q {Num(w-8)} {Num(h*.64)} {Num(w-18)} {Num(h*.7)} H 18 Q 8 {Num(h*.76)} 18 {Num(h*.82)} H 3",null,new Pen(Supply,1.5));
                        Segment(dc,w-3,12,w-12,12,Return,1.5);Segment(dc,w-3,h-12,w-12,h-12,Return,1.5);
                    }
                }else if(symbol.Role=="buffer-four"){
                    Segment(dc,12,h*.72,w-12,h*.72,Ink,.9);
                }else{
                    Segment(dc,8,h*.72,w-8,h*.72,Ink,.9);
                }
                break;
            }
        }
    }
    /// <summary>
    /// Kaavion arvolaatikkojen avaimet ja niitä vastaavat mittausroolit.
    ///
    /// Avaimet ovat samat kuin verkkokäyttöliittymässä, joten lämpötilat,
    /// virtaamat ja lämmityspiirin arvot näkyvät molemmissa samalla tavalla.
    /// </summary>
    private static readonly Dictionary<string,string> BoxRoles=new(){
        ["cond_out_c"]="CondOutTemperature",["cond_in_c"]="CondInTemperature",["cond_flow"]="CondWaterFlow",
        ["evap_out_c"]="EvapOutTemperature",["evap_in_c"]="EvapInTemperature",["evap_flow"]="WaterFlow",
        ["heat_supply_c"]="HeatSupplyTemperature",["heat_return_c"]="HeatReturnTemperature",["heat_flow"]="HeatFlow",
        ["heat_circuit_flow"]="HeatCircuitFlow",["dhw_supply_c"]="DhwSupplyTemperature",
    };
    /// <summary>Piirin arvolaatikon arvo anturin roolista.</summary>
    private double? BoxValue(string key)=>BoxRoles.TryGetValue(key,out var role)?Role(role):null;
    /// <summary>Onko arvo syötetty käsin.</summary>
    private bool IsManualBox(string key)=>BoxRoles.TryGetValue(key,out var role)&&ManualRoles?.Contains(role)==true;
    /// <summary>
    /// Sähkömittauksen sisältö: kokonaisteho ja vaihekohtaiset tiedot.
    ///
    /// Teho ja virta näytetään samasta lähteestä: ESP32-mittasalkusta tai
    /// Teston pihtiamperimittarista. Toisen mittarin lukema näytetään erillisenä
    /// ja merkitään, jotta laatikko ei näytä ristiriitaa kuten "4,23 kW" ja
    /// "0,0 A" samasta kohtaa.
    /// </summary>
    private ElectricalContent ReadElectrical() {
        var threePhase=SupplyPhase==3;
        var estimate=V("_status_electrical_phase_estimate")!=null;
        var measured=V("electrical_power_w");
        if(measured==null&&Reading==null&&Power!=null&&Project?.ElectricalMeter!="testo")measured=Power.EffectiveKw(threePhase)*1000;
        // Yksi lähde: teho ja virta näytetään samasta mittarista.
        var source=R1ElectricalSource.Resolve(Project?.ElectricalMeter,measured,estimate,V("electrical_current_a"),Power,threePhase,(int?)V("_status_electrical_source"));
        var kw=source.PowerKw;
        var sourceText=source.Meter switch {
            "esp32"=>threePhase?"ESP32-mittari (3 vaihetta)":"ESP32-mittari (1 vaihe)",
            "testo"=>"Testo (1 vaihe)",
            "shelly_pro_3em"=>"Shelly Pro 3EM (3 vaihetta)",
            "manual"=>"käsinsyötetty arvo",
            _=>"sähkömittaria ei ole yhteydessä"};
        var lines=new List<(string Text,double Size,Brush Brush,bool Mono,bool Bold)>();
        lines.Add(("SÄHKÖ",11,Muted,false,true));
        lines.Add((kw==null?"ei mitattu":F(kw,2)+" kW",13,kw==null?Muted:Ink,true,true));
        lines.Add((sourceText,9.5,Muted,false,false));
        if(source.CurrentA is {} current)lines.Add(("I "+F(current,1)+" A",12,Ink,true,true));
        if(Power!=null)for(var i=1;i<=(threePhase?3:1);i++) {
            var voltage=Power.Values.GetValueOrDefault("u"+i);var amps=Power.Values.GetValueOrDefault("i"+i);var pf=Power.Values.GetValueOrDefault("pf"+i);
            var line=voltage==null&&amps==null&&pf==null?"ei mitattu":F(voltage)+" V   "+F(amps,2)+" A   PF "+F(pf,2);
            lines.Add(("L"+i+"   "+line,11,voltage==null&&amps==null?Muted:Ink,true,true));
        }
        // Toisen mittarin virta näytetään erillään, jottei laatikko näytä
        // kahta eri mittarin lukua ikään kuin ne olisivat samasta.
        if(source.OtherCurrentA is {} other)lines.Add(("I "+F(other,1)+" A (Testo)",12,Faint,true,true));
        if(source.Estimated)lines.Add(("1 vaihe / 3-vaihe: tehoa ei kerrottu, tasapaino-oletus on epätarkka",10,Muted,false,false));
        var energy=Power?.Values.GetValueOrDefault("e")/1000;
        if(energy!=null&&energy>0)lines.Add((F(energy,2)+" kWh",11,Muted,true,false));
        if(source.Warning!=null)lines.Add((source.Warning,9.5,High,false,false));
        var note=Project?.ElectricalEnabled==false?"ei kuulu kokoonpanoon · syötä käsin":kw==null?"ei mitattu · syötä käsin":"";
        if(note!="")lines.Add((note,9.5,Muted,false,false));
        var height=14+lines.Sum(l=>l.Size+3.5)+10;
        return new(kw,sourceText,lines,height);
    }
    /// <summary>
    /// Sähkön yhteenveto ja avattava vaihetietojen laatikko.
    ///
    /// Yhteenveto (kW) on aina näkyvissä, mutta se on matala ja sijoitettu
    /// kompressorin alle, jossa piirissä on tyhjää tilaa: se ei peitä
    /// paisuntaventtiiliä eikä muuta piirin osaa. Vaihekohtaiset tiedot
    /// (jännite, virta, tehokerroin) avataan napsauttamalla yhteenvetoa, ja
    /// avattu laatikko piirretään kaavion alle varattuun tilaan, joten se ei
    /// peitä piiriä edes avattuna.
    /// </summary>
    private void Electrical(DrawingContext dc,double cx,Scene scene) {
        var data=ReadElectrical();
        var value=data.Kw==null?"ei mitattu":F(data.Kw,2)+" kW";
        var hint=electricalExpanded?"sulje ▾":"avaa ▸";
        const double top=378,height=26;
        var width=Math.Max(252,Measure("SÄHKÖ",11,true)+Measure(value,13,true)+Measure(data.Source,9.5)+Measure(hint,9.5)+72);
        dc.DrawRectangle(Surface,new Pen(Line,.8),new(cx-width/2,top,width,height));
        var x=cx-width/2+12;
        x=TextFlow(dc,"SÄHKÖ",x,top+height/2,11,Muted,false,true);
        x=TextFlow(dc,value,x+10,top+height/2,13,data.Kw==null?Muted:Ink,true,true);
        x=TextFlow(dc,data.Source,x+12,top+height/2,9.5,Muted,false,false);
        TextAt(dc,hint,cx+width/2-12,top+height/2,9.5,electricalExpanded?High:Muted,"end");
        stripRect=new Rect(cx-width/2,top,width,height);
        if(!electricalExpanded)return;
        // Avattu laatikko piirretään kaavion alle varattuun tilaan.
        var panelTop=scene.BaseHeight+14;
        var panelWidth=Math.Max(252,data.Lines.Max(l=>Measure(l.Text,l.Size,l.Mono,l.Bold))+28);
        dc.DrawRectangle(Surface,new Pen(Line,.8),new(cx-panelWidth/2,panelTop,panelWidth,data.Height));
        var y=panelTop+16.0;
        foreach(var line in data.Lines){Text(dc,line.Text,cx,y,line.Size,line.Brush,line.Mono,line.Bold);y+=line.Size+3.5;}
        panelRect=new Rect(cx-panelWidth/2,panelTop,panelWidth,data.Height);
    }
    /// <summary>Tekstin leveys nykyisellä fontilla.</summary>
    private static double Measure(string text,double size,bool mono=false,bool bold=false)=>Format(text,size,Ink,mono,bold).Width;
    /// <summary>Teksti vasemman reunan mukaan, palauttaa uuden x-sijainnin.</summary>
    private static double TextFlow(DrawingContext dc,string text,double x,double y,double size,Brush brush,bool mono=false,bool bold=false){var f=Format(text,size,brush,mono,bold);dc.DrawText(f,new(x,y-f.Height/2));return x+f.Width;}
    /// <summary>
    /// Sähkölaatikon avaaminen ja sulkeminen napsautuksella.
    ///
    /// Kaavio piirretään muunnoksella, joten napsautuksen kohta muunnetaan
    /// takaisin kaavion koordinaateiksi.
    /// </summary>
    protected override void OnMouseLeftButtonDown(MouseButtonEventArgs e) {
        base.OnMouseLeftButtonDown(e);
        if(renderScale<=0)return;
        var p=e.GetPosition(this);
        var sx=(p.X-renderTx)/renderScale;var sy=(p.Y-renderTy)/renderScale;
        if(stripRect.Contains(sx,sy)){SetElectricalExpanded(!electricalExpanded);e.Handled=true;return;}
        if(electricalExpanded&&panelRect.Contains(sx,sy)){SetElectricalExpanded(false);e.Handled=true;}
    }
    protected override void OnMouseMove(MouseEventArgs e) {
        base.OnMouseMove(e);
        if(renderScale<=0)return;
        var p=e.GetPosition(this);
        var sx=(p.X-renderTx)/renderScale;var sy=(p.Y-renderTy)/renderScale;
        Cursor=stripRect.Contains(sx,sy)||(electricalExpanded&&panelRect.Contains(sx,sy))?Cursors.Hand:Cursors.Arrow;
    }
    /// <summary>Avaa tai sulkee sähkön vaihetiedot ja laskee kaavion korkeuden uudelleen.</summary>
    private void SetElectricalExpanded(bool value) {
        if(electricalExpanded==value)return;
        electricalExpanded=value;UpdateContentHeight();InvalidateVisual();
    }
    private void Gauge(DrawingContext dc,double cx,double cy,string caption,double? value,bool high) {
        var accent=high?High:Low;var (min,max,step)=thermo.PressureScale(Fluid,high,value);
        const double r=68;Text(dc,caption,cx,cy-r-24,11,Muted,false,true);
        void Arc(double radius,Brush b){var g=new StreamGeometry();using(var c=g.Open()){c.BeginFigure(Polar(cx,cy,radius,0),false,false);c.ArcTo(Polar(cx,cy,radius,1),new(radius,radius),0,true,SweepDirection.Clockwise,true,false);}dc.DrawGeometry(null,new Pen(b,1),g);}
        Arc(r,Line);Arc(r-10,accent);
        // Asteikon sisällä olevat kyllästyslämpötilat piirretään viimeisenä ja
        // taustanvärillä korostettuna, jotta ne eivät sulaudu asteikkoviivoihin.
        var temps=new List<(double X,double Y,string Text)>();
        for(double mark=Math.Ceiling(min/step)*step;mark<=max;mark+=step){var ratio=(mark-min)/(max-min);dc.DrawLine(new Pen(Ink,1),Polar(cx,cy,r-7,ratio),Polar(cx,cy,r+1,ratio));var p=Polar(cx,cy,r+13,ratio);Text(dc,F(mark,0),p.X,p.Y,11,Ink);var temp=thermo.SaturationAtGauge(Fluid,mark,high);if(temp!=null&&ratio>.08&&ratio<.92){var t=Polar(cx,cy,r-20,ratio);temps.Add((t.X,t.Y,F(temp,0)+"°"));}}
        if(value!=null)dc.DrawLine(new Pen(Ink,1.5),new(cx,cy),Polar(cx,cy,r-16,Math.Clamp((value.Value-min)/(max-min),0,1)));
        dc.DrawEllipse(accent,null,new(cx,cy),3.2,3.2);dc.DrawEllipse(null,new Pen(Ink,.8),new(cx,cy),6.2,6.2);
        foreach(var temp in temps)TextHalo(dc,temp.Text,temp.X,temp.Y,12,Muted);
        dc.DrawRectangle(Readout,new Pen(accent,1),new(cx-42,cy+12,84,23));Text(dc,F(value,2)+" bar",cx,cy+24,15,Ink,true,true);
        // Laskettu kylmäaineen lämpötila paineen mukaan on referenssi, jonka
        // yläpuolella näkyy tulistus tai alijäähdytys.
        var saturation=value is {} v?thermo.SaturationAtGauge(Fluid,v,high):null;
        var reference=(high?C("cond_saturation_c"):C("evap_saturation_c"))??saturation;
        var derived=high?C("subcooling_c"):C("superheat_c");
        Text(dc,(high?"LAUHDUMISLÄMPÖ ":"KYLLÄISLÄMPÖ ")+(reference is {} refValue?F(refValue)+" °C":"—"),cx,cy+r+22,10,Muted);
        Text(dc,(high?"Alijäähdytys ":"Tulistus ")+(derived is {} derValue?F(derValue)+" K":"—"),cx,cy+r+36,10,Muted);
    }
    /// <summary>
    /// Teksti taustanvärillä korostettuna, jotta viivat eivät peitä lukemaa.
    /// </summary>
    private static void TextHalo(DrawingContext dc,string text,double x,double y,double size,Brush brush){
        var f=Format(text,size,brush,false,true);
        dc.DrawRectangle(Background,null,new Rect(x-f.Width/2-2,y-f.Height/2-1,f.Width+4,f.Height+2));
        dc.DrawText(f,new(x-f.Width/2,y-f.Height/2));
    }
    private static void Probe(DrawingContext dc,double x,double y,string label,double? value,Brush tone,bool below){var tagY=below?y+22:y-62;Segment(dc,x,y,x,below?tagY:tagY+28,tone,1);dc.DrawEllipse(Surface,Outline,new(x,below?y+8:y-8),3.4,3.4);dc.DrawRectangle(Surface,new Pen(tone,1),new(x-43,tagY,86,30));Text(dc,label,x,tagY+9,10,Muted);Text(dc,value==null?"ei mitattu":F(value)+" °C",x,tagY+23,value==null?12:15,value==null?Muted:Ink,true);}
}