using System.Globalization;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using R1.Core;
namespace R1.PC;
// Native vector port of bc-smartapp src/components/r1Schematic and r1Circuit.
// Values are the same role-keyed, freshness-filtered reading used for upload.
public sealed class CircuitView : FrameworkElement {
    public CircuitView(){
        SizeChanged+=(_,_)=>UpdateContentHeight();
        MouseWheel+=(_,e)=>{if((Keyboard.Modifiers&ModifierKeys.Control)==0)return;ZoomFactor=Math.Clamp(ZoomFactor+(e.Delta>0?.1:-.1),.7,2.4);e.Handled=true;};
        // Sähkön arvot avautuvat kaavion päälle omana ikkunanaan. Näin arvot
        // ovat yhdessä paikassa eivätkä kaavion alla, joten kaavio ei kasva
        // eikä sitä tarvitse vierittää.
        electricalPopupContent=new StackPanel{Margin=new Thickness(4,2,4,2)};
        electricalPopup=new Popup{
            Child=new Border{Background=B("#1C212B"),BorderBrush=B("#475569"),BorderThickness=new Thickness(1),Padding=new Thickness(12,8,12,10),Child=electricalPopupContent},
            AllowsTransparency=true,
            StaysOpen=false,
        };
        electricalPopup.Closed+=(_,_)=>{electricalExpanded=false;};
    }
    public static readonly DependencyProperty ReadingProperty=DependencyProperty.Register(nameof(Reading),typeof(Reading),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public static readonly DependencyProperty ProjectProperty=DependencyProperty.Register(nameof(Project),typeof(ProjectConfiguration),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender,OnProjectChanged));
    /// <summary>Näytetäänkö lämmitys- ja lähtevä piiri kaavion alalaidassa.</summary>
    public static readonly DependencyProperty ShowHydronicProperty=DependencyProperty.Register(nameof(ShowHydronic),typeof(bool),typeof(CircuitView),new FrameworkPropertyMetadata(false,FrameworkPropertyMetadataOptions.AffectsRender,OnShowHydronicChanged));
    public bool ShowHydronic {get=>(bool)GetValue(ShowHydronicProperty);set=>SetValue(ShowHydronicProperty,value);}
    /// <summary>Piirikaavio täyttää ikkunan (kokonäyttönäkymä).</summary>
    public static readonly DependencyProperty FillViewProperty=DependencyProperty.Register(nameof(FillView),typeof(bool),typeof(CircuitView),new FrameworkPropertyMetadata(false,FrameworkPropertyMetadataOptions.AffectsRender,OnShowHydronicChanged));
    public bool FillView {get=>(bool)GetValue(FillViewProperty);set=>SetValue(FillViewProperty,value);}
    public static readonly DependencyProperty ZoomFactorProperty=DependencyProperty.Register(nameof(ZoomFactor),typeof(double),typeof(CircuitView),new FrameworkPropertyMetadata(1.0,FrameworkPropertyMetadataOptions.AffectsRender));
    public double ZoomFactor {get=>(double)GetValue(ZoomFactorProperty);set=>SetValue(ZoomFactorProperty,Math.Clamp(value,.7,2.4));}
    /// <summary>Projektin vaihtuessa piirikaavon korkeus kasvaa lämmityspiirin vuoksi.</summary>
    private static void OnProjectChanged(DependencyObject d,DependencyPropertyChangedEventArgs e){if(d is CircuitView view)view.UpdateContentHeight();}
    private static void OnShowHydronicChanged(DependencyObject d,DependencyPropertyChangedEventArgs e){if(d is CircuitView view)view.UpdateContentHeight();}
    private void UpdateContentHeight(){
        // Kaavio sovitetaan näkymään: korkeus tulee ikkunasta ja mittakaava
        // lasketaan piirroksen yhteydessä, joten kaaviossa ei ole vieritettävää
        // aluetta eikä sitä venytetä leveydelle.
        InvalidateVisual();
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
    public static readonly DependencyProperty OperatingStateProperty=DependencyProperty.Register(nameof(OperatingState),typeof(string),typeof(CircuitView),new FrameworkPropertyMetadata("",FrameworkPropertyMetadataOptions.AffectsRender));
    public string OperatingState {get=>(string)GetValue(OperatingStateProperty);set=>SetValue(OperatingStateProperty,value);}
    public Dictionary<string,double?>? LiveRoles {get=>(Dictionary<string,double?>?)GetValue(LiveRolesProperty);set=>SetValue(LiveRolesProperty,value);}
    public PowerData? Power {get=>(PowerData?)GetValue(PowerProperty);set=>SetValue(PowerProperty,value);}
    public int? SupplyPhase {get=>(int?)GetValue(SupplyPhaseProperty);set=>SetValue(SupplyPhaseProperty,value);}
    /// <summary>Onko tallennusjakso käynnissä: lukemat tallentuvat pilveen.</summary>
    public static readonly DependencyProperty RecordingActiveProperty=DependencyProperty.Register(nameof(RecordingActive),typeof(bool),typeof(CircuitView),new FrameworkPropertyMetadata(false,FrameworkPropertyMetadataOptions.AffectsRender));
    public bool RecordingActive {get=>(bool)GetValue(RecordingActiveProperty);set=>SetValue(RecordingActiveProperty,value);}
    private double? Role(string role)=>LiveRoles?.GetValueOrDefault(role);
    public static readonly DependencyProperty ManualRolesProperty=DependencyProperty.Register(nameof(ManualRoles),typeof(string[]),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public string[]? ManualRoles {get=>(string[]?)GetValue(ManualRolesProperty);set=>SetValue(ManualRolesProperty,value);}
    private bool IsManualRole(string role)=>ManualRoles?.Contains(role)==true;
    public static readonly DependencyProperty EstimatedRolesProperty=DependencyProperty.Register(nameof(EstimatedRoles),typeof(string[]),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public string[]? EstimatedRoles {get=>(string[]?)GetValue(EstimatedRolesProperty);set=>SetValue(EstimatedRolesProperty,value);}
    private bool IsEstimatedRole(string role)=>EstimatedRoles?.Contains(role)==true;
    /// <summary>ILP:n ilmamäärän ARVIO (kylmäainepuolelta laskettu), kun ilmamäärää ei ole mitattu eikä syötetty.</summary>
    public static readonly DependencyProperty AirflowEstimateProperty=DependencyProperty.Register(nameof(AirflowEstimate),typeof(IlpAirflowEstimate.Result),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public IlpAirflowEstimate.Result? AirflowEstimate {get=>(IlpAirflowEstimate.Result?)GetValue(AirflowEstimateProperty);set=>SetValue(AirflowEstimateProperty,value);}
    /// <summary>Syy, miksi ilmamäärän arviota ei saatu.</summary>
    public static readonly DependencyProperty AirflowNoteProperty=DependencyProperty.Register(nameof(AirflowNote),typeof(string),typeof(CircuitView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public string? AirflowNote {get=>(string?)GetValue(AirflowNoteProperty);set=>SetValue(AirflowNoteProperty,value);}
    private string SourceLabel(string label,string role)=>label;
    /// <summary>
    /// ILP:n toimintatila: jäähdytys, lämmitys tai null.
    ///
    /// Sulatus lasketaan lämmitykseksi, koska kylmäainekierto on silloin
    /// lämmityksen kiertoa. Tilaa ei ole vielä tunnistettu, kun arvo on null,
    /// joten johdettua arvoa ei näytetä.
    /// </summary>
    private string? IlpMode=>OperatingState switch {
        "JÄÄHDYTYS"=>IlpOperatingMode.Cooling,
        "LÄMMITYS"=>IlpOperatingMode.Heating,
        "SULATUS"=>IlpOperatingMode.Heating,
        _=>null
    };
    /// <summary>Kaavion arvoruudun käsinarvon muokkauspyyntö (rooli, otsikko, yksikkö).</summary>
    public event Action<string,string,string,string?>? ManualPointEdit;
    /// <summary>ILP:n toimintatilan käsinvalinta kaavion tilatekstistä.</summary>
    public event Action? OperatingModeEdit;
    private readonly List<(Rect Box,string Role,string Caption,string Unit,string? Note)> manualHits=new();
    private void Hit(Rect box,string role,string caption,string? unit=null,string? note=null) {
        if(string.IsNullOrEmpty(role))return;
        manualHits.Add((box,role,caption,unit??Measurement.FieldUnit(role),note));
    }
    private (Rect Box,string Role,string Caption,string Unit,string? Note)? HitAt(double sx,double sy) {
        for(var i=manualHits.Count-1;i>=0;i--)if(manualHits[i].Box.Contains(sx,sy))return manualHits[i];
        return null;
    }
    private static readonly Brush MeasuredMark=B("#22C55E"),ManualMark=B("#F59E0B"),EstimatedMark=B("#FBBF24");
    private enum SourceKind { Measured, Manual, Estimated }
    /// <summary>Virtaamalla ei ole mittaria: vain KÄSIN tai ARVIO.</summary>
    private static SourceKind? SourceKindFor(bool hasValue,bool manual,bool estimated=false,bool flow=false) {
        if(!hasValue) return null;
        if(flow) return manual?SourceKind.Manual:SourceKind.Estimated;
        if(estimated) return SourceKind.Estimated;
        return manual?SourceKind.Manual:SourceKind.Measured;
    }
    /// <summary>Arvon lähde otsikon rivillä: MITATTU vihreä, KÄSIN oranssi, ARVIO keltainen.</summary>
    private void SourceTag(DrawingContext dc,SourceKind? kind,double x,double y,string anchor="end") {
        if(kind==null) return;
        var label=kind==SourceKind.Manual?"KÄSIN":kind==SourceKind.Estimated?"ARVIO":"MITATTU";
        var brush=kind==SourceKind.Manual?ManualMark:kind==SourceKind.Estimated?EstimatedMark:MeasuredMark;
        TextAt(dc,label,x,y,6.8,brush,anchor,true);
    }
    private static Brush B(string s)=>new SolidColorBrush((Color)ColorConverter.ConvertFromString(s));
    /// <summary>
    /// Kaavion tumma teema (SCADA-tyylinen).
    ///
    /// Tausta #12151C, komponenttilaatikot #1C212B, pääteksti valkoinen ja
    /// matalapaine sininen / korkeapaine oranssi. Nestelinja on keltainen, jotta
    /// se erottuu selvästi kuumakaasun oranssista ja imuputken sinisestä.
    /// Lämmityspiirin menevä putki on punainen ja palaava sininen.
    /// </summary>
    private static readonly Brush Ink=B("#FFFFFF"),Background=B("#12151C"),Surface=B("#1C212B"),Readout=B("#0F172A"),Muted=B("#A0AAB8"),Line=B("#475569"),LineSoft=B("#334155"),Low=B("#38BDF8"),High=B("#F97316"),Liquid=B("#F3D13C"),Secondary=B("#2DD4BF"),Supply=B("#EF4444"),Return=B("#3B82F6"),Faint=B("#64748B"),Recording=B("#34D399");
    private static readonly Pen Outline=new(B("#64748B"),1.15);
    private readonly Thermo thermo=new();
    /// <summary>Onko sähkön vaihetiedot avattu.</summary>
    private bool electricalExpanded;
    /// <summary>Sähkön arvot avautuvat tähän ikkunaan kaavion päälle.</summary>
    private readonly Popup electricalPopup;
    /// <summary>Sähköikkunan sisältö.</summary>
    private readonly StackPanel electricalPopupContent;
    /// <summary>Yhteenveton ja avatun laatikon paikka kaavion koordinaateissa (napsautus).</summary>
    private Rect stripRect;
    /// <summary>Viimeisimmän piirroksen muunnokset, joilla napsautus muunnetaan kaavion koordinaateiksi.</summary>
    private double renderScale,renderTx,renderTy;
    /// <summary>
    /// Onko sähkön vaihetiedot avattu. Käytetään myös automaattisessa kuvatestissä.
    /// </summary>
    public bool ElectricalExpanded {
        get=>electricalExpanded;
        set{
            SetElectricalExpanded(value);
            if(value)ShowElectricalPopup(ActualWidth/2,ActualHeight/2);
        }
    }
    /// <summary>Sähköikkunan sisältö kuvatestiä varten.</summary>
    public FrameworkElement? ElectricalPopupContent=>electricalPopupContent;
    /// <summary>Kaavion layout, lämmityspiiri ja mitat yhdessä paikassa.</summary>
    private sealed record Scene(SchematicLayout Layout,HydronicDrawing? Hydronic,double ContentHeight,double MinX,double MaxX,double BaseHeight);
    /// <summary>Sähkömittauksen sisältö: kokonaisteho ja vaihekohtaiset tiedot.</summary>
    private sealed record ElectricalContent(double? Kw,double? CurrentA,string Source,List<(string Text,double Size,Brush Brush,bool Mono,bool Bold)> Lines,double Height);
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
    /// <summary>
    /// Putki yhtenä viivana piirrettynä.
    ///
    /// Kulmat pyöristetään kuten webissä, joten putken osat liittyvät toisiinsa
    /// eikä kulmissa ole aukkoa.
    /// </summary>
    private static void Pipe(DrawingContext dc,IReadOnlyList<SchematicPoint> points,Brush brush,double width) {
        if(points.Count<2)return;
        var geometry=new StreamGeometry();
        using(var c=geometry.Open()) {
            c.BeginFigure(new(points[0].X,points[0].Y),false,false);
            for(var i=1;i<points.Count;i++)c.LineTo(new(points[i].X,points[i].Y),true,false);
        }
        geometry.Freeze();
        var pen=new Pen(brush,width){LineJoin=PenLineJoin.Round,StartLineCap=PenLineCap.Round,EndLineCap=PenLineCap.Round};
        dc.DrawGeometry(null,pen,geometry);
    }
    private static void Shape(DrawingContext dc,string path,Brush? fill=null)=>dc.DrawGeometry(fill,Outline,Geometry.Parse(path));
    private static void Shape(DrawingContext dc,string path,Brush? fill,Pen? pen)=>dc.DrawGeometry(fill,pen,Geometry.Parse(path));
    /// <summary>Pathin luku aina pisteellä: WPF:n geometri-parseri odottaa pistemerkiä.</summary>
    private static string Num(double value)=>value.ToString("0.###",CultureInfo.InvariantCulture);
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
    /// Kaavion layout ja lämmitys- ja kerupiiri.
    ///
    /// Layout lasketaan aina projektin piirin solmuista, joten kaavio on
    /// sama kuin webissä myös vanhoissa projekteissa, joissa tallennettua
    /// sijoittelua ei ole.
    /// </summary>
    private Scene BuildScene(){
        var layout=SchematicLayoutEngine.Layout(Project?.Nodes??CircuitDocument.Defaults());
        HydronicDrawing? hydronic=null;
        if(ShowHydronic&&layout.Hydronic is {} anchors){
            // Sama politiikka kuin verkkokäyttöliittymässä: lämmityspiiri
            // MLP:llä, ILP:llä ja PILP:llä, keruupiiri vain MLP:llä.
            var policy=HydronicAnchored.Policy(Project?.Equipment);
            if(policy.Heating||policy.Collection)hydronic=HydronicAnchored.Layout(new HydronicLayoutInput(
                policy.Heating,policy.Collection,Project?.Hydronic??HydronicOptions.Default,
                new HydronicPoint(anchors.EvapOutX,anchors.EvapOutY),new HydronicPoint(anchors.EvapInX,anchors.EvapInY),anchors.EvapFaceX,
                new HydronicPoint(anchors.CondOutX,anchors.CondOutY),new HydronicPoint(anchors.CondInX,anchors.CondInY),anchors.CondFaceX,
                "VESI",Project?.EvapSide=="brine"?"KERUULIUOS":"VESI",anchors.SupplyY,anchors.ReturnY));
        }
        var minX=Math.Min(0,hydronic?.MinX??0);var maxX=Math.Max(layout.Width,hydronic?.MaxX??0);
        // Alatunniste istuu piirin alle, joten se ei peitä mitään.
        var footerTop=Math.Max(layout.Height-70,(hydronic?.MaxY??0)+36);
        // Selitteen toinen rivi tarvitsee lisää korkeutta.
        var baseHeight=footerTop+(LegendRows(hydronic).Count>1?96:78);
        var contentHeight=baseHeight;
        return new Scene(layout,hydronic,contentHeight,minX,maxX,baseHeight);
    }
    /// <summary>
    /// Värisellitteen rivit: kylmäaineen putket ylhäällä ja vesipuolen putket
    /// alhaalla. Sama jako kuin webissä.
    /// </summary>
    private static List<List<(string Text,Brush Brush)>> LegendRows(HydronicDrawing? hydronic){
        var rows=new List<List<(string Text,Brush Brush)>>{new(){("Imu",Low),("Kuumakaasu",High),("Neste",Liquid)}};
        var water=new List<(string Text,Brush Brush)>();
        if(hydronic!=null){
            if(hydronic.Heating){water.Add(("Lämmitys lähtö",Supply));water.Add(("Lämmitys paluu",Return));}
            if(hydronic.Collection){water.Add(("Keruu lähtö",Return));water.Add(("Keruu paluu",Supply));}
            if(hydronic.Symbols.Any(s=>s.Kind=="dhw_tank")){water.Add(("Kuuma käyttövesi",Supply));water.Add(("Kylmä käyttövesi",Return));}
        }
        if(water.Count>0)rows.Add(water);
        return rows;
    }
    /// <summary>
    /// Kaavion tekstien sijaintisuunnitelma.
    ///
    /// Suunnitelma kertoo, mihin kohtiin kukin nimi piirtyy. Sen laskenta on
    /// sama kuin päällekkäisyyden tarkistuksessa, joten kaavion teksti ei
    /// koskaan peitä toista tekstiä.
    /// </summary>
    private SchematicTexts.TextPlan TextPlan(Scene scene)=>SchematicTexts.Plan(scene.Layout,scene.Hydronic,UserLabels(),ManualKeys());
    /// <summary>Käyttäjän antamat paikannimet mittausavainten mukaan.</summary>
    private Dictionary<string,string> UserLabels(){
        var labels=new Dictionary<string,string>();
        foreach(var slot in Project?.Setup.Slots??new List<SetupSlot>())if(!string.IsNullOrWhiteSpace(slot.Key)&&!string.IsNullOrWhiteSpace(slot.Label))labels[slot.Key]=slot.Label;
        return labels;
    }
    /// <summary>Mittausavaimet, joiden arvo on syötetty käsin.</summary>
    private HashSet<string> ManualKeys(){
        var keys=new HashSet<string>();
        foreach(var role in ManualRoles??Array.Empty<string>()){var key=Measurement.RolePayloadKey(role);if(key!=null)keys.Add(key);}
        return keys;
    }
    protected override void OnRender(DrawingContext dc) {
        base.OnRender(dc);
        manualHits.Clear();
        // Kaavio piirtyy aina lasketusta layoutista, joten kuva on sama kuin
        // webissä myös vanhoissa projekteissa.
        var scene=BuildScene();var layout=scene.Layout;
        var totalWidth=scene.MaxX-scene.MinX;
        // Kaavio sovitetaan näkymään molemmissa suunnissa, joten koko piiri on
        // näkyvissä ilman vieritystä.
        var scaleByWidth=ActualWidth/totalWidth;
        var scaleByHeight=ActualHeight>0?ActualHeight/scene.ContentHeight:scaleByWidth;
        var scale=Math.Min(scaleByWidth,scaleByHeight)*ZoomFactor;
        if(!double.IsFinite(scale)||scale<=0)return;
        // Muunnosta säilytetään, jotta napsautus osuu oikeaan kohtaan.
        var tx=(ActualWidth-totalWidth*scale)/2-scene.MinX*scale;var ty=(ActualHeight-scene.ContentHeight*scale)/2;
        renderScale=scale;renderTx=tx;renderTy=ty;
        dc.DrawRectangle(Background,null,new Rect(0,0,ActualWidth,ActualHeight));dc.PushTransform(new TranslateTransform(tx,ty));dc.PushTransform(new ScaleTransform(scale,scale));
        // Putket ja virtaussuunnat. Nuoli näyttää kylmäaineen kulkusuunnan.
        foreach(var path in layout.Paths) {
            var tone=Tone(path.Tone);
            var points=path.Points;
            Pipe(dc,points,tone,path.Tone=="secondary"?1.1:1.6);
            if(points.Count<2)continue;
            // Nuolen suunta otetaan putken ensimmäisestä ("start") tai
            // viimeisestä ("end") osasta, kuten webissä.
            if(path.Flow=="end") {
                var last=points[^1];var before=points[^2];
                FlowArrow(dc,last.X,last.Y,last.X-before.X,last.Y-before.Y,tone);
            }else if(path.Flow=="start") {
                var first=points[0];var next=points[1];
                FlowArrow(dc,first.X,first.Y,next.X-first.X,next.Y-first.Y,tone);
            }
        }
        // Symbolit ja niiden nimet.
        var plan=TextPlan(scene);
        foreach(var symbol in layout.Symbols) {
            dc.PushTransform(new TranslateTransform(symbol.X,symbol.Y));
            // Pystysuunnassa oleva venttiili on käännetty: sama käännös kuin
            // webissä (translate(0 h) rotate(-90)), jolloin piste (x, y) ->
            // (y, h - x). Paisuntaventtiilin laatikko on 52 x 68 ja
            // magneettiventtiilin 58 x 64.
            var vertical=symbol.Orientation=="vertical"&&(symbol.Kind=="expansion_valve"||symbol.Kind=="solenoid");
            if(vertical)dc.PushTransform(new MatrixTransform(new Matrix(0,-1,1,0,0,symbol.Kind=="solenoid"?64:68)));
            Symbol(dc,new CircuitNode(symbol.Id,symbol.Kind,"suction",0,symbol.Variant));
            if(vertical)dc.Pop();
            dc.Pop();
            var title=SchematicTexts.SymbolTitle(symbol);
            if(title!="") {
                var (w,h)=SchematicLayoutEngine.SymbolSize(symbol.Kind,symbol.Orientation);
                // Pystysuuntainen venttiilin nimi piirtyy symbolin oikealle
                // puolelle, joten se on vasemman reunan mukaan. Muissa
                // symboleissa nimi on keskitetty. Jos nimellä on paikka toisen
                // tekstin päällä, se siirretään omaan riviinsä.
                var x=plan.SymbolCaptionX.TryGetValue(symbol.Id,out var placedX)?placedX:symbol.X+w/2;
                var y=plan.SymbolCaptionY.TryGetValue(symbol.Id,out var placed)?placed:symbol.Y+(symbol.Kind=="compressor"?h+12:-10);
                var anchor=plan.SymbolCaptionAnchor.TryGetValue(symbol.Id,out var placedAnchor)?placedAnchor:"middle";
                if(anchor=="start")TextLeft(dc,title,x,y,SchematicTexts.CaptionSize,Muted);
                else Text(dc,title,x,y,SchematicTexts.CaptionSize,Muted);
            }
        }
        // Mittarit: painemittarit ja lämpötila-anturit.
        foreach(var instrument in layout.Instruments) {
            // T1–T4 stay visible at their fixed physical measurement points in both modes.
            // Painemittarit pysyvät paikoillaan myös ilman lukemaa: puuttuva
            // arvo näkyy vakaasti "—", eikä mittari vaihda paikkaa.
            if(Project?.IsAirHeatPump==true&&instrument.Kind=="pressure"&&!IlpOperatingMode.ShowPressureGauge(instrument.MetricKey))continue;
            Instrument(dc,instrument,plan);
        }
        // Kun lämmitys- tai keruupiiri on kiinnitetty lämpönvaihdimeen, sen
        // puolen lämpötilat näytetään piirin arvolaatikoissa. Verkkokäyttöliittymän
        // mukaisesti sivupaneeli jätetään silloin pois.
        var anchoredHydronic=scene.Hydronic;
        Side(dc,layout,"evap",anchoredHydronic?.Collection==true);
        Side(dc,layout,"cond",anchoredHydronic?.Heating==true);
        if(anchoredHydronic!=null)HydronicView(dc,anchoredHydronic);
        // Sähkömittaus omalla alueellaan: se ei peitä piiriä.
        if(layout.Electrical is {} electrical)Electrical(dc,electrical,scene);
        // Tallennuksen tila näkyy kaaviossa. Lukemat tallentuvat pilveen vain
        // tallennusjakson aikana, muuten ne näkyvät vain livenä. Merkki on
        // kaavion vasemmassa yläkulmassa, joka on näkyvissä myös vieritetyssä
        // näkymässä.
        var badgeLabel=RecordingActive?"TALLENNUS ●":"EI TALLENNETA";
        dc.DrawRectangle(Surface,new Pen(Line,.8),new(scene.MinX+28,8,144,26));
        TextAt(dc,badgeLabel,scene.MinX+100,21,11,RecordingActive?Recording:Faint,"middle",true);
        // Lämmitystoiminnossa siseyksikkö on lauhdutin ja ulkoyksikkö
        // höyrystin: hyödyllinen lämpöteho mitataan siseyksikön puolelta.
        if(Project?.IsAirHeatPump==true){
            var stateText=string.IsNullOrWhiteSpace(OperatingState)?(HeatingMode?"LÄMMITYS":"JÄÄHDYTYS"):OperatingState;
            var manual=Project.ManualOperatingMode!=null;
            var modeLabel=stateText+(manual?" · KÄSIN":"");
            Text(dc,modeLabel,layout.Width/2,152,11,OperatingState=="SULATUS"?High:manual?ManualMark:Ink,false,true);
            var modeWidth=Math.Max(Measure(modeLabel,11,false,true)+16,120);
            Hit(new Rect(layout.Width/2-modeWidth/2,140,modeWidth,28),"__operating_mode__","Toimintatila","");
            if(HeatingMode)Text(dc,"Lämpöteho mitataan sisäyksikön puolelta",layout.Width/2,168,9.5,Muted);
        }
        var footerTop=scene.BaseHeight-78;
        var extras=new List<string>();foreach(var pair in new[]{("Humidity","Kosteus","%"),("DewPoint","Kastepiste","°C"),("CoilTemperature","Kenno CH4","°C")})if(Role(pair.Item1) is {} extraValue)extras.Add(pair.Item2+" "+F(extraValue)+" "+pair.Item3);if(extras.Count>0)Text(dc,string.Join("     ·     ",extras),layout.Width/2,footerTop+18,11,Muted);
        // Vihje: kaikki puuttuvat arvot voi täydentää käsin.
        Text(dc,"Napsauta lukemaa: aseta tai poista käsinarvo."+(Project?.IsAirHeatPump==true?"   ·   Napsauta tilaa: Auto, lämmitys tai jäähdytys.":"")+(ManualRoles?.Length>0?"   ·   KÄSIN = projektin käsinarvo":""),layout.Width/2,footerTop+40,10,Muted);
        // Väriselite: putkien väri kertoo, mitä putkessa kulkee. Selite on
        // vasemmalla ja kylmäaineen nimi oikealla, kuten webissä. Vesipuolen
        // värit näytetään vain, kun kaaviossa on lämmitys- tai kerupiiri.
        var legendRows=LegendRows(anchoredHydronic);
        var legendY=footerTop+62;
        for(var rowIndex=0;rowIndex<legendRows.Count;rowIndex++){
            var legendX=scene.MinX+28;
            var y=legendY+rowIndex*18;
            foreach(var item in legendRows[rowIndex]){
                Segment(dc,legendX,y,legendX+28,y,item.Brush,1.4);
                TextLeft(dc,item.Text,legendX+34,y,8.5,Muted);
                legendX+=34+item.Text.Length*4.9+20;
            }
        }
        TextAt(dc,"Asteikon sisälukemat ovat kyllästyslämpöjä, "+Fluid,scene.MaxX-28,legendY,8.5,Muted,"end");
        Text(dc,Fluid+" · bar(g) / °C"+(ManualRoles?.Length>0?" · KÄSIN":""),layout.Width/2,21,11,Muted,false,true);dc.Pop();dc.Pop();
    }
    /// <summary>
    /// Putken virtaussuunnan nuoli.
    ///
    /// Nuoli on pieni kolmio putken päässä, ja se osoittaa putken suuntaa.
    /// </summary>
    private static void FlowArrow(DrawingContext dc,double x,double y,double dx,double dy,Brush brush) {
        var length=Math.Sqrt(dx*dx+dy*dy);if(length<=0)return;
        var ux=dx/length;var uy=dy/length;var px=-uy;var py=ux;
        var baseX=x-ux*7.2;var baseY=y-uy*7.2;
        var g=new StreamGeometry();using(var c=g.Open()){c.BeginFigure(new(baseX+px*3.4,baseY+py*3.4),true,true);c.LineTo(new(x,y),true,false);c.LineTo(new(baseX-px*3.4,baseY-py*3.4),true,false);}
        dc.DrawGeometry(brush,null,g);
    }
    /// <summary>Putken väri tonin mukaan (sama jako kuin webissä).</summary>
    private static Brush Tone(string tone)=>tone switch {
        "low"=>Low,"high"=>High,"liquid"=>Liquid,"secondary"=>Secondary,_=>Line};
    /// <summary>
    /// Vesipuolen putken väri sävyn mukaan.
    ///
    /// Lämmityspiirissä menevä putki on punainen ja palaava sininen. Keruupiiri
    /// kääntää värit: vaihtimeltä lähtevä putki on sininen ja maasta palaava
    /// punainen.
    /// </summary>
    private static Brush HydronicTone(string tone)=>tone switch {
        "supply"=>Supply,"return"=>Return,"ground_supply"=>Return,"ground_return"=>Supply,_=>Return};
    /// <summary>
    /// Mittarin arvolaatikko: käyttäjän antama paikan nimi tai mittausavain
    /// sekä mitattu arvo.
    ///
    /// Laatikon paikka tulee tallennetusta sijainnista: "above" nostaa
    /// laatikon mittaripisteen yläpuolelle ja "below" laskee sen alle. Näin
    /// laatikko ei osu painemittareihin eikä toisiin laatikkoihin, ja
    /// kaavio on mittakaavassa sama kuin webissä.
    /// </summary>
    private void Instrument(DrawingContext dc,SchematicInstrument instrument,SchematicTexts.TextPlan plan) {
        var ilp=Project?.IsAirHeatPump==true;
        // ILP:n kylmäaineputkella ovat vain T1 (paksu putki) ja T2 (ohut putki).
        // T3 on ulkoyksikön kenno ja T4 ulkoyksikön puhallus, ja ne näytetään
        // ulkoyksikön paneelissa.
        if(ilp&&instrument.MetricKey is "t_liquid_c" or "t_discharge_c")return;
        // Putkilaatikot näyttävät laitteen omaat kanavavalukemat, koska
        // kylmäaineen rooli vaihtuu käyttötilan mukaan.
        var value=ilp&&instrument.MetricKey=="t_suction_c"
            ? Role("SuctionTemperature")
            : ilp&&instrument.MetricKey=="t_expansion_out_c"
                ? Role("ExpansionOutTemperature")
                : V(instrument.MetricKey);
        if(instrument.Kind=="pressure") {
            // Painemittarit piirtyvät omana vyöhykkeenään kaavion yläosassa.
            var low=instrument.MetricKey=="p_low_barg";
            var pressureRole=low?"LowPressure":"HighPressure";
            var pressureTitle=Project?.IsAirHeatPump==true
                ? !Project.MeasuresHighPressure
                    ? (HeatingMode?"P1 · KORKEAPAINE":"P1 · IMUPAINE")
                    : HeatingMode
                        ? low?"P2 · MATALAPAINE":"P1 · KORKEAPAINE"
                        : low?"P1 · IMUPAINE":"P2 · KORKEAPAINE"
                : low?"P1 · IMUPAINE":"P2 · KORKEAPAINE";
            Gauge(dc,instrument.X,instrument.Y,pressureTitle,value,!low,ManualRoles?.Contains(pressureRole)==true);
            return;
        }
        var slot=Project?.Setup.Slots.FirstOrDefault(s=>s.Key==instrument.MetricKey);
        // Laatikon otsikko on mittausavain, kuten webissä. Käyttäjän antama
        // paikan nimi piirtyy erilliseksi tekstiksi mittarin viereen, joten
        // pitkä nimi ei peitä laatikoa eikä naapurin otsikkoa.
        var manualKeys=ManualKeys();
        var caption=SchematicTexts.CaptionFor(instrument.MetricKey);
        if(ilp)caption=instrument.MetricKey switch {
            // Putken väri kertoo jo roolin ja käyttötila näkyy kaavion tunnuksessa,
            // joten otsikot pidetään lyhyinä ja ne mahtuvat laatikkoon.
            "t_suction_c"=>"T1 · PAKSU PUTKI",
            "t_expansion_out_c"=>"T2 · OHUT PUTKI",
            _=>caption
        };
        var boxWidth=SchematicTexts.BoxWidth(instrument.MetricKey,manualKeys);
        var userLabel=slot?.Label;
        if(instrument.Place is null) {
            // Vanha tallennus: laatikko oli keskitetty mittaripisteen päälle.
            const double w=110,h=36;
            dc.DrawRectangle(Surface,new Pen(Tone(instrument.Tone),1),new(instrument.X-w/2,instrument.Y-h/2,w,h));
            var legacyKind=SourceKindFor(value!=null,manualKeys.Contains(instrument.MetricKey));
            if(legacyKind!=null){TextLeft(dc,(userLabel??SchematicTexts.CaptionFor(instrument.MetricKey)).ToUpper(),instrument.X-w/2+6,instrument.Y-9,9.5,Muted);SourceTag(dc,legacyKind,instrument.X+w/2-5,instrument.Y-9);}
            else Text(dc,(userLabel??SchematicTexts.CaptionFor(instrument.MetricKey)).ToUpper(),instrument.X,instrument.Y-9,9.5,Muted);
            Text(dc,value==null?"ei mitattu":F(value,2)+" °C",instrument.X,instrument.Y+7,value==null?10:13,value==null?Faint:Ink,true);
            var legacyRole=Measurement.RoleForField(instrument.MetricKey);
            if(legacyRole!=null)Hit(new Rect(instrument.X-w/2,instrument.Y-h/2,w,h),legacyRole,(userLabel??SchematicTexts.CaptionFor(instrument.MetricKey)).ToUpper(),"°C");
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
        // Mittaripiste täytetään putken värisellä, joten putki näyttää jatkuvan
        // mittarin läpi eikä pääty tyhjään renkaaseen.
        dc.DrawEllipse(tone,new Pen(Ink,1.1),new(instrument.X,below?instrument.Y+8:instrument.Y-8),3.4,3.4);
        var boxW=value!=null?SchematicTexts.BoxWManual:boxWidth;
        var kind=SourceKindFor(value!=null,manualKeys.Contains(instrument.MetricKey));
        // Lähdemerkintä on omalla rivillään, joten laatikko on kolme riviä
        // korkea: otsikko, arvo ja lähdemerkintä eivät peitä toisiaan.
        var boxH=kind!=null?SchematicTexts.BoxHKind:SchematicTexts.BoxH;
        dc.DrawRectangle(Surface,new Pen(tone,1),new(instrument.X-boxW/2,tagY,boxW,boxH));
        Text(dc,caption,instrument.X,tagY+(kind!=null?9:7),SchematicTexts.BoxCaptionSize,Muted);
        Text(dc,value==null?"ei mitattu":F(value,1)+" °C",instrument.X,tagY+(kind!=null?21:18),value==null?10:12,value==null?Faint:Ink,true);
        if(kind!=null)SourceTag(dc,kind,instrument.X,tagY+32,"middle");
        var probeRole=Measurement.RoleForField(instrument.MetricKey);
        if(probeRole!=null)Hit(new Rect(instrument.X-boxW/2,tagY,boxW,boxH),probeRole,caption,"°C");
        // Käyttäjän antama paikan nimi mittarin vieressä, kuten webissä. Jos
        // paikalle on jo jokin muu teksti, nimi siirtyy omaan riviinsä.
        // Kuumakaasun kohdalla nimeä käytetään kompressorin omaa nimeä, joten
        // sitä ei piirretä uudelleen.
        if(!string.IsNullOrEmpty(userLabel)&&!instrument.MetricKey.StartsWith("t_discharge")){
            var labelY=plan.UserLabelY.TryGetValue(instrument.MetricKey,out var placed)?placed:(below?instrument.Y+60:instrument.Y-70);
            Text(dc,userLabel,instrument.X,labelY,SchematicTexts.UserLabelSize,Muted);
        }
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
    /// <summary>
    /// Ilman suhteellisen kosteuden rivi lämmönvaihtimen paneelissa.
    ///
    /// Rivi on samalla tavalla kuin webissä: arvo paneelin vasemmalla ja
    /// lähdemerkki oikealla. Tyhjä arvo näytetään viivana, jotta käyttäjä näkee,
    /// että kosteutta ei ole mitattu. Ilmapuolella kosteus avaa käsinsyötön.
    /// </summary>
    private void HumidityRow(DrawingContext dc,double x,double y,string key,double? value,string? sensorId) {
        var role=SideEntry.Role(key);
        var caption=(sensorId==null?"":sensorId+" · ")+"RH";
        var text=value==null?caption+" —":caption+" "+F(value,0)+" %";
        if(value!=null)TextAt(dc,text,x-6,y,10,Ink,"end");
        else Text(dc,text,x,y,10,Faint);
        var kind=SourceKindFor(value!=null,role!=null&&IsManualRole(role));
        if(kind!=null)SourceTag(dc,kind,x+6,y,"start");
        if(role!=null)Hit(new Rect(x-63,y-9,126,18),role,"RH","%");
    }
    /// <summary>
    /// Lämmönvaihtimen puolen paneeli: väliaineen nimi, tulo- ja lähtölämpötila,
    /// ilman kosteus, kennon lämpötila ja virtaama.
    /// </summary>
    private void Side(DrawingContext dc,SchematicLayout layout,string side,bool owned) {
        var symbol=layout.Symbols.FirstOrDefault(s=>s.Kind==(side=="evap"?"evaporator":"condenser"));
        if(symbol==null)return;
        var prefix=side=="evap"?"Evap":"Cond";
        var medium=side=="evap"?(Project?.EvapSide??"air"):(Project?.CondSide??"water");
        var air=EquipmentSides.IsAir(medium);
        var coil=Role(prefix+"CoilTemperature");
        if(owned){
            // Piiri on kiinnitetty lämpönvaihdimeen: näytetään vain kennon lämpötila.
            var ownedX=side=="evap"?symbol.X-111:symbol.X+247;
            var ownedTop=symbol.Y+136;
            Text(dc,"KENNON LÄMPÖTILA",ownedX,ownedTop,8.5,Muted);
            Text(dc,coil==null?"ei mitattu":F(coil)+" °C",ownedX,ownedTop+16,coil==null?10:13,coil==null?Faint:Ink);
            return;
        }
        var label=Project?.IsAirHeatPump==true
            ? ((HeatingMode?side=="evap":side=="cond")?"ULKOYKSIKKÖ":"SISÄYKSIKKÖ")
            : medium switch {"water"=>"VESI","glycol"=>"GLYKOLI","brine"=>"KERUULIUOS","air"=>"ILMA","direct"=>"ILMA",_=>medium.ToUpper()};
        var x=side=="evap"?symbol.X-88:symbol.X+SchematicLayoutEngine.SymbolSize("condenser").W+82;
        var topY=symbol.Y;
        var ilp=Project?.IsAirHeatPump==true;
        var isIndoor=HeatingMode?side=="cond":side=="evap";
        Text(dc,label,x,topY+7,10,Muted,false,true);
        foreach(var port in new[]{("In",topY+32,ilp?"IMU":"SISÄÄN"),("Out",topY+88,ilp?"PUHALLUS":"ULOS")}) {
            // Lähdemerkintä on omalla rivillään, joten laatikko on kolme riviä
            // korkea: otsikko, arvo ja lähdemerkintä eivät peitä toisiaan.
            dc.DrawRectangle(Surface,new Pen(Line,.8),new(x-63,port.Item2,126,40));
            // ILP: ulkoyksikön paneelissa ovat T4 (puhallus) ja T3 (kenno),
            // sisäyksikössä T5 (imu) ja T6 (puhallus).
            var portRole=ilp&&!isIndoor
                ? port.Item1=="In"?"IlpOutdoorAmbientTemperature":"DischargeTemperature"
                : prefix+(air?"Air":"")+port.Item1+"Temperature";
            var temperature=Role(portRole);
            var kind=SourceKindFor(temperature!=null,IsManualRole(portRole),IsEstimatedRole(portRole));
            var sensor=ilp?(isIndoor?(port.Item1=="In"?"T5":"T6"):(port.Item1=="Out"?"T4":null)):null;
            var pointCaption=sensor==null?SourceLabel(portRole=="IlpOutdoorAmbientTemperature"?"ULKOILMA":port.Item3,portRole):sensor+" · "+port.Item3;
            Text(dc,pointCaption,x,port.Item2+11,9.5,Muted);
            Text(dc,temperature==null?"ei mitattu":F(temperature)+" °C",x,port.Item2+25,temperature==null?10:14,temperature==null?Faint:Ink,true);
            if(kind!=null)SourceTag(dc,kind,x+57,port.Item2+35);
            Hit(new Rect(x-63,port.Item2,126,40),portRole,port.Item3,"°C");
        }
        // Ilman kosteus kuuluu samaan paneeliin kuin lämpötila: tuloilman
        // kosteus tulo- ja lähtölämpötilan välissä, lähtöilman kosteus
        // lähtölämpötilan alla. Sama jako kuin webissä.
        if(air) {
            var ilpMode=Project?.IsAirHeatPump==true?(HeatingMode?IlpOperatingMode.Heating:IlpOperatingMode.Cooling):null;
            var inKey=SideEntry.HumidityKey(side,true);
            var outKey=SideEntry.HumidityKey(side,false);
            var inValue=V(inKey);
            var outValue=V(outKey);
            var visible=IlpOperatingMode.AirHumidityVisible(side,ilpMode,inValue,outValue);
            if(visible.Inlet)HumidityRow(dc,x,topY+80,inKey,inValue,IlpOperatingMode.HumiditySensorId(side,true));
            if(visible.Outlet)HumidityRow(dc,x,topY+136,outKey,outValue,IlpOperatingMode.HumiditySensorId(side,false));
        }
        if(ilp&&isIndoor) {
            // Sisäkennolla ei ole luotettavaa lämpötila-anturia, joten kennon
            // lämpötila johdetaan puhallusilmasta ja merkitään arvioksi.
            var derived=IlpOperatingMode.IndoorCoilTemperature(IlpMode,Role(prefix+"AirOutTemperature"));
            Text(dc,"KENNON LÄMPÖTILA",x,topY+178,9.5,Muted);
            Text(dc,derived==null?"ei mitattu":F(derived)+" °C",x,topY+193,derived==null?10:14,derived==null?Faint:Ink,true);
            if(derived!=null)SourceTag(dc,SourceKind.Estimated,x+57,topY+193);
        } else if(ilp) {
            // Ulkoyksikön kenno on T3, joka on kylmäaineen lämpötilakanava.
            var outdoorCoil=Role("LiquidTemperature");
            var outdoorKind=SourceKindFor(outdoorCoil!=null,IsManualRole("LiquidTemperature"));
            Text(dc,"T3 · KENNO",x,topY+178,9.5,Muted);
            Text(dc,outdoorCoil==null?"ei mitattu":F(outdoorCoil)+" °C",x,topY+193,outdoorCoil==null?10:14,outdoorCoil==null?Faint:Ink,true);
            if(outdoorKind!=null)SourceTag(dc,outdoorKind,x+57,topY+193);
            Hit(new Rect(x-63,topY+170,126,35),"LiquidTemperature","T3 · KENNO","°C");
        } else {
            var coilKind=SourceKindFor(coil!=null,IsManualRole(prefix+"CoilTemperature"));
            Text(dc,SourceLabel("KENNON LÄMPÖTILA",prefix+"CoilTemperature"),x,topY+178,9.5,Muted);
            Text(dc,coil==null?"ei mitattu":F(coil)+" °C",x,topY+193,coil==null?10:14,coil==null?Faint:Ink,true);
            if(coilKind!=null)SourceTag(dc,coilKind,x+57,topY+193);
            Hit(new Rect(x-63,topY+170,126,35),prefix+"CoilTemperature","KENNON LÄMPÖTILA","°C");
        }
        // Ilmamäärän ja virtaaman käsinsyönnissä käytetään samoja
        // mittausavaimia kuin webissä: ilmapuolella evap_airflow_m3h tai
        // cond_airflow_m3h, nestepuolella evap_flow tai cond_flow.
        var flowKey=SideEntry.FlowKey(side,air);
        var flowRole=SideEntry.Role(flowKey)??(air?(side=="evap"?"AirVolumeFlow":"CondAirVolumeFlow"):(side=="evap"?"WaterFlow":"CondWaterFlow"));
        var storedFlow=air?V(flowKey):Role(flowRole);
        var estimate=air||storedFlow!=null?null:FlowEstimate(side);
        var flow=storedFlow??estimate?.LitresPerMinute;
        var indoorFlowRole=HeatingMode?"CondAirVolumeFlow":"AirVolumeFlow";
        var airEstimate=air&&AirflowEstimate is {} ae&&flowRole==(ae.Heating?"CondAirVolumeFlow":"AirVolumeFlow")&&!IsManualRole(flowRole)?AirflowEstimate:null;
        if(airEstimate!=null)flow??=airEstimate.Value;
        var airNote=air&&airEstimate==null&&flow==null&&flowRole==indoorFlowRole?AirflowNote:null;
        var flowKind=air?(airEstimate!=null?SourceKind.Estimated:SourceKindFor(flow!=null,IsManualRole(flowRole))):SourceKindFor(flow!=null,IsManualRole(flowRole),estimate!=null,flow:true);
        if(flowKind!=null){Text(dc,SourceLabel(air?"ILMAMÄÄRÄ":"VIRTAAMA",flowRole),x,topY+224,8.5,Muted,false,true);SourceTag(dc,flowKind,x+57,topY+248);}
        else Text(dc,SourceLabel(air?"ILMAMÄÄRÄ":"VIRTAAMA",flowRole),x,topY+224,8.5,Muted,false,true);
        var flowText=flow==null?(air?(airNote!=null?"ei arviota":"ei mitattu"):"ei arviota"):estimate!=null?F(estimate.LitresPerSecond,2)+" l/s ("+F(flow,1)+" l/min)":F(flow,air?0:1)+" "+(air?"m³/h":"l/min");
        Text(dc,flowText,x,topY+238,flow==null?9:estimate!=null?11:12,flow==null?Faint:Ink,true);
        if(airEstimate!=null)Text(dc,"väli "+F(airEstimate.Low,0)+"–"+F(airEstimate.High,0),x,topY+250,8,Muted);
        else if(airNote!=null)Text(dc,airNote,x,topY+250,8,Muted);
        Hit(new Rect(x-63,topY+214,126,40),flowRole,air?"ILMAMÄÄRÄ":"VIRTAAMA",air?"m³/h":"l/min",air?(airEstimate!=null?"ARVIO kylmäainepuolen energiataseesta (η 0,60–0,75). Mitattu tai käsin syötetty arvo voittaa.":airNote):FlowEstimateNote(side));
    }
    /// <summary>
    /// Lämmitys- ja keruupiiri kiinni lauhduttimessa ja höyrystimessä.
    ///
    /// Portattu verkkokäyttöliittymästä (bc-smartapp: r1Schematic/hydronic.tsx,
    /// AnchoredHydronic): putket, virtaussuunnat, osien symbolit ja mittaus-
    /// arvojen laatikot samalla ulkoasulla.
    /// </summary>
    private void HydronicView(DrawingContext dc,HydronicDrawing drawing) {
        foreach(var pipe in drawing.Pipes)Segment(dc,pipe.X1,pipe.Y1,pipe.X2,pipe.Y2,HydronicTone(pipe.Tone),1.6);
        foreach(var arrow in drawing.Arrows)ArrowGlyph(dc,arrow.X,arrow.Y,HydronicTone(arrow.Tone),arrow.Dir);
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
            var stored=BoxValue(box.Key);var manual=IsManualBox(box.Key);
            var isFlow=box.Key.EndsWith("_flow");
            var estimate=stored==null&&(box.Key=="evap_flow"||box.Key=="cond_flow")?FlowEstimate(box.Key=="evap_flow"?"evap":"cond"):null;
            var value=stored??estimate?.LitresPerMinute;
            var kind=SourceKindFor(value!=null,manual,estimate!=null,flow:isFlow);
            dc.DrawRectangle(Surface,new Pen(Line,.8),new(box.X,box.Y,box.W,box.H));
            if(kind!=null){TextLeft(dc,box.Caption,box.X+6,box.Y+10,9.5,Muted);SourceTag(dc,kind,box.X+box.W-5,box.Y+10);}
            else Text(dc,box.Caption,box.X+box.W/2,box.Y+10,9.5,Muted);
            var valueText=value==null?(isFlow&&(box.Key=="evap_flow"||box.Key=="cond_flow")?"ei arviota":"ei mitattu"):estimate!=null?F(estimate.LitresPerSecond,2)+" l/s ("+F(value,1)+" l/min)":F(value)+" "+box.Unit;
            Text(dc,valueText,box.X+box.W/2,box.Y+(estimate?.LowReliability==true?24:26),value==null?9:estimate!=null?10:14,value==null?Faint:Ink);
            if(BoxRoles.TryGetValue(box.Key,out var boxRole))Hit(new Rect(box.X,box.Y,box.W,box.H),boxRole,box.Caption,box.Unit,isFlow&&(box.Key=="evap_flow"||box.Key=="cond_flow")?FlowEstimateNote(box.Key=="evap_flow"?"evap":"cond"):null);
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
    /// <summary>Arvioitu nestevirtaama, kun käsinarvoa ei ole.</summary>
    private EstimatedFlow.Result? FlowEstimate(string side) {
        var medium=side=="evap"?Project?.EvapSide:Project?.CondSide;
        var prefix=side=="evap"?"Evap":"Cond";
        var inC=Role(prefix+"InTemperature");
        var outC=Role(prefix+"OutTemperature");
        var cooling=C("cooling_capacity_kw");
        var power=ReadElectrical().Kw;
        var capacity=side=="evap"?cooling:EstimatedFlow.CondCapacityKw(cooling,power);
        var ov=side=="evap"?Project?.MediumOverrides.Evap:Project?.MediumOverrides.Cond;
        return EstimatedFlow.Liquid(medium,inC,outC,capacity,ov);
    }
    /// <summary>Miksi arviota ei saatu, kun käsinarvoa ei ole.</summary>
    private string? FlowEstimateNote(string side) {
        var medium=side=="evap"?Project?.EvapSide:Project?.CondSide;
        var prefix=side=="evap"?"Evap":"Cond";
        var cooling=C("cooling_capacity_kw");
        var power=ReadElectrical().Kw;
        var capacity=side=="evap"?cooling:EstimatedFlow.CondCapacityKw(cooling,power);
        return EstimatedFlow.MissingReason(medium,Role(prefix+"InTemperature"),Role(prefix+"OutTemperature"),capacity,side=="cond",power is >0);
    }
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
        // Payload on raakaa mittaridataa: kerroin sovelletaan näytössä, jotta
        // kaavio näyttää saman luvun kuin laskenta ja web. Käsinsyötettyä
        // arvoa ei kerrota, koska se on jo käyttäjän antama oikea luku.
        var factor=Measurement.MeterFactor(Project?.ElectricalMeterFactor);
        var manualCurrent=ManualRoles?.Contains("ElectricalCurrent")==true;
        var measured=Measurement.DisplayElectricalPowerW(Reading,factor);
        if(measured==null&&Reading==null&&Power!=null&&Project?.ElectricalMeter!="testo")measured=Power.EffectiveKw(threePhase)*1000*factor;
        // Yksi lähde: teho ja virta näytetään samasta mittarista.
        // Pihtimittarin virta on raakana payloadiista, joten se skaalataan
        // ennen lähteen ratkaisua.
        // Teston pihti näyttää vaihevirran. Sitä ei kerrota √3:lla eikä
        // mittarikertoimella, jotta näyttö ja lähetetty virta ovat sama luku.
        var clampCurrent=Project?.ElectricalMeter=="testo"||manualCurrent
            ? Reading?.payload.GetValueOrDefault("electrical_current_a")
            : Measurement.DisplayElectricalCurrentA(Reading,"electrical_current_a",factor,manualCurrent);
        var source=R1ElectricalSource.Resolve(Project?.ElectricalMeter,measured,estimate,clampCurrent,Power,threePhase,(int?)V("_status_electrical_source"));
        // ESP32- ja Shelly-virrat tulevat suoraan mittarista, joten ne ovat
        // raakoja: ne skaalataan näytössä. Pihtimittarin virta on jo
        // skaalattu yllä.
        var currentA=source.CurrentA is {} c ? (source.Meter == "esp32" || (source.Meter == "shelly_pro_3em" && threePhase) ? c*factor : c) : (double?)null;
        var kw=source.PowerKw;
        var sourceText=source.Meter switch {
            "esp32"=>threePhase?"ESP32-mittari (3 vaihetta)":"ESP32-mittari (1 vaihe)",
            "testo"=>"Testo (1 vaihe)",
            "shelly_pro_3em"=>"Shelly EM3 / Pro 3EM",
            "manual"=>"käsinsyötetty arvo",
            _=>"sähkömittaria ei ole yhteydessä"};
        var lines=new List<(string Text,double Size,Brush Brush,bool Mono,bool Bold)>();
        lines.Add(("SÄHKÖ",11,Muted,false,true));
        lines.Add((kw==null?"ei mitattu":F(kw,2)+" kW",13,kw==null?Muted:Ink,true,true));
        lines.Add((sourceText,9.5,Muted,false,false));
        if(source.CurrentA is {} current)lines.Add(("I "+F(current,1)+" A",12,Ink,true,true));
        if(Power!=null)for(var i=1;i<=(threePhase?3:1);i++) {
            var voltage=Power.Values.GetValueOrDefault("u"+i);var amps=Power.Values.GetValueOrDefault("i"+i);var pf=Power.Values.GetValueOrDefault("pf"+i);
            // Vaihevirta on raaka mittaridataa, joten se skaalataan näytössä.
            amps=amps is {} ampsValue ? ampsValue*factor : null;
            var line=voltage==null&&amps==null&&pf==null?"ei mitattu":F(voltage)+" V   "+F(amps,2)+" A   PF "+F(pf,2);
            lines.Add(("L"+i+"   "+line,11,voltage==null&&amps==null?Muted:Ink,true,true));
        }
        // Toisen mittarin virta näytetään erillään, jottei laatikko näytä
        // kahta eri mittarin lukua ikään kuin ne olisivat samasta.
        if(source.OtherCurrentA is {} other)lines.Add(("I "+F(other,1)+" A (Testo)",12,Faint,true,true));
        if(source.Estimated)lines.Add(("1 vaihe / 3-vaihe: tehoa ei kerrottu, tasapaino-oletus on epätarkka",10,Muted,false,false));
        // Energiamittari on mitattu arvo, joten se skaalataan samoin kuin teho.
        var energy=Power?.Values.GetValueOrDefault("e") is {} energyWh ? energyWh/1000*factor : (double?)null;
        if(energy!=null&&energy>0)lines.Add((F(energy,2)+" kWh",11,Muted,true,false));
        if(source.Warning!=null)lines.Add((source.Warning,9.5,High,false,false));
        var note=Project?.ElectricalEnabled==false?"ei kuulu kokoonpanoon · syötä käsin":kw==null?"ei mitattu · syötä käsin":"";
        if(note!="")lines.Add((note,9.5,Muted,false,false));
        var height=14+lines.Sum(l=>l.Size+3.5)+10;
        return new(kw,currentA,sourceText,lines,height);
    }
    /// <summary>
    /// Sähkön yhteenveto. Arvot avautuvat kaavion päälle.
    ///
    /// Yhteenveto (kW) on aina näkyvissä kaavion yläreunassa. Vaihekohtaiset
    /// tiedot (jännite, virta, tehokerroin) avataan napsauttamalla yhteenvetoa,
    /// ja ne näytetään yhdessä paikassa kaavion päällä avautuvassa ikkunassa.
    /// Näin arvot eivät ole kaavion alla eikä kaavio kasva niiden vuoksi.
    /// </summary>
    private void Electrical(DrawingContext dc,SchematicElectrical region,Scene scene) {
        var data=ReadElectrical();
        var cx=region.X+region.W/2;
        var threePhase=SupplyPhase==3;
        var phaseText=threePhase?"3 vaihetta (L1–L3)":SupplyPhase==1?"1 vaihe (L"+(Project?.ElectricalMeterChannel??1)+")":"syöttövaihetta ei ole asetettu";
        var connected=V("_status_electrical_connected");
        var stateText=Project?.ElectricalEnabled==false?"ei kuulu kokoonpanoon · syötä käsin":connected==1?"sähkömittari yhteydessä":connected==0?"sähkömittari ei ole yhteydessä · syötä käsin":"sähkömittarin tila tuntematon";
        dc.DrawRectangle(Surface,new Pen(Line,.9),new(region.X,region.Y,region.W,region.H));
        Text(dc,"SÄHKÖ · "+data.Source.ToUpper(),cx,region.Y+13,9,Muted);
        Text(dc,data.Kw==null?"ei mitattua tehoa":F(data.Kw,2)+" kW",cx,region.Y+31,13,data.Kw==null?Muted:Ink,true,true);
        Text(dc,phaseText,cx,region.Y+45,9,Muted);
        Text(dc,stateText,cx,region.Y+57,9,Muted);
        if(data.CurrentA is {} current)Text(dc,"I "+F(current,1)+" A",cx,region.Y+70,10,Ink,true,true);
        stripRect=new Rect(region.X,region.Y,region.W,region.H);
    }
    /// <summary>
    /// Sähkön arvot avautuvat kaavion päälle omana ikkunanaan.
    ///
    /// Arvot ovat yhdessä paikassa eivätkä kaavion alla, joten kaavio ei
    /// kasva eikä sitä tarvitse vierittää.
    /// </summary>
    private void ShowElectricalPopup(double elementX,double elementY){
        var data=ReadElectrical();
        electricalPopupContent.Children.Clear();
        foreach(var line in data.Lines){
            electricalPopupContent.Children.Add(new TextBlock{
                Text=line.Text,
                FontSize=line.Size,
                Foreground=line.Brush,
                FontFamily=new FontFamily(line.Mono?"Consolas":"Segoe UI"),
                FontWeight=line.Bold?FontWeights.SemiBold:FontWeights.Normal,
                Margin=new Thickness(0,0,0,3),
            });
        }
        electricalPopup.PlacementTarget=this;
        electricalPopup.Placement=System.Windows.Controls.Primitives.PlacementMode.Relative;
        electricalPopup.HorizontalOffset=elementX;
        electricalPopup.VerticalOffset=elementY;
        electricalPopup.IsOpen=true;
    }
    /// <summary>Tekstin leveys nykyisellä fontilla.</summary>
    private static double Measure(string text,double size,bool mono=false,bool bold=false)=>Format(text,size,Ink,mono,bold).Width;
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
        if(stripRect.Contains(sx,sy)){
            SetElectricalExpanded(!electricalExpanded);
            if(electricalExpanded)ShowElectricalPopup(p.X+12,p.Y+12);
            e.Handled=true;return;
        }
        var hit=HitAt(sx,sy);
        if(hit!=null){
            if(hit.Value.Role=="__operating_mode__")OperatingModeEdit?.Invoke();
            else ManualPointEdit?.Invoke(hit.Value.Role,hit.Value.Caption,hit.Value.Unit,hit.Value.Note);
            e.Handled=true;
        }
    }
    protected override void OnMouseMove(MouseEventArgs e) {
        base.OnMouseMove(e);
        if(renderScale<=0)return;
        var p=e.GetPosition(this);
        var sx=(p.X-renderTx)/renderScale;var sy=(p.Y-renderTy)/renderScale;
        Cursor=stripRect.Contains(sx,sy)||HitAt(sx,sy)!=null?Cursors.Hand:Cursors.Arrow;
    }
    /// <summary>Avaa tai sulkee sähkön vaihetiedot.</summary>
    private void SetElectricalExpanded(bool value) {
        if(electricalExpanded==value)return;
        electricalExpanded=value;
        if(!value)electricalPopup.IsOpen=false;
        InvalidateVisual();
    }
    private void Gauge(DrawingContext dc,double cx,double cy,string caption,double? value,bool high,bool manual=false) {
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
        dc.DrawRectangle(Readout,new Pen(accent,1),new(cx-42,cy+12,84,32));Text(dc,F(value,2)+" bar",cx,cy+22,15,Ink,true,true);
        if(value!=null)SourceTag(dc,SourceKindFor(true,manual),cx,cy+36,"middle");
        Hit(new Rect(cx-42,cy+12,84,32),high?"HighPressure":"LowPressure",caption,"bar(g)");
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
}
