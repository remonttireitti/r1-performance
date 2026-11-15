using System.Diagnostics;
using Microsoft.Win32;

namespace R1.PC;

/// <summary>
/// Mittausaseman automaattinen käynnistys Windowsissa.
///
/// Mittausasema on kentällä yksin, joten sähkökatkon jälkeen se ei saa jäädä
/// odottamaan käyttäjää: käynnistys tehdään kirjautumisen yhteydessä, jolloin
/// sovellus käynnistyy uudelleen ja mittausjakso jatkuu keskeytyneestä
/// kohdasta.
///
/// Asetus tallennetaan nykyisen käyttäjän Run-avainten, joten sitä ei tarvita
/// järjestelmänvalvojan oikeuksia eikä se vaikuta muihin käyttäjiin.
/// </summary>
public static class AutoStart {

    /// <summary>Run-avain, johon käynnistyskomento tallennetaan.</summary>
    private const string RunKey=@"Software\Microsoft\Windows\CurrentVersion\Run";

    /// <summary>Arvon nimi Run-avaimessa.</summary>
    private const string ValueName="R1 Mittari PC";

    /// <summary>
    /// Käynnistyksen tila käyttöliittymää varten.
    /// </summary>
    public sealed record Status(bool Enabled,bool PathMatches,string? InstalledPath) {
        /// <summary>Onko automaattinen käynnistys käytössä ja oikeasta paikasta.</summary>
        public bool Active=>Enabled&&PathMatches;
    }

    /// <summary>
    /// Lukee automaattisen käynnistyksen tilan.
    /// </summary>
    public static Status Read() {
        string? installed=null;
        try {
            using var key=Registry.CurrentUser.OpenSubKey(RunKey);
            installed=key?.GetValue(ValueName) as string;
        } catch { }
        var enabled=!string.IsNullOrWhiteSpace(installed);
        return new(enabled,enabled&&PathsEqual(installed,ExecutablePath()),installed);
    }

    /// <summary>
    /// Ottaa automaattisen käynnistyksen käyttöön.
    /// </summary>
    /// <param name="executablePath">sovelluksen suoritettavan tiedoston polku</param>
    /// <returns>onnistuiko tallennus</returns>
    public static bool Enable(string executablePath) {
        if(string.IsNullOrWhiteSpace(executablePath))return false;
        try {
            using var key=Registry.CurrentUser.CreateSubKey(RunKey,true);
            if(key==null)return false;
            key.SetValue(ValueName,"\""+executablePath+"\"",RegistryValueKind.String);
            return true;
        } catch { return false; }
    }

    /// <summary>
    /// Poistaa automaattisen käynnistyksen.
    /// </summary>
    public static bool Disable() {
        try {
            using var key=Registry.CurrentUser.OpenSubKey(RunKey,true);
            if(key==null)return false;
            key.DeleteValue(ValueName,false);
            return true;
        } catch { return false; }
    }

    /// <summary>
    /// Käynnissä olevan sovelluksen suoritettavan tiedoston polku.
    /// </summary>
    public static string ExecutablePath() {
        var path=Environment.ProcessPath;
        if(!string.IsNullOrWhiteSpace(path))return path;
        try {
            using var current=Process.GetCurrentProcess();
            return current.MainModule?.FileName??"";
        } catch { return ""; }
    }

    /// <summary>
    /// Vertailee kahta polkua siten, että lainausmerkit ja loppuslash
    /// eivät aiheuta väärää vertailua.
    /// </summary>
    private static bool PathsEqual(string? left,string? right) {
        if(string.IsNullOrWhiteSpace(left)||string.IsNullOrWhiteSpace(right))return false;
        static string Normalise(string value)=>value.Trim().Trim('"').TrimEnd('\\','/');
        return string.Equals(Normalise(left),Normalise(right),StringComparison.OrdinalIgnoreCase);
    }
}
