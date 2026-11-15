using System.Text.Json;

namespace R1.Core;

/// <summary>
/// Väliaineen korjausarvot projektista (medium_overrides).
///
/// Korjausarvot ylittävät väliaineen oletusarvot. Puuttuva sarake ei kaata
/// projektin lukea, joten tyhjä korjaus on normaali tilanne.
/// </summary>
public sealed record MediumOverride(double? GlycolPct = null, double? Cp = null, double? Density = null) {
    /// <summary>Lukee korjausarvot projektin JSON-rivistä.</summary>
    public static MediumOverride? Parse(JsonElement? element) {
        if(element is not {} e || e.ValueKind!=JsonValueKind.Object) return null;
        double? Num(string key)=>e.TryGetProperty(key,out var v)&&v.ValueKind==JsonValueKind.Number&&v.TryGetDouble(out var n)&&double.IsFinite(n)?n:null;
        var pct=Num("glycol_pct");var cp=Num("cp");var density=Num("density");
        if(pct==null&&cp==null&&density==null) return null;
        return new(pct,cp,density);
    }
    /// <summary>Onko pitoisuus tai lämmökapasiteetti tiedossa (vaikuttaa toleranssiin).</summary>
    public bool Known=>GlycolPct!=null||Cp!=null;
}

/// <summary>Korjausarvot molemmille puolille.</summary>
public sealed record MediumOverrides(MediumOverride? Evap = null, MediumOverride? Cond = null) {
    /// <summary>Oletus: ei korjauksia.</summary>
    public static readonly MediumOverrides Default=new();
    /// <summary>Lukee korjausarvot projektin JSON-rivistä.</summary>
    public static MediumOverrides Parse(JsonElement? element) {
        if(element is not {} e || e.ValueKind!=JsonValueKind.Object) return Default;
        return new(MediumOverride.Parse(e.TryGetProperty("evap",out var evap)?evap:null),
                   MediumOverride.Parse(e.TryGetProperty("cond",out var cond)?cond:null));
    }
    /// <summary>Korjausarvot puolelle ("evap" tai "cond").</summary>
    public MediumOverride? For(string side)=>side=="cond"?Cond:Evap;
}

/// <summary>Väliaineen lämpökapasiteetti (kJ/kg·K) ja tiheys (kg/m³).</summary>
public sealed record MediumProperties(double Cp, double Density, double? ConcentrationPct = null);

/// <summary>
/// Väliaineen ominaisuudet: sama taulukko kuin verkkosovelluksessa.
///
/// Taulukko on sama kaikilla alustoilla, jotta lämpöteho on sama luku
/// mittausasemalla, verkkosovelluksessa ja tablettisovelluksessa.
/// </summary>
public static class MediumTable {
    /// <summary>Glykoliseoksen oletuspitoisuus (%).</summary>
    public const double GlycolDefaultPct=40;
    /// <summary>Keruuliouksen oletuspitoisuus (%).</summary>
    public const double BrineDefaultPct=28;
    /// <summary>Onko puoli ilmaa (tai suora kylmäaine-ilma).</summary>
    public static bool IsAir(string? side)=>side is "air" or "direct";
    /// <summary>Väliaineen ominaisuudet puolelle ja sen korjausarvoille.</summary>
    public static MediumProperties For(string? side, MediumOverride? o = null) {
        var cp=4.186;var density=998.0;double? pct=null;
        if(side=="glycol"||side=="brine") {
            var fallback=side=="glycol"?GlycolDefaultPct:BrineDefaultPct;
            var slope=side=="glycol"?0.012:0.014;
            var densitySlope=side=="glycol"?1.1:-1.3;
            pct=o?.GlycolPct??fallback;
            cp=4.186-slope*pct.Value;
            density=998+densitySlope*pct.Value;
        } else if(IsAir(side)) { cp=1.006; density=1.2; }
        if(o?.Cp is {} c && c>0) cp=c;
        if(o?.Density is {} d && d>0) density=d;
        return new(cp,density,pct);
    }
}
