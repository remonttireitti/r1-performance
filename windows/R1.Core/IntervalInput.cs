using System.Globalization;
namespace R1.Core;
// Keep draft text separate from the saved numeric value. Live notifications must never
// replace the user's half-typed "0," with the last saved number.
public sealed class IntervalInput(double initial) {
    public string Text {get;private set;}=initial.ToString("0.##",CultureInfo.GetCultureInfo("fi-FI"));
    public double Applied {get;private set;}=initial;
    public string Error {get;private set;}="";
    public bool Edit(string text) {
        Text=text;
        if(!double.TryParse(text.Trim().Replace(',','.'),NumberStyles.Float,CultureInfo.InvariantCulture,out var value) || !double.IsFinite(value) || value<.5 || value>60) {
            Error="Syötä mittausväli 0,5–60 sekuntia (pilkku tai piste).";return false;
        }
        Error="";var changed=Applied!=value;Applied=LiveMeasurementPolicy.ValidateInterval(value);return changed;
    }
}
