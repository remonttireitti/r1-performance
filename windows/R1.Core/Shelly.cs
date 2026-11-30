using System.Globalization;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;

namespace R1.Core;

/// <summary>
/// Shelly EM3 / Pro 3EM -mittarin lukemat.
///
/// Laite voi olla kahden sukupolven oma:
///  * Gen2 (Shelly Pro 3EM) palauttaa vaiheet RPC-rajapinnassa
///    (http://&lt;ip&gt;/rpc/EM.GetStatus?id=0) ja kentillä a_, b_, c_.
///  * Gen1 (Shelly EM3) ei tunnista RPC-rajapintaa, vaan palauttaa
///    vaiheet taulukkona kentässä "emeters" (http://&lt;ip&gt;/status).
/// Molemmat muodot luetaan samalla tavalla, joten mittarin lukema ei
/// riipu siitä, kumpi laite on kyseessä.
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
/// Shelly EM3 / Pro 3EM -mittarin lukemat.
///
/// Vaiheet ovat L1, L2 ja L3. Kokonaisteho ja -virta ovat summat kaikista
/// vaiheista, jolloin ne vastaavat sähkön syöttöä verkkoon.
/// </summary>
public sealed record ShellyData(
    double? TotalPowerW,
    double? TotalCurrentA,
    double? TotalApparentPowerVa,
    IReadOnlyList<ShellyPhase> Phases) {

    public bool HasMeasurement => Phases.Any(p => p.PowerW != null || p.CurrentA != null || p.VoltageV != null);

    /// <summary>
    /// Lukee Shellyn RPC-vastauksen.
    ///
    /// Vastaus voi olla paljas tulos tai JSON-RPC-kääntö, jossa tulos on
    /// `result`-kohdassa. Molemmat muodot hyväksytään, koska laite ja
    /// emulaattori voivat palauttaa eri muodon. Gen1-laitteen (Shelly EM3)
    /// `emeters`-taulukko luetaan samalla tavalla.
    /// </summary>
    public static ShellyData Parse(string body) {
        using var doc=JsonDocument.Parse(body);
        var root=doc.RootElement;
        if(root.ValueKind!=JsonValueKind.Object) throw new FormatException("Shellyn vastaus ei ole JSON-objekti.");
        if(root.TryGetProperty("result",out var result)&&result.ValueKind==JsonValueKind.Object)root=result;
        double? Num(JsonElement element,string key)=>element.TryGetProperty(key,out var x)&&x.ValueKind!=JsonValueKind.Null&&double.TryParse(x.ToString(),NumberStyles.Float,CultureInfo.InvariantCulture,out var n)&&double.IsFinite(n)?n:null;
        // Gen1 (Shelly EM3): vaiheet taulukkona, kukin omilla kentillään.
        if(root.TryGetProperty("emeters",out var emeters)&&emeters.ValueKind==JsonValueKind.Array) {
            if(emeters.GetArrayLength()!=3 || emeters.EnumerateArray().Any(p=>p.ValueKind!=JsonValueKind.Object))
                throw new FormatException("Laite ei ole tuettu Shelly 3EM / Pro 3EM -sähkömittari. Tarkista IP-osoite.");
            var names=new[]{"L1","L2","L3"};
            var list=new List<ShellyPhase>();
            var index=0;
            foreach(var item in emeters.EnumerateArray()) {
                if(index>=names.Length) break;
                // is_valid = false tarkoittaa, ettei mittari ole mitannut vaihetta.
                var valid=!item.TryGetProperty("is_valid",out var flag)||flag.ValueKind!=JsonValueKind.False;
                var voltage=Num(item,"voltage");
                var current=Num(item,"current");
                list.Add(new(names[index],
                    valid?voltage:null,
                    valid?current:null,
                    valid?Num(item,"power"):null,
                    valid&&voltage!=null&&current!=null?voltage*current:null,
                    valid?Num(item,"pf"):null));
                index++;
            }
            var totalPower=Num(root,"total_power");
            if(totalPower==null&&list.Any(p=>p.PowerW!=null))totalPower=list.Sum(p=>p.PowerW??0);
            double? totalCurrent=list.Any(p=>p.CurrentA!=null)?(double?)list.Sum(p=>p.CurrentA??0):null;
            double? totalApparent=list.Any(p=>p.ApparentPowerVa!=null)?(double?)list.Sum(p=>p.ApparentPowerVa??0):null;
            return new(totalPower,totalCurrent,totalApparent,list);
        }
        // A relay/status response must never become three fabricated empty phases.
        if(!new[]{"a","b","c"}.All(p=>root.TryGetProperty(p+"_voltage",out _) && root.TryGetProperty(p+"_current",out _) && (root.TryGetProperty(p+"_act_power",out _) || root.TryGetProperty(p+"_active_power",out _))))
            throw new FormatException("Laite ei ole tuettu Shelly 3EM / Pro 3EM -sähkömittari. Tarkista IP-osoite.");
        // Gen2 (Shelly Pro 3EM): vaiheet a_, b_ ja c_.
        double? Num2(string key)=>Num(root,key);
        ShellyPhase Phase(string name,string prefix)=>new(
            name,
            Num2(prefix+"_voltage"),
            Num2(prefix+"_current"),
            Num2(prefix+"_act_power")??Num2(prefix+"_active_power"),
            Num2(prefix+"_aprt_power"),
            Num2(prefix+"_pf"));
        var phases=new List<ShellyPhase>{Phase("L1","a"),Phase("L2","b"),Phase("L3","c")};
        // Kokonaisteho summataan vaiheista, jos laite ei ilmoita sitä.
        var total=Num2("total_act_power")??Num2("total_active_power");
        if(total==null&&phases.Any(p=>p.PowerW!=null))total=phases.Sum(p=>p.PowerW??0);
        return new(total,Num2("total_current"),Num2("total_aprt_power"),phases);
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
/// Hakee Shelly EM3 / Pro 3EM -mittarin lukemat lähiverkosta.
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
        if(host.Length==0) throw new FormatException("Anna Shelly EM3:n tai Pro 3EM:n IP-osoite, esimerkiksi 192.168.50.120.");
        if(IPAddress.TryParse(host,out var ip)) {
            if(ip.AddressFamily!=AddressFamily.InterNetwork) throw new FormatException("Shellyn osoitteen on oltava IPv4-osoite.");
            var b=ip.GetAddressBytes();
            if(!(b[0]==10 || b[0]==192 && b[1]==168 || b[0]==172 && b[1]>=16 && b[1]<=31 || b[0]==127)) throw new FormatException("Shellyn osoitteen on oltava yksityisessä lähiverkossa.");
            return host;
        }
        if(!System.Text.RegularExpressions.Regex.IsMatch(host,@"^[a-z0-9][a-z0-9\-\.]{0,63}$")) throw new FormatException("Anna Shellyn IP-osoite tai verkkonimi, esimerkiksi 192.168.50.120.");
        return host;
    }
    /// <summary>Shelly Pro 3EM (Gen2) -tilakysely.</summary>
    public static string StatusUrl(string host)=>$"http://{ValidateHost(host)}/rpc/EM.GetStatus?id=0";
    /// <summary>Shelly EM3 (Gen1) -tilakysely.</summary>
    public static string LegacyStatusUrl(string host)=>$"http://{ValidateHost(host)}/status";
    /// <summary>
    /// Hakee mittarin hetkelliset lukemat.
    ///
    /// Ensin kysytään Gen2-rajapintaa. Jos laite vastaa 404 (tapahtuu
    /// Shelly EM3:llä, joka tuntee vain Gen1-rajapinnan), luetaan sama
    /// laite Gen1:n /status-polusta.
    /// </summary>
    public async Task<ShellyData> Read(string host,CancellationToken token=default) {
        try {
            var bytes=await http.GetByteArrayAsync(StatusUrl(host),token);
            return ShellyData.Parse(Encoding.UTF8.GetString(bytes));
        } catch(HttpRequestException error) when(error.StatusCode==HttpStatusCode.NotFound) {
            var legacy=await http.GetByteArrayAsync(LegacyStatusUrl(host),token);
            return ShellyData.Parse(Encoding.UTF8.GetString(legacy));
        }
    }
    /// <summary>
    /// Etsii Shelly EM3 / Pro 3EM -mittarit valitusta yksityisestä /24-verkosta.
    ///
    /// Haku kysyy jokaiselta osoitteelta ensin Gen2-rajapintaa ja tarvittaessa
    /// Gen1-rajapintaa. Vain laite, joka vastaa kelvollisella mittausobjektilla
    /// kolmelle vaiheelle, hyväksytään.
    /// </summary>
    public async Task<string[]> Scan(string subnet,CancellationToken token,IProgress<int>? progress=null) {
        var prefix=ValidateHost(subnet.Trim().TrimEnd('.')+".1");
        prefix=string.Join('.',prefix.Split('.')[..3]);
        var found=new System.Collections.Concurrent.ConcurrentBag<string>();
        using var scanHttp=new HttpClient(new HttpClientHandler{UseProxy=false}){Timeout=TimeSpan.FromMilliseconds(700)};
        await Parallel.ForEachAsync(Enumerable.Range(1,254),new ParallelOptions{MaxDegreeOfParallelism=24,CancellationToken=token},async(i,ct)=>{
            var target=prefix+"."+i;
            try {
                var data=await TryReadAsync(scanHttp,target,ct);
                if(data.Phases.Count==3) found.Add(target);
            } catch(Exception e) when(e is HttpRequestException or OperationCanceledException or JsonException or FormatException or System.Net.Sockets.SocketException) {}
            progress?.Report(i);
        });
        return found.OrderBy(x=>x,StringComparer.Ordinal).ToArray();
    }
    /// <summary>
    /// Lukee mittarin Gen2- tai Gen1-rajapinnasta.
    /// </summary>
    private static async Task<ShellyData> TryReadAsync(HttpClient client,string host,CancellationToken token) {
        try {
            var bytes=await client.GetByteArrayAsync(StatusUrl(host),token);
            return ShellyData.Parse(Encoding.UTF8.GetString(bytes));
        } catch(HttpRequestException error) when(error.StatusCode==HttpStatusCode.NotFound) {
            var legacy=await client.GetByteArrayAsync(LegacyStatusUrl(host),token);
            return ShellyData.Parse(Encoding.UTF8.GetString(legacy));
        }
    }
    public void Dispose()=>http.Dispose();
}
