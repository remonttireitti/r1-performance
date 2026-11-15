using System.Globalization;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using R1.Core;

namespace R1.PC;

/// <summary>
/// Mollier-kaavio (ilman h, x -diagrammi) erillisenä ikkunana.
///
/// Kaavio näyttää ILP:n höyrystimen puolen ilman jäähdytyksen ja kuivatuksen
/// sekä lauhduttimen puolen ilman lämmityksen, jos lauhdutuspuoli on ilmaa.
///
/// Kaavion käyttöönotto on projektin päätös: valinta tehdään
/// verkkokäyttöliittymässä projektin asetuksista. Jos kaavio ei ole
/// käytössä tai ilman kosteutta ei mitata, ikkuna kertoo tämän selvästi.
/// </summary>
public partial class MollierWindow : Window {
    /// <summary>Valittu ilmapuoli.</summary>
    private MollierSide side=MollierSide.Evap;
    /// <summary>
    /// Esimerkkitila: kaavio piirretään esimerkkilukemilla. Käytetään vain
    /// automaattisessa kuvatestissä, jossa oikeaa mittausta ei ole.
    /// </summary>
    public bool ExampleMode {get;set;}
    public MollierWindow() {
        InitializeComponent();
        Loaded+=(_,_)=>{
            if(DataContext is Station station)station.PropertyChanged+=StationChanged;
            Update();
        };
        Closed+=(_,_)=>{if(DataContext is Station station)station.PropertyChanged-=StationChanged;};
    }
    private void CloseClick(object sender,RoutedEventArgs e)=>Close();
    /// <summary>Siirtää ikkunan hiirellä otsikkorivestä tarttumalla.</summary>
    private void DragBarMouseDown(object sender,MouseButtonEventArgs e) {
        if(IsButton(e.OriginalSource)||IsSlider(e.OriginalSource))return;
        if(e.ButtonState==MouseButtonState.Pressed)DragMove();
    }
    /// <summary>Asettaa ikkunan näkyvyyden käyttäjän valitsemaan arvoon.</summary>
    private void OpacityChanged(object sender,RoutedPropertyChangedEventArgs<double> e){if(e.NewValue>0)Opacity=e.NewValue;}
    /// <summary>Kertoo, onko hiiren kohde painike tai painikkeen sisältö.</summary>
    private static bool IsButton(object? source){var element=source as DependencyObject;while(element is not null){if(element is Button)return true;element=VisualTreeHelper.GetParent(element);}return false;}
    /// <summary>Kertoo, onko hiiren kohteena näkyvyyden säädin.</summary>
    private static bool IsSlider(object? source){var element=source as DependencyObject;while(element is not null){if(element is Slider)return true;element=VisualTreeHelper.GetParent(element);}return false;}
    /// <summary>Aseman vaihtuessa kaavio piirtyy uudelleen.</summary>
    private void EvapClick(object sender,RoutedEventArgs e){side=MollierSide.Evap;Update();}
    /// <summary>Aseman vaihtuessa kaavio piirtyy uudelleen.</summary>
    private void CondClick(object sender,RoutedEventArgs e){side=MollierSide.Cond;Update();}
    /// <summary>
    /// Mittausaseman vaihtuessa kaavio päivittyy: luvut tulevat samasta
    /// näytteestä kuin piirikaavio.
    /// </summary>
    private void StationChanged(object? sender,System.ComponentModel.PropertyChangedEventArgs e) {
        if(!Dispatcher.CheckAccess()){Dispatcher.BeginInvoke(new Action(Update));return;}
        Update();
    }
    /// <summary>Esimerkkilukemat kaavion kuvatestiä varten.</summary>
    public static MollierInput ExampleInput(MollierSide side)=>side==MollierSide.Evap
        ?new MollierInput {Side=MollierSide.Evap,InTempC=27,OutTempC=14,InRhPct=50,OutRhPct=90,AirflowM3h=600}
        :new MollierInput {Side=MollierSide.Cond,InTempC=14,OutTempC=27,InRhPct=90,OutRhPct=40,AirflowM3h=600};
    /// <summary>
    /// Päivittää kaavion ja yhteenvodon nykyisen lukeman perusteella.
    /// </summary>
    public void Update() {
        var station=DataContext as Station;
        var project=station?.SelectedProjectConfiguration;
        // Esimerkkitilassa molemmat ilmapuolet näytetään, koska kaavio
        // piirretään esimerkkilukemilla eikä projektin puolia ole.
        var evapAir=ExampleMode||project==null||EquipmentSides.IsAir(project.EvapSide);
        var condAir=ExampleMode||(project!=null&&EquipmentSides.IsAir(project.CondSide));
        CondButton.Visibility=condAir?Visibility.Visible:Visibility.Collapsed;
        EvapButton.Visibility=evapAir?Visibility.Visible:Visibility.Collapsed;
        if(!evapAir&&!condAir)side=MollierSide.Evap;
        else if(side==MollierSide.Cond&&!condAir)side=MollierSide.Evap;
        else if(side==MollierSide.Evap&&!evapAir)side=MollierSide.Cond;
        // Esimerkkitilassa kaavio piirretään esimerkkilukemilla, joten
        // projektin asetuksia ei tarkisteta.
        var notice=ExampleMode?null:Notice(project,evapAir,condAir);
        MollierResult? result=null;
        if(notice==null) {
            var input=ExampleMode?ExampleInput(side):Mollier.InputFromValues(side,Values(station,project));
            result=Mollier.Diagram(input);
            if(!result.Available)notice=result.Reason;
        } else {
            // Kaaviota ei piirretä, mutta syy näytetään myös kuva-alueella.
            result=new MollierResult {
                Available=false,Reason=notice,Side=side,Direction=side==MollierSide.Evap?MollierDirection.Cooling:MollierDirection.Heating,
                Title=side==MollierSide.Evap?"Höyrystin: ilman jäähdytys ja kuivatus":"Lauhdutin: ilman lämmitys",
            };
        }
        Diagram.Result=result;
        NoticeHost.Visibility=notice==null?Visibility.Collapsed:Visibility.Visible;
        NoticeTextBlock.Text=notice??"";
        Subtitle.Text=SubtitleText(project);
        SummaryPanel.Children.Clear();
        if(result==null||!result.Available)return;
        FillSummary(result);
    }
    /// <summary>
    /// Perustelu sille, miksi kaaviota ei piirretä.
    ///
    /// Kaavion käyttöönotto on projektin päätös, joten valinta tehdään
    /// verkkokäyttöliittymässä projektin asetuksista. Ilman kosteuden
    /// mittausta kaaviota ei voi piirtää, koska pelkkä lämpötilaero riittää
    /// vain suuntaan arvioivaan lämpötehoon.
    /// </summary>
    private static string? Notice(ProjectConfiguration? project,bool evapAir,bool condAir) {
        if(!evapAir&&!condAir)return "Laitteessa ei ole ilmapuolta. Mollier-kaavio koskee ilmaa: ILP:n höyrystimen ja lauhduttimen puolta.";
        if(project==null)return "Mollier-kaavio vaatii mittausprojektin. Valitse projekti yläreunan valikosta: kaavion käyttöönotto tehdään verkkokäyttöliittymässä projektin asetuksista.";
        if(project.MollierEnabled!=true)return "Mollier-kaavio ei ole lisätty tähän projektiin. Ota se käyttöön verkkokäyttöliittymässä projektin asetuksista (Mollier-kaavio).";
        if(project.MollierHumidityMeasured!=true)return "Tässä projektissa ei mitata ilman kosteutta, joten kaaviota ei voi piirtää. Lisää ilman kosteuden mittaus verkkokäyttöliittymässä projektin asetuksista.";
        return null;
    }
    /// <summary>Otsikkorivin lisätiedot.</summary>
    private string SubtitleText(ProjectConfiguration? project) {
        if(ExampleMode)return "Esimerkkidata · ei oikeasta mittauksesta";
        if(project==null)return "Ei valittua mittausprojektia";
        return project.Name+(string.IsNullOrWhiteSpace(project.Equipment)?"":" · "+project.Equipment)+" · "+sideName();
    }
    /// <summary>Valitun ilmapuolen suomenkielinen nimi.</summary>
    private string sideName()=>side==MollierSide.Evap?"höyrystin":"lauhdutin";
    /// <summary>
    /// Mittausarvot kaaviota varten: näytteen arvot ja projektin käsinarvot,
    /// jotka täydentävät puuttuvat mittaukset.
    /// </summary>
    private static Dictionary<string,double?> Values(Station? station,ProjectConfiguration? project) {
        var values=new Dictionary<string,double?>();
        if(station?.DisplayReading?.payload is {} payload)foreach(var pair in payload)values[pair.Key]=pair.Value;
        if(project!=null)foreach(var pair in project.ManualPoints)if(!values.ContainsKey(pair.Key))values[pair.Key]=pair.Value;
        return values;
    }
    /// <summary>Luku suomalaisella desimaalipilkulla.</summary>
    private static string F(double? value,int digits=2)=>value is {} number&&double.IsFinite(number)?number.ToString("F"+digits,CultureInfo.GetCultureInfo("fi-FI")):"—";
    /// <summary>
    /// Yhteenveto: tehot, massavirta, kosteusluku ja kastepiste sekä
    /// sanallinen tila-arvio.
    /// </summary>
    private void FillSummary(MollierResult result) {
        var inPoint=result.Points.Count>0?result.Points[0]:null;
        var outPoint=result.Points.Count>1?result.Points[1]:null;
        AddHeading(result.Title);
        AddRow(result.Direction==MollierDirection.Cooling?"Jäähdytysteho (kokonais)":"Lämmitysteho (kokonais)",F(result.TotalKw)+" kW","ilman entalpiamuutos");
        AddRow("Tuntuva teho",F(result.SensibleKw)+" kW","laskee huonelämpötilaa");
        AddRow("Piilevä teho (kuivatus)",F(result.LatentKw)+" kW",result.Direction==MollierDirection.Cooling?"kuluu kosteuden tiivistämiseen":"lämmin kenno ei tiivistä");
        AddRow("Tuntuva lämpötehosuhde (SHF)",result.SensibleHeatFactor==null?"—":F(result.SensibleHeatFactor*100,0)+" %","tuntuva teho ÷ kokonaisteho");
        AddRow("Kondenssivesi",result.CondensateLh==null?"—":F(result.CondensateLh,1)+" l/h","ilman kosteusluvun vähenemä");
        AddRow("Ilman massavirta",result.MassFlowKgS==null?"—":F(result.MassFlowKgS*3600,1)+" kg/h","kuivaa ilmaa");
        if(inPoint!=null&&outPoint!=null) {
            AddRow("Kosteusluku",F(inPoint.HumidityRatioGkg,1)+" → "+F(outPoint.HumidityRatioGkg,1)+" g/kg","tuloilma → puhallusilma");
            AddRow("Kastepiste",F(inPoint.DewPointC,1)+" → "+F(outPoint.DewPointC,1)+" °C","tuloilma → puhallusilma");
        }
        if(result.Verdict!=null)AddHeading("Tila-arvio");
        if(result.Verdict!=null)AddText(result.Verdict,"#C6B68B");
        foreach(var note in result.Notes)AddText(note,"#D9A58D");
    }
    /// <summary>Yhteenveton otsikko.</summary>
    private void AddHeading(string text) {
        SummaryPanel.Children.Add(new TextBlock {Text=text.ToUpperInvariant(),FontSize=10,FontWeight=FontWeights.SemiBold,Foreground=Brush("#65B8AA"),Margin=new Thickness(0,4,0,6)});
    }
    /// <summary>Yhteenvoton rivi: nimi, arvo ja lisätieto.</summary>
    private void AddRow(string label,string value,string? note=null) {
        var block=new StackPanel();
        block.Children.Add(new TextBlock {Text=label,FontSize=10,Foreground=Brush("#8DA0AD")});
        block.Children.Add(new TextBlock {Text=value,FontFamily=new FontFamily("Consolas"),FontSize=13,Foreground=Brush("#E5EBEF"),Margin=new Thickness(0,2,0,0)});
        if(note!=null)block.Children.Add(new TextBlock {Text=note,FontSize=9,Foreground=Brush("#6E7F8C"),Margin=new Thickness(0,1,0,0)});
        SummaryPanel.Children.Add(new Border {BorderBrush=Brush("#2B343D"),BorderThickness=new Thickness(0,0,0,1),Padding=new Thickness(0,4,0,6),Margin=new Thickness(0,0,0,6),Child=block});
    }
    /// <summary>Vapaa teksti yhteenvetossa.</summary>
    private void AddText(string text,string color) {
        SummaryPanel.Children.Add(new TextBlock {Text=text,FontSize=10,Foreground=Brush(color),TextWrapping=TextWrapping.Wrap,Margin=new Thickness(0,0,0,8)});
    }
    /// <summary>Väri merkkimuodossa.</summary>
    private static Brush Brush(string color)=>new SolidColorBrush((Color)ColorConverter.ConvertFromString(color));
}
