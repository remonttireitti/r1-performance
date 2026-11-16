namespace R1.Core;

/// <summary>
/// Diagnoosin vakautuminen käynnistyksen jälkeen.
///
/// Vakaus on trendi, ei vaihteluväli. Kahden minuutin ikkuna jaetaan
/// minuutin puolikkaisiin. Puolikkaiden keskiarvojen ero saa olla paineessa
/// enintään 0,3 bar tai 3 % painetasosta, kumpi on suurempi, ja lämpötiloissa
/// 1 K. Heilunta keskiarvon ympärillä, kuten ulkolauhduttimen puhallin,
/// ei estä diagnoosia. Käynnistyksen jälkeen odotetaan vähintään 3 min.
/// Viiden minuutin jälkeen diagnoosi näytetään aina. Jos trendi ei ole
/// vakaa, mukana on huomautus. Jos käynnistystä ei nähty, kolmen minuutin
/// vähimmäiskäyntiä ei vaadita.
/// </summary>
public static class DiagnosisSettle {
    /// <summary>Paineen trendiraja (bar), kun se on suurempi kuin 3 %.</summary>
    public const double PressureTrendBar=0.3;
    /// <summary>Paineen trendiraja osuutena painetasosta.</summary>
    public const double PressureTrendFraction=0.03;
    /// <summary>Lämpötilan trendiraja (K).</summary>
    public const double TemperatureTrendK=1.0;
    /// <summary>Vähimmäiskäynti, kun seisonta-käynti-siirtymä nähtiin.</summary>
    public static readonly TimeSpan MinimumRun=TimeSpan.FromMinutes(3);
    /// <summary>Tämän jälkeen diagnoosi näytetään, vaikka trendi liikkuisi.</summary>
    public static readonly TimeSpan MaxWait=TimeSpan.FromMinutes(5);
    /// <summary>Trendi-ikkuna. Puolikkaat ovat minuutin mittaisia.</summary>
    public static readonly TimeSpan StableWindow=TimeSpan.FromMinutes(2);
    public const string IndicativeText="arvot heiluvat – diagnoosi suuntaa antava";
    public readonly record struct Point(DateTimeOffset At,double? LowBar,double? HighBar,double? SuctionC,double? LiquidC);
    public readonly record struct Verdict(bool Ready,int MinutesLeft,bool Indicative) {
        public string? Note=>Ready||MinutesLeft<=0?null:$"Kone käynnistyi – arvot vakautuvat, diagnoosi alkaa noin {MinutesLeft} min kuluttua";
        public string? IndicativeNote=>Ready&&Indicative?IndicativeText:null;
    }
    /// <summary>Onko huomautus diagnoosi, joka odottaa vakautumista.</summary>
    public static bool IsHeldBack(Assessment item) {
        if(item.Kind=="functional")return true;
        var title=item.Title??"";
        return title.StartsWith("Tulistus",StringComparison.Ordinal)
            ||title.StartsWith("Alijäähdytys",StringComparison.Ordinal)
            ||title.StartsWith("Lauhtumis",StringComparison.Ordinal)
            ||title.StartsWith("Painesuhde",StringComparison.Ordinal)
            ||title.StartsWith("Höyrystimen",StringComparison.Ordinal)
            ||title.StartsWith("Lauhduttimen",StringComparison.Ordinal)
            ||title.StartsWith("Kylmäainetta",StringComparison.Ordinal)
            ||title.StartsWith("Energiatasapaino",StringComparison.Ordinal)
            ||title.StartsWith("Puolten energiatasapaino",StringComparison.Ordinal)
            ||title.StartsWith("Lämmön tuotanto",StringComparison.Ordinal)
            ||title.Contains("virtaama tai lämpötilaero",StringComparison.OrdinalIgnoreCase)
            ||(item.Explanation??"").Contains("virtaama tai lämpötilaero",StringComparison.OrdinalIgnoreCase);
    }
    /// <summary>Paineen sallittu keskiarvoero: 0,3 bar tai 3 % painetasosta.</summary>
    public static double PressureLimit(double level)=>Math.Max(PressureTrendBar,Math.Abs(level)*PressureTrendFraction);
    /// <summary>
    /// Ratkaisee, saako diagnoosit näyttää.
    /// </summary>
    /// <param name="points">Käynnissä olon näytteet, vanhin ensin.</param>
    /// <param name="now">nykyhetki</param>
    /// <param name="running">onko kone nyt käynnissä</param>
    /// <param name="requireMinimumRun">nähtiinkö siirtymä seisonta-käynti</param>
    /// <param name="runStartedAt">siirtymän aika, jos se nähtiin</param>
    public static Verdict Judge(IReadOnlyList<Point> points,DateTimeOffset now,bool running,bool requireMinimumRun,DateTimeOffset? runStartedAt) {
        if(!running)return new(false,0,false);
        var oldest=points.Count==0?now:points[0].At;
        var clock=requireMinimumRun&&runStartedAt is {} started?started:oldest;
        var age=now-clock;
        var stable=TrendOk(points,now);
        var runOk=!requireMinimumRun||age>=MinimumRun;
        if(age>=MaxWait)return new(true,0,!stable);
        if(stable&&runOk)return new(true,0,false);
        var untilRun=requireMinimumRun&&age<MinimumRun?MinimumRun-age:TimeSpan.Zero;
        var untilWindow=age<StableWindow?StableWindow-age:TimeSpan.Zero;
        var untilGate=untilRun>untilWindow?untilRun:untilWindow;
        var untilCap=MaxWait-age;
        var remain=untilGate>TimeSpan.Zero?untilGate:untilCap;
        if(remain>untilCap)remain=untilCap;
        var minutes=(int)Math.Ceiling(remain.TotalMinutes-1e-9);
        return new(false,Math.Max(1,minutes),false);
    }
    /// <summary>Onko kahden minuutin ikkunan trendi tasainen.</summary>
    public static bool TrendOk(IReadOnlyList<Point> points,DateTimeOffset now) {
        var start=now-StableWindow;
        var mid=now-StableWindow/2;
        if(!points.Any(p=>p.At>=start&&p.At<mid)||!points.Any(p=>p.At>=mid&&p.At<=now))return false;
        bool? Pressure(Func<Point,double?> pick)=>Series(points,start,mid,now,pick,true);
        bool? Temperature(Func<Point,double?> pick)=>Series(points,start,mid,now,pick,false);
        var low=Pressure(p=>p.LowBar);
        var high=Pressure(p=>p.HighBar);
        var suction=Temperature(p=>p.SuctionC);
        var liquid=Temperature(p=>p.LiquidC);
        if(low==null&&high==null)return false;
        if(suction==null&&liquid==null)return false;
        return low!=false&&high!=false&&suction!=false&&liquid!=false;
    }
    /// <summary>Null, jos sarjaa ei ole. False, jos puolikkaiden keskiarvot erkanevat.</summary>
    private static bool? Series(IReadOnlyList<Point> points,DateTimeOffset start,DateTimeOffset mid,DateTimeOffset now,Func<Point,double?> pick,bool pressure) {
        var first=Mean(points.Where(p=>p.At>=start&&p.At<mid).Select(pick));
        var second=Mean(points.Where(p=>p.At>=mid&&p.At<=now).Select(pick));
        if(first==null&&second==null)return null;
        if(first==null||second==null)return false;
        var delta=Math.Abs(first.Value-second.Value);
        var limit=pressure?PressureLimit((first.Value+second.Value)/2):TemperatureTrendK;
        return delta<limit;
    }
    private static double? Mean(IEnumerable<double?> values) {
        double sum=0;var count=0;
        foreach(var value in values) {
            if(value is not {} n||!double.IsFinite(n))continue;
            sum+=n;count++;
        }
        return count==0?null:sum/count;
    }
}
