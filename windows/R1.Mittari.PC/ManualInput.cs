using System.Globalization;
using R1.Core;
namespace R1.PC;
public sealed class ManualInput(Role role,Action changed) : Notify {
    public Role Role {get;}=role;public string Label=>Role.Label;
    public string Unit=>Role.Kind switch {Kind.Pressure=>"bar(g)",Kind.Temperature or Kind.DewPoint=>"°C",Kind.Velocity=>"m/s",Kind.VolumeFlow=>Role.Id.Contains("WaterFlow")?"l/min":"m³/h",Kind.Humidity=>"%",Kind.Power=>"kW",_=>""};
    private string text="";public string Text {get=>text;set{if(!Set(ref text,value))return;Error="";Value=null;if(value.Trim()!=""){var clean=value.Trim().Replace('−','-').Replace('–','-').Replace(',','.');if(!double.TryParse(clean,NumberStyles.Float,CultureInfo.InvariantCulture,out var n)||!double.IsFinite(n)||Math.Abs(n)>1000000)Error="Virheellinen luku";else if(Role.Kind==Kind.Humidity&&(n<0||n>100)||Role.Kind is Kind.Velocity or Kind.VolumeFlow or Kind.Power&&n<0)Error="Arvo ei ole sallitulla alueella";else Value=Role.Kind==Kind.Power?n*1000:Role.Kind==Kind.VolumeFlow&&Role.Id.Contains("WaterFlow")?n*.06:n;}Changed(nameof(Status));changed();}}
    public double? Value {get;private set;}public string Error {get;private set;}="";
    /// <summary>Mittauspisteen tila käyttöliittymää varten.</summary>
    public string Status=>Error!=""?"virhe":Value!=null?"käsinarvo":"puuttuu";
    public Input AsInput()=>new(new Channel("MANUAL-"+Role.Id,"Käsin",Role.Id,Text,Role.Kind,Value,Role.Kind==Kind.Power?"W":Role.Kind==Kind.VolumeFlow?"m³/h":Unit),Role.Id,true);
}
