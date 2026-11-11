using System.Text.Json;

namespace R1.Core;

/// Lähetysjonon tiedostokäsittely.
///
/// Näytteet säilyvät levyllä, kun pilvi ei ole tavoitettavissa, ja ne
/// lähetetään heti yhteyden palautuessa. Jokainen näyte muistaa projektin,
/// johon se kuului tallennushetkellä, joten offline-jonosta synkkitty lukema
/// osuu oikeaan projektiin.
///
/// Logiikka on R1.Core:ssa, jotta se voidaan testata ilman Windows-kohtaista
/// tallennusta.
public static class PendingQueueFile {

    /** JSON-asetukset (samat kuin tallennuksessa). */
    private static readonly JsonSerializerOptions JsonOptions=new(){PropertyNameCaseInsensitive=true,WriteIndented=true};

    /// Lukee jonon tiedostosta.
    ///
    /// Vanha jono, jossa näytteillä ei ole projektia, luetaan sellaisenaan,
    /// jottei kesken olevaa mittausta menetettäisi päivityksen yhteydessä.
    ///
    /// @param path jonon tiedoston polku
    /// @return näytteet aikajärjestyksessä
    public static List<PendingSample> Load(string path) {
        if(!File.Exists(path))return new();
        var text=File.ReadAllText(path);
        // Uusi muoto: näytteellä on projekti ja itse lukema.
        var samples=JsonSerializer.Deserialize<List<PendingSample>>(text,JsonOptions);
        if(samples!=null && samples.All(s=>s!=null && s.Reading!=null))return samples;
        // Vanha muoto: pelkkä lukema ilman projektia. Se deserialisoituu
        // uuteen muotoon vain osittain, joten vanhat rivit tunnistetaan
        // lukeman puuttumisesta.
        var legacy=JsonSerializer.Deserialize<List<Reading>>(text,JsonOptions);
        return legacy==null ? new() : legacy.Where(r=>r!=null).Select(r=>new PendingSample(null,r)).ToList();
    }

    /// Kirjoittaa jonon tiedostoon.
    ///
    /// @param path jonon tiedoston polku
    /// @param queue näytteet
    public static void Save(string path,List<PendingSample> queue) =>
        File.WriteAllText(path,JsonSerializer.Serialize(queue,JsonOptions));
}
