namespace R1.Core;

/// <summary>
/// Estää toisen tallennuksen, kun projektiin on jo auki jakso toiselta laitteelta.
///
/// Sama laite jatkaa omaa jaksoaan. Jakso, jonka laitetta ei tiedetä, ei ole
/// toisen laitteen jakso: sitä jatketaan, jotta uutta riviä ei avata.
/// </summary>
public static class RecordingSessionGuard {
    /// <summary>
    /// Onko auki oleva jakso jonkun muun laitteen.
    /// </summary>
    /// <param name="sessionDeviceId">jakson device_id, tai tyhjä jos sitä ei ole</param>
    /// <param name="localDeviceId">tämän PC:n tai tabletin laitetunnus</param>
    public static bool IsForeign(string? sessionDeviceId,string? localDeviceId) {
        var session=(sessionDeviceId??"").Trim();
        if(session.Length==0) return false;
        return !string.Equals(session,(localDeviceId??"").Trim(),StringComparison.Ordinal);
    }

    /// <summary>Käyttäjälle näytettävä esto.</summary>
    public static string Message(string deviceLabel)=>"Tallennus käynnissä laitteella "+deviceLabel;
}
