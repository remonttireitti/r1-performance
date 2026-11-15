namespace R1.Core;

/// <summary>Putken piste.</summary>
public sealed record SchematicPoint(double X,double Y);
/// <summary>
/// Kaavion symbolin sijainti (vasen yläkulma kaavion koordinaateissa).
///
/// Orientation kertoo asennuksen suunnan: "vertical" kääntää paisuntaventtiilin
/// pystysuuntaiseksi, jolloin kylmäaine nousee suoraan venttiilin läpi
/// höyrystimeen.
/// </summary>
public sealed record SchematicSymbol(string Id,string Kind,string? Variant,double X,double Y,string? Orientation=null);
/// <summary>
/// Putki: yksi tai useampi suora osa.
///
/// Putket piirtyvät yhtenä viivana, joten kulmat liittyvät toisiinsa eikä
/// putkien väliin jää aukkoa.
///
/// Flow kertoo virtaussuunnan nuolen paikan: "end" piirtää nuolen putken
/// viimeisessä pisteessä, "start" ensimmäisessä ja "none" jätää nuolen pois.
/// </summary>
public sealed record SchematicPath(IReadOnlyList<SchematicPoint> Points,string Tone,string Flow);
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
    /// <summary>Putket.</summary>
    public IReadOnlyList<SchematicPath> Paths{get;init;}=Array.Empty<SchematicPath>();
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
/// kompressori tai höyrystin pystyriviseksi keskuskoneikoksi, jossa yhteinen
/// imuputki kulkee vaakasuunnassa höyrystinten yläpuolella.
/// </summary>
public static class SchematicLayoutEngine {
    /// <summary>Symbolin koko ja putken liitännät (sama kuin webissä).</summary>
    private sealed record Box(double W,double H,double InX,double InY,double OutX,double OutY);
    private static readonly Dictionary<string,Box> Boxes=new(){
        ["compressor"]=new(72,72,0,36,72,36),
        ["evaporator"]=new(136,156,136,156,136,78),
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
    /// <summary>
    /// Höyrystinten väli.
    ///
    /// Väliin mahtuu kunkin höyrystimen vaakasuuntainen ulostuloputki, sen
    /// nousuputki ja mittarilaatikko, joten yhden höyrystimen ulostuloputki ei
    /// kierrä toisen höyrystimen ohi.
    /// </summary>
    private const double EvapGap=200;
    /// <summary>
    /// Imupuutaras etäisyys höyrystimen oikeasta reunasta.
    ///
    /// Vaakasuuntainen ulostuloputki on tämän pitkä, jotta sen päällä on tilaa
    /// mittarilaatikolle. Laatikko istuu putken päällä eikä putken päässä, joten
    /// putki ei näytä haarautuvan mittauspisteeseen.
    /// </summary>
    private const double RiserGap=150;
    /// <summary>Kompressorien pystyrivin väli.</summary>
    private const double CompStep=104;
    /// <summary>Imurungon ja kompressorikolonnin väli.</summary>
    private const double SuctionColumnGap=140;
    /// <summary>Kompressorikolonnin ja kuumakaasukolonnin väli.</summary>
    private const double DischargeColumnGap=160;
    /// <summary>Kuumakaasukolonnin ja lauhduttimen väli.</summary>
    private const double CondenserGap=100;
    /// <summary>
    /// Yhteisen imuputken vaakasuuntainen runko.
    ///
    /// Runko kulkee höyrystinten yläpuolella. Jokainen höyrystin liittyy siihen
    /// omalla haarallaan, joka muodostaa näkyvän T-haaran.
    /// </summary>
    private const double SuctionHeaderY=192;
    /// <summary>
    /// Imurungon etäisyys viimeisestä höyrystimestä.
    ///
    /// Runko laskeutuu vasta viimeisen höyrystimen nousuputken oikealta puolelta.
    /// Väli on suurempi kuin nousuputken etäisyys, muuten pystyrunko leikkaisi
    /// höyrystimen vaakasuuntaisen ulostuloputken.
    /// </summary>
    private const double SuctionTrunkGap=190;
    /// <summary>
    /// Kylmäainepiirin ja lämmitys- ja kerupiirin väli.
    ///
    /// Vesipiirit piirtyvät kylmäainepiirin alle, joten nestelinja ei jää
    /// piirien taakse piiloon. Väli on mitattava niiden mittarilaatikoiden ja
    /// käyttäjän antamien nimien vuoksi: nestelinjan lämpötilalaatikko roikkuu
    /// putken alapuolella ja sen nimi heti laatikon alla. Vesipiirin yläreunan on
    /// jäätävä niiden alle, muuten lämmityspiirin otsikko osuu laatikon päälle.
    /// </summary>
    private const double HydronicClearance=120;
    /// <summary>Nestelinjan etäisyys piirin alimmasta osasta.</summary>
    private const double LiquidGap=60;
    /// <summary>Kompressorikolonnin alkukorkeus.</summary>
    private const double CompTopGap=90;
    /// <summary>
    /// Kuivaimen ja nestelinjan väli.
    ///
    /// Kuivain on yhteinen: se istuu yhteisellä nestelinjalla heti
    /// lauhduttimen jälkeen, ennen kuin linja haarautuu höyrystimille.
    /// </summary>
    private const double DrierGap=24;
    /// <summary>
    /// Magneettiventtiilin ja paisuntaventtiilin väli.
    ///
    /// Jokaisella höyrystimmellä on oma magneettiventtiili heti ennen
    /// paisuntaventtiiliä, joten höyrystimet voi sulkea erikseen.
    /// </summary>
    private const double SolenoidGap=16;
    /// <summary>Paisuntaventtiilin ja höyrystimen tuloaukon väli.</summary>
    private const double ValveClearance=40;
    /// <summary>Yhden laitteen kaavion vaakasuuntaiset mitat.</summary>
    private const double SideMargin=168;
    /// <summary>Yhden laitteen kylmäainelinjan korkeus.</summary>
    private const double PipeY=318;
    /// <summary>Yhden laitteen nestelinjan korkeus.</summary>
    private const double BottomY=PipeY+230;
    /// <summary>Kuumakaasuputken pituus kompressorin ja lauhduttimen välillä.</summary>
    private const double DischargeRun=156;
    /// <summary>Paisuntaventtiilin ja höyrystimen tuloaukon väli yhden laitteen kaaviossa.</summary>
    private const double ValveClearanceSingle=54;
    /// <summary>
    /// Mittarilaatikon puolileveys.
    ///
    /// Laatikko on 80 px leveä, mutta käsinarvon kanssa 108 px. Molemmat
    /// muodot mahtuvat näkyviin, kun mittari pysyy tämän verran kaukana
    /// putken mutkasta ja muista osista.
    /// </summary>
    private const double ProbeBoxHalf=54;
    /// <summary>
    /// Nestelinjan mittarille varattu tila.
    ///
    /// Mittari ei saa istua nestelinjan mutkassa: siellä mittarin johto
    /// jatkaisi pystysuuntaista putkea alaspäin ja mutka näyttäisi silti
    /// rikkinäiseltä. Siksi mutkan ja linjan ensimmäisen venttiilin väliin
    /// varataan oma tila mittarilaatikolle.
    /// </summary>
    private const double LiquidProbeSlot=ProbeBoxHalf*2+16;
    /// <summary>Sähkölaatikon leveys.</summary>
    private const double ElectricalW=252;
    /// <summary>Sähkölaatikon korkeus.</summary>
    private const double ElectricalH=92;
    /// <summary>Sähkölaatikon yläreunan korkeus.</summary>
    private const double ElectricalTop=40;
    /// <summary>Pystysuuntainen paisuntaventtiilin leveys.</summary>
    public const double ValveVerticalW=52;
    /// <summary>Pystysuuntainen paisuntaventtiilin korkeus.</summary>
    public const double ValveVerticalH=68;
    /// <summary>Pystysuuntainen magneettiventtiilin leveys.</summary>
    public const double SolenoidVerticalW=58;
    /// <summary>Pystysuuntainen magneettiventtiilin korkeus.</summary>
    public const double SolenoidVerticalH=64;
    /// <summary>Pystysuuntainen magneettiventtiilin putken keskikohta.</summary>
    public const double SolenoidVerticalPortX=40;

    /// <summary>Symbolin koko (sama kuin webissä).</summary>
    public static (double W,double H) SymbolSize(string kind)=>kind switch {
        "compressor"=>(72,72),"evaporator"=>(136,156),"condenser"=>(136,156),"expansion_valve"=>(68,52),
        "solenoid"=>(64,58),"receiver"=>(52,86),"filter_drier"=>(74,40),"suction_filter"=>(68,36),_=>(0,0)};
    /// <summary>
    /// Symbolin koko asennuksen mukaan.
    ///
    /// Pystysuunnassa oleva paisuntaventtiili on käännetty, joten sen koko on
    /// vaihdettu. Samoin pystysuuntainen magneettiventtiili: portit ovat
    /// pystysuunnassa putken keskellä.
    /// </summary>
    public static (double W,double H) SymbolSize(string kind,string? orientation)=>
        kind=="expansion_valve"&&orientation=="vertical"?(ValveVerticalW,ValveVerticalH)
        :kind=="solenoid"&&orientation=="vertical"?(SolenoidVerticalW,SolenoidVerticalH)
        :SymbolSize(kind);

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
    /// Vesipiirit piirtyvät aina kylmäainepiirin alapuolelle, joten nestelinja
    /// ei jää niiden taakse piiloon.
    /// </summary>
    private static SchematicHydronic HydronicAnchors(double evapX,double evapY,double condX,double condY,double lowestY){
        var evapOutY=evapY+108;var evapInY=evapY+52;
        var condOutX=condX+Boxes["condenser"].W+34;var condOutY=condY+108;var condInY=condY+52;
        var supplyY=Math.Max(Math.Max(evapOutY,condOutY)+260,lowestY+HydronicClearance);
        var returnY=Math.Max(supplyY+168,lowestY+96);
        return new(evapX-34,evapOutY,evapX-34,evapInY,evapX,condOutX,condOutY,condOutX,condInY,condX+Boxes["condenser"].W,supplyY,returnY);
    }

    /// <summary>
    /// Yhden laitteen piirikaavio.
    ///
    /// Höyrystin vasemmalla, kompressori keskellä ja lauhdutin oikealla.
    /// Paisuntaventtiili istuu pystyssä heti höyrystimen tuloaukon alapuolella.
    /// </summary>
    private static SchematicLayout Single(List<CircuitNode> nodes){
        var evapNode=nodes.First(n=>n.Kind=="evaporator");
        var compNode=nodes.First(n=>n.Kind=="compressor");
        var condNode=nodes.First(n=>n.Kind=="condenser");
        var valveNode=nodes.FirstOrDefault(n=>n.Kind=="expansion_valve");
        var suctionInline=Order(nodes.Where(n=>n.Leg=="suction"&&n.Kind!="compressor"));
        // Paisuntaventtiili ei enää osu nestelinjalle vaan se istuu pystyssä
        // höyrystimen alapuolella.
        var liquidInline=Order(nodes.Where(n=>n.Leg=="liquid"&&n.Kind!="expansion_valve"));

        var evapBox=Boxes["evaporator"];var condBox=Boxes["condenser"];var compBox=Boxes["compressor"];
        // Pystysuuntainen venttiili: tulo alhaalla, lähtö ylhäällä.
        var valveBox=new Box(ValveVerticalW,ValveVerticalH,ValveVerticalW/2,ValveVerticalH,ValveVerticalW/2,0);

        var evapX=SideMargin;
        var evapRight=evapX+evapBox.W;
        var suctionRun=Math.Max(suctionInline.Count>0?250:168,Slot(suctionInline));
        var compX=evapRight+suctionRun;
        var dischargeStart=compX+compBox.W;
        var condX=dischargeStart+DischargeRun;
        var liquidNeed=Math.Max(300,Slot(liquidInline)+48+LiquidProbeSlot);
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
        var paths=new List<SchematicPath>();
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
        var liquidLeft=evapX+evapBox.InX+84+LiquidProbeSlot;
        var liquidRight=condX+condBox.OutX-28;
        var liquidParts=liquidInline.AsEnumerable().Reverse().ToList();
        PlaceInline(liquidParts,liquidLeft,liquidRight,BottomY);

        var evapOutX=evapX+evapBox.OutX;
        var compInX=compX+compBox.InX;
        var compOutX=compX+compBox.OutX;
        var condInX=condX+condBox.InX;
        var condOutX=condX+condBox.OutX;var condOutY=condY+condBox.OutY;
        var evapInX=evapX+evapBox.InX;var evapInY=evapY+evapBox.InY;

        // Nestelinjan mittari ei saa istua mutkassa. Siellä mittarin johto
        // jatkaisi pystysuuntaista putkea alaspäin, jolloin mutka näyttäisi
        // silti rikkinäiseltä: putki jatkuisi alaspäin mittarilaatikkoon saakka.
        // Mittari sijoitetaan vaakasuuntaiselle nestelinjalle mutkan ja linjan
        // ensimmäisen venttiilin väliin, jossa se mittaa nestelinjaa juuri
        // ennen paisuntaventtiiliä.
        var liquidStep=(liquidRight-liquidLeft)/Math.Max(1,liquidParts.Count);
        var firstPartLeft=liquidParts.Count>0
            ?liquidLeft+liquidStep*.5-Boxes[liquidParts[0].Kind].W/2
            :liquidRight;
        var probeMinX=evapInX+ProbeBoxHalf+8;
        var probeMaxX=firstPartLeft-ProbeBoxHalf-8;
        // Jos vapaata tilaa ei ole, mittari siirtyy mutkan vasemmalle puolelle.
        // Silti se ei osu putkeen eikä linjan venttiiliin.
        var liquidProbeX=probeMaxX>probeMinX
            ?(int)Math.Round((probeMinX+probeMaxX)/2,MidpointRounding.AwayFromZero)
            :(int)Math.Round(evapInX-ProbeBoxHalf-8,MidpointRounding.AwayFromZero);

        // Paisuntaventtiili istuu pystyssä heti höyrystimen tuloaukon alapuolella.
        var valveTop=evapInY+ValveClearanceSingle;
        var valveBottom=valveTop+valveBox.H;

        paths.Add(new(new[]{new SchematicPoint(evapOutX,PipeY),new SchematicPoint(compInX,PipeY)},"low","end"));
        paths.Add(new(new[]{new SchematicPoint(compOutX,PipeY),new SchematicPoint(condInX,PipeY)},"high","end"));
        paths.Add(new(new[]{
            new SchematicPoint(condOutX,condOutY),
            new SchematicPoint(condOutX,BottomY),
            new SchematicPoint(evapInX,BottomY),
            new SchematicPoint(evapInX,valveBottom)},"liquid","start"));
        paths.Add(new(new[]{new SchematicPoint(evapInX,valveTop),new SchematicPoint(evapInX,evapInY)},"liquid","end"));
        if(valveNode!=null){
            symbols.Add(new(valveNode.Id,"expansion_valve",valveNode.Variant,evapInX-valveBox.W/2,valveTop,"vertical"));
        }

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

        // Nestelinjan lämpötila mitataan vaakasuuntaiselta linjalta heti ennen
        // paisuntaventtiiliä. Laatikko piirtyy linjan alapuolelle, jolloin
        // mittarin johto ei jatka pystysuuntaista putkea alaspäin.
        instruments.Add(new("t-liquid","temperature","t_liquid_c",liquidProbeX,BottomY,"liquid","below"));

        // Paisuntaventtiilin jälkeinen lämpötila mitataan venttiilin ja
        // höyrystimen väliseltä putkelta.
        if(valveNode!=null){
            instruments.Add(new("t-expansion-out","temperature","t_expansion_out_c",evapInX,evapInY,"liquid","below"));
        }

        var hydronic=HydronicAnchors(evapX,evapY,condX,condY,BottomY);
        return new(){
            Width=width,
            Height=Math.Max(hydronic.ReturnY+40,BottomY+120),
            Symbols=symbols,
            Paths=paths,
            Instruments=instruments,
            Hydronic=hydronic,
            Electrical=ElectricalRegion(evapCenter,condCenter)};
    }

    /// <summary>
    /// Keskuskoneikon piirikaavio.
    ///
    /// Piiri on rakennettu niin, ettei yksikään putki leikkaa toista:
    ///
    ///   - vasemmalla höyrystimet vaakarivissä. Kunkin höyrystimen ulostulosta
    ///     nousee oma imupuutaransa, joka liittyy yhteiseen vaakasuuntaiseen
    ///     imurunkoon,
    ///   - imurunko jatkuu oikealle ja laskeutuu kompressorikolonnille. Runko
    ///     näyttää T-haaran kunkin höyrystimen kohdalla,
    ///   - keskellä kompressorit pystyrivissä ja oikealla lauhdutin,
    ///   - alhaalla nestelinja, joka nousee kunkin höyrystimen alle. Paisuntaventtiili
    ///     istuu pystyssä heti höyrystimen edessä.
    /// </summary>
    private static SchematicLayout Rack(List<CircuitNode> nodes){
        var compressors=Order(nodes.Where(n=>n.Kind=="compressor"));
        var evaporators=Order(nodes.Where(n=>n.Kind=="evaporator"));
        var condensers=Order(nodes.Where(n=>n.Kind=="condenser"));
        var valves=Order(nodes.Where(n=>n.Kind=="expansion_valve"));
        var solenoids=Order(nodes.Where(n=>n.Kind=="solenoid"));
        var drier=nodes.FirstOrDefault(n=>n.Kind=="filter_drier");
        var cond=condensers.FirstOrDefault();
        var compBox=Boxes["compressor"];var evapBox=Boxes["evaporator"];var condBox=Boxes["condenser"];
        var valveBox=new Box(ValveVerticalW,ValveVerticalH,ValveVerticalW/2,ValveVerticalH,ValveVerticalW/2,0);
        var solenoidBox=new Box(SolenoidVerticalW,SolenoidVerticalH,SolenoidVerticalPortX,SolenoidVerticalH,SolenoidVerticalPortX,0);

        // Vaakasuunta: höyrystimet vasemmalla, kompressorit pystyrivissä keskellä
        // ja lauhdutin oikealla.
        var evapXs=evaporators.Select((_,index)=>Margin+index*(evapBox.W+EvapGap)).ToList();
        var evapRight=evapXs.Count>0?evapXs[^1]+evapBox.W:Margin+evapBox.W;
        // Kunkin höyrystimen imupuutaras nousee oman höyrystimensä oikeasta
        // reunasta, joten se ei kierrä toisen höyrystimen ohi.
        var riserXs=evapXs.Select(x=>x+evapBox.W+RiserGap).ToList();
        var suctionX=evapRight+SuctionTrunkGap;
        var compX=suctionX+SuctionColumnGap;
        var dischargeX=compX+compBox.W+DischargeColumnGap;
        var condX=dischargeX+CondenserGap;
        var width=condX+condBox.W+Margin;

        // Pystysuunta: painemittarit ylhäällä, piiri niiden alla.
        var evapY=ContentY;
        var condY=ContentY;
        var evapOutY=evapY+evapBox.H/2;
        var evapInY=evapY+evapBox.H;
        var headerY=SuctionHeaderY;
        var compTopY=ContentY+CompTopGap;
        var compYs=compressors.Select((_,index)=>compTopY+index*CompStep).ToList();
        var compCenters=compYs.Select(y=>y+compBox.H/2).ToList();
        var compBottom=compCenters.Count>0?compCenters[^1]+compBox.H/2:evapY;
        var trunkBottom=compCenters.Count>0?compCenters[^1]:headerY;

        // Paisuntaventtiili istuu pystyssä heti höyrystimen tuloaukon alapuolella.
        var valveTop=evapInY+ValveClearance;
        var valveBottom=valveTop+valveBox.H;

        // Magneettiventtiili istuu pystyssä paisuntaventtiilin alapuolella: jokainen
        // höyrystin voidaan sulkea erikseen.
        var solenoidTop=valveBottom-SolenoidGap;
        var solenoidBottom=solenoidTop+solenoidBox.H;

        // Nestelinja kulkee koko piirin alapuolella. Lämmitys- ja kerupiiri
        // piirtyvät sen alle, joten nestelinja ei jää piirien taakse piiloon.
        var condOutX=condX+condBox.OutX;
        var condOutY=cond!=null?condY+condBox.H:condY+condBox.H/2;
        var liquidY=Math.Max(Math.Max(compBottom,evapInY),solenoidBottom)+LiquidGap;

        // Kuivain on yhteinen: se istuu yhteisellä nestelinjalla heti lauhduttimen
        // jälkeen, ennen kuin linja haarautuu kunkin höyrystimen haaralle.
        var drierBox=Boxes["filter_drier"];
        var drierX=condOutX-DrierGap-drierBox.W;
        var drierY=liquidY-drierBox.InY;

        var symbols=new List<SchematicSymbol>();
        var paths=new List<SchematicPath>();
        var instruments=new List<SchematicInstrument>();

        // Höyrystimet vasemmalla. Kunkin ulostulo nousee omaan imupuutaransa,
        // joka liittyy yhteiseen vaakasuuntaiseen imurunkoon.
        for(var index=0;index<evaporators.Count;index++){
            var node=evaporators[index];
            var x=evapXs[index];
            symbols.Add(new(node.Id,node.Kind,node.Variant,x,evapY));
            paths.Add(new(new[]{
                new SchematicPoint(x+evapBox.W,evapOutY),
                new SchematicPoint(riserXs[index],evapOutY),
                new SchematicPoint(riserXs[index],headerY)},"low","end"));
        }

        // Yhteinen imuputki eli rake: vaakasuuntainen runko kulkee höyrystinten
        // yläpuolella ja jatkuu oikealle kompressorikolonnille. Runko alkaa
        // ensimmäisen höyrystimen haarasta, joten sen vasen pää on kulma eikä
        // avoin pää. Pystyosu laskeutuu viimeisen kompressorin liitokseen.
        if(riserXs.Count>0){
            paths.Add(new(new[]{
                new SchematicPoint(riserXs[0],headerY),
                new SchematicPoint(suctionX,headerY),
                new SchematicPoint(suctionX,trunkBottom)},"low","none"));
        }

        // Kompressorit pystyrivissä: kukin imee yhteisestä imurungosta ja purkaa
        // oman kuumakaasunsa yhteiseen kuumakaasurunkoon.
        for(var index=0;index<compressors.Count;index++){
            var node=compressors[index];
            var y=compYs[index];
            var center=compCenters[index];
            symbols.Add(new(node.Id,node.Kind,node.Variant,compX,y));
            paths.Add(new(new[]{new SchematicPoint(suctionX,center),new SchematicPoint(compX,center)},"low","end"));
            paths.Add(new(new[]{new SchematicPoint(compX+compBox.W,center),new SchematicPoint(dischargeX,center)},"high","end"));
        }

        // Yhteinen kuumakaasuputki nousee lauhduttimen tuloon.
        var condInY=condY+condBox.H/2;
        if(cond!=null){
            symbols.Add(new(cond.Id,cond.Kind,cond.Variant,condX,condY));
            paths.Add(new(new[]{
                new SchematicPoint(dischargeX,trunkBottom),
                new SchematicPoint(dischargeX,condInY),
                new SchematicPoint(condX,condInY)},"high","end"));
        }

        // Nestelinja: lauhduttimen ulostulo laskeutuu alas, kulkee koko piirin
        // alapuolella ja nousee kunkin höyrystimen alle. Yhteinen kuivain istuu
        // linjalla heti lauhduttimen jälkeen, joten putki katkeaa sen kohdalla.
        if(cond!=null&&evaporators.Count>0){
            var liquidEndX=evapXs[0]+evapBox.InX;
            if(drier!=null){
                paths.Add(new(new[]{
                    new SchematicPoint(condOutX,condOutY),
                    new SchematicPoint(condOutX,liquidY),
                    new SchematicPoint(drierX+drierBox.W,liquidY)},"liquid","start"));
                paths.Add(new(new[]{
                    new SchematicPoint(drierX,liquidY),
                    new SchematicPoint(liquidEndX,liquidY)},"liquid","none"));
                symbols.Add(new(drier.Id,drier.Kind,drier.Variant,drierX,drierY));
            }else{
                paths.Add(new(new[]{
                    new SchematicPoint(condOutX,condOutY),
                    new SchematicPoint(condOutX,liquidY),
                    new SchematicPoint(liquidEndX,liquidY)},"liquid","start"));
            }
        }
        for(var index=0;index<evaporators.Count;index++){
            var inletX=evapXs[index]+evapBox.InX;
            var solenoid=index<solenoids.Count?solenoids[index]:null;
            if(solenoid!=null){
                // Kunkin höyrystimen haarassa on oma magneettiventtiili: kylmäaine
                // nousee magneettiventtiilin läpi paisuntaventtiiliin.
                paths.Add(new(new[]{new SchematicPoint(inletX,liquidY),new SchematicPoint(inletX,solenoidBottom)},"liquid","none"));
                paths.Add(new(new[]{new SchematicPoint(inletX,solenoidTop),new SchematicPoint(inletX,valveBottom)},"liquid","none"));
                symbols.Add(new(solenoid.Id,solenoid.Kind,solenoid.Variant,inletX-solenoidBox.InX,solenoidTop,"vertical"));
            }else{
                paths.Add(new(new[]{new SchematicPoint(inletX,liquidY),new SchematicPoint(inletX,valveBottom)},"liquid","none"));
            }
            paths.Add(new(new[]{new SchematicPoint(inletX,valveTop),new SchematicPoint(inletX,evapInY)},"liquid","end"));
        }
        // Paisuntaventtiili istuu pystyssä heti höyrystimen edessä.
        for(var index=0;index<valves.Count;index++){
            var node=valves[index];
            var x=index<evaporators.Count
                ?evapXs[index]+evapBox.InX-valveBox.W/2
                :Margin+index*(valveBox.W+EvapGap);
            symbols.Add(new(node.Id,node.Kind,node.Variant,x,valveTop,"vertical"));
        }

        // Mittarit: paineet omassa vyöhykkeessään ylhäällä, lämpötilat piirin
        // putkilla.
        var gaugeX=(evapXs.Count>0?evapXs[0]:Margin)+evapBox.W/2;
        instruments.Add(new("p-low","pressure","p_low_barg",gaugeX,GaugeY,"low",null));
        instruments.Add(new("p-high","pressure","p_high_barg",condX+condBox.W/2,GaugeY,"high",null));

        for(var index=0;index<evaporators.Count;index++){
            // Höyrystimen ulostuloputken mittari istuu vaakusuuntaisen putken
            // päällä. Mittarin johto ei saa jatkua pystyriserille, joten mittari
            // sijoitetaan putken keskelle eikä mutkaan.
            var outletProbeX=(int)Math.Round(evapXs[index]+evapBox.W+RiserGap/2,MidpointRounding.AwayFromZero);
            instruments.Add(new($"t-evap-outlet-{index+1}","temperature",$"evap_outlet_{index+1}_c",outletProbeX,evapOutY,"low","above"));
        }

        for(var index=0;index<compressors.Count;index++){
            // Kukin kompressori mittaa oman kuumakaasunsa omasta putkestaan.
            instruments.Add(new($"t-discharge-{index+1}","temperature",index==0?"t_discharge_c":$"t_discharge_{index+1}_c",compX+compBox.W+40,compCenters[index],"high","above"));
        }
        if(compressors.Count>0&&evaporators.Count>0){
            // Yhteisen imuputken eli rakeen lämpötila mitataan kompressorin
            // imupuolelta. Mittari istuu vaakusuuntaisen imuputken päällä heti
            // ensimmäisen kompressorin edessä, joten mittarin johto ei jatka
            // pystyrunkoa eikä laatikko osu kompressorin laatikkoon.
            var headerProbeX=(int)Math.Round(suctionX+SuctionColumnGap/2,MidpointRounding.AwayFromZero);
            instruments.Add(new("t-suction-header","temperature","t_suction_header_c",headerProbeX,compCenters[0],"low","above"));
        }
        if(evaporators.Count>0){
            // Nestelinjan lämpötila mitataan yhteiseltä linjalta heti kuivaimen
            // jälkeen. Laatikko piirtyy linjan yläpuolelle.
            instruments.Add(new("t-liquid","temperature","t_liquid_c",drierX-60,liquidY,"liquid","above"));
        }

        var hydronic=HydronicAnchors(evapXs.Count>0?evapXs[0]:Margin,evapY,condX,condY,liquidY);
        return new(){
            Width=width,
            Height=Math.Max(hydronic.ReturnY+40,liquidY+120),
            Symbols=symbols,
            Paths=paths,
            Instruments=instruments,
            Hydronic=hydronic,
            Electrical=ElectricalRegion(gaugeX,condX+condBox.W/2)};
    }
}
