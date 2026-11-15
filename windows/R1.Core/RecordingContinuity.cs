using System.Text.Json;

namespace R1.Core;

/// <summary>
/// Mittauksen jatkuvuus prosessin tappiota varten.
///
/// Mittausasema on usein yksin kentällä: sähkökatko, Windowsin päivitys tai
/// sovelluksen kaatuminen ei saa katkaista mittausjaksoa. Kun asema käynnistyy
/// uudelleen, päätös tehdään aina samalla säännöllä kuin tabletilla:
///
/// - pilvessä on avoin tallennusjakso: samaa jaksoa jatketaan, uutta ei avata;
/// - jaksoa ei ole, mutta mittaus oli käynnissä: mittaus jatkuu;
/// - mitään ei ollut käynnissä: käyttäjä aloittaa tallennuksen käsin.
///
/// Päätös on pelkkä funktio, jotta se voidaan testata ilman Windowsia.
/// </summary>
public static class RecordingContinuity {

    /// <summary>
    /// Käynnistyksen jälkeen tiedossa oleva tilanne.
    /// </summary>
    /// <param name="hasAccessToken">onko käyttäjä kirjautunut ja token saatavilla</param>
    /// <param name="hasProject">onko mittausprojekti valittuna</param>
    /// <param name="measurementWasRunning">oliko tallennus käynnissä ennen uudelleenkäynnistystä</param>
    /// <param name="openRecordingSessionId">pilvessä olevan avoimen jakson tunnus</param>
    /// <param name="currentRecordingSessionId">tilassa jo käytössä oleva jakso</param>
    public sealed record Situation(
        bool HasAccessToken,
        bool HasProject,
        bool MeasurementWasRunning,
        string? OpenRecordingSessionId=null,
        string? CurrentRecordingSessionId=null);

    /// <summary>
    /// Käynnistyksen jälkeinen päätös.
    /// </summary>
    /// <param name="resumeMeasurement">jatkuuko tallennus</param>
    /// <param name="recordingSessionId">käytettävä jakson tunnus</param>
    /// <param name="needsManualStart">onko käyttäjän aloitettava käsin</param>
    /// <param name="reason">perustelut käyttäjän näytettäväksi</param>
    public sealed record Decision(
        bool ResumeMeasurement,
        string? RecordingSessionId,
        bool NeedsManualStart,
        string Reason);

    /// <summary>
    /// Päätää käynnistyksen jälkeisen toiminnon.
    /// </summary>
    public static Decision Decide(Situation situation) {
        if(!situation.HasAccessToken)
            return new(false,null,true,"Kirjautuminen puuttuu - käyttäjä aloittaa mittauksen käsin.");

        var open=situation.OpenRecordingSessionId?.Trim()??"";
        if(open!="") {
            // Sama jakso on jo käytössä: sitä ei luoda uudelleen, jotta
            // mittauksen historia pysyy yhtenäisenä katkon yli.
            var already=open==situation.CurrentRecordingSessionId;
            return new(true,open,false,already
                ?"Tallennusjakso on jo käynnissä - jatketaan samaa jaksoa."
                :"Tallennusjakso palautettiin - tallennus jatkuu keskeytyneestä kohdasta.");
        }

        if(situation.MeasurementWasRunning)
            return new(true,null,false,"Tallennus jatkuu keskeytyneestä kohdasta.");

        return new(false,null,true,situation.HasProject
            ?"Ei käynnissä olevaa tallennusjaksoa."
            :"Ei valittua mittausprojektia.");
    }
}

/// <summary>
/// Uudelleenkäynnistyksen sääntö.
///
/// Kaatunut sovellus käynnistetään uudelleen, jotta mittausjakso jatkuu.
/// Jos kaatuminen toistuu alle minuutin päässä, käynnistysketju pysäytetään:
/// muuten virheeseen joutunut käynnistys ei koskaan pääsisi edistymään.
/// </summary>
public static class RestartGuard {

    /// <summary>
    /// Kahden kaatumisen välin lyhin sallittu aika.
    /// </summary>
    public static readonly TimeSpan MinimumRestartInterval=TimeSpan.FromMinutes(1);

    /// <summary>
    /// Saako sovellus käynnistää itsensä uudelleen.
    /// </summary>
    /// <param name="previousCrash">edellisen kaatumisen aika</param>
    /// <param name="now">nykyinen aika</param>
    /// <returns>true, jos uudelleenkäynnistys on sallittu</returns>
    public static bool ShouldRestart(DateTimeOffset? previousCrash,DateTimeOffset now)
        => previousCrash==null||now-previousCrash.Value>=MinimumRestartInterval;
}

/// <summary>
/// Paikallinen merkki siitä, että tallennus oli käynnissä.
///
/// Merkki kirjoitetaan levylle heti tallennuksen alussa ja poistetaan
/// lopetettaessa. Se säilyy kaatumisen ja sähkökatkon yli, joten asema
/// tietää käynnistyessään, että mittaus oli käynnissä, vaikka pilveen ei
/// vielä saada yhteyttä.
/// </summary>
/// <param name="projectId">projekti, jonka mittaus oli käynnissä</param>
/// <param name="sessionId">pilvessä avoimen jakson tunnus, jos tiedossa</param>
/// <param name="startedAt">milloin tallennus aloitettiin</param>
public sealed record RecordingMarker(string ProjectId,string? SessionId,DateTimeOffset StartedAt);

/// <summary>
/// Tallennusmerkin levy- ja muistitiedostot.
///
/// Logiikka on R1.Core:ssa, jotta sitä voidaan testata ilman Windows-kohtaista
/// tallennusta.
/// </summary>
public static class RecordingMarkerFile {

    private static readonly JsonSerializerOptions JsonOptions=new(){PropertyNameCaseInsensitive=true,WriteIndented=true};

    /// <summary>
    /// Lukee merkin tiedostosta.
    /// </summary>
    /// <param name="path">mergin tiedoston polku</param>
    /// <returns>merkki tai null, jos merkkiä ei ole tai tiedosto on vioittunut</returns>
    public static RecordingMarker? Load(string path) {
        try {
            if(!File.Exists(path))return null;
            var marker=JsonSerializer.Deserialize<RecordingMarker>(File.ReadAllText(path),JsonOptions);
            return marker!=null&&!string.IsNullOrWhiteSpace(marker.ProjectId)?marker:null;
        } catch { return null; }
    }

    /// <summary>
    /// Kirjoittaa merkin tiedostoon.
    /// </summary>
    public static void Save(string path,RecordingMarker marker) {
        Directory.CreateDirectory(Path.GetDirectoryName(Path.GetFullPath(path))!);
        File.WriteAllText(path,JsonSerializer.Serialize(marker,JsonOptions));
    }

    /// <summary>
    /// Poistaa merkin tiedostosta.
    /// </summary>
    public static void Clear(string path) {
        try { if(File.Exists(path))File.Delete(path); } catch { }
    }
}
