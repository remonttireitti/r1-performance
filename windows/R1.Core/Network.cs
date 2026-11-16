using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;

namespace R1.Core;
public sealed class TestoClient : IDisposable {
    private readonly HttpClient http=new(new HttpClientHandler {UseProxy=false}) {Timeout=TimeSpan.FromSeconds(4)};
    public static string ValidateHost(string host) {
        host=host.Trim();
        if(!IPAddress.TryParse(host,out var ip) || ip.AddressFamily!=AddressFamily.InterNetwork) throw new FormatException("Anna Testo-laitteen IPv4-osoite, esimerkiksi 192.168.50.61.");
        var b=ip.GetAddressBytes();
        if(!(b[0]==10 || b[0]==192 && b[1]==168 || b[0]==172 && b[1]>=16 && b[1]<=31 || b[0]==127)) throw new FormatException("Testo-osoitteen on oltava yksityisessä lähiverkossa.");
        return host;
    }
    public async Task<LiveData> Read(string host,CancellationToken token=default) {
        var bytes=await http.GetByteArrayAsync($"http://{ValidateHost(host)}:54000/api/data/live",token);
        return Testo.Parse(Encoding.UTF8.GetString(bytes));
    }
    public static string[] LocalPrefixes() => NetworkInterface.GetAllNetworkInterfaces().Where(n=>n.OperationalStatus==OperationalStatus.Up && n.NetworkInterfaceType!=NetworkInterfaceType.Loopback)
        .SelectMany(n=>n.GetIPProperties().UnicastAddresses).Where(a=>a.Address.AddressFamily==AddressFamily.InterNetwork).Select(a=>string.Join('.',a.Address.ToString().Split('.')[..3])).Distinct().ToArray();
    /// <summary>
    /// Lähiverkosta löytynyt Testo Smart -sovellus.
    ///
    /// Kun lähiverkossa on kaksi Testo Smart -sovellusta, ne erotetaan toisistaan
    /// anturien avulla: kummallakin palvelimella on oma anturivalikoimansa.
    /// </summary>
    /// <param name="Host">Palvelimen IP-osoite.</param>
    /// <param name="AppVersion">Testo Smart -sovelluksen versio.</param>
    /// <param name="Probes">Anturien mallit (esimerkiksi T115i).</param>
    public record TestoCandidate(string Host,string? AppVersion,IReadOnlyList<string> Probes) {
        /// <summary>Anturit yhtenä listana, esimerkiksi "T115i, T549i".</summary>
        public string ProbeLabel=>string.Join(", ",Probes);
        /// <summary>Listarivin teksti: osoite, anturit ja versio.</summary>
        public string Label=>Probes.Count==0
            ? Host+(AppVersion!=null?$" · v{AppVersion}":"")
            : $"{Host} · {ProbeLabel}"+(AppVersion!=null?$" · v{AppVersion}":"");
    }
    /// <summary>
    /// Etsii lähiverkosta **kaikki** Testo Smart -palvelimet.
    ///
    /// Palautetaan kaikki löydetyt palvelimet, ei vain ensimmäistä, jotta
    /// käyttäjä voi valita oikean kun samassa verkkossa on kaksi sovellusta.
    /// </summary>
    public async Task<TestoCandidate[]> Scan(string subnet,CancellationToken token,IProgress<int>? progress=null) {
        var host=ValidateHost(subnet+".1");var found=new System.Collections.Concurrent.ConcurrentBag<TestoCandidate>(); int done=0;
        await Parallel.ForEachAsync(Enumerable.Range(1,254),new ParallelOptions {MaxDegreeOfParallelism=24,CancellationToken=token},async(i,ct)=> {
            var target=subnet+"."+i;
            try {
                using var tcp=new TcpClient();using var timeout=CancellationTokenSource.CreateLinkedTokenSource(ct);timeout.CancelAfter(400);
                await tcp.ConnectAsync(target,54000,timeout.Token);
                var data=await Read(target,ct);
                if(data.AppVersion!=null || data.Channels.Count>0)
                    found.Add(new TestoCandidate(target,data.AppVersion,data.Channels.Select(c=>c.Model).Distinct().OrderBy(m=>m).ToArray()));
            } catch(Exception e) when(e is SocketException or HttpRequestException or OperationCanceledException or JsonException) { }
            progress?.Report(Interlocked.Increment(ref done));
        });
        return found.OrderBy(x=>x.Host).ToArray();
    }
    public void Dispose()=>http.Dispose();
}
public record Project(string id,string name,string? device_id,string? refrigerant) { public override string ToString()=>name; }
public record Device(string id,string hardware_id,string? name) { public override string ToString()=>name ?? hardware_id; }
public record HttpSnapshot(int Status,string Body);
public sealed class IngestHttpException(string message,HttpStatusCode status,string responseBody) : HttpRequestException(message,null,status) {
    public string ResponseBody {get;}=responseBody;
}
public sealed class Cloud : IDisposable {
    public HttpSnapshot? LastIngestResponse {get;private set;}
    public const string BaseUrl="https://qvqmemeexberatbqxivw.supabase.co";
    // Public client key, identical to Android. Never ship a service-role key.
    public const string PublishableKey="sb_publishable_Ljypp6-QPEgUWYpgeTEt_g_VeMh_HlD";
    private readonly HttpClient http;
    /// <summary>
    /// Lähetysasetukset. Tyhjät (null) kentät jätetään pois, jotta
    /// pyynnön muoto pysyy vakaana (esimerkiksi project_id vain kun
    /// projekti on valittu).
    /// </summary>
    private static readonly JsonSerializerOptions Json=new() { DefaultIgnoreCondition=System.Text.Json.Serialization.JsonIgnoreCondition.WhenWritingNull };
    public Cloud(HttpMessageHandler? handler=null) { http=handler==null ? new HttpClient() : new HttpClient(handler);http.Timeout=TimeSpan.FromSeconds(20); }
    public async Task<JsonElement> Request(HttpMethod method,string path,object? body=null,string? token=null,string? deviceKey=null,CancellationToken ct=default,bool writeNulls=false) {
        var isIngest=path=="/functions/v1/r1-monitor-ingest";if(isIngest)LastIngestResponse=null;
        using var req=new HttpRequestMessage(method,BaseUrl+path);
        req.Headers.Add("apikey",PublishableKey);
        if(token!=null) req.Headers.Authorization=new("Bearer",token);
        if(deviceKey!=null) {if(!System.Text.RegularExpressions.Regex.IsMatch(deviceKey,"^[a-fA-F0-9]{64}$"))throw new FormatException("Laiteavaimen on oltava 64 heksamerkkiä.");req.Headers.Add("x-device-key",deviceKey);}
        if(body!=null)req.Content=new StringContent(JsonSerializer.Serialize(body,writeNulls?new JsonSerializerOptions():Json),Encoding.UTF8,"application/json");
        using var res=await http.SendAsync(req,ct);var text=await res.Content.ReadAsStringAsync(ct);
        if(isIngest)LastIngestResponse=new((int)res.StatusCode,text);
        if(!res.IsSuccessStatusCode) {
            var message=(int)res.StatusCode switch {
                401=>"Tunnus tai laiteavain hylättiin. Kirjaudu tai parita PC uudelleen.",403=>"Ei käyttöoikeutta tai laitetunnus ei vastaa avainta.",409=>"Laitetunnus on jo käytössä.",413=>"Mittauspaketti on liian suuri.",429=>"Liian monta pyyntöä. Odota hetki.",_=>"Palvelin hylkäsi pyynnön."
            };
            // Preserve only ingest response bodies for diagnostics, never request headers or auth responses.
            if(isIngest)throw new IngestHttpException($"{message} HTTP {(int)res.StatusCode}.",res.StatusCode,text);
            throw new HttpRequestException($"{message} HTTP {(int)res.StatusCode}.",null,res.StatusCode);
        }
        return string.IsNullOrWhiteSpace(text) ? JsonSerializer.SerializeToElement(new {}) : JsonDocument.Parse(text).RootElement.Clone();
    }
    public Task<JsonElement> Ingest(string hardware,string key,List<Reading> readings,CancellationToken ct=default,string? projectId=null,List<ProbeRoleReport>? probeRoles=null,bool liveOnly=false,string? token=null)=>Request(HttpMethod.Post,"/functions/v1/r1-monitor-ingest",new IngestRequest(hardware,Measurement.Version,readings,projectId,probeRoles,liveOnly),token:token,deviceKey:key,ct:ct);
    public void Dispose()=>http.Dispose();
}
