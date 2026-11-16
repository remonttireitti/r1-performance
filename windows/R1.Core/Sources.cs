using System.Globalization;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace R1.Core;

public enum Kind { Unknown, Temperature, Pressure, Velocity, VolumeFlow, Humidity, DewPoint, Power, Energy, Current, Voltage, DirectCurrent, PowerFactor }
public record Channel(string Serial, string Model, string Name, string Raw, Kind Kind, double? Value, string Unit) {
    public string Key => Serial + "#" + Name;
    public string DefaultRole => Kind switch {
        Kind.Pressure => Name.Contains("Vacuum", StringComparison.OrdinalIgnoreCase) ? "VacuumPressure" : Model.Contains("549") ? "HighPressure" : "LowPressure",
        Kind.Velocity => "AirVelocity", Kind.VolumeFlow => "AirVolumeFlow", Kind.Humidity => "Humidity", Kind.DewPoint => "DewPoint", Kind.Power => "ElectricalPower", _ => "None"
    };
    /// <summary>
    /// Testo-pihdin sähkökanavan rooli, kun projektin mittari on testo.
    ///
    /// Virtakanavan oletusrooli on None, jotta pihti ei kytkeydy itsekseen
    /// muissa mittauksissa. Testo-mittarilla virta, teho, jännite ja
    /// tehokerroin kuuluvat sähkömittaukseen.
    /// </summary>
    public static string? TestoElectricalRole(Kind kind) => kind switch {
        Kind.Current => "ElectricalCurrent",
        Kind.Power => "ElectricalPower",
        Kind.Voltage => "ElectricalVoltage",
        Kind.PowerFactor => "ElectricalPowerFactor",
        _ => null
    };
}
public record LiveData(List<Channel> Channels, string? AppVersion) {
    public int ProbeCount => Channels.Select(c => c.Serial).Distinct().Count();
}
public static class Testo {
    public static LiveData Parse(string body) {
        using var json = JsonDocument.Parse(body);
        if(json.RootElement.ValueKind != JsonValueKind.Object) throw new FormatException("Teston vastaus ei ole JSON-objekti.");
        var channels = new List<Channel>(); string? version = null;
        foreach(var item in json.RootElement.EnumerateObject()) {
            if(item.Name == "AppVersion") { version = item.Value.ToString(); continue; }
            if(item.Value.ValueKind != JsonValueKind.Object || !item.Value.TryGetProperty("DeviceId", out var model)) continue;
            var serial = item.Value.TryGetProperty("Serial", out var s) ? s.ToString() : item.Name;
            foreach(var value in item.Value.EnumerateObject()) {
                if(value.Name is "Serial" or "DeviceId" || value.Value.ValueKind is JsonValueKind.Object or JsonValueKind.Array) continue;
                channels.Add(Measure(serial, model.ToString(), value.Name, value.Value.ToString()));
            }
        }
        return new(channels, version);
    }
    public static Kind KindOf(string name) {
        // Tehokerroin ennen tehoa: "PowerFactor" sisältää sanan "Power".
        if(name.Contains("PowerFactor",StringComparison.OrdinalIgnoreCase)) return Kind.PowerFactor;
        // Tasavirtapihtimittari ennen vaihtovirtapihtimittaria: "ClampCurrentDC".
        if(name.Contains("CurrentDC",StringComparison.OrdinalIgnoreCase)||name.Contains("DCClamp",StringComparison.OrdinalIgnoreCase)) return Kind.DirectCurrent;
        foreach(var k in new[]{Kind.Temperature,Kind.Pressure,Kind.Velocity,Kind.VolumeFlow,Kind.DewPoint,Kind.Humidity,Kind.Energy,Kind.Power,Kind.Current,Kind.Voltage})
            if(name.Contains(k.ToString(), StringComparison.OrdinalIgnoreCase)) return k;
        if(name.Contains("Speed", StringComparison.OrdinalIgnoreCase)) return Kind.Velocity;
        if(name.Contains("Flow", StringComparison.OrdinalIgnoreCase)) return Kind.VolumeFlow;
        return Kind.Unknown;
    }
    public static Channel Measure(string serial, string model, string name, string raw) {
        var kind = KindOf(name);
        var clean = raw.Trim().Replace('−','-').Replace('–','-').Replace('—','-').Replace('－','-');
        var match = Regex.Match(clean, @"^[+-]?(?:\d+(?:[.,]\d+)?|[.,]\d+)");
        if(!match.Success || !double.TryParse(match.Value.Replace(',','.'), NumberStyles.Float, CultureInfo.InvariantCulture, out var v) || !double.IsFinite(v))
            return new(serial,model,name,raw,kind,null,"");
        var unit = clean[match.Length..].Trim().ToLowerInvariant().Replace("³","3").Replace("²","2").Replace("µ","u").Replace("μ","u");
        // Some Testo iOS responses contain an invalid degree byte. The numeric prefix remains valid.
        unit = Regex.Replace(unit, @"[^a-z0-9/%]", "");
        var output = unit;
        switch(kind) {
            case Kind.Temperature: case Kind.DewPoint:
                v = unit == "f" ? (v-32)*5/9 : unit == "k" ? v-273.15 : v; output="°C"; break;
            case Kind.Pressure:
                v *= unit switch { "mbar" or "hpa" => .001, "kpa" => .01, "pa" => .00001, "psi" => .0689475729, "umhg" => 1/750061.68, "torr" or "mmhg" => 1/750.06168, "inhg" => .0336389, _ => 1 }; output="bar"; break;
            case Kind.Velocity:
                v *= unit switch { "km/h" => 1/3.6, "ft/min" => .00508, "mph" => .44704, _ => 1 }; output="m/s"; break;
            case Kind.VolumeFlow:
                v *= unit switch { "m3/s" => 3600, "m3/min" => 60, "l/min" => .06, "l/s" => 3.6, "cfm" or "ft3/min" => 1.69901082, _ => 1 }; output="m³/h"; break;
            case Kind.Power: v *= unit=="kw" ? 1000 : unit=="mw" ? .001 : 1; output="W"; break;
            case Kind.Energy: v *= unit=="kwh" ? 1000 : unit=="j" ? 1/3600.0 : 1; output="Wh"; break;
            case Kind.Current: v *= unit=="ma" ? .001 : 1; output="A"; break;
            case Kind.DirectCurrent: v *= unit=="ma" ? .001 : 1; output="A"; break;
            case Kind.PowerFactor: output=""; break;
            case Kind.Voltage: v *= unit=="mv" ? .001 : 1; output="V"; break;
            case Kind.Humidity: output="%"; break;
        }
        return new(serial,model,name,raw,kind,v,output);
    }
}
public sealed class Link {
    public DateTimeOffset? LastSeen {get; private set;}
    public bool Missing {get; private set;} = true;
    public int Dropouts {get; private set;}
    public int Reconnects {get; private set;}
    public void Observe(bool present, DateTimeOffset now) {
        Expire(now);
        if(present) { if(Missing && LastSeen != null) Reconnects++; LastSeen=now; Missing=false; }
        else if(!Missing && LastSeen != null) { Missing=true; Dropouts++; }
    }
    public void Expire(DateTimeOffset now) { if(!Missing && LastSeen is {} last && now-last>TimeSpan.FromSeconds(15)) {Missing=true;Dropouts++;} }
    public double? Age(DateTimeOffset now) => LastSeen is {} last ? Math.Max(0,(now-last).TotalSeconds) : null;
    public bool Fresh(DateTimeOffset now) => !Missing && Age(now) is <=15;
    public string Stability(DateTimeOffset now) => !Fresh(now) ? "katkennut" : Dropouts>=2 ? "epävakaa" : "vakaa";
}
public record PowerData(Dictionary<string,double?> Values) {
    public double? EffectiveKw(bool threePhase) => Values.GetValueOrDefault(threePhase ? "tp" : "p1");
    public static PowerData Parse(string body) {
        using var doc=JsonDocument.Parse(body); var root=doc.RootElement;
        if(root.ValueKind != JsonValueKind.Object) throw new FormatException("UDP ei ole JSON-objekti.");
        double? Num(string key) => root.TryGetProperty(key,out var x) && double.TryParse(x.ToString(),NumberStyles.Float,CultureInfo.InvariantCulture,out var n) && double.IsFinite(n) ? n : null;
        // Do not turn an unrelated/malformed packet into a plausible zero-power measurement.
        var total=Num("tp") ?? Num("p"); if(total==null) throw new FormatException("UDP-teho p/tp puuttuu.");
        var values=new Dictionary<string,double?>();
        foreach(var k in new[]{"tp","p","p1","p2","p3","u1","u2","u3","i1","i2","i3","pf1","pf2","pf3","e"}) values[k]=Num(k);
        values["tp"]=total; return new(values);
    }
}
