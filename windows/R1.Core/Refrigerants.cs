namespace R1.Core;

/// <summary>
/// Projektin kylmäainekoodit. Sama lista kuin verkkokäyttöliittymässä.
/// Tallennusmuoto on ilman väliviivaa, esimerkiksi R410A.
/// </summary>
public static class Refrigerants {
    public static readonly string[] All = {
        "R32","R410A","R290","R134a","R407C","R404A","R507A","R407A","R407F","R417A","R422D","R427A","R438A",
        "R1234yf","R1234ze(E)","R454B","R454C","R455A","R448A","R449A","R452A","R452B","R513A","R513B","R450A","R466A",
        "R744","R600a","R717","R1270","R22"
    };
    /// <summary>Vanha muoto R-410A normalisoituu koodiksi R410A.</summary>
    public static string Normalize(string? raw) {
        if(string.IsNullOrWhiteSpace(raw)) return "";
        var text=raw.Trim().Replace(" ","");
        if(text.Length>2 && (text[0]=='R'||text[0]=='r') && text[1]=='-') text="R"+text[2..];
        if(text.StartsWith('r')) text="R"+text[1..];
        foreach(var code in All) if(string.Equals(code,text,StringComparison.OrdinalIgnoreCase)) return code;
        return text;
    }
    public static bool IsKnown(string? raw) => All.Contains(Normalize(raw));
    public const string MissingTable="kyllästystaulukko puuttuu";
}
