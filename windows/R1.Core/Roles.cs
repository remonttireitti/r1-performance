namespace R1.Core;
public record Role(string Id, string Label, Kind Kind) { public override string ToString() => Label; }
public static class Roles {
public static readonly Role[] All = {
new("None", "Ei roolia", Kind.Unknown),
new("LowPressure", "Matalapaine", Kind.Pressure),
new("HighPressure", "Korkeapaine", Kind.Pressure),
new("VacuumPressure", "Alipaine (tyhjennys)", Kind.Pressure),
new("SuctionTemperature", "Imuputki (ennen kompressoria)", Kind.Temperature),
new("DischargeTemperature", "Kuumakaasu", Kind.Temperature),
new("LiquidTemperature", "Nestelinja", Kind.Temperature),
new("CoilTemperature", "Kenno (CH4)", Kind.Temperature),
// ILP:n sisäkennon roolit. Ilma-ilmalämpöpumpun sisäkennolla ei ole
// luotettavaa lämpötila-anturia, joten ne piilotetaan ILP-projekteissa
// (katso Station.IsRoleRelevant). Muille laitetyypeille ne ovat ennellaan.
new("IlpIndoorCoilStartTemperature", "ILP: sisäkennon alkupään lämpötila", Kind.Temperature),
new("IlpIndoorCoilEndTemperature", "ILP: sisäkennon loppupään lämpötila", Kind.Temperature),
new("IlpOutdoorAmbientTemperature", "ILP: ulkoilman lämpötila (käsin)", Kind.Temperature),
new("ExpansionOutTemperature", "Paisuntaventtiilin jälkeen", Kind.Temperature),
new("EvapCoilTemperature", "Höyrystin: kennon lämpötila", Kind.Temperature),
new("CondCoilTemperature", "Lauhdutin: kennon lämpötila", Kind.Temperature),
new("EvapAirInTemperature", "Höyrystin: ilma sisään", Kind.Temperature),
new("EvapAirOutTemperature", "Höyrystin: ilma ulos", Kind.Temperature),
new("CondAirInTemperature", "Lauhdutin: ilma sisään", Kind.Temperature),
new("CondAirOutTemperature", "Lauhdutin: ilma ulos", Kind.Temperature),
new("EvapInTemperature", "Höyrystin: vesi sisään", Kind.Temperature),
new("EvapOutTemperature", "Höyrystin: vesi ulos", Kind.Temperature),
new("CondInTemperature", "Lauhdutin: vesi sisään", Kind.Temperature),
new("CondOutTemperature", "Lauhdutin: vesi ulos", Kind.Temperature),
new("AirVelocity", "Ilman nopeus (höyrystin)", Kind.Velocity),
new("CondAirVelocity", "Ilman nopeus (lauhdutin)", Kind.Velocity),
new("AirVolumeFlow", "Ilman virtaus (höyrystin)", Kind.VolumeFlow),
new("CondAirVolumeFlow", "Ilman virtaus (lauhdutin)", Kind.VolumeFlow),
new("WaterFlow", "Nestevirtaus (höyrystin)", Kind.VolumeFlow),
new("CondWaterFlow", "Nestevirtaus (lauhdutin)", Kind.VolumeFlow),
new("HeatSupplyTemperature", "Lämmityspiiri: meno", Kind.Temperature),
new("HeatReturnTemperature", "Lämmityspiiri: paluu", Kind.Temperature),
new("DhwSupplyTemperature", "Käyttövesi: meno", Kind.Temperature),
new("HeatCircuitFlow", "Lämmityspiirin virtaama", Kind.VolumeFlow),
new("HeatFlow", "Keruupiirin virtaama", Kind.VolumeFlow),
new("Humidity", "Kosteus", Kind.Humidity),
new("DewPoint", "Kastepiste", Kind.DewPoint),
new("EvapAirInHumidity", "Höyrystin: ilma sisään (kosteus)", Kind.Humidity),
new("EvapAirOutHumidity", "Höyrystin: ilma ulos (kosteus)", Kind.Humidity),
new("CondAirInHumidity", "Lauhdutin: ilma sisään (kosteus)", Kind.Humidity),
new("CondAirOutHumidity", "Lauhdutin: ilma ulos (kosteus)", Kind.Humidity),
new("EvapAirInDewPoint", "Höyrystin: ilma sisään (kastepiste)", Kind.DewPoint),
new("EvapAirOutDewPoint", "Höyrystin: ilma ulos (kastepiste)", Kind.DewPoint),
new("CondAirInDewPoint", "Lauhdutin: ilma sisään (kastepiste)", Kind.DewPoint),
new("CondAirOutDewPoint", "Lauhdutin: ilma ulos (kastepiste)", Kind.DewPoint),
new("ElectricalPower", "Sähköteho", Kind.Power),
new("ElectricalCurrent", "Sähkövirta (AC)", Kind.Current),
new("ElectricalVoltage", "Sähköjännite", Kind.Voltage),
new("ElectricalPowerFactor", "Tehokerroin", Kind.PowerFactor),
}; public static Role Find(string id) => All.FirstOrDefault(r=>r.Id==id) ?? All[0]; }

/// <summary>
/// Roolien mittayksiköt.
///
/// Nestevirtaus on l/min ja ilmavirtaus m3/h samoin kuin
/// verkkokäyttöliittymässä ja Android-sovelluksessa. Yksikkö on sama
/// kaikilla alustoilla, jotta sama lämpöteho lasketaan samalla tavalla.
/// </summary>
public static class RoleUnits {
    /// <summary>Nestevirtausroolit: arvo on l/min.</summary>
    public static bool IsWaterFlow(string role)=>role is "WaterFlow" or "CondWaterFlow" or "HeatCircuitFlow" or "HeatFlow";
    /// <summary>Ilmavirtausroolit: arvo on m3/h.</summary>
    public static bool IsAirFlow(string role)=>role is "AirVolumeFlow" or "CondAirVolumeFlow";
    /// <summary>Roolin mittayksikko.</summary>
    public static string Unit(string role)=>Roles.Find(role).Kind switch {
        Kind.Pressure=>"bar(g)",Kind.Temperature or Kind.DewPoint=>"°C",Kind.Velocity=>"m/s",
        Kind.VolumeFlow=>IsWaterFlow(role)?"l/min":"m³/h",Kind.Humidity=>"%",Kind.Power=>"W",
        Kind.Current=>"A",Kind.Voltage=>"V",Kind.PowerFactor=>"",_=>""};
    /// <summary>Kerroin m3/h ja l/min välillä.</summary>
    public const double LitresPerMinutePerCubicMetrePerHour=60.0;
    /// <summary>
    /// Onko kanavan yksikkö m3/h (Testo normalisoi tilavirtauksen aina
    /// m3/h:ksi).
    /// </summary>
    public static bool IsCubicMetresPerHour(string unit)=>unit.Contains("3/h",StringComparison.OrdinalIgnoreCase);
}
