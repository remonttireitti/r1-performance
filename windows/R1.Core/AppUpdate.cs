using System.Text.Json;

namespace R1.Core;

/// <summary>
/// Palvelimella julkaistu PC-sovelluksen versio.
///
/// Tiedot tulevat verkkosivun pc-version.json-tiedostosta, jonka julkaisutyö
/// kirjoittaa uusimmasta portable-paketista. Sovellus vertaa tätä omaan
/// asennettuun versioonsa ja tarjoaa päivityksen, jos uusempi on saatavilla.
/// </summary>
/// <param name="VersionName">julkaistu versionumerotunnus (esim. "1.0.39")</param>
/// <param name="DownloadUrl">ladattavan zip-paketin polku tai osoite</param>
/// <param name="SizeBytes">paketin koko tavuina</param>
/// <param name="Sha256">paketin tarkistussumma</param>
/// <param name="Notes">päivityksen pääkohdat (valinnainen)</param>
/// <param name="PublishedAt">julkaisuajankohta (valinnainen)</param>
public sealed record AppUpdateInfo(string VersionName,string DownloadUrl,long SizeBytes,string Sha256,string? Notes,string? PublishedAt);

/// <summary>
/// Versioiden vertailu osa kerrallaan.
///
/// "1.0.34" on uudempi kuin "1.0.33", koska viimeinen osa on suurempi.
/// Osat, joissa on pelkkiä numeroita, vertaillaan numeroina, joten
/// "1.10.0" on uurempi kuin "1.9.0". Muut osat vertaillaan sanallisesti.
///
/// Vertailu on varovainen: jos jokin osa on numero ja toinen tekstiä, ei
/// uutta versiota ilmoiteta, koska järjestystä ei voi päätellä. Tyhjä tai
/// virheellinen versionumerotunnus ei kaada mitään eikä koskaan ilmoita
/// turhaa päivitystä.
/// </summary>
public static class AppVersion {
    /// <summary>
    /// Onko palvelimella oleva versio uudempi kuin asennettu.
    /// </summary>
    /// <param name="remote">palvelimella oleva versionumerotunnus</param>
    /// <param name="local">asennettu versionumerotunnus</param>
    /// <returns>true, jos remote on uudempi</returns>
    public static bool IsNewer(string remote,string local) {
        if(string.IsNullOrWhiteSpace(remote)||string.IsNullOrWhiteSpace(local))return false;
        var remoteParts=Parts(remote);var localParts=Parts(local);
        if(remoteParts.Count==0||localParts.Count==0)return false;
        var count=Math.Max(remoteParts.Count,localParts.Count);
        for(var index=0;index<count;index++) {
            var remotePart=index<remoteParts.Count?remoteParts[index]:"0";
            var localPart=index<localParts.Count?localParts[index]:"0";
            var result=CompareParts(remotePart,localPart);
            // null = järjestystä ei voi päätellä, joten päivitystä ei tarjota.
            if(result is null)return false;
            if(result!=0)return result>0;
        }
        return false;
    }
    /// <summary>Jaetaan versionumerotunnus osiin (esim. "1.0.39" -> ["1","0","39"]).</summary>
    private static List<string> Parts(string version)=>version.Trim().TrimStart('v','V').Split('.').Select(p=>p.Trim()).Where(p=>p!="").ToList();
    /// <summary>Vertaillaan kahta osaa: numerot numeroina, muut sanallisesti.</summary>
    /// <returns>vertailun tulos tai null, jos osia ei voi verrata</returns>
    private static int? CompareParts(string a,string b) {
        var aNumber=long.TryParse(a,System.Globalization.NumberStyles.None,System.Globalization.CultureInfo.InvariantCulture,out var an)?an:(long?)null;
        var bNumber=long.TryParse(b,System.Globalization.NumberStyles.None,System.Globalization.CultureInfo.InvariantCulture,out var bn)?bn:(long?)null;
        if(aNumber is {} left&&bNumber is {} right)return left.CompareTo(right);
        if(aNumber is null&&bNumber is null)return string.CompareOrdinal(a,b);
        // Toinen osa on numero ja toinen tekstiä: järjestystä ei tiedetä.
        return null;
    }
}

/// <summary>
/// Hakee verkkosivulta julkaistun version tiedot.
///
/// Käytetään HttpClientiä aivan kuten muu pilviliikenne, jotta sama
/// välityspalvelin toimii myös asiakkaan lähiverkossa. Virhetilanteessa
/// palautetaan hiljaa null: päivityksen tarkistus ei saa kaataa sovellusta
/// eikä häiritä mittausta.
/// </summary>
public sealed class AppUpdateClient : IDisposable {
    /// <summary>Julkaistun version oletusosoite.</summary>
    public const string DefaultBaseUrl="https://bestcool.eu";
    /// <summary>Versiontiedoston polku verkkosivulla.</summary>
    public const string VersionPath="/r1-mittari/pc-version.json";
    /// <summary>Yhteyden ja vastauksen aikakatkaisu.</summary>
    private static readonly TimeSpan Timeout=TimeSpan.FromSeconds(10);
    private readonly HttpClient http;private readonly string baseUrl;
    /// <param name="baseUrl">verkkosivun perusosoite</param>
    public AppUpdateClient(string baseUrl=DefaultBaseUrl) {
        this.baseUrl=string.IsNullOrWhiteSpace(baseUrl)?DefaultBaseUrl:baseUrl.TrimEnd('/');
        http=new HttpClient{Timeout=Timeout};
    }
    /// <summary>
    /// Hakee versiontiedoston ja parsii sen.
    /// </summary>
    /// <returns>päivitystiedot tai null, jos haku tai parsinta epäonnistui</returns>
    public async Task<AppUpdateInfo?> FetchAsync(CancellationToken ct=default) {
        try {
            using var response=await http.GetAsync(baseUrl+VersionPath,ct);
            if(!response.IsSuccessStatusCode)return null;
            var body=await response.Content.ReadAsStringAsync(ct);
            var info=Parse(body);
            if(info==null)return null;
            // Versiontiedostossa oleva polku voi olla suhteellinen, jolloin se
            // yhdistetään perusosoitteeseen.
            return info with {DownloadUrl=ResolveDownloadUrl(baseUrl,info.DownloadUrl)};
        } catch(OperationCanceledException) when(!ct.IsCancellationRequested) {
            // Aikakatkaisu: päivitystieto jää puuttuvaksi.
            return null;
        } catch(OperationCanceledException) {
            throw;
        } catch(Exception) {
            // Verkkohäiriö: päivitystieto jää puuttuvaksi.
            return null;
        }
    }
    /// <summary>
    /// Parsii versiontiedoston sisällön.
    ///
    /// Puhdas funktio, joten sitä voi testata ilman verkkoa. Puuttuville
    /// kentille käytetään turvallista oletusta. Jos versionumerotunnus
    /// puuttuu, palautetaan null: ilman sitä ei tiedetä, mitä versiota
    /// verrataan.
    /// </summary>
    /// <param name="json">versiontiedoston sisältö</param>
    /// <returns>päivitystiedot tai null, jos sisältö ei kelpaa</returns>
    public static AppUpdateInfo? Parse(string json) {
        if(string.IsNullOrWhiteSpace(json))return null;
        try {
            using var document=JsonDocument.Parse(json);
            var root=document.RootElement;
            if(root.ValueKind!=JsonValueKind.Object)return null;
            var version=Text(root,"versionName").Trim();
            if(version=="")return null;
            return new AppUpdateInfo(version,Text(root,"downloadUrl").Trim(),Number(root,"sizeBytes"),Text(root,"sha256").Trim(),Optional(root,"notes"),Optional(root,"publishedAt"));
        } catch(JsonException) {
            // Virheellinen sisältö: päivitystieto jää puuttuvaksi.
            return null;
        }
    }
    /// <summary>
    /// Yhdistää versiontiedoston latausosoitteen perusosoitteen kanssa.
    ///
    /// Julkaisutyö kirjoittaa kenttään suhteellisen polun, jolloin se
    /// yhdistetään perusosoitteeseen. Absoluuttinen http- tai https-osoite
    /// käytetään sellaisenaan.
    /// </summary>
    /// <param name="baseUrl">perusosoite (loppu-"/" poistetaan)</param>
    /// <param name="url">versiontiedoston polku tai absoluuttinen osoite</param>
    /// <returns>käyttökelpoinen osoite</returns>
    public static string ResolveDownloadUrl(string baseUrl,string url) {
        var clean=(url??"").Trim();
        if(clean=="")return "";
        if(clean.StartsWith("http",StringComparison.OrdinalIgnoreCase))return clean;
        return (baseUrl??"").TrimEnd('/')+"/"+clean.TrimStart('/');
    }
    /// <summary>Lukee JSON-objektin kentän tekstinä (tyhjä, jos kenttä puuttuu).</summary>
    private static string Text(JsonElement root,string key)=>root.TryGetProperty(key,out var value)&&value.ValueKind==JsonValueKind.String?value.GetString()??"":"";
    /// <summary>Lukee JSON-objektin kentän lukuna (0, jos kenttä puuttuu).</summary>
    private static long Number(JsonElement root,string key)=>root.TryGetProperty(key,out var value)&&value.ValueKind==JsonValueKind.Number&&value.TryGetInt64(out var number)?number:0L;
    /// <summary>Lukee JSON-objektin valinnaisen kentän (null, jos kenttä puuttuu tai on tyhjä).</summary>
    private static string? Optional(JsonElement root,string key) {
        var text=Text(root,key).Trim();
        return text==""?null:text;
    }
    /// <summary>Suljee HTTP-yhteyden.</summary>
    /// <summary>
    /// Lataa päivityspaketin kansioon ja tarkistaa sen SHA-256-summan.
    ///
    /// Paketti tallennetaan ensin .part-tiedostoksi. Jos summa puuttuu tai ei
    /// täsmää, tiedosto poistetaan eikä sitä avata.
    /// </summary>
    /// <returns>tarkistetun paketin polku</returns>
    public async Task<string> DownloadAsync(AppUpdateInfo info,string folder,CancellationToken ct=default) {
        if(string.IsNullOrWhiteSpace(info.Sha256))throw new InvalidOperationException("Päivityksen tarkistussumma puuttuu, joten pakettia ei avata.");
        Directory.CreateDirectory(folder);
        var target=Path.Combine(folder,$"R1-Mittari-PC-{info.VersionName}-portable.zip");
        var partial=target+".part";
        using(var download=new HttpClient{Timeout=TimeSpan.FromMinutes(15)})
        using(var response=await download.GetAsync(info.DownloadUrl,HttpCompletionOption.ResponseHeadersRead,ct)) {
            if(!response.IsSuccessStatusCode)throw new InvalidOperationException($"Lataus epäonnistui (HTTP {(int)response.StatusCode}).");
            await using var input=await response.Content.ReadAsStreamAsync(ct);
            await using var output=File.Create(partial);
            await input.CopyToAsync(output,ct);
        }
        if(!UpdateChecksum.Matches(partial,info.Sha256)) {
            File.Delete(partial);
            throw new InvalidOperationException("Tarkistussumma ei täsmää, joten pakettia ei avata.");
        }
        File.Move(partial,target,true);
        return target;
    }
    public void Dispose()=>http.Dispose();
}

/// <summary>SHA-256-tarkistus ladatulle päivitykselle.</summary>
public static class UpdateChecksum {
    public static string Sha256Hex(string path) {
        using var stream=File.OpenRead(path);
        return Convert.ToHexString(System.Security.Cryptography.SHA256.HashData(stream)).ToLowerInvariant();
    }
    /// <summary>Täsmääkö tiedosto odotettuun summaan (kirjainkoko ei merkitse). Puuttuva summa = ei täsmää.</summary>
    public static bool Matches(string path,string? expected) {
        var want=(expected??"").Trim().ToLowerInvariant();
        if(want.Length!=64||!File.Exists(path))return false;
        return Sha256Hex(path)==want;
    }
}
