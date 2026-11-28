namespace R1.Core;

/// <summary>
/// Arvioitu nestevirtaama kylmäainetehosta ja nesteen lämpötilaerosta.
///
/// V = Q / (cp · ρ · ΔT). Höyrystimellä Q on laskettu massavirrasta
/// ja entalpioista (cooling_capacity_kw). Lauhduttimella Q = kylmäteho +
/// mitattu sähköteho, kun sähköteho on olemassa. Sähkötehoa ei keksitä.
/// Virtaamalla ei ole mittaria.
/// </summary>
public static class EstimatedFlow {
    /// <summary>Tätä pienempi lämpötilaero ei riitä arvioon.</summary>
    public const double MinDeltaK=1;
    /// <summary>Tätä pienempi lämpötilaero merkitään heikosti luotettavaksi.</summary>
    public const double ReliableDeltaK=3;

    /// <summary>Arvioitu virtaama l/min.</summary>
    public sealed record Result(double LitresPerMinute,double CapacityKw,double DeltaK,bool LowReliability) {
        /// <summary>Sama virtaama l/s.</summary>
        public double LitresPerSecond=>LitresPerMinute/60.0;
    }

    /// <summary>Lauhduttimen teho: kylmäteho + mitattu sähköteho. Ilman sähkötehoa arviota ei tehdä.</summary>
    public static double? CondCapacityKw(double? coolingKw,double? electricalKw)
        =>coolingKw is >0 && electricalKw is >0 ? coolingKw.Value+electricalKw.Value : null;

    /// <summary>Nestevirtaama, kun teho ja lämpötilaero ovat tiedossa.</summary>
    public static Result? Liquid(string? medium,double? inC,double? outC,double? capacityKw,MediumOverride? ov=null) {
        if(medium==null||MediumTable.IsAir(medium)) return null;
        if(inC is not {} tin || outC is not {} tout || !double.IsFinite(tin) || !double.IsFinite(tout)) return null;
        var delta=Math.Abs(tin-tout);
        if(delta<MinDeltaK) return null;
        if(capacityKw is not >0) return null;
        var props=MediumTable.For(medium,ov);
        if(!(props.Cp>0)||!(props.Density>0)) return null;
        var litresPerMinute=capacityKw.Value*60000.0/(props.Density*props.Cp*delta);
        if(!double.IsFinite(litresPerMinute)||litresPerMinute<=0) return null;
        return new(litresPerMinute,capacityKw.Value,delta,delta<ReliableDeltaK);
    }

    /// <summary>Miksi arviota ei voitu laskea, kun käsinarvoa ei ole.</summary>
    public static string? MissingReason(string? medium,double? inC,double? outC,double? capacityKw,bool condSide=false,bool hasElectricalPower=false) {
        if(medium==null||MediumTable.IsAir(medium)) return null;
        if(inC is not {} tin || outC is not {} tout || !double.IsFinite(tin) || !double.IsFinite(tout) || Math.Abs(tin-tout)<MinDeltaK)
            return "Arviota ei saatu: lämpötilaero puuttuu tai on alle 1 K.";
        if(capacityKw is not >0) {
            if(condSide && !hasElectricalPower)
                return "Arviota ei saatu: lauhduttimen tehoa ei ole. Sähkötehoa ei keksitä tähän arvioon.";
            return "Arviota ei saatu: kylmäaineen massavirtaa ei ole. Sähkötehoa ei käytetä tähän arvioon.";
        }
        return "Arviota ei saatu.";
    }
}
