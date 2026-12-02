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
    /// <summary>Paketissa oli sähköteho (p tai tp). Painepaketti ei keksi nollatehoa.</summary>
    public bool HasElectrical {get;init;}
    /// <summary>Paketissa oli ESP32-paineanturin kenttiä.</summary>
    public bool HasPressure {get;init;}
    /// <summary>Käyttökelpoinen matalapaine, bar(g). Null, kun kanava tai syöttö on vialla.</summary>
    public double? EspLowBarG {get;init;}
    /// <summary>Käyttökelpoinen korkeapaine, bar(g).</summary>
    public double? EspHighBarG {get;init;}
    /// <summary>Imuputken lämpötila, °C. Null, kun kenttä puuttuu tai on vialla.</summary>
    public double? EspSuctionC {get;init;}
    /// <summary>Kuumakaasun lämpötila, °C.</summary>
    public double? EspDischargeC {get;init;}
    /// <summary>Lämpötila paisuntaventtiilin jälkeen, °C.</summary>
    public double? EspExpansionOutC {get;init;}
    /// <summary>Nesteputken lämpötila, °C.</summary>
    public double? EspLiquidC {get;init;}
    /// <summary>Höyrystimen väliaine sisään, °C.</summary>
    public double? EspEvapInC {get;init;}
    /// <summary>Höyrystimen väliaine ulos, °C.</summary>
    public double? EspEvapOutC {get;init;}
    /// <summary>Lauhduttimen väliaine sisään, °C.</summary>
    public double? EspCondInC {get;init;}
    /// <summary>Lauhduttimen väliaine ulos, °C.</summary>
    public double? EspCondOutC {get;init;}
    /// <summary>Paketissa on ainakin yksi käyttökelpoinen paine tai lämpötila. Pelkät lämpötilat (myös LoRa-solmujen) riittävät.</summary>
    public bool HasEspValue => EspLowBarG!=null || EspHighBarG!=null || EspSuctionC!=null || EspDischargeC!=null || EspExpansionOutC!=null || EspLiquidC!=null || EspEvapInC!=null || EspEvapOutC!=null || EspCondInC!=null || EspCondOutC!=null;
    public double? EffectiveKw(bool threePhase) => Values.GetValueOrDefault(threePhase ? "tp" : "p1");
    public static PowerData Parse(string body) {
        using var doc=JsonDocument.Parse(body); var root=doc.RootElement;
        if(root.ValueKind != JsonValueKind.Object) throw new FormatException("UDP ei ole JSON-objekti.");
        double? Num(string key) {
            if(!root.TryGetProperty(key,out var x) || x.ValueKind is JsonValueKind.Null or JsonValueKind.Object or JsonValueKind.Array) return null;
            return double.TryParse(x.ToString(),NumberStyles.Float,CultureInfo.InvariantCulture,out var n) && double.IsFinite(n) ? n : null;
        }
        bool Flag(string key) {
            if(!root.TryGetProperty(key,out var x)) return false;
            if(x.ValueKind==JsonValueKind.True) return true;
            if(x.ValueKind==JsonValueKind.False || x.ValueKind==JsonValueKind.Null) return false;
            if(x.ValueKind==JsonValueKind.Number && x.TryGetDouble(out var number)) return number!=0;
            var text=x.ToString();
            if(text.Equals("true",StringComparison.OrdinalIgnoreCase)) return true;
            return double.TryParse(text,NumberStyles.Float,CultureInfo.InvariantCulture,out var parsed) && parsed!=0;
        }
        double? ChannelBar(string key,string ratioKey,string offsetKey,bool fault) {
            if(fault) return null;
            var ratio=Num(ratioKey);
            // Carel 0,5–4,5 V on 10–90 % syötöstä. Firmware merkitsee viaksi
            // vasta alle 5 % tai yli 95 %, joten rikkoutunut anturi voi 90–95 %
            // välillä näkyä noin 47 barina ja seuraavassa näytteessä kadota.
            if(ratio is {} measured && !EspPressureMath.RatioInSensorRange(measured)) return null;
            var direct=Num(key);
            if(direct!=null) return direct;
            if(ratio==null) return null;
            return EspPressureMath.BarFromRatio(ratio.Value,Num(offsetKey)??0);
        }
        // Sähkö ja paine voivat tulla samasta tai eri UDP-paketista. Pelkkä
        // painepaketti ei ole tehomittaus, eikä tuntematon JSON ole kumpaakaan.
        var total=Num("tp") ?? Num("p");
        var hasPressure=EspPressureMath.Keys.Any(key=>root.TryGetProperty(key,out _));
        if(total==null && !hasPressure) throw new FormatException("UDP-teho p/tp puuttuu.");
        var values=new Dictionary<string,double?>();
        if(total!=null) {
            foreach(var k in new[]{"tp","p","p1","p2","p3","u1","u2","u3","i1","i2","i3","pf1","pf2","pf3","e"}) values[k]=Num(k);
            values["tp"]=total;
        }
        var supplyFault=Flag("fault_supply");
        var low=hasPressure?ChannelBar("p_low","ratio_low","offset_low",Flag("fault_low")||supplyFault):null;
        var high=hasPressure?ChannelBar("p_high","ratio_high","offset_high",Flag("fault_high")||supplyFault):null;
        return new(values){HasElectrical=total!=null,HasPressure=hasPressure,EspLowBarG=low,EspHighBarG=high,EspSuctionC=Num("t_suction"),EspDischargeC=Num("t_discharge"),EspExpansionOutC=Num("t_expansion"),EspLiquidC=Num("t_liquid"),EspEvapInC=Num("t_evap_in"),EspEvapOutC=Num("t_evap_out"),EspCondInC=Num("t_cond_in"),EspCondOutC=Num("t_cond_out")};
    }
}
/// <summary>
/// ESP32-paineanturin ratiometrinen muunnos.
///
/// Sama kaava kuin tabletilla ja firmwaressa: 10–90 % syötöstä on 0–45 bar(g).
/// </summary>
public static class EspPressureMath {
    public static readonly string[] Keys={"p_low","p_high","v_supply","ratio_low","ratio_high","fault_low","fault_high","fault_supply","offset_low","offset_high","zeroed","zero_at"};
    /// <summary>Anturin kelvollinen suhde: 10 % = 0 bar, 90 % = 45 bar.</summary>
    public const double RatioAtZero=0.10;
    public const double RatioAtFull=0.90;
    public static bool RatioInSensorRange(double ratio)=>double.IsFinite(ratio)&&ratio>=RatioAtZero&&ratio<=RatioAtFull;
    public static double BarFromRatio(double ratio,double offsetBar) {
        var raw=(ratio-0.1)/0.8*45.0+offsetBar;
        if(raw<-1) return -1;
        if(raw>50) return 50;
        return raw;
    }
}
/// <summary>
/// ESP32-paine täydentää Teston, kun matala- tai korkeapainetta ei ole sidottu.
///
/// Testoon sidottu puoli jää Testolle. Puoli, jota Testo ei mittaa, tulee
/// ESP32:lta. Korkeapainetta ei täytetä, jos mittausprofiili jättää sen pois.
/// </summary>
public static class EspPressureRelay {
    public static List<Input> Inputs(bool lowAssigned,bool highAssigned,bool highMeasured,double? lowBarG,double? highBarG) {
        var list=new List<Input>();
        if(!lowAssigned && lowBarG is {} low && double.IsFinite(low))
            list.Add(new Input(new Channel("ESP32","ESP32","p_low","p_low",Kind.Pressure,low,"bar"),"LowPressure",true));
        if(!highAssigned && highMeasured && highBarG is {} high && double.IsFinite(high))
            list.Add(new Input(new Channel("ESP32","ESP32","p_high","p_high",Kind.Pressure,high,"bar"),"HighPressure",true));
        return list;
    }

    /// <summary>
    /// ESP32-lämpötilat täydentävät Testoa, kun kanavaa ei ole sidottu.
    ///
    /// Väliaineen tulo ja lähtö kytketään neste- tai ilmapisteisiin projektin
    /// puolen mukaan. Suora kylmäaine jättää väliainepisteet pois.
    /// Ilman projektia käytetään nestepisteitä.
    /// </summary>
    public static List<Input> TemperatureInputs(Func<string,bool> testoAssigned,string? evapSide,string? condSide,double? suctionC,double? dischargeC,double? expansionC,double? liquidC,double? evapInC,double? evapOutC,double? condInC,double? condOutC,bool ilpIndoorLayout=false) {
        var list=new List<Input>();
        void Add(string? role,double? value) {
            if(role==null||testoAssigned(role)||value is not {} temp||!double.IsFinite(temp))return;
            list.Add(new Input(new Channel("ESP32","ESP32",role,role,Kind.Temperature,temp,"°C"),role,true));
        }
        Add("SuctionTemperature",suctionC);
        Add("DischargeTemperature",dischargeC);
        Add("ExpansionOutTemperature",expansionC);
        Add("LiquidTemperature",liquidC);
        if(ilpIndoorLayout) {
            // ILP: T5 ja T6 ovat aina sisäyksikön ilma, ja ne raportoidaan
            // höyrystimen avaimissa kuten muualla. Kumpikin puoli vaihtuu
            // käyttötilan mukaan, joten roolinvaihto tehdään mittausasemalla.
            // Sisäkennolla ei ole omaa lämpötila-anturia: kennon lämpötila
            // johdetaan puhallusilmasta.
            Add("EvapAirInTemperature",evapInC);
            Add("EvapAirOutTemperature",evapOutC);
        } else {
            Add(MediumRole("Evap",evapSide,true),evapInC);
            Add(MediumRole("Evap",evapSide,false),evapOutC);
            Add(MediumRole("Cond",condSide,true),condInC);
            Add(MediumRole("Cond",condSide,false),condOutC);
        }
        return list;
    }

    /// <summary>Onko joukossa tuore, käyttökelpoinen arvo tälle roolille.</summary>
    public static bool HasRole(IEnumerable<Input> inputs,string role)=>inputs.Any(i=>i.Role==role && i.Fresh && i.Channel.Value is {} value && double.IsFinite(value));

    /// <summary>Väliaineen tulo- tai lähtörooli puolen tyypin mukaan. Null = piilossa.</summary>
    public static string? MediumRole(string prefix,string? side,bool inlet) {
        if(side=="direct")return null;
        var air=side=="air";
        if(air)return prefix+(inlet?"AirInTemperature":"AirOutTemperature");
        return prefix+(inlet?"InTemperature":"OutTemperature");
    }
}
