using System.Globalization;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;

namespace R1.Core;

/// <summary>
/// Yhden vaiheen lukemat Shelly Pro 3EM -mittarista.
/// </summary>
/// <param name="Name">Vaiheen nimi: L1, L2 tai L3.</param>
/// <param name="VoltageV">Vaiheen jännite (V).</param>
/// <param name="CurrentA">Vaiheen virta (A).</param>
/// <param name="PowerW">Vaiheen pätöteho (W). Negatiivinen arvo tarkoittaa syöttöä verkkoon.</param>
/// <param name="ApparentPowerVa">Vaiheen näyttöteho (VA).</param>
/// <param name="PowerFactor">Vaiheen tehokerroin (0-1).</param>
public sealed record ShellyPhase(
    string Name,
    double? VoltageV,
    double? CurrentA,
    double? PowerW,
    double? ApparentPowerVa,
    double? PowerFactor);

/// <summary>
/// Shelly Pro 3EM -mittarin lukemat.
///
/// Laite on Gen2-laite, jonka RPC-rajapinta palauttaa hetkelliset
/// vaihekohtaiset lukemat yhdellä HTTP GET -kutsulla:
/// http://&lt;ip&gt;/rpc/EM.GetStatus?id=0
/// Vastaus sisältää jokaiselle vaiheelle jännitteen, virran, pätötehon ja
/// tehoktertoimen sekä vaiheiden summat.
/// </summary>
public sealed record ShellyData(
    double? TotalPowerW,
    double? TotalCurrentA,
    double? TotalApparentPowerVa,
    IReadOnlyList<ShellyPhase> Phases) {

    /// <summary>
    /// Lukee Shellyn RPC-vastauksen.
    ///
    /// Vastaus voi olla paljas tulos tai JSON-RPC-kääntö, jossa tulos on
    /// `result`-kohdassa. Molemmat muodot hyväksytään, koska laite ja
    /// emulaattori voivat palauttaa eri muodon.
    /// </summary>
    public static ShellyData Parse(string body) {
        using var doc=JsonDocument.Parse(body);
        var root=doc.RootElement;
        if(root.ValueKind!=JsonValueKind.Object) throw new FormatException("Shellyn vastaus ei ole JSON-objekti.");
        if(root.TryGetProperty("result",out var result)&&result.ValueKind==JsonValueKind.Object)root=result;
        double? Num(string key)=>root.TryGetProperty(key,out var x)&&x.ValueKind!=JsonValueKind.Null&&double.TryParse(x.ToString(),NumberStyles.Float,CultureInfo.InvariantCulture,out var n)&&double.IsFinite(n)?n:null;
        ShellyPhase Phase(string name,string prefix)=>new(
            name,
            Num(prefix+"_voltage"),
            Num(prefix+"_current"),
            Num(prefix+"_act_power")??Num(prefix+"_active_power"),
            Num(prefix+"_aprt_power"),
            Num(prefix+"_pf"));
        var phases=new List<ShellyPhase>{Phase("L1","a"),Phase("L2","b"),Phase("L3","c")};
        // Kokonaisteho summataan vaiheista, jos laite ei ilmoita sitä.
        var total=Num("total_act_power")??Num("total_active_power");
        if(total==null&&phases.Any(p=>p.PowerW!=null))total=phases.Sum(p=>p.PowerW??0);
        return new(total,Num("total_current"),Num("total_aprt_power"),phases);
    }

    /// <summary>
    /// Lukemat yhteiseen mittausmuotoon, jota laskenta käyttää.
    ///
    /// Avaimet ovat samat kuin ESP32-mittasalkussa, joten sähkötehon
    /// laskenta ei erota lähteitä: molemmat mittarit mittaavat kaikki kolme
    /// vaihetta erikseen.
    /// </summary>
    public PowerData ToPowerData() {
        var values=new Dictionary<string,double?>();
        for(var index=0;index<Phases.Count&&index<3;index++) {
            var phase=Phases[index];
            values["u"+(index+1)]=phase.VoltageV;
            values["i"+(index+1)]=phase.CurrentA;
            // Tehot ovat yhteisessä muodossa kilowattina, kuten ESP32-paketissa.
            values["p"+(index+1)]=phase.PowerW==null?null:phase.PowerW/1000.0;
            values["pf"+(index+1)]=phase.PowerFactor;
        }
        values["tp"]=TotalPowerW==null?null:TotalPowerW/1000.0;
        values["i_total"]=TotalCurrentA;
        return new(values);
    }
}

/// <summary>
/// Hakee Shelly Pro 3EM -mittarin lukemat lähiverkosta.
///
/// Mittari on samassa Wi-Fi-verkossa kuin mittausasema. Lukemat haetaan
/// suoraan laitteelta, joten pilvipalvelu ei ole välissä eikä pilvessä
/// tarvita mitään lisäasetusta.
/// </summary>
public sealed class ShellyClient : IDisposable {
    private readonly HttpClient http=new(new HttpClientHandler{UseProxy=false}){Timeout=TimeSpan.FromSeconds(4)};
    /// <summary>
    /// Tarkistaa Shellyn osoitteen.
    ///
    /// IP-osoitteen on oltava yksityisessä lähiverkossa. Verkkonimi sallitaan,
    /// koska laite julkaisee itsensä myös mDNS-nimellä.
    /// </summary>
    public static string ValidateHost(string host) {
        host=(host??"").Trim();
        if(host.Length==0) throw new FormatException("Anna Shelly Pro 3EM:n IP-osoite, esimerkiksi 192.168.50.61.");
        if(IPAddress.TryParse(host,out var ip)) {
            if(ip.AddressFamily!=AddressFamily.InterNetwork) throw new FormatException("Shellyn osoitteen on oltava IPv4-osoite.");
            var b=ip.GetAddressBytes();
            if(!(b[0]==10 || b[0]==192 && b[1]==168 || b[0]==172 && b[1]>=16 && b[1]<=31 || b[0]==127)) throw new FormatException("Shellyn osoitteen on oltava yksityisessä lähiverkossa.");
            return host;
        }
        if(!System.Text.RegularExpressions.Regex.IsMatch(host,@"^[a-z0-9][a-z0-9\-\.]{0,63}$")) throw new FormatException("Anna Shellyn IP-osoite tai verkkonimi, esimerkiksi 192.168.50.61.");
        return host;
    }
    /// <summary>Shelly Pro 3EM Gen2 -tilakysely.</summary>
    public static string StatusUrl(string host)=>$"http://{ValidateHost(host)}/rpc/EM.GetStatus?id=0";
    /// <summary>Hakee mittarin hetkelliset lukemat.</summary>
    public async Task<ShellyData> Read(string host,CancellationToken token=default) {
        var bytes=await http.GetByteArrayAsync(StatusUrl(host),token);
        return ShellyData.Parse(Encoding.UTF8.GetString(bytes));
    }
    /// <summary>
    /// Etsii Shelly Pro 3EM -mittarit valitusta yksityisestä /24-verkosta.
    ///
    /// Haku kysyy jokaiselta osoitteelta EM.GetStatus-rajapintaa. Vain laite,
    /// joka vastaa kelvollisella mittausobjektilla, hyväksytään.
    /// </summary>
    public async Task<string[]> Scan(string subnet,CancellationToken token,IProgress<int>? progress=null) {
        var prefix=ValidateHost(subnet.Trim().TrimEnd('.')+".1");
        prefix=string.Join('.',prefix.Split('.')[..3]);
        var found=new System.Collections.Concurrent.ConcurrentBag<string>();
        using var scanHttp=new HttpClient(new HttpClientHandler{UseProxy=false}){Timeout=TimeSpan.FromMilliseconds(700)};
        await Parallel.ForEachAsync(Enumerable.Range(1,254),new ParallelOptions{MaxDegreeOfParallelism=24,CancellationToken=token},async(i,ct)=>{
            var target=prefix+"."+i;
            try {
                var bytes=await scanHttp.GetByteArrayAsync(StatusUrl(target),ct);
                var data=ShellyData.Parse(Encoding.UTF8.GetString(bytes));
                if(data.Phases.Count==3) found.Add(target);
            } catch(Exception e) when(e is HttpRequestException or OperationCanceledException or JsonException or FormatException or System.Net.Sockets.SocketException) {}
            progress?.Report(i);
        });
        return found.OrderBy(x=>x,StringComparer.Ordinal).ToArray();
    }
    public void Dispose()=>http.Dispose();
}
