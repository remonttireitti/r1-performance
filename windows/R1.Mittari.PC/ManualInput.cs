using System.Globalization;
using R1.Core;
namespace R1.PC;
public sealed class ManualInput(Role role,Action changed) : Notify {
    public Role Role {get;}=role;public string Label=>Role.Label;
    public string Unit=>Role.Kind switch {Kind.Pressure=>"bar(g)",Kind.Temperature or Kind.DewPoint=>"°C",Kind.Velocity=>"m/s",Kind.VolumeFlow=>RoleUnits.Unit(Role.Id),Kind.Humidity=>"%",Kind.Power=>"kW",_=>""};
    private string text="";public string Text {get=>text;set{if(!Set(ref text,value))return;Error="";Value=null;if(value.Trim()!=""){var clean=value.Trim().Replace('−','-').Replace('–','-').Replace(',','.');if(!double.TryParse(clean,NumberStyles.Float,CultureInfo.InvariantCulture,out var n)||!double.IsFinite(n)||Math.Abs(n)>1000000)Error="Virheellinen luku";else if(Role.Kind==Kind.Humidity&&(n<0||n>100)||Role.Kind is Kind.Velocity or Kind.VolumeFlow or Kind.Power&&n<0)Error="Arvo ei ole sallitulla alueella";else Value=Role.Kind==Kind.Power?n*1000:n;}Changed(nameof(Status));changed();}}
    public double? Value {get;private set;}public string Error {get;private set;}="";
    /// <summary>Projektista luettu arvo. Ei käynnistä tallennusta.</summary>
    public void LoadStored(double? payloadValue) {
        if(payloadValue is not {} stored||!double.IsFinite(stored)) {
            if(text==""&&Value==null)return;
            text="";Value=null;Error="";
            Changed(nameof(Text));Changed(nameof(Status));Changed(nameof(Value));
            return;
        }
        var shown=Role.Kind==Kind.Power?stored/1000:stored;
        var next=shown.ToString("0.###",CultureInfo.InvariantCulture);
        text=next;Error="";Value=Role.Kind==Kind.Power?shown*1000:shown;
        Changed(nameof(Text));Changed(nameof(Status));Changed(nameof(Value));
    }
    /// <summary>Mittauspisteen tila käyttöliittymää varten.</summary>
    public string Status=>Error!=""?"virhe":Value!=null?"KÄSIN":"puuttuu";
    public Input AsInput()=>new(new Channel("MANUAL-"+Role.Id,"Käsin",Role.Id,Text,Role.Kind,Value,Role.Kind==Kind.Power?"W":Unit),Role.Id,true);
}
