namespace R1.Core;

/// <summary>
/// Mittausantureiden luotettavuus analysaattorin tulokseen.
///
/// R1 Mittarissa lämpötilat mitataan Testo-antureilla, joten analysaattorin
/// tuloksen luotettavuus on yli 80 %. Laatukamaversiossa on omat
/// PT1000-lämpötilamittarit, jolloin luotettavuus on markkinointiväitteitä
/// vastaavalla tasolla.
/// </summary>
public static class Reliability {
    /// <summary>Ilmoitus analysaattorin tuloksen luotettavuudesta Testo-antureilla.</summary>
    public const string TestoNotice="Testo-lämpötila-antureilla analysaatorin tuloksen luotettavuus on yli 80 %.";

    /// <summary>Laitteen ilmoittamat lämpötila-anturien yhteysmäärät.</summary>
    private static readonly string[] TemperatureStatusKeys={
        "_status_refrigerant_temp_connected",
        "_status_water_temp_connected",
        "_status_air_temp_connected",
    };

    /// <summary>
    /// Onko lämpötila-anturi yhdistetty.
    ///
    /// R1-laitteen lämpötila-anturit ovat Testo-antureita, joten yhdistynyt
    /// lämpötila-anturi tarkoittaa Testo-anturin olevan käytössä.
    /// </summary>
    /// <param name="reading">viimeisin näyte</param>
    /// <returns>true, kun ainakin yksi lämpötila-anturi on yhdistetty</returns>
    public static bool TestoTemperatureConnected(Reading? reading) {
        if(reading==null)return false;
        foreach(var key in TemperatureStatusKeys)
            if(reading.payload.TryGetValue(key,out var value)&&value is > 0)return true;
        return false;
    }
}
