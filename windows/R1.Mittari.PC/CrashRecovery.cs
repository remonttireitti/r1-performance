using System.Diagnostics;
using System.Text.Json;
using R1.Core;

namespace R1.PC;

/// <summary>
/// Kaatumisen jälkeinen automaattinen uudelleenkäynnistys.
///
/// Mittausaseman tehtävä on mitata keskeytyksettä, joten sovelluksen
/// kaatuminen ei saa jättää mittausta pysähtyneeksi. Kaatuminen kirjataan
/// levylle ja sovellus käynnistetään uudelleen muutaman sekunnin kuluttua.
///
/// Uudelleenkäynnistys estetään, jos edellinen kaatuminen tapahtui alle
/// minuutin päässä: muuten virheeseen joutunut käynnistys saisi aikaan
/// jatkuvan uudelleenkäynnistysketjun.
/// </summary>
public static class CrashRecovery {

    /// <summary>
    /// Kahden kaatumisen välin lyhin sallittu aika. Lyhyempi väli tarkoittaa,
    /// että käynnistysketju on katkennut ja ketju pysäytetään.
    /// </summary>
    public static readonly TimeSpan MinimumRestartInterval=RestartGuard.MinimumRestartInterval;

    /// <summary>
    /// Kuinka kauan uudelleenkäynnistystä odotetaan, jotta vanha prosessi
    /// ehtii sulkeutua ja vapauttaa yksinstanssilukon.
    /// </summary>
    public static readonly TimeSpan RestartDelay=TimeSpan.FromSeconds(3);

    /// <summary>
    /// Onko kaatumisen merkki tallennettu.
    /// </summary>
    /// <param name="root">sovelluksen paikallisen datan kansio</param>
    public static string MarkerPath(string root)=>Path.Combine(root,"last-crash.json");

    /// <summary>
    /// Kirjaa kaatuminen levylle.
    /// </summary>
    public static void Record(string root,string message) {
        try {
            Directory.CreateDirectory(root);
            var payload=JsonSerializer.Serialize(new {at=DateTimeOffset.UtcNow.ToString("O"),message});
            File.WriteAllText(MarkerPath(root),payload);
        } catch { }
    }

    /// <summary>
    /// Lukee kaatumisen merkin.
    /// </summary>
    /// <returns>kaatumisen aika ja syy, tai null jos merkkiä ei ole</returns>
    public static (DateTimeOffset? At,string? Message)? Read(string root) {
        try {
            var path=MarkerPath(root);
            if(!File.Exists(path))return null;
            using var json=JsonDocument.Parse(File.ReadAllText(path));
            var root_=json.RootElement;
            DateTimeOffset? at=null;
            if(root_.TryGetProperty("at",out var raw)&&raw.ValueKind==JsonValueKind.String&&DateTimeOffset.TryParse(raw.GetString(),out var parsed))at=parsed;
            string? message=null;
            if(root_.TryGetProperty("message",out var rawMessage))message=rawMessage.GetString();
            return (at,message);
        } catch { return null; }
    }

    /// <summary>
    /// Poistaa kaatumisen merkin.
    /// </summary>
    public static void Clear(string root) {
        try { var path=MarkerPath(root);if(File.Exists(path))File.Delete(path); } catch { }
    }

    /// <summary>
    /// Saako sovellus käynnistää itsensä uudelleen.
    ///
    /// @param previousCrash edellisen kaatumisen aika
    /// @param now nykyinen aika
    /// @returns true, jos uudelleenkäynnistys on sallittu
    public static bool ShouldRestart(DateTimeOffset? previousCrash,DateTimeOffset now)
        => RestartGuard.ShouldRestart(previousCrash,now);

    /// <summary>
    /// Käynnistää sovelluksen uudelleen odotettuaan.
    ///
    /// Uudelleenkäynnistys tehdään erillisessä prosessissa, joka odottaa
    /// hetken ennen käynnistystä: näin vanha prosessi sulkeutuu ja vapauttaa
    /// yksinstanssilukon ennen uuden prosessin aloitusta.
    /// </summary>
    /// <param name="executablePath">sovelluksen suoritettavan tiedoston polku</param>
    public static void ScheduleRestart(string executablePath) {
        if(string.IsNullOrWhiteSpace(executablePath))return;
        try {
            var arguments=$"-NoProfile -WindowStyle Hidden -Command \"Start-Sleep -Seconds {RestartDelay.TotalSeconds:0}; Start-Process -FilePath '{executablePath.Replace("'","''")}'\"";
            Process.Start(new ProcessStartInfo("powershell.exe",arguments){CreateNoWindow=true,UseShellExecute=false})?.Dispose();
        } catch { }
    }
}
