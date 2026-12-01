using System.ComponentModel;
using System.Runtime.CompilerServices;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;
using Microsoft.Win32;
using R1.Core;

namespace R1.PC;
public class Notify : INotifyPropertyChanged {
    public event PropertyChangedEventHandler? PropertyChanged;
    protected void Changed([CallerMemberName]string? property=null)=>PropertyChanged?.Invoke(this,new(property));
    protected bool Set<T>(ref T field,T value,[CallerMemberName]string? property=null) {if(EqualityComparer<T>.Default.Equals(field,value))return false;field=value;Changed(property);return true;}
    public void Refresh()=>Changed(null);
}
public sealed class Settings {
    public string Host {get;set;}="192.168.50.61";
    public Dictionary<string,string> Areas {get;set;}=new();
    public string Fluid {get;set;}="R410A";
    public bool ThreePhase {get;set;}=true;
    /// <summary>Sähkön syöttövaihe: 1 = yksi vaihe (L1), 3 = kolme vaihetta (L1-L3). Null = ei asetettu.</summary>
    public int? SupplyPhase {get;set;}
    public double SampleIntervalSeconds {get;set;}=LiveMeasurementPolicy.DefaultIntervalSeconds;
    public Compressor Compressor {get;set;}=new();
}
public sealed class Secrets {
    public string DeviceKey {get;set;}="";
    public string DeviceId {get;set;}="";
    public string AccessToken {get;set;}="";
    public string RefreshToken {get;set;}="";
    public DateTimeOffset ExpiresAt {get;set;}
    public string UserId {get;set;}="";
    public string Email {get;set;}="";
    public string DeviceOwnerUserId {get;set;}="";
    public bool UserRemoved {get;set;}
}
public sealed class Storage {
    public string Root {get;}
    public static readonly JsonSerializerOptions Json=new(){PropertyNameCaseInsensitive=true,WriteIndented=true};
    public Storage(string? root=null){Root=root??Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"R1 Mittari PC");Directory.CreateDirectory(Root);}
    public string HardwareId {
        get {
            var guid=Registry.GetValue(@"HKEY_LOCAL_MACHINE\SOFTWARE\Microsoft\Cryptography","MachineGuid",null)?.ToString();
            if(string.IsNullOrWhiteSpace(guid)) throw new InvalidOperationException("Windowsin laitetunnusta ei saatu. PC-identiteettiä ei arvata.");
            return "PC-"+Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(Encoding.UTF8.GetBytes(guid)))[..16];
        }
    }
    public Settings LoadSettings()=>File.Exists(Path.Combine(Root,"settings.json")) ? JsonSerializer.Deserialize<Settings>(File.ReadAllText(Path.Combine(Root,"settings.json")),Json) ?? new() : new();
    public Secrets LoadSecrets()=>File.Exists(Path.Combine(Root,"auth.dpapi")) ? JsonSerializer.Deserialize<Secrets>(Encoding.UTF8.GetString(Dpapi.Unprotect(File.ReadAllBytes(Path.Combine(Root,"auth.dpapi")))) ,Json) ?? new() : new();
    public void SaveSettings(Settings s)=>Atomic("settings.json",Encoding.UTF8.GetBytes(JsonSerializer.Serialize(s,Json)));
    public void SaveSecrets(Secrets s)=>Atomic("auth.dpapi",Dpapi.Protect(Encoding.UTF8.GetBytes(JsonSerializer.Serialize(s))));
    /// Lähetysjono: näytteet ja niiden projektit.
    ///
    /// Vanha jono (ilman projektia) luetaan sellaisenaan, jottei kesken
    /// olevaa mittausta menetettäisi päivityksen yhteydessä.
    public List<PendingSample> LoadQueue()=>PendingQueueFile.Load(Path.Combine(Root,"pending.json"));
    public void WriteIngestDiagnostics(object report)=>Atomic("latest-ingest.json",Encoding.UTF8.GetBytes(JsonSerializer.Serialize(report,Json)));
    /// Tallennusmerkki: kertoo, että tallennus oli käynnissä.
    ///
    /// Merkki säilyy kaatumisen ja sähkökatkon yli, jotta mittausasema
    /// tietää käynnistyessään, että mittaus oli käynnissä.
    public RecordingMarker? LoadRecordingMarker()=>RecordingMarkerFile.Load(Path.Combine(Root,"recording-state.json"));
    public void SaveRecordingMarker(RecordingMarker marker)=>Atomic("recording-state.json",Encoding.UTF8.GetBytes(JsonSerializer.Serialize(marker,Json)));
    public void ClearRecordingMarker()=>RecordingMarkerFile.Clear(Path.Combine(Root,"recording-state.json"));
    public void SaveQueue(List<PendingSample> q)=>Atomic("pending.json",Encoding.UTF8.GetBytes(JsonSerializer.Serialize(q,Json)));    public void Archive(Reading r)=>File.AppendAllText(Path.Combine(Root,"measurements-"+DateTime.Now.ToString("yyyy-MM-dd")+".jsonl"),JsonSerializer.Serialize(r)+Environment.NewLine,Encoding.UTF8);
    private void Atomic(string name,byte[] bytes) {var path=Path.Combine(Root,name);File.WriteAllBytes(path+".tmp",bytes);File.Move(path+".tmp",path,true);}
}
// Native Windows DPAPI avoids a third-party secret-store dependency. Blobs are CurrentUser-bound.
internal static class Dpapi {
    [StructLayout(LayoutKind.Sequential)] private struct Blob {public int Length;public IntPtr Data;}
    [DllImport("crypt32.dll",SetLastError=true,CharSet=CharSet.Unicode)] private static extern bool CryptProtectData(ref Blob input,string? description,IntPtr entropy,IntPtr reserved,IntPtr prompt,uint flags,out Blob output);
    [DllImport("crypt32.dll",SetLastError=true,CharSet=CharSet.Unicode)] private static extern bool CryptUnprotectData(ref Blob input,IntPtr description,IntPtr entropy,IntPtr reserved,IntPtr prompt,uint flags,out Blob output);
    [DllImport("kernel32.dll")] private static extern IntPtr LocalFree(IntPtr memory);
    public static byte[] Protect(byte[] data)=>Convert(data,true);
    public static byte[] Unprotect(byte[] data)=>Convert(data,false);
    private static byte[] Convert(byte[] data,bool encrypt) {
        var input=new Blob {Length=data.Length,Data=Marshal.AllocHGlobal(data.Length)};Blob output=default;
        try {
            Marshal.Copy(data,0,input.Data,data.Length);
            var ok=encrypt ? CryptProtectData(ref input,"R1 Mittari PC",IntPtr.Zero,IntPtr.Zero,IntPtr.Zero,1,out output) : CryptUnprotectData(ref input,IntPtr.Zero,IntPtr.Zero,IntPtr.Zero,IntPtr.Zero,1,out output);
            if(!ok)throw new Win32Exception(Marshal.GetLastWin32Error(),"Windows-tunnusten suojaus epäonnistui.");
            var result=new byte[output.Length];Marshal.Copy(output.Data,result,0,result.Length);return result;
        } finally {Marshal.FreeHGlobal(input.Data);if(output.Data!=IntPtr.Zero)LocalFree(output.Data);}
    }
}
public sealed class SensorRow : Notify {
    private readonly Action<SensorRow> edited;
    public Channel Channel {get;private set;}
    public Link Link {get;}=new();
    public string Source=>Channel.Model+" · "+Channel.Serial;
    public string Name=>Channel.Name;
    public string Key=>Channel.Key;
    public string RoleLabel=>Roles.Find(Role).Label;
    public string Display=>Channel.Value is {} v ? v.ToString("0.00",System.Globalization.CultureInfo.GetCultureInfo("fi-FI"))+" "+Channel.Unit : "—";
    public string Age=>Link.Age(DateTimeOffset.UtcNow) is {} age ? ((int)age)+" s" : "—";
    public string Counts=>$"{Link.Dropouts} / {Link.Reconnects}";
    public string Stability=>Link.Stability(DateTimeOffset.UtcNow);
    public string ValueColor=>Stability=="katkennut" ? "#8DA0AD" : Stability=="epävakaa" ? "#C6B68B" : "#B7D9CC";
    /// <summary>Projektin väliaine voi piilottaa neste- tai ilmapisteet.</summary>
    public Func<string,bool>? RoleAllowed {get;set;}
    public Role[] Options=>Roles.All.Where(r=>r.Id=="None" || (r.Id!="IlpOutdoorAmbientTemperature" && r.Kind==Channel.Kind && (RoleAllowed?.Invoke(r.Id)??true))).ToArray();
    public bool IsVelocity=>Channel.Kind==Kind.Velocity;
    private string role="None";
    public string Role {get=>role;set{if(Set(ref role,value??"None"))edited(this);}}
    private string area="";
    public string Area {get=>area;set{if(Set(ref area,value))edited(this);}}
    public SensorRow(Channel c,string role,string area,Action<SensorRow> edited) {Channel=c;this.role=role;this.area=area;this.edited=edited;}
    public void Update(Channel c,DateTimeOffset now) {Channel=c;Link.Observe(c.Value!=null,now);Refresh();}
    public Input Input(DateTimeOffset now)=>new(Channel,Role,Link.Fresh(now),ParseNumber(Area));
    /// <summary>
    /// Yksikkö normalisoidaan roolin mukaan.
    ///
    /// Nestevirtausroolissa arvo on l/min (samoin kuin verkkokäyttöliittymässä
    /// ja Android-sovelluksessa), vaikka laite raportoi tilavirtauksen m3/h.
    /// Ilmavirtausroolissa arvo on m3/h.
    /// </summary>
    public static Channel Normalize(Channel channel,string role) {
        if(channel.Kind!=Kind.VolumeFlow)return channel;
        var water=RoleUnits.IsWaterFlow(role);var air=RoleUnits.IsAirFlow(role);
        if(!water&&!air)return channel;
        var unit=channel.Unit??"";
        if(water&&RoleUnits.IsCubicMetresPerHour(unit))return channel with {Value=channel.Value is {} value?value*RoleUnits.LitresPerMinutePerCubicMetrePerHour:null,Unit="l/min"};
        if(air&&unit.StartsWith("l/min",StringComparison.OrdinalIgnoreCase))return channel with {Value=channel.Value is {} value?value/RoleUnits.LitresPerMinutePerCubicMetrePerHour:null,Unit="m³/h"};
        if(water&&unit=="")return channel with {Unit="l/min"};
        return channel;
    }
    /// <summary>Normalisoi kanavan yksikön valitun roolin mukaan.</summary>
    public void NormalizeChannel() {
        var normalized=Normalize(Channel,Role);
        if(normalized.Value!=Channel.Value||normalized.Unit!=Channel.Unit){Channel=normalized;Refresh();}
    }
    public static double? ParseNumber(string? text)=>double.TryParse(text?.Replace(',','.'),System.Globalization.NumberStyles.Float,System.Globalization.CultureInfo.InvariantCulture,out var d) && double.IsFinite(d) ? d : null;
}
