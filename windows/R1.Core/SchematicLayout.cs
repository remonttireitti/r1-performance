namespace R1.Core;

/// <summary>Kaavion symbolin sijainti (vasen yläkulma kaavion koordinaateissa).</summary>
public sealed record SchematicSymbol(string Id,string Kind,string? Variant,double X,double Y);
/// <summary>
/// Putken suora osa.
///
/// Flow kertoo virtaussuunnan nuolen paikan: "end" piirtää nuolen putken
/// päässä (x2, y2), "start" alussa (x1, y1) ja "none" jättää nuolen pois.
/// </summary>
public sealed record SchematicSegment(double X1,double Y1,double X2,double Y2,string Tone,string Flow);
/// <summary>
/// Mittarin paikka.
///
/// Place kertoo, onko arvolaatikko mittaripisteen yläpuolella ("above") vai
/// alapuolella ("below").
/// </summary>
public sealed record SchematicInstrument(string Id,string Kind,string MetricKey,double X,double Y,string Tone,string? Place);
/// <summary>Lämmitys- ja kerupiirin kiinnityskohdat kylmäainepiiriin.</summary>
public sealed record SchematicHydronic(
    double EvapOutX,double EvapOutY,double EvapInX,double EvapInY,double EvapFaceX,
    double CondOutX,double CondOutY,double CondInX,double CondInY,double CondFaceX,
    double SupplyY,double ReturnY);
/// <summary>Sähkömittauksen varattu alue.</summary>
public sealed record SchematicElectrical(double X,double Y,double W,double H);
/// <summary>
/// Kaavion sijoittelu: sama data webissä ja Windowsilla.
///
/// Sama sijaintidata piirtyy sekä verkkokäyttöliittymässä että mittausasemalla,
/// joten kaavio on molemmissa alustoissa sama.
/// </summary>
public sealed class SchematicLayout {
    /// <summary>Kaavion leveys.</summary>
    public double Width{get;init;}
    /// <summary>Kaavion korkeus.</summary>
    public double Height{get;init;}
    /// <summary>Symbolit (höyrystin, kompressori, lauhdutin, venttiilit).</summary>
    public IReadOnlyList<SchematicSymbol> Symbols{get;init;}=Array.Empty<SchematicSymbol>();
    /// <summary>Putkiosat.</summary>
    public IReadOnlyList<SchematicSegment> Segments{get;init;}=Array.Empty<SchematicSegment>();
    /// <summary>Mittarit (paine- ja lämpötilamittarit).</summary>
    public IReadOnlyList<SchematicInstrument> Instruments{get;init;}=Array.Empty<SchematicInstrument>();
    /// <summary>Lämmitys- ja kerupiirin kiinnityskohdat.</summary>
    public SchematicHydronic? Hydronic{get;init;}
    /// <summary>Sähkömittauksen alue.</summary>
    public SchematicElectrical? Electrical{get;init;}
}

/// <summary>
/// Kaavion yhteinen piirustusmoottori.
///
/// Portattu verkkokäyttöliittymästä (bc-smartapp: src/lib/r1RackCircuit.ts,
/// layoutR1Rack) sellaisena, että molemmat alustat tuottavat täsmälleen samat
/// koordinaatit. Yksi kompressori ja yksi höyrystin piirtyvät vaakasuunnassa
/// (höyrystin vasemmalla, kompressori keskellä, lauhdutin oikealla), useampi
/// kompressori tai höyrystin pystyriviseksi keskuskoneikoksi.
/// </summary>
public static class SchematicLayoutEngine {
    /// <summary>Symbolin koko ja putken liitännät (sama kuin webissä).</summary>
    private sealed record Box(double W,double H,double InX,double InY,double OutX,double OutY);
    private static readonly Dictionary<string,Box> Boxes=new(){
        ["compressor"]=new(72,72,0,36,72,36),
        ["evaporator"]=new(136,156,68,156,136,78),
        ["condenser"]=new(136,156,0,78,68,156),
        ["expansion_valve"]=new(68,52,0,26,68,26),
        ["solenoid"]=new(64,58,0,40,64,40),
        ["receiver"]=new(52,86,0,43,52,43),
        ["filter_drier"]=new(74,40,0,20,74,20),
        ["suction_filter"]=new(68,36,0,18,68,18)};

    /// <summary>Kaavion vasen marginaali: sama kuin sivupaneelin tarvitsema tila.</summary>
    private const double Margin=168;
    /// <summary>Painemittareiden keskiö.</summary>
    private const double GaugeY=112;
    /// <summary>Piirin sisältö alkaa tästä, jotta mittarien otsikot jäävät vapaaksi.</summary>
    private const double ContentY=268;
    /// <summary>Höyrystinten väli.</summary>
    private const double EvapGap=44;
    /// <summary>Kompressorien pystyrivin väli.</summary>
    private const double CompStep=104;
    /// <summary>Imukolonnin ja kompressorikolonnin väli.</summary>
    private const double SuctionColumnGap=140;
    /// <summary>Kompressorikolonnin ja kuumakaasukolonnin väli.</summary>
    private const double DischargeColumnGap=160;
    /// <summary>Kuumakaasukolonnin ja lauhduttimen väli.</summary>
    private const double CondenserGap=100;
    /// <summary>Höyrystimen ja imukolonnin väli.</summary>
    private const double SuctionPipe=250;
    /// <summary>Ylimpien höyrystimen ulostuloputkien korkeus.</summary>
    private const double OutletTop=470;
    /// <summary>Höyrystimen ulostuloputkien porrastus.</summary>
    private const double OutletStep=90;
    /// <summary>Nestelinjan korkeus piirin alapuolella.</summary>
    private const double LiquidGap=60;
    /// <summary>Kompressorikolonnin alkukorkeus.</summary>
    private const double CompTopGap=90;
    /// <summary>Yhteisen imuputken mittauspuran pituus.</summary>
    private const double HeaderStub=44;
    /// <summary>Yhden laitteen kaavion vaakasuuntaiset mitat.</summary>
    private const double SideMargin=168;
    /// <summary>Yhden laitteen kylmäainelinjan korkeus.</summary>
    private const double PipeY=318;
    /// <summary>Yhden laitteen nestelinjan korkeus.</summary>
    private const double BottomY=PipeY+176;
    /// <summary>Kuumakaasuputken pituus kompressorin ja lauhduttimen välillä.</summary>
    private const double DischargeRun=156;
    /// <summary>Sähkölaatikon leveys.</summary>
    private const double ElectricalW=252;
    /// <summary>Sähkölaatikon korkeus.</summary>
    private const double ElectricalH=92;
    /// <summary>Sähkölaatikon yläreunan korkeus.</summary>
    private const double ElectricalTop=40;

    /// <summary>Symbolin koko (sama kuin webissä).</summary>
    public static (double W,double H) SymbolSize(string kind)=>kind switch {
        "compressor"=>(72,72),"evaporator"=>(136,156),"condenser"=>(136,156),"expansion_valve"=>(68,52),
        "solenoid"=>(64,58),"receiver"=>(52,86),"filter_drier"=>(74,40),"suction_filter"=>(68,36),_=>(0,0)};

    /// <summary>
    /// Onko piiridokumentti keskuskoneikon piiri.
    ///
    /// Monistuminen käynnistyy, kun piirissä on useampi kompressori tai useampi
    /// höyrystin.
    /// </summary>
    public static bool IsRack(IReadOnlyList<CircuitNode> nodes)=>nodes.Count(n=>n.Kind=="compressor")>1||nodes.Count(n=>n.Kind=="evaporator")>1;

    /// <summary>Sijoittaa piirikaavion.</summary>
    public static SchematicLayout Layout(IReadOnlyList<CircuitNode> nodes){
        var list=nodes.ToList();
        return IsRack(list)?Rack(list):Single(list);
    }

    /// <summary>Osien leveus summan, kun osat asetetaan putkelle peräkkäin.</summary>
    private static double Slot(IEnumerable<CircuitNode> nodes)=>64+nodes.Sum(n=>Boxes[n.Kind].W+56);
    /// <summary>Osat järjestetään ensin järjeysnumeron, sitten tunnuksen mukaan.</summary>
    private static List<CircuitNode> Order(IEnumerable<CircuitNode> nodes)=>nodes.OrderBy(n=>n.Order).ThenBy(n=>n.Id,StringComparer.Ordinal).ToList();

    /// <summary>
    /// Sähkölaatikon paikka.
    ///
    /// Laatikko asetetaan kaavion yläreunaan mittarien väliin, joten se ei peitä
    /// piiriä.
    /// </summary>
    private static SchematicElectrical ElectricalRegion(double left,double right){
        var center=(left+right)/2;
        return new((int)Math.Round(center-ElectricalW/2,MidpointRounding.AwayFromZero),ElectricalTop,ElectricalW,ElectricalH);
    }

    /// <summary>
    /// Lämmitys- ja kerupiirin kiinnityskohdat.
    ///
    /// Piirit laskeutuvat kylmäainepiirin alle, joten ne eivät leikkaa putkistoa.
    /// </summary>
    private static SchematicHydronic HydronicAnchors(double evapX,double evapY,double condX,double condY,double lowestY){
        var evapOutY=evapY+108;var evapInY=evapY+52;
        var condOutX=condX+Boxes["condenser"].W+34;var condOutY=condY+108;var condInY=condY+52;
        var supplyY=Math.Max(evapOutY,condOutY)+230;
        var returnY=Math.Max(supplyY+168,lowestY+96);
        return new(evapX-34,evapOutY,evapX-34,evapInY,evapX,condOutX,condOutY,condOutX,condInY,condX+Boxes["condenser"].W,supplyY,returnY);
    }

    /// <summary>
    /// Yhden laitteen piirikaavio.
    ///
    /// Höyrystin vasemmalla, kompressori keskellä ja lauhdutin oikealla.
    /// </summary>
    private static SchematicLayout Single(List<CircuitNode> nodes){
        var evapNode=nodes.First(n=>n.Kind=="evaporator");
        var compNode=nodes.First(n=>n.Kind=="compressor");
        var condNode=nodes.First(n=>n.Kind=="condenser");
        var suctionInline=Order(nodes.Where(n=>n.Leg=="suction"&&n.Kind!="compressor"));
        var liquidInline=Order(nodes.Where(n=>n.Leg=="liquid"));

        var evapBox=Boxes["evaporator"];var condBox=Boxes["condenser"];var compBox=Boxes["compressor"];var valveBox=Boxes["expansion_valve"];

        var evapX=SideMargin;
        var evapRight=evapX+evapBox.W;
        var suctionRun=Math.Max(suctionInline.Count>0?250:168,Slot(suctionInline));
        var compX=evapRight+suctionRun;
        var dischargeStart=compX+compBox.W;
        var condX=dischargeStart+DischargeRun;
        var liquidNeed=Math.Max(300,Slot(liquidInline)+48);
        double Span()=>(condX+condBox.OutX)-(evapX+evapBox.InX);
        if(Span()<liquidNeed){
            var extra=liquidNeed-Span();
            compX+=extra/2;
            condX+=extra;
        }
        var width=condX+condBox.W+SideMargin;

        var evapY=PipeY-evapBox.OutY;
        var condY=PipeY-condBox.InY;
        var compY=PipeY-compBox.InY;

        var symbols=new List<SchematicSymbol>();
        var segments=new List<SchematicSegment>();
        var instruments=new List<SchematicInstrument>();

        symbols.Add(new(evapNode.Id,"evaporator",evapNode.Variant,evapX,evapY));
        symbols.Add(new(compNode.Id,"compressor",compNode.Variant,compX,compY));
        symbols.Add(new(condNode.Id,"condenser",condNode.Variant,condX,condY));

        // Osat asetetaan putken osuudelle: imupuolelle höyrystimen ja
        // kompressorin väliin, nestelinjalle lauhduttimelta höyrystimeen.
        void PlaceInline(List<CircuitNode> part,double x0,double x1,double centerY){
            if(part.Count==0)return;
            var usable=x1-x0;
            var step=usable/part.Count;
            for(var index=0;index<part.Count;index++){
                var box=Boxes[part[index].Kind];
                var center=x0+step*(index+.5);
                symbols.Add(new(part[index].Id,part[index].Kind,part[index].Variant,center-box.W/2,centerY-box.InY));
            }
        }
        PlaceInline(suctionInline,evapRight+16,compX-16,PipeY);
        var liquidLeft=evapX+evapBox.InX+84;
        var liquidRight=condX+condBox.OutX-28;
        PlaceInline(liquidInline.AsEnumerable().Reverse().ToList(),liquidLeft,liquidRight,BottomY);

        var evapOutX=evapX+evapBox.OutX;
        var compInX=compX+compBox.InX;
        var compOutX=compX+compBox.OutX;
        var condInX=condX+condBox.InX;
        var condOutX=condX+condBox.OutX;var condOutY=condY+condBox.OutY;
        var evapInX=evapX+evapBox.InX;var evapInY=evapY+evapBox.InY;

        segments.Add(new(evapOutX,PipeY,compInX,PipeY,"low","end"));
        segments.Add(new(compOutX,PipeY,condInX,PipeY,"high","end"));
        segments.Add(new(condOutX,condOutY,condOutX,BottomY,"liquid","end"));
        segments.Add(new(condOutX,BottomY,evapInX,BottomY,"liquid","start"));
        segments.Add(new(evapInX,BottomY,evapInX,evapInY,"liquid","end"));

        // Painemittarit ovat oman lämpönvaihtimensa yläpuolella.
        var evapCenter=evapX+evapBox.W/2;
        var condCenter=condX+condBox.W/2;
        instruments.Add(new("p-low","pressure","p_low_barg",evapCenter,GaugeY,"low",null));
        instruments.Add(new("p-high","pressure","p_high_barg",condCenter,GaugeY,"high",null));

        // Imuputken lämpötila mitataan mahdollisimman lähelle höyrystintä.
        var suctionFilter=symbols.FirstOrDefault(s=>s.Kind=="suction_filter");
        var suctionProbeX=suctionFilter!=null&&suctionFilter.X<evapOutX+90
            ?Math.Min(compInX-52,suctionFilter.X+Boxes["suction_filter"].W+34)
            :evapOutX+58;
        instruments.Add(new("t-suction","temperature","t_suction_c",suctionProbeX,PipeY,"low","below"));
        instruments.Add(new("t-discharge","temperature","t_discharge_c",(compOutX+condInX)/2,PipeY,"high","above"));

        // Nestelinjan lämpötila mitataan paisuntaventtiilin yläpuolelta.
        var valve=symbols.FirstOrDefault(s=>s.Kind=="expansion_valve");
        var liquidPlaced=symbols.Where(s=>liquidInline.Any(n=>n.Id==s.Id)).OrderBy(s=>s.X).ToList();
        var valveIndex=valve==null?-1:liquidPlaced.FindIndex(s=>s.Id==valve.Id);
        var upstream=valveIndex>=0&&valveIndex+1<liquidPlaced.Count?liquidPlaced[valveIndex+1]:null;
        var liquidProbeX=valve!=null&&upstream!=null
            ?(valve.X+valveBox.W+upstream.X)/2
            :valve!=null?valve.X+valveBox.W+42:(liquidLeft+liquidRight)/2;
        instruments.Add(new("t-liquid","temperature","t_liquid_c",liquidProbeX,BottomY,"liquid","below"));
        if(valve!=null){
            // Paisuntaventtiilin jälkeen mitattu lämpötila istuu nestelinjalla
            // venttiilin ja höyrystimen nousuputken välissä.
            instruments.Add(new("t-expansion-out","temperature","t_expansion_out_c",(evapInX+valve.X)/2,BottomY,"liquid","below"));
        }

        var hydronic=HydronicAnchors(evapX,evapY,condX,condY,BottomY);
        return new(){
            Width=width,
            Height=Math.Max(hydronic.ReturnY+40,BottomY+120),
            Symbols=symbols,
            Segments=segments,
            Instruments=instruments,
            Hydronic=hydronic,
            Electrical=ElectricalRegion(evapCenter,condCenter)};
    }

    /// <summary>
    /// Keskuskoneikon piirikaavio.
    ///
    /// Höyrystimet vasemmalla, kompressorit pystyrivissä keskellä ja lauhdutin
    /// oikealla. Yhteinen imuputki eli rake kiertää kompressorikolonnin ja
    /// nestelinja kulkee koko piirin alapuolella.
    /// </summary>
    private static SchematicLayout Rack(List<CircuitNode> nodes){
        var compressors=Order(nodes.Where(n=>n.Kind=="compressor"));
        var evaporators=Order(nodes.Where(n=>n.Kind=="evaporator"));
        var condensers=Order(nodes.Where(n=>n.Kind=="condenser"));
        var valves=Order(nodes.Where(n=>n.Kind=="expansion_valve"));
        var cond=condensers.FirstOrDefault();
        var compBox=Boxes["compressor"];var evapBox=Boxes["evaporator"];var condBox=Boxes["condenser"];var valveBox=Boxes["expansion_valve"];

        var evapXs=evaporators.Select((_,index)=>Margin+index*(evapBox.W+EvapGap)).ToList();
        var evapRight=evapXs.Count>0?evapXs[^1]+evapBox.W:Margin+evapBox.W;
        var suctionX=evapRight+SuctionPipe;
        var compX=suctionX+SuctionColumnGap;
        var dischargeX=compX+compBox.W+DischargeColumnGap;
        var condX=dischargeX+CondenserGap;
        var width=condX+condBox.W+Margin;

        var evapY=ContentY;
        var condY=ContentY;
        var evapOutY=evapY+evapBox.H/2;
        var compTopY=ContentY+CompTopGap;
        var compYs=compressors.Select((_,index)=>compTopY+index*CompStep).ToList();
        var compCenters=compYs.Select(y=>y+compBox.H/2).ToList();
        var compBottom=compCenters.Count>0?compCenters[^1]+compBox.H/2:evapY;

        // Höyrystimen ulostuloputket: oikeanpuoleisin on ylimpänä, jolloin
        // putket eivät leikkaa toisiaan.
        var outletYs=evaporators.Select((_,index)=>OutletTop+(evaporators.Count-1-index)*OutletStep).ToList();
        var outletXs=evapXs.Select(x=>x+evapBox.W).ToList();

        // Yhteinen imuputki eli rake kiertää koko kompressorikolonnin. Sen
        // alaosaan tehdään oma mittauspura, jossa rakeen lämpötila mitataan.
        var suctionTops=compCenters.Concat(outletYs).ToList();
        var suctionTop=suctionTops.Count>0?suctionTops.Min():evapY;
        var suctionBottom=suctionTops.Count>0?suctionTops.Max():evapY;
        var headerProbeY=suctionBottom+HeaderStub;

        // Nestelinja kulkee koko piirin alapuolella.
        var liquidY=Math.Max(Math.Max(compBottom,outletYs.Count>0?outletYs[0]:evapOutY),headerProbeY+66)+LiquidGap;

        var symbols=new List<SchematicSymbol>();
        var segments=new List<SchematicSegment>();
        var instruments=new List<SchematicInstrument>();

        // Höyrystimet vasemmalla. Kunkin ulostulo laskeutuu omaan putkeensa ja
        // kulkee yhteiseen imuputkeen eli rakeen.
        for(var index=0;index<evaporators.Count;index++){
            var node=evaporators[index];
            var x=evapXs[index];
            symbols.Add(new(node.Id,node.Kind,node.Variant,x,evapY));
            var outX=outletXs[index];
            segments.Add(new(outX,evapOutY,outX,outletYs[index],"low","end"));
            segments.Add(new(outX,outletYs[index],suctionX,outletYs[index],"low","end"));
        }

        // Rake jatkuu alaosassa omana mittauspuruna.
        segments.Add(new(suctionX,suctionTop,suctionX,headerProbeY,"low","none"));

        // Kompressorit pystyrivissä: kukin imee yhteisestä imuputkesta ja purkaa
        // oman kuumakaasunsa yhteiseen kuumakaasuputkeen.
        for(var index=0;index<compressors.Count;index++){
            var node=compressors[index];
            var y=compYs[index];
            var center=compCenters[index];
            symbols.Add(new(node.Id,node.Kind,node.Variant,compX,y));
            segments.Add(new(suctionX,center,compX,center,"low","end"));
            segments.Add(new(compX+compBox.W,center,dischargeX,center,"high","end"));
        }

        // Yhteinen kuumakaasuputki nousee lauhduttimen tuloon.
        var condInY=condY+condBox.H/2;
        if(cond!=null){
            symbols.Add(new(cond.Id,cond.Kind,cond.Variant,condX,condY));
            segments.Add(new(dischargeX,condInY,condX,condInY,"high","end"));
        }
        if(compressors.Count>0){
            segments.Add(new(dischargeX,condInY,dischargeX,compCenters[^1],"high","end"));
        }

        // Nestelinja: lauhduttimen ulostulo laskeutuu alas, kulkee venttiileille
        // ja nousee kunkin höyrystimen tuloon.
        var condOutX=condX+condBox.W/2;
        var condOutY=cond!=null?condY+condBox.H:condInY;
        if(cond!=null&&evaporators.Count>0){
            segments.Add(new(condOutX,condOutY,condOutX,liquidY,"liquid","end"));
            segments.Add(new(condOutX,liquidY,evapXs[0],liquidY,"liquid","start"));
        }
        for(var index=0;index<evaporators.Count;index++){
            var x=evapXs[index];
            // Nousuputki nousee höyrystimen vasemman alakulman kohdalle ja
            // kulkee kanteen tuloon.
            var riserX=x+24;
            var inletX=x+evapBox.W/2;
            var inletY=evapY+evapBox.H;
            segments.Add(new(riserX,liquidY,riserX,inletY,"liquid","end"));
            segments.Add(new(riserX,inletY,inletX,inletY,"liquid","end"));
        }
        // Paisuntaventtiili istuu nestelinjalla heti höyrystimen tuloa
        // edeltävän nousuputken kohdalla.
        for(var index=0;index<valves.Count;index++){
            var node=valves[index];
            var evap=index<evaporators.Count?evaporators[index]:null;
            var x=evap!=null?evapXs[index]+evapBox.W/2-valveBox.W-46:Margin+index*(valveBox.W+EvapGap);
            symbols.Add(new(node.Id,node.Kind,node.Variant,x,liquidY-valveBox.H/2));
        }

        // Mittarit: paineet omassa vyöhykkeessään ylhäällä, lämpötilat piirin
        // putkilla.
        var gaugeX=(evapXs.Count>0?evapXs[0]:Margin)+evapBox.W/2;
        instruments.Add(new("p-low","pressure","p_low_barg",gaugeX,GaugeY,"low",null));
        instruments.Add(new("p-high","pressure","p_high_barg",condX+condBox.W/2,GaugeY,"high",null));

        for(var index=0;index<evaporators.Count;index++){
            // Höyrystimen ulostuloputken mittari: heti putken alkua kohti
            // imuputkea.
            instruments.Add(new($"t-evap-outlet-{index+1}","temperature",$"evap_outlet_{index+1}_c",outletXs[index]+44,outletYs[index],"low","below"));
            // Höyrystimen imuputken mittari: yhteiseltä imuputkelta tulevalla
            // putkella.
            instruments.Add(new($"t-suction-{index+1}","temperature",index==0?"t_suction_c":$"t_suction_{index+1}_c",suctionX-70,outletYs[index],"low","below"));
        }
        for(var index=0;index<compressors.Count;index++){
            // Kukin kompressori mittaa oman kuumakaasunsa omasta putkestaan.
            instruments.Add(new($"t-discharge-{index+1}","temperature",index==0?"t_discharge_c":$"t_discharge_{index+1}_c",compX+compBox.W+40,compCenters[index],"high","above"));
        }
        if(compressors.Count>0&&evaporators.Count>0){
            // Yhteisen imuputken eli rakeen lämpötila mitataan konehuoneen
            // imuputken alaosasta.
            instruments.Add(new("t-suction-header","temperature","t_suction_header_c",suctionX,headerProbeY,"low","below"));
        }
        if(evaporators.Count>0){
            instruments.Add(new("t-liquid","temperature","t_liquid_c",suctionX-120,liquidY,"liquid","below"));
        }

        var hydronic=HydronicAnchors(evapXs.Count>0?evapXs[0]:Margin,evapY,condX,condY,liquidY);
        return new(){
            Width=width,
            Height=Math.Max(hydronic.ReturnY+40,liquidY+120),
            Symbols=symbols,
            Segments=segments,
            Instruments=instruments,
            Hydronic=hydronic,
            Electrical=ElectricalRegion(gaugeX,condX+condBox.W/2)};
    }
}
