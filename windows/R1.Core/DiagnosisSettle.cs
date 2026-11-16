namespace R1.Core;

/// <summary>
/// Diagnoosin vakautuminen käynnistyksen jälkeen.
///
/// Laskenta ja mittarit näkyvät heti. Toiminnallisia vikoja sekä
/// tulistuksen, alijäähdytyksen ja lämpötilaeron huomautuksia ei näytetä,
/// ennen kuin käynti on kestänyt vähintään kymmenen minuuttia ja paineet
/// sekä imu- ja nestelinjan lämpötilat ovat pysyneet kynnyksen sisällä
/// viimeiset kolme minuuttia. Jos ohjelma avataan koneen jo käydessä,
/// kymmenen minuutin käyntiaikaa ei vaadita, koska käynnistystä ei nähty.
/// </summary>
public static class DiagnosisSettle {
    /// <summary>Paineen sallittu vaihtelu vakausikkunassa (bar).</summary>
    public const double PressureBandBar=0.2;
    /// <summary>Lämpötilan sallittu vaihtelu vakausikkunassa (K).</summary>
    public const double TemperatureBandK=1.0;
    /// <summary>Vähimmäiskäynti, kun seisonta-käynti-siirtymä nähtiin.</summary>
    public static readonly TimeSpan MinimumRun=TimeSpan.FromMinutes(10);
    /// <summary>Jakso, jolta arvojen on oltava vakaita.</summary>
    public static readonly TimeSpan StableWindow=TimeSpan.FromMinutes(3);
    public readonly record struct Point(DateTimeOffset At,double? LowBar,double? HighBar,double? SuctionC,double? LiquidC);
    public readonly record struct Verdict(bool Ready,int MinutesLeft) {
        public string? Note=>Ready||MinutesLeft<=0?null:$"Kone käynnistyi – arvot vakautuvat, diagnoosi alkaa noin {MinutesLeft} min kuluttua";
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
    /// <summary>
    /// Ratkaisee, saako diagnoosit näyttää.
    /// </summary>
    /// <param name="points">Käynnissä olon näytteet, vanhin ensin.</param>
    /// <param name="now">nykyhetki</param>
    /// <param name="running">onko kone nyt käynnissä</param>
    /// <param name="requireMinimumRun">nähtiinkö siirtymä seisonta-käynti</param>
    /// <param name="runStartedAt">siirtymän aika, jos se nähtiin</param>
    public static Verdict Judge(IReadOnlyList<Point> points,DateTimeOffset now,bool running,bool requireMinimumRun,DateTimeOffset? runStartedAt) {
        if(!running)return new(false,0);
        var oldest=points.Count==0?now:points[0].At;
        var observed=now-oldest;
        var window=points.Where(p=>p.At>=now-StableWindow).ToList();
        var stable=observed>=StableWindow&&BandOk(window);
        var runAge=runStartedAt is {} started?now-started:observed;
        var runOk=!requireMinimumRun||runAge>=MinimumRun;
        if(stable&&runOk)return new(true,0);
        var remainRun=requireMinimumRun&&runAge<MinimumRun?MinimumRun-runAge:TimeSpan.Zero;
        var remainStable=stable?TimeSpan.Zero:observed>=StableWindow?StableWindow:StableWindow-observed;
        var remain=remainRun>remainStable?remainRun:remainStable;
        var minutes=(int)Math.Ceiling(remain.TotalMinutes-1e-9);
        return new(false,Math.Max(1,minutes));
    }
    private static bool BandOk(IReadOnlyList<Point> window) {
        if(window.Count==0)return false;
        var low=Span(window.Select(p=>p.LowBar));
        var high=Span(window.Select(p=>p.HighBar));
        var suction=Span(window.Select(p=>p.SuctionC));
        var liquid=Span(window.Select(p=>p.LiquidC));
        if(low==null&&high==null)return false;
        if(suction==null&&liquid==null)return false;
        return Within(low,PressureBandBar)&&Within(high,PressureBandBar)&&Within(suction,TemperatureBandK)&&Within(liquid,TemperatureBandK);
    }
    /// <summary>Null, jos sarjaa ei ole mitattu. Muuten suurin miinus pienin.</summary>
    private static double? Span(IEnumerable<double?> values) {
        double? min=null,max=null;
        foreach(var value in values) {
            if(value is not {} n||!double.IsFinite(n))continue;
            min=min is {} lo?Math.Min(lo,n):n;
            max=max is {} hi?Math.Max(hi,n):n;
        }
        return min is {} a&&max is {} b?b-a:null;
    }
    private static bool Within(double? span,double band)=>span==null||span.Value<band;
}
