using System.Globalization;
using R1.Core;
namespace R1.PC;

/// <summary>
/// Käsinsyötettävä laskennan tulos (COP, tehot, massavirta).
///
/// Arvo koskee vain tätä analyysiä: sitä ei lähetetä anturimittauksena pilveen
/// eikä se kuulu trendiin. Tyhjä kenttä poistaa arvon.
/// </summary>
public sealed class ManualCalculatedInput : Notify {
    public string Key { get; }
    public string Label { get; }
    public string Unit { get; }
    private readonly Action changed;
    public ManualCalculatedInput(ManualCalculatedValue value, Action changed) {
        Key = value.Key; Label = value.Label; Unit = value.Unit; this.changed = changed;
    }
    private string text = "";
    public string Text {
        get => text;
        set {
            if (!Set(ref text, value)) return;
            Error = ""; Value = null;
            if (value.Trim() != "") {
                var clean = value.Trim().Replace('−', '-').Replace('–', '-').Replace(',', '.');
                if (!double.TryParse(clean, NumberStyles.Float, CultureInfo.InvariantCulture, out var n) || !double.IsFinite(n) || Math.Abs(n) > 1_000_000) {
                    Error = "Virheellinen luku";
                } else if (Key == "cop" && n < 0) {
                    Error = "COP ei voi olla negatiivinen";
                } else {
                    Value = n;
                }
            }
            Changed(nameof(Error));
            changed();
        }
    }
    public double? Value { get; private set; }
    public string Error { get; private set; } = "";
}
