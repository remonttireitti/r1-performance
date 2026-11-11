using System.Collections.ObjectModel;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using System.Windows;
using System.Windows.Threading;
using R1.Core;

namespace R1.PC;
public sealed class Station : Notify, IDisposable {
    public Storage Store {get;}=new();
    public Settings Settings {get;private set;}
    private Secrets secrets; private readonly IProbeRoleStore roleStore;
    private readonly TestoClient testo=new();private readonly Cloud cloud=new();private readonly Measurement engine=new();
    private readonly CancellationTokenSource life=new();private CancellationTokenSource? scan;
    private UdpClient? udp;private readonly DispatcherTimer timer=new(){Interval=TimeSpan.FromSeconds(1)};
    private readonly Dispatcher dispatcher=Application.Current.Dispatcher;
    private DateTimeOffset? lastTesto,lastPower,lastCapture,lastUpload;
    private PowerData? power;private string? powerRemote;private string? testoVersion;private string? testoError;
    private bool started,editing,sending,authenticating,uploadEnabled;
    private readonly List<Reading> pending;
    public Reading? Current {get;private set;}
    public ObservableCollection<SensorRow> Rows {get;}=new();
    public ObservableCollection<string> FoundHosts {get;}=new();
    public ObservableCollection<Project> Projects {get;}=new();
    public ObservableCollection<Device> Devices {get;}=new();
    public string[] Subnets {get;}
    private string subnet="";public string Subnet {get=>subnet;set=>Set(ref subnet,value);}
    private Device? selectedDevice;public Device? SelectedDevice {get=>selectedDevice;set{Set(ref selectedDevice,value);Refresh();}}
    private Project? selectedProject;public Project? SelectedProject {get=>selectedProject;set{Set(ref selectedProject,value);Refresh();}}
    public string ProjectInfo=>SelectedProject is {} p ? $"Projekti: {p.name} · {p.id}\n"+(p.device_id==secrets.DeviceId ? "Projekti on linkitetty tähän PC-laitteeseen." : "Projekti ei ole tämän PC:n linkki. Tarkista laite webissä.") : "Kirjautuminen lataa oman käyttäjäsi näkyvissä olevat projektit ja laitteet (RLS).";
    public string HardwareId {get;}
    public string Host {get=>Settings.Host;set{Settings.Host=value;Changed();}}
    private string activeHost;
    public string[] Fluids {get;}=new Thermo().Fluids;
    public string Fluid {get=>Settings.Fluid;set{Settings.Fluid=value;Save();Refresh();}}
    public string CompressorFluid {get=>Settings.Compressor.Refrigerant;set{Settings.Compressor.Refrigerant=value;Save();Refresh();}}
    public bool ThreePhase {get=>Settings.ThreePhase;set{Settings.ThreePhase=value;Save();Refresh();}}
    public string Manufacturer {get=>Settings.Compressor.Manufacturer;set{Settings.Compressor.Manufacturer=value;Save();Refresh();}}
    public string Model {get=>Settings.Compressor.Model;set{Settings.Compressor.Model=value;Save();Refresh();}}
    public string Displacement {get=>Settings.Compressor.DisplacementM3h?.ToString(System.Globalization.CultureInfo.GetCultureInfo("fi-FI"))??"";set{Settings.Compressor.DisplacementM3h=SensorRow.ParseNumber(value);Save();Refresh();}}
    public string Efficiency {get=>Settings.Compressor.VolumetricEfficiency.ToString("0.00",System.Globalization.CultureInfo.GetCultureInfo("fi-FI"));set{var n=SensorRow.ParseNumber(value);if(n is >=.30 and <=.98){Settings.Compressor.VolumetricEfficiency=n.Value;Save();}else Message="Hyötysuhteen tulee olla 0,30–0,98.";Refresh();}}
    public bool UploadEnabled {get=>uploadEnabled;set{Set(ref uploadEnabled,value);Refresh();}}
    public bool Running {get;private set;}
    public string RunLabel=>Running ? "PYSÄYTÄ MITTAUS" : "ALOITA MITTAUS";
    public string MeasurementStatus=>Running ? "MITTAUS KÄYNNISSÄ" : "LIVE-ESIKATSELU · EI TALLENNUSTA";
    public string TestoStatus=>lastTesto is {} t && DateTimeOffset.UtcNow-t<TimeSpan.FromSeconds(15) ? $"Yhdistetty · {Rows.Where(r=>r.Link.Fresh(DateTimeOffset.UtcNow)).Select(r=>r.Channel.Serial).Distinct().Count()} anturia" : "Ei tuoretta dataa";
    public string TestoDetail=>$"{activeHost}:54000 · "+(testoError ?? (testoVersion is {} v ? "Testo Smart "+v : "Odotetaan HTTP-vastausta"));
    private bool PowerFresh=>lastPower is {} p && DateTimeOffset.UtcNow-p<TimeSpan.FromSeconds(15);
    public string PowerStatus=>PowerFresh ? "Yhdistetty · "+(ThreePhase ? "3 vaihetta" : "L1") : "Ei tuoretta mittausta";
    private string powerError="";
    public string PowerDetail=>powerError!="" ? powerError : PowerFresh ? $"Lähde {powerRemote} · {Format(power?.EffectiveKw(ThreePhase))} kW" : "Odotetaan ESP32:n broadcast-lähetystä";
    private string cloudStatus="Paritus puuttuu";public string CloudStatus {get=>cloudStatus;private set=>Set(ref cloudStatus,value);}
    private string cloudDetail="Kirjaudu tai syötä PC:n oma laiteavain";public string CloudDetail {get=>cloudDetail;private set=>Set(ref cloudDetail,value);}
    private string message="Valitse lämpötila-antureiden roolit ennen tulosten tulkintaa.";public string Message {get=>message;set=>Set(ref message,value);}
    private string hint="Ladataan anturitietoja…";public string Hint {get=>hint;private set=>Set(ref hint,value);}
    private string scanStatus="Haku tarkistaa vain valitun yksityisen /24-lähiverkon portin 54000.";public string ScanStatus {get=>scanStatus;set=>Set(ref scanStatus,value);}
    public bool NotScanning=>scan==null;
    public bool NotAuthenticating=>!authenticating;
    public string Clock=>TimeZoneInfo.ConvertTimeBySystemTimeZoneId(DateTimeOffset.UtcNow,"FLE Standard Time").ToString("dd.MM.yyyy HH:mm:ss")+" Kyiv";
    public string Low=>Value("p_low_barg");public string High=>Value("p_high_barg");public string Suction=>Value("t_suction_c");public string Liquid=>Value("t_liquid_c");
    public string Watts=>Format(Current?.payload.GetValueOrDefault("electrical_power_w")/1000);
    public string Cop=>Format(Current?.calculated.GetValueOrDefault("cop"));
    public string CalculationInfo=>Current is {} c ? $"Ylikuumeneminen {Format(c.calculated.GetValueOrDefault("superheat_c"))} K     Alijäähdytys {Format(c.calculated.GetValueOrDefault("subcooling_c"))} K\nMassavirta {Format(c.calculated.GetValueOrDefault("mass_flow_kg_s"),"0.0000")} kg/s     Kylmäteho {Format(c.calculated.GetValueOrDefault("cooling_capacity_kw"))} kW" : "Ei laskentatuloksia.";
    private string Value(string key)=>Format(Current?.payload.GetValueOrDefault(key));
    private static string Format(double? v,string pattern="0.00")=>v?.ToString(pattern,System.Globalization.CultureInfo.GetCultureInfo("fi-FI"))??"—";
    public Station() {
        Settings=Store.LoadSettings();secrets=Store.LoadSecrets();pending=Store.LoadQueue();HardwareId=Store.HardwareId;
        activeHost=Settings.Host; roleStore=new LocalProbeRoleStore(Path.Combine(Store.Root,"probe-roles.json"));
        Subnets=TestoClient.LocalPrefixes();subnet=Subnets.FirstOrDefault(p=>Settings.Host.StartsWith(p+"."))??Subnets.FirstOrDefault()??"192.168.50";
        if(!Subnets.Contains(subnet)) Subnets=Subnets.Append(subnet).ToArray();
        if(secrets.DeviceKey!="") {CloudStatus="Paritettu · lähetys pysäytetty";CloudDetail=$"Jonossa {pending.Count} näytettä · aloita mittaus ja salli lähetys";}
        timer.Tick+=async(_,_)=>await Tick();
    }
    public void Start() {if(started)return;started=true;timer.Start();_ = PollTesto();_ = ListenPower();}
    private void Save() {try{Store.SaveSettings(Settings);}catch(Exception e){Message="Asetusten tallennus epäonnistui: "+e.Message;}}
    public void ApplyHost() {activeHost=TestoClient.ValidateHost(Host);lastTesto=null;Save();Message="Testo-osoite vaihdettu: "+activeHost;}
    private async Task PollTesto() {
        while(!life.IsCancellationRequested) {
            try {
                var host=activeHost;var live=await testo.Read(host,life.Token);
                if(host!=activeHost)continue;
                Observe(live);lastTesto=DateTimeOffset.UtcNow;testoVersion=live.AppVersion;testoError=null;
            } catch(OperationCanceledException) when(life.IsCancellationRequested){break;}
              catch(Exception e) {testoError=e is TaskCanceledException ? "HTTP-aikakatkaisu" : e is HttpRequestException ? "HTTP-yhteys epäonnistui" : e.Message;}
            try{await Task.Delay(2000,life.Token);}catch(OperationCanceledException){break;}
        }
    }
    private void Observe(LiveData live) {
        var now=DateTimeOffset.UtcNow;var seen=new HashSet<string>();
        foreach(var c in live.Channels) {
            seen.Add(c.Key);var row=Rows.FirstOrDefault(r=>r.Key==c.Key);
            if(row==null) {
                var stored=roleStore.RoleFor(c); var role=stored ?? c.DefaultRole; if(stored==null && roleStore.IsRoleAssigned(role)) role="None";
                if(!Roles.All.Any(r=>r.Id==role && (r.Id=="None" || r.Kind==c.Kind)))role="None";
                if(role!="None" && Rows.Any(r=>r.Role==role)) { if(stored==null)role="None"; else {editing=true;try{foreach(var other in Rows.Where(r=>r.Role==role))other.Role="None";}finally{editing=false;}} }
                row=new SensorRow(c,role,Settings.Areas.GetValueOrDefault(c.Key,""),OnEdit);Rows.Add(row);
                // Default roles only fill unowned slots; never overwrite another serial.
                if(stored==null && role!="None")roleStore.Assign(c,role);
            }
            row.Update(c,now);
        }
        foreach(var r in Rows.Where(r=>!seen.Contains(r.Key)))r.Link.Observe(false,now);
    }
    private void OnEdit(SensorRow row) {
        if(editing)return;editing=true;
        try {
            if(row.Role!="None")foreach(var other in Rows.Where(r=>r!=row && r.Role==row.Role)) {other.Role="None";}
            Settings.Areas[row.Key]=row.Area;roleStore.Assign(row.Channel,row.Role);
            if(row.Area!="" && SensorRow.ParseNumber(row.Area) is not >0)Message="Ilmakanavan poikkipinta-alan on oltava positiivinen luku (m²).";
            Save();
        } finally{editing=false;}
    }
    private async Task ListenPower() {
        try {
            udp=new UdpClient(AddressFamily.InterNetwork);udp.Client.SetSocketOption(SocketOptionLevel.Socket,SocketOptionName.ReuseAddress,true);udp.Client.Bind(new IPEndPoint(IPAddress.Any,47811));
            while(!life.IsCancellationRequested) {
                var packet=await udp.ReceiveAsync(life.Token);
                // Restrict the listener to private LAN/loopback senders and small telemetry packets.
                try {TestoClient.ValidateHost(packet.RemoteEndPoint.Address.ToString());}catch(FormatException){continue;}
                if(packet.Buffer.Length>8192)continue;
                try {power=PowerData.Parse(Encoding.UTF8.GetString(packet.Buffer));lastPower=DateTimeOffset.UtcNow;powerRemote=packet.RemoteEndPoint.Address.ToString();powerError="";}
                catch(Exception e) when(e is JsonException or FormatException){powerError="Virheellinen ESP32:n UDP-paketti; odotetaan uutta.";}
            }
        }catch(OperationCanceledException){}catch(ObjectDisposedException){}catch(Exception e){powerError="UDP-kuuntelu epäonnistui: "+e.Message;}
    }
    private async Task Tick() {
        var now=DateTimeOffset.UtcNow;
        foreach(var r in Rows){r.Link.Expire(now);r.Refresh();}
        Current=engine.Build(HardwareId,Rows.Select(r=>r.Input(now)),PowerFresh ? power : null,ThreePhase,Fluid,Settings.Compressor,now,out var partial);Hint=partial;Refresh();
        if(!Running)return;
        if(lastCapture==null || now-lastCapture>=TimeSpan.FromSeconds(10)) {
            try {
                if(pending.Count>=50000)throw new IOException("Lähetysjonossa on 50 000 näytettä. Synkronoi ennen jatkamista.");
                Store.Archive(Current);pending.Add(Current);Store.SaveQueue(pending);lastCapture=now;
                Message=$"Tallennettu paikallisesti · jonossa {pending.Count} näytettä · "+(UploadEnabled ? "lähetys sallittu" : "lähetys pois päältä");
            } catch(Exception e){Running=false;Message="Mittaus pysäytetty: "+e.Message;Refresh();return;}
        }
        if(UploadEnabled && !sending && !authenticating && (lastUpload==null || now-lastUpload>=TimeSpan.FromSeconds(10)))await Flush();
    }
    public void Toggle() {Running=!Running;if(Running)lastCapture=null;Message=Running ? "Mittaus käynnistetty. Näytteet tallennetaan myös ilman kaikkia antureita." : "Mittaus pysäytetty. Lähettämätön jono säilytetään; live-esikatselu jatkuu.";Refresh();}
    private async Task Flush() {
        if(pending.Count==0)return;
        lastUpload=DateTimeOffset.UtcNow;
        if(secrets.DeviceKey==""){CloudStatus="Paritus puuttuu";CloudDetail="Näytteet säilyvät jonossa. Kirjaudu tai syötä PC:n oma avain.";return;}
        sending=true;
        try {
            var batch=pending.Take(100).ToList();var res=await cloud.Ingest(HardwareId,secrets.DeviceKey,batch,life.Token);
            if(!res.TryGetProperty("accepted",out var count) || count.GetInt32()!=batch.Count)throw new IOException("Palvelin ei vahvistanut kaikkia näytteitä; jono säilytetään.");
            pending.RemoveRange(0,batch.Count);Store.SaveQueue(pending);
            CloudStatus="Lähetys onnistui";CloudDetail=$"HTTP 200 · {count.GetInt32()} hyväksytty · jonossa {pending.Count}";
        }catch(Exception e){CloudStatus="Lähetys epäonnistui";CloudDetail=e.Message;}
        finally{sending=false;}
    }
    public async Task Scan() {
        if(scan!=null)return;scan=CancellationTokenSource.CreateLinkedTokenSource(life.Token);FoundHosts.Clear();Refresh();
        try {
            ScanStatus="Haetaan Testo Smartia verkosta "+Subnet+".0/24…";
            var found=await testo.Scan(Subnet,scan.Token,new Progress<int>(n=>ScanStatus=$"Haetaan {Subnet}.0/24 · {n}/254 osoitetta"));
            foreach(var host in found)FoundHosts.Add(host);
            ScanStatus=found.Length==0 ? "Testo Smartia ei löytynyt. Pidä sovellus auki ja tarkista Wi-Fi, lähiverkkolupa ja asiakaseristys." : $"Löytyi {found.Length} Testo Smart -palvelinta. Valitse osoite listasta.";
        }catch(OperationCanceledException){ScanStatus="Verkkohaku peruttiin.";}catch(Exception e){ScanStatus=e.Message;}
        finally{scan.Dispose();scan=null;Refresh();}
    }
    public void CancelScan()=>scan?.Cancel();
    public async Task Login(string email,string password) {
        if(Running)throw new InvalidOperationException("Pysäytä mittaus ennen paritusta.");
        authenticating=true;Refresh();
        try {
            var auth=await cloud.Request(HttpMethod.Post,"/auth/v1/token?grant_type=password",new {email=email.Trim(),password},ct:life.Token);
            var user=auth.GetProperty("user").GetProperty("id").GetString()!;
            if(secrets.UserId!="" && secrets.UserId!=user && pending.Count>0)throw new InvalidOperationException("Jonossa on edellisen käyttäjän näytteitä. Lähetä ne vanhalla tilillä ensin.");
            var token=auth.GetProperty("access_token").GetString()!;
            if(secrets.DeviceKey=="" || secrets.UserId!=user) {
                var reg=await cloud.Request(HttpMethod.Post,"/rest/v1/rpc/r1_register_device",new {p_hardware_id=HardwareId,p_name="R1 Mittari PC · "+Environment.MachineName,p_firmware_version=Measurement.Version},token:token,ct:life.Token);
                var key=reg.GetProperty("device_key").GetString()!;
                if(!System.Text.RegularExpressions.Regex.IsMatch(key,"^[a-fA-F0-9]{64}$"))throw new FormatException("Rekisteröinti ei palauttanut kelvollista laiteavainta.");
                secrets.DeviceKey=key;secrets.DeviceId=reg.GetProperty("device_id").GetString()!;
            }
            secrets.UserId=user;secrets.AccessToken=token;secrets.RefreshToken=auth.GetProperty("refresh_token").GetString()!;secrets.ExpiresAt=DateTimeOffset.UtcNow.AddSeconds(auth.GetProperty("expires_in").GetInt32()-60);
            Store.SaveSecrets(secrets);CloudStatus="PC paritettu · lähetys pysäytetty";CloudDetail="Aloita mittaus ja valitse Lähetä bc-smartappiin.";
            await RefreshProjects();Message="Kirjautuminen ja PC:n paritus onnistuivat. Tabletin laiteidentiteettiä ei muutettu.";
        } finally{authenticating=false;Refresh();}
    }
    public void ManualKey(string key) {
        if(Running || sending)throw new InvalidOperationException("Pysäytä mittaus ennen avaimen tallennusta.");
        if(pending.Count>0 && secrets.DeviceKey!="" && secrets.DeviceKey!=key.Trim())throw new InvalidOperationException("Lähetä nykyinen jono ennen avaimen vaihtoa.");
        key=key.Trim();if(!System.Text.RegularExpressions.Regex.IsMatch(key,"^[a-fA-F0-9]{64}$"))throw new FormatException("Laiteavaimen on oltava 64 heksamerkkiä.");
        secrets.DeviceKey=key;Store.SaveSecrets(secrets);CloudStatus="Avain tallennettu · ei vielä testattu";CloudDetail="Aloita mittaus ja salli lähetys. PC:n laitetunnuksen on vastattava rekisteriä.";
    }
    public async Task RePair() {
        if(Running || sending)throw new InvalidOperationException("Pysäytä mittaus ennen paritusta.");
        var token=await AccessToken();
        var reg=await cloud.Request(HttpMethod.Post,"/rest/v1/rpc/r1_register_device",new {p_hardware_id=HardwareId,p_name="R1 Mittari PC · "+Environment.MachineName,p_firmware_version=Measurement.Version},token:token,ct:life.Token);
        var key=reg.GetProperty("device_key").GetString()!;
        if(!System.Text.RegularExpressions.Regex.IsMatch(key,"^[a-fA-F0-9]{64}$"))throw new FormatException("Palvelin ei palauttanut kelvollista laiteavainta.");
        secrets.DeviceKey=key;secrets.DeviceId=reg.GetProperty("device_id").GetString()!;Store.SaveSecrets(secrets);CloudStatus="PC paritettu uudelleen";CloudDetail="PC:n oma avain uusittiin. Aloita mittaus jatkaaksesi lähetystä.";
    }
    private async Task<string> AccessToken() {
        if(secrets.AccessToken=="")throw new InvalidOperationException("Kirjaudu PC-sovelluksessa ladataksesi projektilistan. Pelkkä laiteavain riittää mittausten lähetykseen.");
        if(DateTimeOffset.UtcNow<secrets.ExpiresAt)return secrets.AccessToken;
        var auth=await cloud.Request(HttpMethod.Post,"/auth/v1/token?grant_type=refresh_token",new {refresh_token=secrets.RefreshToken},ct:life.Token);
        secrets.AccessToken=auth.GetProperty("access_token").GetString()!;secrets.RefreshToken=auth.GetProperty("refresh_token").GetString()!;secrets.ExpiresAt=DateTimeOffset.UtcNow.AddSeconds(auth.GetProperty("expires_in").GetInt32()-60);Store.SaveSecrets(secrets);return secrets.AccessToken;
    }
    // Project selection is deliberately separate from Cloud.Ingest: today's contract routes by hardware_id.
    // Add an optional project field here only when the ingest endpoint formally supports it.
    public async Task RefreshProjects() {
        var token=await AccessToken();
        var projects=await cloud.Request(HttpMethod.Get,"/rest/v1/r1_projects?select=id,name,device_id,refrigerant&order=updated_at.desc",token:token,ct:life.Token);
        var devices=await cloud.Request(HttpMethod.Get,"/rest/v1/r1_devices?select=id,hardware_id,name&order=name",token:token,ct:life.Token);
        Projects.Clear();Devices.Clear();
        foreach(var p in JsonSerializer.Deserialize<List<Project>>(projects.GetRawText())??new())Projects.Add(p);
        foreach(var d in JsonSerializer.Deserialize<List<Device>>(devices.GetRawText())??new())Devices.Add(d);
        SelectedDevice=Devices.FirstOrDefault(d=>d.hardware_id==HardwareId);
        if(SelectedDevice!=null && secrets.DeviceId!=SelectedDevice.id){secrets.DeviceId=SelectedDevice.id;Store.SaveSecrets(secrets);}
        SelectedProject=Projects.FirstOrDefault(p=>p.device_id==secrets.DeviceId);Refresh();
    }
    public void ImportCompressor(string path) {
        var c=JsonSerializer.Deserialize<Compressor>(File.ReadAllText(path),Storage.Json)??throw new FormatException("JSON ei sisällä kompressoria.");
        if(string.IsNullOrWhiteSpace(c.Manufacturer) || !Fluids.Contains(c.Refrigerant))throw new FormatException("Valmistaja tai tuettu kylmäaine puuttuu.");
        foreach(var x in new[]{c.MassFlowCoefficients,c.PowerCoefficients,c.CapacityCoefficients})if(x!=null && (x.Length!=10 || x.Any(v=>!double.IsFinite(v))))throw new FormatException("EN12900-sarjassa on oltava 10 äärellistä kerrointa.");
        Settings.Compressor=c;Settings.Fluid=c.Refrigerant;Save();Refresh();Message="Kompressorin tiedot tuotiin. Tarkista valmistajan mittausalue ja yksiköt.";
    }
    public void Dispose() {life.Cancel();timer.Stop();scan?.Cancel();udp?.Dispose();testo.Dispose();cloud.Dispose();life.Dispose();}
}
