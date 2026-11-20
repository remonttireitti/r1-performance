using System.Globalization;
using System.Text.Json;
namespace R1.Core;
/// <summary>Tiiveys- ja tyhjiöintikokeen oma arvio, ei kylmäpiirin suorituslaskentaa.</summary>
public static class PressureTest {
    public const double AtmosphereBar=1.01325;
    /// <summary>
    /// Heltec WiFi LoRa 32 V4, firmware/pressure, env heltec_v4.
    /// ADC: ADS1015, 12-bittinen, I2C 0x48, PGA ±4,096 V.
    /// Tulosrekisteri on tasattu vasemmalle; 1 LSB pinnalla = 4,096 V / 2048 = 2 mV.
    /// Jako 10 kΩ / 20 kΩ (ADC näkee 2/3): anturijännitteen LSB = 2 mV / (2/3) = 3 mV.
    /// Carel SPKT00B6P0, 0…45 barg, ratiometrinen 10–90 % 5 V:n syötöstä.
    /// Suhteen LSB 5 V:llä = 3 mV / 5 V = 0,0006.
    /// Paineen LSB = 0,0006 / 0,80 × 45 bar = 0,03375 bar = 33,75 mbar.
    /// Nykyisessä firmwareessa matala- ja korkeapaine käyttävät samaa 45 bar aluetta.
    /// </summary>
    public const double AdcLsbBar=0.03375;
    /// <summary>Sallittu lämpötilakorjattu lasku anturin kohinan/erottelukyvyn mukaan.</summary>
    public const int ToleranceLsb=2;
    /// <summary>2 × 33,75 mbar = 67,5 mbar = 0,0675 bar.</summary>
    public const double MaxDropBar=AdcLsbBar*ToleranceLsb;
    public const int MinDurationSeconds=300;
    public const double TargetVacuumMbar=1.0;
    public const int HoldSeconds=60;
    public const double MoistureMbar=50.0;
    public static readonly string[] TempKeys=["t_suction_c","t_discharge_c","t_expansion_out_c","t_liquid_c"];
    public enum Kind { Tightness, Vacuum }
    public enum Verdict { Pass, Fail, Incomplete, Moisture }
    public sealed record Channels(bool Low,bool High);
    public sealed record ChannelBaseline(double? Pressure,double? Temperature,string? At);
    public sealed record Baseline(ChannelBaseline? Low,ChannelBaseline? High,string? At,double? Temperature);
    public sealed record Sample(long TMillis,double? PLowBarG=null,double? PHighBarG=null,double? VacuumMbar=null,double? TSuctionC=null,double? TDischargeC=null,double? TExpansionOutC=null,double? TLiquidC=null);
    public sealed record ChannelResult(string Channel,string Label,double? CurrentBarG,double? StartBarG,double? DeviationBar,double? RawChangeBar,double? CorrectedChangeBar,double? RateBarPerHour,double? DeltaTempK,double MaxDropBar,Verdict Verdict);
    public sealed record Result(Verdict Verdict,string Label,string Summary,IReadOnlyList<string> Notes,double? DurationSeconds,IReadOnlyList<ChannelResult> Channels);
    public static Kind? KindOf(string? projectKind)=>projectKind=="tightness"?Kind.Tightness:projectKind=="vacuum"?Kind.Vacuum:(Kind?)null;
    public static bool IsTestKind(string? projectKind)=>KindOf(projectKind)!=null;
    public static Channels ParseChannels(JsonElement row) {
        if(!TryObject(row,"test_pressure_channels",out var obj))return new(true,false);
        var low=Flag(obj,"low",true);
        var high=Flag(obj,"high",false);
        return !low && !high ? new(true,false) : new(low,high);
    }
    public static Dictionary<string,string> ParseLabels(JsonElement row) {
        var result=new Dictionary<string,string>();
        if(!TryObject(row,"test_sensor_labels",out var obj))return result;
        foreach(var key in TempKeys) {
            if(obj.TryGetProperty(key,out var value) && value.ValueKind==JsonValueKind.String) {
                var text=value.GetString()?.Trim();
                if(!string.IsNullOrEmpty(text))result[key]=text;
            }
        }
        return result;
    }
    public static string LabelFor(string key,IReadOnlyDictionary<string,string>? labels) {
        if(labels!=null && labels.TryGetValue(key,out var text) && !string.IsNullOrWhiteSpace(text))return text.Trim();
        return key switch {
            "t_suction_c"=>"Imuputki",
            "t_discharge_c"=>"Kuumakaasu",
            "t_expansion_out_c"=>"Paisuntaventtiilin jälkeen",
            "t_liquid_c"=>"Nestelinja",
            _=>key
        };
    }
    public static Baseline? ParseBaseline(JsonElement? value) {
        if(value is not {} element || element.ValueKind!=JsonValueKind.Object)return null;
        var nestedLow=Channel(element,"low");
        var legacy=nestedLow==null && (Has(element,"pressure") || Has(element,"at"))
            ? new ChannelBaseline(Number(element,"pressure"),Number(element,"temperature"),Text(element,"at"))
            : nestedLow;
        var high=Channel(element,"high");
        var at=legacy?.At ?? high?.At ?? Text(element,"at");
        if(legacy==null && high==null && at==null)return null;
        return new(legacy,high,at,Number(element,"temperature"));
    }
    public static Baseline? ParseBaselineFromProject(JsonElement row)=>
        row.TryGetProperty("test_baseline",out var value) ? ParseBaseline(value) : null;
    public static double? DurationSeconds(Baseline? baseline,long endMs) {
        var startIso=baseline?.Low?.At ?? baseline?.High?.At ?? baseline?.At;
        var start=ParseTime(startIso);
        if(start==null)return null;
        return Math.Max((endMs-start.Value)/1000.0,0);
    }
    public static double? VacuumMbarFromGauge(double? vacuumBarG)=>
        vacuumBarG is {} value && double.IsFinite(value) ? (value+AtmosphereBar)*1000.0 : null;
    public static Dictionary<string,object?> BuildBaseline(Kind kind,Channels channels,string at,double? pLowBarG,double? pHighBarG,double? vacuumMbar,double? temperature) {
        var baseline=new Dictionary<string,object?>{["at"]=at};
        if(temperature!=null)baseline["temperature"]=temperature;
        if(kind==Kind.Vacuum || channels.Low) {
            var pressure=kind==Kind.Vacuum ? vacuumMbar : pLowBarG;
            var low=new Dictionary<string,object?>{["at"]=at};
            if(pressure!=null)low["pressure"]=pressure;
            if(temperature!=null)low["temperature"]=temperature;
            baseline["low"]=low;
        }
        if(kind==Kind.Tightness && channels.High) {
            var high=new Dictionary<string,object?>{["at"]=at};
            if(pHighBarG!=null)high["pressure"]=pHighBarG;
            if(temperature!=null)high["temperature"]=temperature;
            baseline["high"]=high;
        }
        return baseline;
    }
    public static bool IsComplete(Baseline? baseline,Kind kind,Channels channels) {
        if(baseline==null)return false;
        if(kind==Kind.Vacuum)return baseline.Low?.Pressure!=null;
        if(channels.Low && baseline.Low?.Pressure==null)return false;
        if(channels.High && baseline.High?.Pressure==null)return false;
        return true;
    }
    public static Dictionary<string,object?> MergeFirstReadings(Baseline? existing,Kind kind,Channels channels,string at,double? pLowBarG,double? pHighBarG,double? vacuumMbar,double? temperature) {
        var startAt=existing?.At ?? at;
        var mean=existing?.Temperature ?? temperature;
        var lowPressure=existing?.Low?.Pressure ?? (kind==Kind.Vacuum ? vacuumMbar : pLowBarG);
        var highPressure=existing?.High?.Pressure ?? pHighBarG;
        return BuildBaseline(kind,channels,startAt,kind==Kind.Vacuum ? null : lowPressure,highPressure,kind==Kind.Vacuum ? lowPressure : null,mean);
    }
    public static double? MeanTemperature(Sample sample) {
        var values=new[]{sample.TSuctionC,sample.TDischargeC,sample.TExpansionOutC,sample.TLiquidC}.Where(v=>v is {} n && double.IsFinite(n)).Select(v=>v!.Value).ToArray();
        return values.Length==0 ? null : values.Average();
    }
    public static string VerdictLabel(Kind kind,Verdict verdict)=>kind==Kind.Vacuum
        ? verdict switch { Verdict.Pass=>"Pitää",Verdict.Fail=>"Vuoto",Verdict.Moisture=>"Kosteus",_=>"Ei vielä arvioitavissa" }
        : verdict switch { Verdict.Pass=>"Tiivis",Verdict.Fail=>"Ei tiivis",_=>"Ei vielä arvioitavissa" };
    public static Result Evaluate(Kind kind,IReadOnlyList<Sample> samples,Baseline? baseline,Channels channels,long? nowMs=null) {
        var end=samples.Count>0 ? samples[^1].TMillis : (nowMs ?? DateTimeOffset.UtcNow.ToUnixTimeMilliseconds());
        var duration=DurationSeconds(baseline,end);
        return kind==Kind.Vacuum ? EvaluateVacuum(samples,baseline,duration) : EvaluateTightness(samples,baseline,channels,duration);
    }
    public static Sample FromPayload(long tMillis,IReadOnlyDictionary<string,double?> payload)=>new(
        tMillis,
        payload.GetValueOrDefault("p_low_barg"),
        payload.GetValueOrDefault("p_high_barg"),
        payload.GetValueOrDefault("vacuum_mbar"),
        payload.GetValueOrDefault("t_suction_c"),
        payload.GetValueOrDefault("t_discharge_c"),
        payload.GetValueOrDefault("t_expansion_out_c"),
        payload.GetValueOrDefault("t_liquid_c")
    );
    static Result EvaluateTightness(IReadOnlyList<Sample> samples,Baseline? baseline,Channels channels,double? duration) {
        var startMs=ParseTime(baseline?.Low?.At ?? baseline?.High?.At ?? baseline?.At);
        List<Sample> series;
        if(startMs!=null) {
            var filtered=samples.Where(s=>s.TMillis>=startMs.Value).ToList();
            series=filtered.Count>0 ? filtered : samples.ToList();
        } else series=samples.ToList();
        var selected=new List<string>();
        if(channels.Low)selected.Add("low");
        if(channels.High)selected.Add("high");
        var results=selected.Select(channel=>EvaluateChannel(channel,series,channel=="low"?baseline?.Low:baseline?.High,duration)).ToList();
        var notes=new List<string>();
        var temps=series.Select(MeanTemperature).OfType<double>().ToList();
        double? deltaTempK=temps.Count>=2 ? temps[^1]-temps[0] : null;
        notes.Add(FormatDeltaTemp(deltaTempK)+".");
        foreach(var item in results) {
            if(item.RawChangeBar==null && item.CorrectedChangeBar==null)continue;
            var parts=new List<string>();
            if(item.RawChangeBar is {} raw)parts.Add("raaka muutos "+FormatChange(raw,"mbar"));
            if(item.CorrectedChangeBar is {} corr)parts.Add("lämpötilakorjattu muutos "+FormatChange(corr,"mbar"));
            if(item.RateBarPerHour is {} rate)parts.Add(FormatChange(rate,"mbar/h"));
            notes.Add($"{item.Label}: {string.Join(", ",parts)}.");
        }
        notes.Add(ToleranceLabel()+".");
        if(duration!=null && duration<MinDurationSeconds)
            notes.Add($"Mittaus kesti vain {Format(duration,0)} s, luotettava arvio vaatii vähintään {MinDurationSeconds} s.");
        var verdict=results.Any(r=>r.Verdict==Verdict.Fail) ? Verdict.Fail
            : results.Count==0 || results.Any(r=>r.Verdict==Verdict.Incomplete) ? Verdict.Incomplete
            : Verdict.Pass;
        var changeText=string.Join(", ",results.Where(r=>r.CorrectedChangeBar!=null).Select(r=>$"{r.Label} {FormatChange(r.CorrectedChangeBar!.Value,"mbar")}"));
        var summary=verdict switch {
            Verdict.Pass=>"Tiiveyskoe hyväksyttävissä"+(changeText.Length>0?": lämpötilakorjattu muutos "+changeText:"")+". "+ToleranceLabel()+".",
            Verdict.Fail=>$"Tiiveyskoe ei hyväksy: lämpötilakorjattu muutos {(changeText.Length>0?changeText:"—")} ylittää sallitun laskun. "+ToleranceLabel()+".",
            _=>duration==null ? "Aloita tallennus, jotta tiiveyskoe voidaan arvioida." : $"Tiiveyskoetta ei voitu vielä arvioida ({Format(duration,0)} s)."
        };
        return new(verdict,VerdictLabel(Kind.Tightness,verdict),summary,notes,duration,results);
    }
    static ChannelResult EvaluateChannel(string channel,IReadOnlyList<Sample> series,ChannelBaseline? start,double? duration) {
        var label=channel=="low"?"Matalapaine":"Korkeapaine";
        double? current=series.Count==0 ? null : channel=="low" ? series[^1].PLowBarG : series[^1].PHighBarG;
        double? startBarG=start?.Pressure ?? (series.Count==0 ? null : channel=="low" ? series[0].PLowBarG : series[0].PHighBarG);
        var deviation=current!=null && startBarG!=null ? current-startBarG : null;
        var temps=series.Select(MeanTemperature).OfType<double>().ToList();
        double? deltaTempK=temps.Count>=2 ? temps[^1]-temps[0] : null;
        if(startBarG==null || current==null || duration==null || series.Count<2)
            return new(channel,label,current,startBarG,deviation,deviation,null,null,deltaTempK,MaxDropBar,Verdict.Incomplete);
        var startAbs=startBarG.Value+AtmosphereBar;
        var endAbs=current.Value+AtmosphereBar;
        var corrected=temps.Count>=2 ? endAbs*((temps[0]+273.15)/(temps[^1]+273.15)) : endAbs;
        var correctedChange=corrected-startAbs;
        var hours=duration.Value/3600.0;
        var rate=hours>0 ? correctedChange/hours : 0.0;
        var verdict=duration<MinDurationSeconds ? Verdict.Incomplete : -correctedChange>MaxDropBar ? Verdict.Fail : Verdict.Pass;
        return new(channel,label,current,startBarG,current-startBarG,current-startBarG,correctedChange,rate,deltaTempK,MaxDropBar,verdict);
    }
    static Result EvaluateVacuum(IReadOnlyList<Sample> samples,Baseline? baseline,double? duration) {
        var startMs=ParseTime(baseline?.Low?.At ?? baseline?.At);
        var series=samples
            .Where(s=>startMs==null || s.TMillis>=startMs.Value)
            .Select(s=>s.VacuumMbar is {} mbar && double.IsFinite(mbar) ? (s.TMillis,mbar) : ((long,double)?)null)
            .OfType<(long At,double Mbar)>()
            .ToList();
        if(series.Count==0 && startMs!=null)
            series=samples.Select(s=>s.VacuumMbar is {} mbar && double.IsFinite(mbar) ? (s.TMillis,mbar) : ((long,double)?)null).OfType<(long,double)>().ToList();
        if(series.Count==0)
            return new(Verdict.Incomplete,VerdictLabel(Kind.Vacuum,Verdict.Incomplete),"Ei käyttökelpoisia alipainemittauksia. Tarkista, että Teston alipainemittari on yhdistetty.",Array.Empty<string>(),duration,Array.Empty<ChannelResult>());
        var start=series[0].Mbar;
        var current=series[^1].Mbar;
        var lowest=series.Min(s=>s.Mbar);
        var notes=new List<string>();
        var reachedIndex=series.FindIndex(s=>s.Mbar<=TargetVacuumMbar);
        if(reachedIndex<0) {
            var verdict=lowest>MoistureMbar ? Verdict.Moisture : Verdict.Fail;
            if(lowest>MoistureMbar)notes.Add($"Tyhjennys jäi yli {MoistureMbar:0} mbar tasolle – järjestelmässä on ilmaa tai kosteutta.");
            return new(verdict,VerdictLabel(Kind.Vacuum,verdict),$"Tyhjennystavoitetta ({Format(TargetVacuumMbar,0)} mbar) ei saavutettu – syvin tyhjennys {Format(lowest)} mbar.",notes,duration,Array.Empty<ChannelResult>());
        }
        var reachedAt=series[reachedIndex].At;
        var holdSec=0.0;
        for(var index=reachedIndex;index<series.Count;index++) {
            if(series[index].Mbar>TargetVacuumMbar)break;
            holdSec=(series[index].At-reachedAt)/1000.0;
        }
        var afterHold=series[^1].Mbar;
        var rose=afterHold>lowest*1.05+0.5;
        if(rose)notes.Add($"Paine nousi tyhjennyksen aikana ({Format(lowest)} → {Format(afterHold)} mbar) – tarkista vuodot ja kuivuus.");
        if(holdSec<HoldSeconds) {
            notes.Add($"Tavoitetaso saavutettiin, mutta sitä ei pidetty tarpeeksi ({Format(holdSec,0)} s / {HoldSeconds} s).");
            var verdict=rose ? Verdict.Fail : Verdict.Incomplete;
            var summary=rose
                ? $"Alipaine ei pysynyt: paine nousi {Format(lowest)} → {Format(afterHold)} mbar."
                : $"Tavoitetaso saavutettiin, mutta pidätys on kesken ({Format(holdSec,0)} s / {HoldSeconds} s).";
            return new(verdict,VerdictLabel(Kind.Vacuum,verdict),summary,notes,duration,Array.Empty<ChannelResult>());
        }
        if(rose)
            return new(Verdict.Fail,VerdictLabel(Kind.Vacuum,Verdict.Fail),$"Alipaine ei pysynyt: paine nousi {Format(lowest)} → {Format(afterHold)} mbar.",notes,duration,Array.Empty<ChannelResult>());
        return new(Verdict.Pass,VerdictLabel(Kind.Vacuum,Verdict.Pass),$"Tyhjennys pitää: {Format(lowest)} mbar pidätetty {Format(holdSec,0)} s. Nykyinen {Format(current)} mbar, lähtö {Format(start)} mbar.",notes,duration,Array.Empty<ChannelResult>());
    }
    static ChannelBaseline? Channel(JsonElement obj,string key) {
        if(!obj.TryGetProperty(key,out var value) || value.ValueKind!=JsonValueKind.Object)return null;
        var pressure=Number(value,"pressure");
        var temperature=Number(value,"temperature");
        var at=Text(value,"at");
        return pressure==null && temperature==null && at==null ? null : new(pressure,temperature,at);
    }
    static bool TryObject(JsonElement row,string key,out JsonElement obj) {
        obj=default;
        if(!row.TryGetProperty(key,out var value) || value.ValueKind!=JsonValueKind.Object)return false;
        obj=value;return true;
    }
    static bool Flag(JsonElement obj,string key,bool fallback) {
        if(!obj.TryGetProperty(key,out var value))return fallback;
        return value.ValueKind switch {
            JsonValueKind.True=>true,
            JsonValueKind.False=>false,
            _=>fallback
        };
    }
    static bool Has(JsonElement obj,string key)=>obj.TryGetProperty(key,out _);
    static double? Number(JsonElement obj,string key) {
        if(!obj.TryGetProperty(key,out var value))return null;
        if(value.ValueKind==JsonValueKind.Number && value.TryGetDouble(out var number) && double.IsFinite(number))return number;
        if(value.ValueKind==JsonValueKind.String && double.TryParse(value.GetString(),NumberStyles.Float,CultureInfo.InvariantCulture,out var parsed) && double.IsFinite(parsed))return parsed;
        return null;
    }
    static string? Text(JsonElement obj,string key)=>obj.TryGetProperty(key,out var value) && value.ValueKind==JsonValueKind.String ? value.GetString() : null;
    static long? ParseTime(string? value) {
        if(string.IsNullOrWhiteSpace(value))return null;
        return DateTimeOffset.TryParse(value,CultureInfo.InvariantCulture,DateTimeStyles.RoundtripKind,out var time)
            ? time.ToUnixTimeMilliseconds()
            : null;
    }
    public static string FormatSignedQuantity(double value,int digits,string unit) {
        var abs=Math.Abs(value).ToString("0."+new string('0',digits),CultureInfo.GetCultureInfo("fi-FI"));
        if(value>0)return "+"+abs+" "+unit;
        if(value<0)return "−"+abs+" "+unit;
        return abs+" "+unit;
    }
    public static string FormatChange(double valueBar,string unit,int digits=1) {
        var quantity=FormatSignedQuantity(valueBar*1000,digits,unit);
        var kind=valueBar>0?"nousu":valueBar<0?"lasku":null;
        return kind==null?quantity:$"{quantity} ({kind})";
    }
    public static string FormatDeltaTemp(double? deltaTempK)=>
        deltaTempK is {} value && double.IsFinite(value) ? "ΔT "+FormatSignedQuantity(value,1,"K") : "ΔT ei mitattu";
    public static string ToleranceLabel()=>$"Sallittu lasku {Format(MaxDropBar*1000,1)} mbar ({ToleranceLsb} LSB)";
    static string Format(double? value,int digits=2) {
        if(value==null || !double.IsFinite(value.Value))return "—";
        return value.Value.ToString("0."+new string('#',digits),CultureInfo.GetCultureInfo("fi-FI"));
    }
}
