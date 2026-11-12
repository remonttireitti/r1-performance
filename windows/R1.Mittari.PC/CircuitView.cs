using System.Globalization;
using System.Windows;
using System.Windows.Media;
using R1.Core;
namespace R1.PC;
// Native vector port of bc-smartapp src/components/r1Schematic and r1Circuit.
// Values are the same role-keyed, freshness-filtered reading used for upload.
public sealed class CircuitView : FrameworkElement {
    public static readonly DependencyProperty ReadingProperty=DependencyProperty.Register(nameof(Reading),typeof(Reading),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public static readonly DependencyProperty ProjectProperty=DependencyProperty.Register(nameof(Project),typeof(ProjectConfiguration),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender,OnProjectChanged));
    /// <summary>Näytetäänkö lämmitys- ja lähtevä piiri kaavion alla.</summary>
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
        var circuits=ShowHydronic?Hydronic.Build(Project?.Equipment,Project?.EvapSide,Project?.CondSide,1200):new List<HydronicCircuit>();
        var height=590+circuits.Count*Hydronic.BlockHeight;if(Math.Abs(Height-height)>0.5)Height=height;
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
    private double? Role(string role)=>LiveRoles?.GetValueOrDefault(role);
    public static readonly DependencyProperty ManualRolesProperty=DependencyProperty.Register(nameof(ManualRoles),typeof(string[]),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public string[]? ManualRoles {get=>(string[]?)GetValue(ManualRolesProperty);set=>SetValue(ManualRolesProperty,value);}
    private string SourceLabel(string label,string role)=>ManualRoles?.Contains(role)==true?label+" *":label;
    private static Brush B(string s)=>new SolidColorBrush((Color)ColorConverter.ConvertFromString(s));
    private static readonly Brush Ink=B("#24343C"),Paper=B("#FBFAF7"),Muted=B("#6A767C"),Line=B("#CBD2D6"),Low=B("#3D6F8A"),High=B("#8F4D3A"),Liquid=B("#8A6A32"),Secondary=B("#3F6F66"),Supply=B("#B4472F"),Return=B("#2F628F"),Band=B("#EAF1F6");
    private static readonly Pen Outline=new(Ink,1.15);
    private readonly Thermo thermo=new();
    private sealed record Box(double W,double H,double InX,double InY,double OutX,double OutY);
    private static readonly Dictionary<string,Box> Boxes=new(){["compressor"]=new(72,72,0,36,72,36),["evaporator"]=new(136,156,68,156,136,78),["condenser"]=new(136,156,0,78,68,156),["expansion_valve"]=new(68,52,0,26,68,26),["solenoid"]=new(64,58,0,40,64,40),["receiver"]=new(52,86,0,43,52,43),["filter_drier"]=new(74,40,0,20,74,20),["suction_filter"]=new(68,36,0,18,68,18)};
    private sealed record Placed(CircuitNode Node,double X,double Y);
    private static Point Polar(double x,double y,double radius,double ratio){var a=(225-270*ratio)*Math.PI/180;return new(x+radius*Math.Cos(a),y-radius*Math.Sin(a));}
    private static string F(double? value,int digits=1)=>value is {} n && double.IsFinite(n)?n.ToString("F"+digits,CultureInfo.GetCultureInfo("fi-FI")):"—";
    private double? V(string key)=>Reading?.payload.GetValueOrDefault(key);
    private static FormattedText Format(string text,double size,Brush brush,bool mono,bool bold)=>new(text,CultureInfo.GetCultureInfo("fi-FI"),FlowDirection.LeftToRight,new Typeface(new FontFamily(mono?"Consolas":"Segoe UI"),FontStyles.Normal,bold?FontWeights.SemiBold:FontWeights.Normal,FontStretches.Normal),size,brush,1);
    private static void Text(DrawingContext dc,string text,double x,double y,double size,Brush brush,bool mono=false,bool bold=false){var f=Format(text,size,brush,mono,bold);dc.DrawText(f,new(x-f.Width/2,y-f.Height/2));}
    /// <summary>Teksti vasemman reunan mukaan.</summary>
    private static void TextLeft(DrawingContext dc,string text,double x,double y,double size,Brush brush,bool mono=false,bool bold=false){var f=Format(text,size,brush,mono,bold);dc.DrawText(f,new(x,y-f.Height/2));}
    private static void Segment(DrawingContext dc,double x,double y,double xx,double yy,Brush brush,double width=1.5)=>dc.DrawLine(new Pen(brush,width),new(x,y),new(xx,yy));
    private static void Shape(DrawingContext dc,string path,Brush? fill=null)=>dc.DrawGeometry(fill,Outline,Geometry.Parse(path));
    private static void Arrow(DrawingContext dc,double x,double y,Brush brush,bool left=false){var g=new StreamGeometry();using(var c=g.Open()){c.BeginFigure(new(x+(left?5:-5),y-3),true,true);c.LineTo(new(x+(left?-5:5),y),true,false);c.LineTo(new(x+(left?5:-5),y+3),true,false);}dc.DrawGeometry(brush,null,g);}
    protected override void OnRender(DrawingContext dc) {
        base.OnRender(dc);var document=Project?.Nodes??CircuitDocument.Defaults();
        var evap=document.First(n=>n.Kind=="evaporator");var comp=document.First(n=>n.Kind=="compressor");var cond=document.First(n=>n.Kind=="condenser");
        var suction=document.Where(n=>n.Leg=="suction"&&n.Kind!="compressor").OrderBy(n=>n.Order).ThenBy(n=>n.Id).ToList();var liquid=document.Where(n=>n.Leg=="liquid").OrderBy(n=>n.Order).ThenBy(n=>n.Id).ToList();
        double Slot(List<CircuitNode> ns)=>64+ns.Sum(n=>Boxes[n.Kind].W+56);
        double evapX=168,pipeY=318,bottomY=494,compX=304+Math.Max(suction.Count>0?250:168,Slot(suction)),condX=compX+72+156;
        var extra=Math.Max(0,Math.Max(300,Slot(liquid)+48)-(condX+68-(evapX+68)));compX+=extra/2;condX+=extra;
        var width=condX+136+168;
        var hydronic=ShowHydronic?Hydronic.Build(Project?.Equipment,Project?.EvapSide,Project?.CondSide,width):new List<HydronicCircuit>();
        var contentHeight=590+hydronic.Count*Hydronic.BlockHeight;
        var scale=Math.Min(ActualWidth/width,ActualHeight/contentHeight);if(!double.IsFinite(scale)||scale<=0)return;
        dc.DrawRectangle(Paper,null,new Rect(0,0,ActualWidth,ActualHeight));dc.PushTransform(new TranslateTransform((ActualWidth-width*scale)/2,(ActualHeight-contentHeight*scale)/2));dc.PushTransform(new ScaleTransform(scale,scale));
        var placed=new List<Placed>{new(evap,evapX,240),new(comp,compX,282),new(cond,condX,240)};
        void Place(List<CircuitNode> ns,double x0,double x1,double y){if(ns.Count==0)return;var step=(x1-x0)/ns.Count;for(var i=0;i<ns.Count;i++){var box=Boxes[ns[i].Kind];placed.Add(new(ns[i],x0+step*(i+.5)-box.W/2,y-box.InY));}}
        Place(suction,320,compX-16,pipeY);Place(liquid.AsEnumerable().Reverse().ToList(),264,condX+40,bottomY);
        Segment(dc,304,pipeY,compX,pipeY,Low,2);Segment(dc,compX+72,pipeY,condX,pipeY,High,2);
        Segment(dc,condX+68,396,condX+68,bottomY,Liquid,2);Segment(dc,condX+68,bottomY,236,bottomY,Liquid,2);Segment(dc,236,bottomY,236,396,Liquid,2);
        Segment(dc,134,292,168,292,Muted);Segment(dc,168,348,134,348,Muted);Segment(dc,condX+170,292,condX+136,292,Muted);Segment(dc,condX+136,348,condX+170,348,Muted);
        Arrow(dc,326,pipeY,Low);Arrow(dc,compX+94,pipeY,High);Arrow(dc,condX+68,bottomY,Liquid,true);
        foreach(var p in placed){dc.PushTransform(new TranslateTransform(p.X,p.Y));Symbol(dc,p.Node);dc.Pop();var caption=p.Node.Kind switch{"compressor"=>"Kompressori","expansion_valve"=>p.Node.Variant=="eev"?"EEV":"TXV","receiver"=>"Nestesäiliö","filter_drier"=>"Kuivain","solenoid"=>"Magneettiventtiili","suction_filter"=>"Imusuodatin",_=>""};if(caption!="")Text(dc,caption,p.X+Boxes[p.Node.Kind].W/2,p.Y+Boxes[p.Node.Kind].H+15,10,Muted);}
        var center=compX+36;Gauge(dc,center-168,112,SourceLabel("IMUPAINE","LowPressure"),V("p_low_barg"),false);Gauge(dc,center+168,112,SourceLabel("KORKEAPAINE","HighPressure"),V("p_high_barg"),true);
        var filter=placed.FirstOrDefault(p=>p.Node.Kind=="suction_filter");var sx=filter==null?(304+compX)/2:Math.Min(compX-46,filter.X+124);
        Probe(dc,sx,pipeY,SourceLabel("IMUKAASU","SuctionTemperature"),V("t_suction_c"),Low,false);Probe(dc,(compX+72+condX)/2,pipeY,SourceLabel("KUUMAKAASU","DischargeTemperature"),V("t_discharge_c"),High,false);
        var valve=placed.First(p=>p.Node.Kind=="expansion_valve");var upstream=placed.Where(p=>liquid.Any(n=>n.Id==p.Node.Id)&&p.X>valve.X).OrderBy(p=>p.X).FirstOrDefault();var lx=upstream==null?valve.X+110:(valve.X+68+upstream.X)/2;
        Probe(dc,lx,bottomY,SourceLabel("NESTELINJA","LiquidTemperature"),V("t_liquid_c"),Liquid,true);
        // Uudet kylmäpiirin pisteet: imuputki ennen kompressoria ja
        // paisuntaventtiilin jälkeen.
        Probe(dc,compX-92,pipeY,SourceLabel("IMUPUTKI","SuctionLineTemperature"),V("t_suction_line_c"),Low,false);
        Probe(dc,valve.X-118,bottomY,SourceLabel("TXV JÄLKEEN","ExpansionOutTemperature"),V("t_expansion_out_c"),Liquid,true);
        Side(dc,80,"Evap",Project?.EvapSide??"air");Side(dc,condX+218,"Cond",Project?.CondSide??"water");Electrical(dc,center);
        // Lämmitystoiminnossa siseyksikkö on lauhdutin ja ulkoyksikkö
        // höyrystin: hyödyllinen lämpöteho mitataan siseyksikön puolelta.
        if(HeatingMode){Text(dc,"LÄMMITYSTOIMINTO",width/2,42,11,High,false,true);Text(dc,"Lämpöteho mitataan lauhduttimen puolelta",width/2,58,9.5,Muted);}
        if(hydronic.Count>0)HydronicBand(dc,hydronic,590);
        var extras=new List<string>();foreach(var pair in new[]{("Humidity","Kosteus","%"),("DewPoint","Kastepiste","°C"),("CoilTemperature","Kenno CH4","°C")})if(Role(pair.Item1) is {} extraValue)extras.Add(pair.Item2+" "+F(extraValue)+" "+pair.Item3);if(extras.Count>0)Text(dc,string.Join("     ·     ",extras),width/2,554,11,Muted);
        // Vihje: kaikki puuttuvat arvot voi täydentää käsin.
        Text(dc,"Puuttuvat arvot (ei mitattu) voi syöttää käsin: MITTAUS → Käsinarvot"+(ManualRoles?.Length>0?"   ·   käsinarvot merkitty *":""),width/2,574,10,Muted);
        Text(dc,Fluid+" · bar(g) / °C"+(ManualRoles?.Length>0?" · * käsinarvo":""),width/2,21,11,Muted,false,true);dc.Pop();dc.Pop();
    }
    private static void Symbol(DrawingContext dc,CircuitNode n) {
        switch(n.Kind) {
            case "compressor":dc.DrawEllipse(Paper,Outline,new(36,36),26,26);Shape(dc,"M 24 22 L 52 36 L 24 50 Z");break;
            case "evaporator":case "condenser":dc.DrawRectangle(Paper,Outline,new(1,1,134,154));Shape(dc,"M 18 36 H 118 V 52 H 18 V 68 H 118 V 84 H 18 V 100 H 118");Text(dc,n.Kind=="evaporator"?"Höyrystin":"Lauhdutin",68,23,11,Muted);break;
            case "expansion_valve":Shape(dc,"M 8 16 L 34 26 L 8 36 Z M 60 16 L 34 26 L 60 36 Z",Paper);if(n.Variant=="eev"){Shape(dc,"M 34 16 V 8");dc.DrawRectangle(Paper,Outline,new(22,0,24,8));Shape(dc,"M 26 4 H 30 M 36 2.5 Q 39 4 36 5.5 Q 33 7 36 8");}else{Shape(dc,"M 34 36 V 46");dc.DrawEllipse(Paper,Outline,new(34,49),3.2,3.2);}break;
            case "solenoid":Shape(dc,"M 6 30 L 32 40 L 6 50 Z M 58 30 L 32 40 L 58 50 Z",Paper);Shape(dc,"M 32 30 V 16");dc.DrawRectangle(Paper,Outline,new(18,2,28,14));Shape(dc,"M 23 9 H 29 M 35 5.5 V 12.5 M 39 5.5 V 12.5 M 35 9 H 39");break;
            case "receiver":dc.DrawRoundedRectangle(Paper,Outline,new(10,6,32,74),16,16);Shape(dc,"M 12 48 H 40 M 0 43 H 10 M 42 43 H 52");break;
            case "filter_drier":dc.DrawRectangle(Paper,Outline,new(4,6,66,28));Shape(dc,"M 22 6 L 34 34 M 30 6 L 42 34 M 38 6 L 50 34");dc.DrawEllipse(null,Outline,new(56,20),4,4);break;
            case "suction_filter":dc.DrawRectangle(Paper,Outline,new(4,6,60,24));Shape(dc,"M 16 6 L 28 30 M 26 6 L 38 30 M 36 6 L 48 30");break;
        }
    }
    private void Side(DrawingContext dc,double x,string prefix,string side) {
        var air=EquipmentSides.IsAir(side);var medium=air?"ILMA":side=="brine"?"KERUULIUOS":side=="glycol"?"GLYKOLI":"VESI";Text(dc,medium,x,243,10,Muted,false,true);
        foreach(var port in new[]{("In",292d,"SISÄÄN"),("Out",348d,"ULOS")}) {
            var temperature=Role(prefix+(air?"Air":"")+port.Item1+"Temperature");var humidity=Role(prefix+"Air"+port.Item1+"Humidity");var dew=Role(prefix+"Air"+port.Item1+"DewPoint");var top=port.Item2-20;
            dc.DrawRectangle(Paper,new Pen(Line,.8),new(x-63,top,126,air?53:35));Text(dc,SourceLabel(port.Item3,prefix+(air?"Air":"")+port.Item1+"Temperature"),x,top+8,10,Muted);Text(dc,temperature==null?"ei mitattu":F(temperature)+" °C",x,top+22,temperature==null?12:15,temperature==null?Muted:Ink,true);
            if(air){Text(dc,"RH "+(humidity==null?"ei mitattu":F(humidity)+" %"),x,top+36,10,Muted);Text(dc,"Kaste "+(dew==null?"ei mitattu":F(dew)+" °C"),x,top+47,10,Muted);}
        }
        var coil=Role(prefix+"CoilTemperature");Text(dc,SourceLabel("KENNON LÄMPÖTILA",prefix+"CoilTemperature"),x,414,10,Muted);Text(dc,coil==null?"ei mitattu":F(coil)+" °C",x,430,coil==null?12:15,coil==null?Muted:Ink,true);
        var velocity=Role(prefix=="Evap"?"AirVelocity":"CondAirVelocity");var flow=air?V(prefix=="Evap"?"evap_airflow_m3h":"cond_airflow_m3h"):Role(prefix=="Evap"?"WaterFlow":"CondWaterFlow");
        if(air)Text(dc,"v  "+(velocity==null?"ei mitattu":F(velocity,2)+" m/s"),x,463,12,velocity==null?Muted:Ink,true);
        Text(dc,"qv  "+(flow==null?"ei mitattu":F(flow)+" m³/h"),x,air?482:463,12,flow==null?Muted:Ink,true);
    }
    /// <summary>
    /// Lämmitys- ja lähtevän piirin kaavio kylmäainepiirin alalaidalla.
    /// </summary>
    private void HydronicBand(DrawingContext dc,List<HydronicCircuit> circuits,double baseY) {
        foreach(var circuit in circuits) {
            dc.DrawRoundedRectangle(Band,null,new(0,baseY+circuit.BandTop,circuit.Width,circuit.BandHeight),10,10);
            // Otsikko keskitetään niin, että se ei katkea vasemman reunan
            // yli (sama sijainti kuin mobilisovelluksessa).
            Text(dc,circuit.Title,circuit.TitleX+circuit.Title.Length*3.2,baseY+circuit.Top,10,Ink,false,true);
            TextLeft(dc,circuit.Medium,circuit.TitleX+circuit.Title.Length*6.4+10,baseY+circuit.Top,9,Muted);
            var supply=circuit.Symbols.Where(s=>s.Line=="supply").ToList();
            var returned=circuit.Symbols.Where(s=>s.Line=="return").ToList();
            var endX=circuit.SupplyEndX;
            var cornerX=Math.Max(endX-14,circuit.SupplyStartX+60);
            // Lämmin lähtöputki: katkeaa osien kohdalla, jotta osat näkyvät.
            foreach(var segment in Hydronic.PipeSegments(circuit.SupplyStartX,cornerX,supply))
                Segment(dc,segment.X1,baseY+circuit.SupplyY,segment.X2,baseY+circuit.SupplyY,Supply,1.6);
            Corner(dc,cornerX,baseY+circuit.SupplyY,endX,baseY+circuit.ReturnY,14,Supply);
            // Viileä paluuputki.
            foreach(var segment in Hydronic.PipeSegments(circuit.ReturnStartX,cornerX,returned))
                Segment(dc,segment.X1,baseY+circuit.ReturnY,segment.X2,baseY+circuit.ReturnY,Return,1.6);
            Arrow(dc,cornerX-8,baseY+circuit.SupplyY,Supply);
            Arrow(dc,circuit.ReturnStartX+8,baseY+circuit.ReturnY,Return,true);
            TextLeft(dc,circuit.SupplyLabel,circuit.SupplyStartX,baseY+circuit.SupplyY-12,8,Muted);
            TextLeft(dc,circuit.ReturnLabel,circuit.ReturnStartX,baseY+circuit.ReturnY-12,8,Muted);
            TextLeft(dc,circuit.EndLabel,circuit.EndLabelX,baseY+circuit.SupplyY+3,9,Ink);
            foreach(var symbol in circuit.Symbols) {
                dc.PushTransform(new TranslateTransform(symbol.X,baseY+symbol.Y));
                HydronicSymbol(dc,symbol.Kind);
                dc.Pop();
                Text(dc,symbol.Label,symbol.X+symbol.W/2,baseY+symbol.Y+(symbol.LabelAbove?-6:symbol.H+12),8,Muted);
            }
        }
    }
    /// <summary>Putken kaarre: vaakasuora osuus muuttuu pystyksi ja takaisin.</summary>
    private static void Corner(DrawingContext dc,double x1,double y1,double x2,double y2,double r,Brush brush,double width=1.6) {
        var g=new StreamGeometry();
        using(var c=g.Open()) {
            c.BeginFigure(new(x1,y1),false,false);
            c.QuadraticBezierTo(new(x2,y1),new(x2,y1+r),true,false);
            c.LineTo(new(x2,y2-r),true,false);
            c.QuadraticBezierTo(new(x2,y2),new(x1,y2),true,false);
        }
        dc.DrawGeometry(null,new Pen(brush,width),g);
    }
    /// <summary>Piirin osan symboli omassa koordinaatistossa.</summary>
    private static void HydronicSymbol(DrawingContext dc,string kind) {
        switch(kind) {
            case "circulation_pump":
                dc.DrawEllipse(Band,Outline,new(19,19),16,16);
                Shape(dc,"M 12 11 L 27 19 L 12 27 Z");
                break;
            case "three_way_valve":
                Shape(dc,"M 4 7 L 24 15 L 4 23 Z M 44 7 L 24 15 L 44 23 Z",Band);
                Segment(dc,24,15,24,2,Ink,1.15);
                Segment(dc,20,6,24,2,Ink,1.15);
                Segment(dc,28,6,24,2,Ink,1.15);
                break;
            case "flow_resistance":
                Shape(dc,"M 4 7 L 24 15 L 4 23 Z M 44 7 L 24 15 L 44 23 Z",Band);
                Segment(dc,8,24,40,6,Ink,.9);
                Segment(dc,40,6,33,8,Ink,.9);
                Segment(dc,40,6,38,12,Ink,.9);
                break;
            default:
                dc.DrawRoundedRectangle(Band,Outline,new(4,4,46,72),23,23);
                if(kind=="dhw_tank") {
                    // Käyttöveden varaajassa on lämpöristukia.
                    Segment(dc,6,34,48,34,Ink,.9);
                    Segment(dc,6,46,48,46,Ink,.9);
                } else {
                    // Paisuntunesäiliössä on ilmakolmio.
                    Segment(dc,6,26,48,26,Ink,.9);
                }
                break;
        }
    }
    private void Electrical(DrawingContext dc,double cx) {
        var current=V("electrical_current_a");
        var estimate=V("_status_electrical_phase_estimate")!=null;
        var hasPhases=Power!=null;
        var threePhase=SupplyPhase==3;
        // Kolme vaihetta tarvitsee kolme riviä, joten laatikko on korkeampi.
        var height=(estimate||current!=null||(hasPhases&&threePhase))?92.0:76.0;
        dc.DrawRectangle(Paper,new Pen(Line,.8),new(cx-126,378,252,height));
        Text(dc,"SÄHKÖ",cx,387,11,Muted,false,true);
        var kw=Power==null?V("electrical_power_w")/1000:SupplyPhase==null?null:Power.EffectiveKw(threePhase);
        var energy=Power?.Values.GetValueOrDefault("e")/1000;
        Text(dc,(kw==null?"ei mitattu":F(kw,2)+" kW")+"   ·   "+(energy==null?"ei mitattu":F(energy,2)+" kWh"),cx,402,13,kw==null?Muted:Ink,true);
        var y=416.0;
        if(current!=null){Text(dc,"I "+F(current,1)+" A",cx,y,12,Ink,true);y+=13;}
        if(hasPhases)for(var i=1;i<=(threePhase?3:1);i++){var voltage=Power?.Values.GetValueOrDefault("u"+i);var amps=Power?.Values.GetValueOrDefault("i"+i);var pf=Power?.Values.GetValueOrDefault("pf"+i);var line=voltage==null&&amps==null&&pf==null?"ei mitattu":F(voltage)+" V   "+F(amps,2)+" A   PF "+F(pf,2);Text(dc,"L"+i+"   "+line,cx,y,11,voltage==null&&amps==null?Muted:Ink,true);y+=13;}
        if(estimate)Text(dc,"arvio: 3 × vaiheen teho (vaiheet oletettu tasapainossa, ±5 %)",cx,y,10,Muted);
        // Sähkömittari näytetään aina: jos mittaria ei ole, arvon voi syöttää
        // käsin (MITTAUS → Käsinarvot). Ilman sähkötehoa COP:ia ei lasketa.
        var note=Project?.ElectricalEnabled==false?"ei kuulu kokoonpanoon · syötä käsin":kw==null?"ei mitattu · syötä käsin":"";
        if(note!="")Text(dc,note,cx,378+height-8,9.5,Muted);
    }    private void Gauge(DrawingContext dc,double cx,double cy,string caption,double? value,bool high) {
        var accent=high?High:Low;var (min,max,step)=thermo.PressureScale(Fluid,high,value);
        const double r=68;Text(dc,caption,cx,cy-r-24,11,Muted,false,true);
        void Arc(double radius,Brush b){var g=new StreamGeometry();using(var c=g.Open()){c.BeginFigure(Polar(cx,cy,radius,0),false,false);c.ArcTo(Polar(cx,cy,radius,1),new(radius,radius),0,true,SweepDirection.Clockwise,true,false);}dc.DrawGeometry(null,new Pen(b,1),g);}
        Arc(r,Line);Arc(r-10,accent);
        for(double mark=Math.Ceiling(min/step)*step;mark<=max;mark+=step){var ratio=(mark-min)/(max-min);dc.DrawLine(new Pen(Ink,1),Polar(cx,cy,r-7,ratio),Polar(cx,cy,r+1,ratio));var p=Polar(cx,cy,r+13,ratio);Text(dc,F(mark,0),p.X,p.Y,11,Ink);var temp=thermo.SaturationAtGauge(Fluid,mark,high);if(temp!=null&&ratio>.08&&ratio<.92){var t=Polar(cx,cy,r-20,ratio);Text(dc,F(temp,0)+"°",t.X,t.Y,9,Muted);}}
        if(value!=null)dc.DrawLine(new Pen(Ink,1.5),new(cx,cy),Polar(cx,cy,r-16,Math.Clamp((value.Value-min)/(max-min),0,1)));dc.DrawEllipse(Ink,null,new(cx,cy),3.2,3.2);dc.DrawEllipse(null,new Pen(Ink,.8),new(cx,cy),6.2,6.2);
        dc.DrawRectangle(Paper,new Pen(Line,.8),new(cx-42,cy+12,84,23));Text(dc,F(value,2)+" bar",cx,cy+24,15,Ink,true,true);var saturation=value is {} v?thermo.SaturationAtGauge(Fluid,v,high):null;Text(dc,(high?"Kupla ":"Kaste ")+F(saturation)+" °C",cx,cy+r+22,10,Muted);
    }
    private static void Probe(DrawingContext dc,double x,double y,string label,double? value,Brush tone,bool below){var tagY=below?y+22:y-62;Segment(dc,x,y,x,below?tagY:tagY+28,tone,1);dc.DrawEllipse(Paper,Outline,new(x,below?y+8:y-8),3.4,3.4);dc.DrawRectangle(Paper,new Pen(Line,.8),new(x-43,tagY,86,30));Text(dc,label,x,tagY+9,10,Muted);Text(dc,value==null?"ei mitattu":F(value)+" °C",x,tagY+23,value==null?12:15,value==null?Muted:Ink,true);}
}
