using System.Diagnostics;
using System.IO;
using System.Text.Json;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Interop;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using Microsoft.Win32;
namespace R1.PC;
public partial class MainWindow : Window {
    private readonly Station station;
    private Window? schematicWindow;
    private CircuitView? schematicView;
    private bool smoke;
    public MainWindow() {
        InitializeComponent();
        // Kaavio täyttää mittausvälilehden leveydeltä kuten verkkosovelluksessa:
        // kaavio venyy näkymän leveuteen (MinWidth XAML:ssä) ja korkeus kasvaa
        // suhteessa. Leveyttä ei aseteta koodista, jotta kaavion mittaus ei
        // syötä takaisin paneelien koon laskentaa ja tulospaneeli pysyy näkyvissä.
        // Ikkunan koko sopeutetaan näytön työalueeseen: minimikoko ja sijainti
        // lasketaan uudelleen, jotta koko näytön tila ei mene näytön ulkopuolelle.
        FitToWorkArea();
        var args=Environment.GetCommandLineArgs();var index=Array.IndexOf(args,"--smoke");smoke=index>=0;
        try{station=new Station(smoke);DataContext=station;Board.Attach(station);}
        catch(Exception e){MessageBox.Show("R1 Mittari PC ei voinut avata paikallisia asetuksia. Tiedostoja ei poistettu.\n"+e.Message,"R1 Mittari PC");throw;}
        SchematicView.ManualPointEdit+=OnSchematicManualEdit;
        SchematicView.OperatingModeEdit+=OnOperatingModeEdit;
        Loaded+=async(_,_)=> {
            if(Environment.GetEnvironmentVariable("R1_UI_PREVIEW_ROOT")==null) station.Start();
            if(smoke) {
                // Reproducible, read-only live test of the real window; never starts recording or uploads.
                var folder=index+1<args.Length ? args[index+1] : Environment.CurrentDirectory;
                await Task.Delay(9000);
                try {
                    Directory.CreateDirectory(folder);object? verification=null;
                    if(args.Contains("--verify-settings")) {
                        var original=station.Settings.SampleIntervalSeconds;bool comma=false,dot=false,invalid=false,persisted=false;
                        try {
                            MainTabs.SelectedIndex=3;SettingsTabs.SelectedIndex=0;UpdateLayout();
                            IntervalBox.SetCurrentValue(TextBox.TextProperty,"0,5");IntervalBox.GetBindingExpression(TextBox.TextProperty)?.UpdateSource();comma=station.Settings.SampleIntervalSeconds==.5;
                            persisted=new Storage().LoadSettings().SampleIntervalSeconds==.5;
                            IntervalBox.SetCurrentValue(TextBox.TextProperty,"1.25");IntervalBox.GetBindingExpression(TextBox.TextProperty)?.UpdateSource();dot=station.Settings.SampleIntervalSeconds==1.25;
                            IntervalBox.SetCurrentValue(TextBox.TextProperty,"0,4");IntervalBox.GetBindingExpression(TextBox.TextProperty)?.UpdateSource();invalid=station.Settings.SampleIntervalSeconds==1.25&&station.IntervalError!="";
                            Capture(folder,"settings-validation.png");
                        }finally{station.IntervalText=original.ToString("0.##",System.Globalization.CultureInfo.GetCultureInfo("fi-FI"));}
                        var high=station.ManualInputs.Single(m=>m.Role.Id=="HighPressure");var discharge=station.ManualInputs.Single(m=>m.Role.Id=="DischargeTemperature");var liquid=station.ManualInputs.Single(m=>m.Role.Id=="LiquidTemperature");
                        high.Text="20";discharge.Text="60";liquid.Text="25";await Task.Delay(800);MainTabs.SelectedIndex=0;UpdateLayout();var manualUsed=station.DisplayReading?.payload.GetValueOrDefault("t_discharge_c")==60;var deviceUnchanged=station.Current?.payload.GetValueOrDefault("t_discharge_c")==null;Capture(folder,"manual-analysis.png");foreach(var manual in station.ManualInputs)manual.Text="";await Task.Delay(700);
                        verification=new {manual_included_in_analysis=manualUsed,manual_not_sent_as_sensor=deviceUnchanged,comma_applies_immediately=comma,dot_applies_immediately=dot,invalid_value_keeps_last_valid=invalid,persisted_to_settings=persisted,original_interval_restored=station.Settings.SampleIntervalSeconds==original,session=await station.VerifySavedSessionAndProject()};
                        MainTabs.SelectedIndex=0;UpdateLayout();
                    }
                    Capture(folder,"r1pc-window.png");
                    MainTabs.SelectedIndex=1;ElectricalDeviceCard.IsExpanded=true;UpdateLayout();Capture(folder,"r1pc-devices.png");
                    MainTabs.SelectedIndex=2;ResultsTabs.SelectedIndex=1;UpdateLayout();Capture(folder,"r1pc-results.png");
                    MainTabs.SelectedIndex=0;UpdateLayout();
                    // Mittauksen jatkuvuus: automaattinen käynnistys ja
                    // jatkuvuusviesti näkyvät asetusvälilehdellä.
                    MainTabs.SelectedIndex=3;SettingsTabs.SelectedIndex=0;UpdateLayout();
                    await Task.Delay(700);
                    Capture(folder,"r1pc-continuity.png");
                    MainTabs.SelectedIndex=0;UpdateLayout();
                    OpenSchematicFullscreen();
                    await Task.Delay(1200);
                    if(schematicWindow is {} full && full.Content is FrameworkElement fullContent)CaptureVisual(fullContent,folder,"r1pc-schematic-fullscreen.png");
                    // Sähkön vaihetiedot avattuna: arvot avautuvat yhteen
                    // paikkaan kaavion päälle eivätkä kaavion alle.
                    if(schematicView!=null) {
                        schematicView.ElectricalExpanded=true;
                        await Task.Delay(700);
                        if(schematicWindow is {} open && open.Content is FrameworkElement openContent)CaptureVisual(openContent,folder,"r1pc-schematic-electrical-open.png");
                        if(schematicView.ElectricalPopupContent is {} popupContent)CaptureVisual(popupContent,folder,"r1pc-schematic-electrical-panel.png");
                    }
                    // Keskuskoneikon kaavio kuvatestissä. Piiri rakennetaan
                    // paikallisesti, jotta layout voidaan tarkistaa myös silloin,
                    // kun pilvessä ei ole avointa projektia.
                    if(args.Contains("--rack")&&schematicView!=null) {
                        schematicView.SetValue(CircuitView.ProjectProperty,RackDemoProject());
                        schematicView.SetValue(CircuitView.ReadingProperty,RackDemoReading());
                        schematicView.SetValue(CircuitView.LiveRolesProperty,RackDemoRoles());
                        schematicView.SetValue(CircuitView.PowerProperty,RackDemoPower());
                        await Task.Delay(900);
                        if(schematicWindow is {} rackWindow && rackWindow.Content is FrameworkElement rackContent)CaptureVisual(rackContent,folder,"r1pc-rack.png");
                    }
                    if(args.Contains("--ilp")&&schematicView!=null) {
                        schematicView.SetValue(CircuitView.ProjectProperty,IlpDemoProject());
                        schematicView.SetValue(CircuitView.ReadingProperty,IlpDemoReading());
                        schematicView.SetValue(CircuitView.LiveRolesProperty,IlpDemoRoles(false));
                        schematicView.SetValue(CircuitView.HeatingModeProperty,false);
                        schematicView.SetValue(CircuitView.OperatingStateProperty,"JÄÄHDYTYS");
                        await Task.Delay(900);
                        if(schematicWindow is {} ilpWindow&&ilpWindow.Content is FrameworkElement ilpContent)CaptureVisual(ilpContent,folder,"r1pc-ilp-cooling.png");
                        schematicView.SetValue(CircuitView.LiveRolesProperty,IlpDemoRoles(true));
                        schematicView.SetValue(CircuitView.HeatingModeProperty,true);
                        schematicView.SetValue(CircuitView.OperatingStateProperty,"LÄMMITYS");
                        // Kuvatesti: ilmamäärän ARVIO näkyy kaaviossa merkinnällä ja välillä.
                        schematicView.SetValue(CircuitView.AirflowEstimateProperty,new R1.Core.IlpAirflowEstimate.Result(true,821,758,947,5.02,4.6,5.8,0.023,true,false,false));
                        schematicView.SetValue(CircuitView.EstimatedRolesProperty,new[]{"CondAirVolumeFlow"});
                        await Task.Delay(900);
                        if(schematicWindow is {} heatWindow&&heatWindow.Content is FrameworkElement heatContent)CaptureVisual(heatContent,folder,"r1pc-ilp-heating.png");
                    }
                    schematicWindow?.Close();
                    // Mollier-kaavio erillisenä ikkunana. Kuvatestissä piirretään
                    // esimerkkilukemat, koska testilaitteella ei ole ilma-antureita.
                    var mollier=new MollierWindow {DataContext=station,ExampleMode=true};
                    mollier.Owner=this;mollier.Show();
                    await Task.Delay(900);
                    if(mollier.Content is FrameworkElement mollierContent)CaptureVisual(mollierContent,folder,"r1pc-mollier.png");
                    mollier.Close();
                    var report=new {hardware_id=station.HardwareId,station.TestoStatus,station.TestoDetail,station.PowerStatus,station.PowerDetail,station.CloudStatus,upload_attempted=false,saved_user_restored=station.HasUser,paired_key_unchanged=station.PairingUnchanged,open_projects=station.OpenMeasurements.Count,station.OpenMeasurementStatus,interval_seconds=station.Settings.SampleIntervalSeconds,refrigerant=station.EffectiveFluid,assessment=station.Assessments.Select(a=>new{a.Severity,a.Title,a.Explanation}),channels=station.Rows.Select(r=>new {r.Channel.Serial,r.Channel.Model,r.Channel.Name,r.Channel.Value,r.Channel.Unit,r.Role,r.Stability}),station.Hint,verification,schematic=new{view_width=SchematicView.ActualWidth,view_height=SchematicView.ActualHeight,view_height_set=double.IsNaN(SchematicView.Height)?-1:SchematicView.Height,scrollable=false}};
                    File.WriteAllText(Path.Combine(folder,"live-window-check.json"),JsonSerializer.Serialize(report,new JsonSerializerOptions {WriteIndented=true}));                }catch(Exception e){File.WriteAllText(Path.Combine(folder,"window-error.txt"),e.ToString());}
                Close();
            }
        };
        Closing+=(_,e)=> {if(!smoke && station.Running && MessageBox.Show("Mittaus on käynnissä. Pysäytetäänkö mittaus ja suljetaanko ohjelma? Lähettämättömät näytteet säilyvät.","R1 Mittari PC",MessageBoxButton.YesNo)!=MessageBoxResult.Yes)e.Cancel=true;};
        Closed+=(_,_)=>station.Dispose();
        StateChanged+=(_,_)=> {
            // Koko näytön tila on aina näytön työalueen kokoinen: minimikoko
            // ei saa estää sitä, ja ikkuna pidetään työalueen sisällä.
            FitToWorkArea();
        };
        // F11 avaa piirikaavion kokonäyttöön.
        PreviewKeyDown+=(_,e)=> {
            if(e.Key==Key.F11) { OpenSchematicFullscreen(); e.Handled=true; }
        };
    }

    /// <summary>
    /// Onko sovellus käynnissä automaattista testiä varten.
    ///
    /// Testiajossa kirjautumista ei vaadita, jotta ruutukaappaus voidaan
    /// ottaa ilman käyttäjän tunnuksia.
    /// </summary>
    public bool SmokeMode=>smoke;

    /// <summary>
    /// Varmistaa, että käyttäjä on kirjautunut.
    ///
    /// Tallennettu istunto uusitaan, ja jos se ei kelpaa, näytetään
    /// kirjautumisikkuna. Palauttaa false, jos kirjautuminen jää tekemättä.
    /// </summary>
    public async Task<bool> EnsureLoggedInAsync() {
        if(await station.EnsureSessionAsync()) return true;
        var window=new LoginWindow(station);
        // Omistajuus voidaan asettaa vain näkyvälle ikkunale. Käynnistyksellä
        // pääikkunaa ei ole vielä näytetty, joten kirjautumisikkuna näkyy
        // itsestään näytön keskellä.
        if(IsVisible) window.Owner=this;
        return window.ShowDialog()==true;
    }

    /// <summary>
    /// Piirikaavio kokonäyttöön.
    ///
    /// Pieniin mittakaavaan on hankala lukea arvoja, joten kaavio avataan
    /// omaan maksimoidun ikkunaan. ESC tai F11 sulkee sen.
    /// </summary>
    private void OpenSchematicFullscreenClick(object sender, RoutedEventArgs e)=>OpenSchematicFullscreen();

    /// <summary>
    private void OpenSchematicFullscreen() {        if(schematicWindow is { } open) { open.Activate(); return; }
        var view = new CircuitView {
            ShowHydronic = true,
            FillView = true,
            ZoomFactor = 1.35,
            HorizontalAlignment = HorizontalAlignment.Stretch,
            VerticalAlignment = VerticalAlignment.Stretch,
        };
        schematicView=view;
        view.SetBinding(CircuitView.ReadingProperty, new System.Windows.Data.Binding("DisplayReading"));
        view.SetBinding(CircuitView.ProjectProperty, new System.Windows.Data.Binding("SelectedProjectConfiguration"));
        view.SetBinding(CircuitView.FluidProperty, new System.Windows.Data.Binding("EffectiveFluid"));
        view.SetBinding(CircuitView.LiveRolesProperty, new System.Windows.Data.Binding("LiveRoles"));
        view.SetBinding(CircuitView.PowerProperty, new System.Windows.Data.Binding("LivePower"));
        view.SetBinding(CircuitView.SupplyPhaseProperty, new System.Windows.Data.Binding("SupplyPhase"));
        view.SetBinding(CircuitView.ManualRolesProperty, new System.Windows.Data.Binding("ManualRoles"));
        view.SetBinding(CircuitView.EstimatedRolesProperty, new System.Windows.Data.Binding("EstimatedRoles"));
        view.SetBinding(CircuitView.AirflowEstimateProperty, new System.Windows.Data.Binding("AirflowEstimate"));
        view.SetBinding(CircuitView.AirflowNoteProperty, new System.Windows.Data.Binding("AirflowNote"));
        view.SetBinding(CircuitView.HeatingModeProperty, new System.Windows.Data.Binding("HeatingMode"));
        view.SetBinding(CircuitView.RecordingActiveProperty, new System.Windows.Data.Binding("RecordingActive"));
        view.ManualPointEdit+=OnSchematicManualEdit;
        view.OperatingModeEdit+=OnOperatingModeEdit;
        var viewbox = new Grid { Children = { view } };
        var zoomText=new TextBlock{Text="135 %",Foreground=new SolidColorBrush(Color.FromRgb(0xE2,0xE8,0xF0)),VerticalAlignment=VerticalAlignment.Center,Margin=new Thickness(4,0,4,0),MinWidth=48,TextAlignment=TextAlignment.Center};
        void SetZoom(double value){view.ZoomFactor=Math.Clamp(value,.7,2.4);zoomText.Text=$"{view.ZoomFactor:P0}";}
        Button ZoomButton(string text,string tip,Action action){var button=new Button{Content=text,ToolTip=tip,MinWidth=40,Padding=new Thickness(10,4,10,4),Margin=new Thickness(3,0,3,0)};button.Click+=(_,_)=>action();return button;}
        var toolbar=new DockPanel{LastChildFill=true,Margin=new Thickness(0,0,0,8)};
        var controls=new StackPanel{Orientation=Orientation.Horizontal,HorizontalAlignment=HorizontalAlignment.Right};
        controls.Children.Add(ZoomButton("−","Loitonna kaaviota",()=>SetZoom(view.ZoomFactor-.15)));
        controls.Children.Add(zoomText);
        controls.Children.Add(ZoomButton("+","Suurenna kaaviota",()=>SetZoom(view.ZoomFactor+.15)));
        controls.Children.Add(ZoomButton("Sovita","Sovita koko kaavio näkymään",()=>SetZoom(1.0)));
        DockPanel.SetDock(controls,Dock.Right);toolbar.Children.Add(controls);
        var hint=new TextBlock{Text="ESC tai F11 sulkee · Ctrl + vieritys zoomaa",Foreground=new SolidColorBrush(Color.FromRgb(0xA0,0xAA,0xB8)),FontSize=12,VerticalAlignment=VerticalAlignment.Center};
        toolbar.Children.Add(hint);
        var root = new Grid { Margin = new Thickness(16), Background = new SolidColorBrush(Color.FromRgb(0x12, 0x15, 0x1C)) };
        root.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
        root.RowDefinitions.Add(new RowDefinition { Height = new GridLength(1, GridUnitType.Star) });
        Grid.SetRow(toolbar, 0);
        Grid.SetRow(viewbox, 1);
        root.Children.Add(toolbar);
        root.Children.Add(viewbox);
        var window = new Window {
            Title = "R1 Mittari · piirikaavio",
            WindowState = WindowState.Maximized,
            WindowStyle = WindowStyle.None,
            Background = new SolidColorBrush(Color.FromRgb(0x12, 0x15, 0x1C)),
            Content = root,
            DataContext = station,
        };
        window.PreviewKeyDown += (_, e) => {
            if(e.Key == Key.Escape || e.Key == Key.F11) { window.Close(); e.Handled = true; }
        };
        window.MouseDoubleClick += (_, _) => window.Close();
        window.Closed += (_, _) => schematicWindow = null;
        schematicWindow = window;
        window.Show();
    }
    /// <summary>
    /// Kuvatestin keskuskoneikko: kaksi höyrystintä ja kolme kompressoria.
    /// Piiri piirtyy samalla tavalla kuin oikeassa projektissa, joten layout
    /// voidaan tarkistaa myös ilman pilvessä olevaa projektia.
    /// </summary>
    private static R1.Core.ProjectConfiguration RackDemoProject() {
        using var json=JsonDocument.Parse("{\"id\":\"smoke-rack\",\"name\":\"Keskuskoneikko (kuvatesti)\",\"refrigerant\":\"R410A\",\"equipment_type\":\"ground_source_hp\",\"evap_side_type\":\"brine\",\"cond_side_type\":\"water\",\"supply_phase\":\"3\",\"electrical_meter\":\"esp32\",\"measurement_setup\":{\"mode\":\"rack\",\"compressors\":3,\"evaporators\":2}}");
        return R1.Core.ProjectConfiguration.Parse(json.RootElement);
    }
    /// <summary>Kuvatestin esimerkkilukemat kaavioon.</summary>
    private static R1.Core.Reading RackDemoReading()=>new("smoke",DateTimeOffset.UtcNow.ToString("o"),new Dictionary<string,double?>{
        ["p_low_barg"]=3.6,["p_high_barg"]=29.0,["t_suction_c"]=7.2,["t_discharge_c"]=128.5,["t_liquid_c"]=38.2,
        ["electrical_power_w"]=2450,["electrical_current_a"]=11.2,["_status_electrical_connected"]=1
    },new Dictionary<string,double?>());
    /// <summary>Kuvatestin esimerkkilämpötilat ja virtaamat vesipuolelle.</summary>
    private static Dictionary<string,double?> RackDemoRoles()=>new(){
        ["CondOutTemperature"]=42.0,["CondInTemperature"]=34.0,["CondWaterFlow"]=17.6,
        ["EvapOutTemperature"]=11.5,["EvapInTemperature"]=11.1,["WaterFlow"]=18.2,
        ["HeatSupplyTemperature"]=48.0,["HeatReturnTemperature"]=38.0,["HeatFlow"]=2.4,["HeatCircuitFlow"]=16.5,
        ["DhwSupplyTemperature"]=48.0,["EvapAirInTemperature"]=11.1,["EvapAirOutTemperature"]=11.5,
        ["CondAirInTemperature"]=34.0,["CondAirOutTemperature"]=42.0
    };
    /// <summary>Kuvatestin esimerkki sähkön lukemista.</summary>
    private static R1.Core.PowerData RackDemoPower()=>new(new Dictionary<string,double?>{{"tp",2.45},{"e",12.3}});
    /// <summary>Kuvatestin ILP-projekti.</summary>
    private static R1.Core.ProjectConfiguration IlpDemoProject() {
        using var json=JsonDocument.Parse("{\"id\":\"smoke-ilp\",\"name\":\"Ilma-ilmalämpöpumppu (kuvatesti)\",\"refrigerant\":\"R410A\",\"equipment_type\":\"air_to_air_hp\",\"evap_side_type\":\"air\",\"cond_side_type\":\"air\",\"supply_phase\":\"1\",\"electrical_meter\":\"esp32\"}");
        return R1.Core.ProjectConfiguration.Parse(json.RootElement);
    }
    /// <summary>Kuvatestin ILP-esimerkkilukemat.</summary>
    private static R1.Core.Reading IlpDemoReading()=>new("smoke",DateTimeOffset.UtcNow.ToString("o"),new Dictionary<string,double?>{
        ["p_low_barg"]=8.5,["t_suction_c"]=7.2,["t_expansion_out_c"]=6.5,["t_liquid_c"]=38.2,["t_discharge_c"]=52.0,
        ["evap_air_in_c"]=22.0,["evap_air_out_c"]=14.5,["electrical_power_w"]=1150,["_status_electrical_connected"]=1
    },new Dictionary<string,double?>());
    /// <summary>Kuvatestin ILP:n mittausroolit jäähdytyksessä ja lämmityksessä.</summary>
    private static Dictionary<string,double?> IlpDemoRoles(bool heating)=>heating
        ?new Dictionary<string,double?>{
            ["SuctionTemperature"]=52.0,["ExpansionOutTemperature"]=38.2,["LiquidTemperature"]=6.5,["DischargeTemperature"]=14.5,
            ["CondAirInTemperature"]=20.0,["CondAirOutTemperature"]=30.0}
        :new Dictionary<string,double?>{
            ["SuctionTemperature"]=7.2,["ExpansionOutTemperature"]=6.5,["LiquidTemperature"]=38.2,["DischargeTemperature"]=52.0,
            ["EvapAirInTemperature"]=22.0,["EvapAirOutTemperature"]=14.5};

    /// <summary>
    /// Sopeuttaa ikkunan koon ja sijainnin näytön työalueeseen.
    ///
    /// Kiinteä minimikoko sai ikkunan ulottumaan näytön ulkopuolelle, kun
    /// näytön skaalaus oli suuri. Minimikoko lasketaan nyt työalueesta.
    /// </summary>
    private void FitToWorkArea() {
        var area = WorkArea();
        MinWidth = Math.Min(1080, Math.Max(480, area.Width - 24));
        MinHeight = Math.Min(760, Math.Max(360, area.Height - 24));
        if(WindowState != WindowState.Normal) {
            Left = area.Left;
            Top = area.Top;
            return;
        }
        Width = Math.Min(Width, area.Width);
        Height = Math.Min(Height, area.Height);
        Left = Math.Max(area.Left, Math.Min(Left, area.Left + area.Width - Width));
        Top = Math.Max(area.Top, Math.Min(Top, area.Top + area.Height - Height));
    }

    /// <summary>
    /// Työalue (näytön ilman tehtäväpalkkia) jolle ikkuna on tällä hetkellä.
    /// </summary>
    private Rect WorkArea() {
        try {
            var handle = new WindowInteropHelper(this).Handle;
            if(handle != IntPtr.Zero) {
                var monitor = MonitorFromWindow(handle, 2);
                if(monitor != IntPtr.Zero) {
                    var info = new MonitorInfo { Size = Marshal.SizeOf(typeof(MonitorInfo)) };
                    if(GetMonitorInfo(monitor, ref info)) {
                        var source = PresentationSource.FromVisual(this);
                        var scale = source?.CompositionTarget?.TransformToDevice;
                        double sx = scale?.M11 ?? 1.0;
                        double sy = scale?.M22 ?? 1.0;
                        if(sx > 0 && sy > 0) {
                            return new Rect(
                                info.Work.Left / sx,
                                info.Work.Top / sy,
                                (info.Work.Right - info.Work.Left) / sx,
                                (info.Work.Bottom - info.Work.Top) / sy);
                        }
                    }
                }
            }
        }
        catch {
            // Työalueen laskenta epäonnistui: käytetään oletusta.
        }
        return SystemParameters.WorkArea;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct NativeRect {
        public int Left;
        public int Top;
        public int Right;
        public int Bottom;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct MonitorInfo {
        public int Size;
        public NativeRect Monitor;
        public NativeRect Work;
        public uint Flags;
    }

    [DllImport("user32.dll")]
    private static extern IntPtr MonitorFromWindow(IntPtr window, uint flags);

    [DllImport("user32.dll")]
    private static extern bool GetMonitorInfo(IntPtr monitor, ref MonitorInfo info);
    private void Capture(string folder,string name) {
        UpdateLayout();CaptureVisual((FrameworkElement)Content,folder,name);
    }
    /// <summary>Piirtää elementin näytölle ja tallettaa sen kuvana.</summary>
    private void CaptureVisual(FrameworkElement content,string folder,string name) {
        var dpi=VisualTreeHelper.GetDpi(content);var visual=new DrawingVisual();
        using(var dc=visual.RenderOpen()){dc.DrawRectangle(new SolidColorBrush(Color.FromRgb(16,22,27)),null,new Rect(0,0,content.ActualWidth,content.ActualHeight));dc.DrawRectangle(new VisualBrush(content),null,new Rect(0,0,content.ActualWidth,content.ActualHeight));}
        var bmp=new RenderTargetBitmap((int)Math.Ceiling(content.ActualWidth*dpi.DpiScaleX),(int)Math.Ceiling(content.ActualHeight*dpi.DpiScaleY),dpi.PixelsPerInchX,dpi.PixelsPerInchY,PixelFormats.Pbgra32);bmp.Render(visual);
        var png=new PngBitmapEncoder();png.Frames.Add(BitmapFrame.Create(bmp));using(var stream=File.Create(Path.Combine(folder,name)))png.Save(stream);
    }    private async Task Guard(Func<Task> action) {try{await action();}catch(Exception e){station.Message=e.Message;}}
    private void DeviceCardExpanded(object sender,RoutedEventArgs e) {
        if(e.OriginalSource!=sender)return;
        foreach(var card in new[]{TestoDeviceCard,ElectricalDeviceCard,CloudDeviceCard})if(card!=null&&card!=sender)card.IsExpanded=false;
    }
    private void OpenElectricalSettings(object sender,RoutedEventArgs e){MainTabs.SelectedIndex=1;ElectricalDeviceCard.IsExpanded=true;}
    private void OpenCloudSettings(object sender,RoutedEventArgs e){MainTabs.SelectedIndex=1;CloudDeviceCard.IsExpanded=true;}
    private void OpenConnectionSettings(object sender,RoutedEventArgs e){MainTabs.SelectedIndex=1;TestoDeviceCard.IsExpanded=true;}
    private void OpenUserSettings(object sender,RoutedEventArgs e){MainTabs.SelectedIndex=3;SettingsTabs.SelectedIndex=1;}
    /// <summary>
    /// Aloittaa tai lopettaa tallennusjakson.
    ///
    /// Lukemat tallentuvat vain jakson aikana, joten mittaus kannattaa
    /// aloittaa vasta, kun anturit on kytketty ja tarkistettu.
    /// </summary>
    private async void ToggleRecordingClick(object sender,RoutedEventArgs e)=>await Guard(async()=>{
        if(station.RecordingActive)await station.StopRecording();else await station.StartRecording();
    });
    /// <summary>
    /// Tarkistaa palvelimelta, onko uus-versio saatavilla.
    ///
    /// Tarkistus ei koskaan kaada sovellusta: virhe näytetään vain
    /// sanomana.
    /// </summary>
    private async void CheckUpdateClick(object sender,RoutedEventArgs e)=>await Guard(station.CheckForUpdateAsync);
    /// <summary>
    /// Avaa päivityspaketin oletusselaimeen.
    /// </summary>
    private async void OpenUpdateClick(object sender,RoutedEventArgs e)=>await Guard(station.OpenUpdateDownload);
    // Piirikaavion ympärillä olevat paneelit voi piilottaa, jotta kaavio saa
    // enemmän tilaa. Tila pidetään vain täällä, ei ViewModelissa.
    private bool headerHidden;

    /// <summary>
    /// Päivittää pienen nuolen suunnan.
    ///
    /// Nuolet piirretään polkuna, jotta ne näkyvät myös silloin, kun
    /// Segoe UI -fontista puuttuvat geometriset merkit.
    /// </summary>
    private static void SetChevron(Button button,string direction) {
        if(button.Content is not System.Windows.Shapes.Path path) return;
        path.Data=Geometry.Parse(direction switch {
            "up"=>"M 0 6 L 5 0 L 10 6",
            "down"=>"M 0 0 L 5 6 L 10 0",
            "left"=>"M 6 0 L 0 5 L 6 10",
            _=>"M 0 0 L 6 5 L 0 10"});
    }

    /// <summary>Piilottaa tai palauttaa yläreunan (logo, mittausvalitsin, tilapainikkeet).</summary>
    /// <summary>
    /// Piilottaa tai palauttaa koko yläalueen.
    ///
    /// Yksi nuoli riittää: supistettu näkymä piilottaa otsikon, tilapainikkeet,
    /// Testo-varoituksen ja mittausprofiilin tiedot, jolloin vain mittausnäkymä
    /// jää näkyviin.
    /// </summary>
    private void ToggleHeaderClick(object sender,RoutedEventArgs e) {
        headerHidden=!headerHidden;
        HeaderPanel.Visibility=headerHidden?Visibility.Collapsed:Visibility.Visible;
        ProfilePanel.Visibility=headerHidden?Visibility.Collapsed:Visibility.Visible;
        TestoBannerHost.Visibility=headerHidden?Visibility.Collapsed:Visibility.Visible;
        // Yläreuna kutistuu pieneksi nuoliriviksi, joten riviä ei piiloteta kokonaan.
        HeaderRow.Height=GridLength.Auto;
        SetChevron(HeaderToggleButton,headerHidden?"down":"up");
    }



    /// <summary>
    /// Laskentatulokset avataan erillisenä ikkunana.
    ///
    /// Tulokset eivät vie kaavion tilaa, ja sama painike sulkee ikkunan.
    /// </summary>
    private void OpenResultsClick(object sender,RoutedEventArgs e) {
        MainTabs.SelectedIndex=2;ResultsTabs.SelectedIndex=1;
    }

    /// <summary>
    /// Mollier-kaavio avataan erillisenä ikkunana.
    ///
    /// Kaavio näyttää ILP:n höyrystimen puolen ja tarvittaessa lauhduttimen
    /// puolen. Sama painike sulkee ikkunan. Kaavion käyttöönotto on projektin
    /// päätös, joten ikkuna kertoo, jos kaavio ei ole käytössä.
    /// </summary>
    private MollierWindow? mollierWindow;
    private void OpenMollierClick(object sender,RoutedEventArgs e) {
        if(mollierWindow is {}) {mollierWindow.Close();mollierWindow=null;return;}
        var window=new MollierWindow {DataContext=station};
        window.Owner=this;
        window.Closed+=(_,_)=>mollierWindow=null;
        mollierWindow=window;
        window.Show();
    }

    /// <summary>
    /// Arvio ja diagnoosi avataan erillisenä ikkunana.
    ///
    /// Painikkeen teksti kertoo huomautusten määrän, joten käyttäjä näkee
    /// heti, onko analyysissa löydöksiä.
    /// </summary>
    private void OpenAssessmentClick(object sender,RoutedEventArgs e) {
        MainTabs.SelectedIndex=2;ResultsTabs.SelectedIndex=2;
    }

    /// <summary>Piilottaa tai palauttaa arvio- ja diagnoosirivin.</summary>
    /// <summary>Kaavion arvoruudun käsinarvo: tallennus projektiin (manual_points).</summary>
    private async void OnOperatingModeEdit() {
        if(station.SelectedProjectConfiguration==null){
            MessageBox.Show("Valitse mittausprojekti, jotta toimintatila tallentuu projektiin.","Toimintatila",MessageBoxButton.OK,MessageBoxImage.Information);
            return;
        }
        if(!station.CanSelectHeatingMode){
            MessageBox.Show("Toimintatila on vain ilmalämpöpumpulle.","Toimintatila",MessageBoxButton.OK,MessageBoxImage.Information);
            return;
        }
        var current=station.SelectedProjectConfiguration.OperatingMode is "heating" or "cooling"?station.SelectedProjectConfiguration.OperatingMode:"auto";
        var next=OperatingModeWindow.Ask(this,current??"auto");
        if(next==null)return;
        await Guard(()=>station.SaveOperatingMode(next));
    }

    private void OnSchematicManualEdit(string role,string caption,string unit,string? note=null) {
        if(station.SelectedProjectConfiguration==null){
            MessageBox.Show("Valitse mittausprojekti, jotta käsinarvo tallentuu projektiin.","Käsinarvo",MessageBoxButton.OK,MessageBoxImage.Information);
            return;
        }
        var entry=station.ManualInputs.FirstOrDefault(m=>m.Role.Id==role);
        if(entry==null)return;
        var next=ManualValueWindow.Ask(this,string.IsNullOrWhiteSpace(caption)?entry.Label:caption,string.IsNullOrWhiteSpace(unit)?entry.Unit:unit,entry.Text,entry.Value!=null,note);
        if(next==null)return;
        entry.Text=next;
        if(entry.Error!=""){
            MessageBox.Show(entry.Error,"Käsinarvo",MessageBoxButton.OK,MessageBoxImage.Warning);
        }
    }

    private void OpenSensorSettings(object sender,RoutedEventArgs e){MainTabs.SelectedIndex=1;TestoDeviceCard.IsExpanded=true;}
    private async void RemoveSavedUser(object sender,RoutedEventArgs e){
        if(MessageBox.Show("Poistetaanko tallennettu käyttäjä tältä PC:ltä? Pilvilähetys lopetetaan. PC:n paritus ja paikalliset mittaukset säilyvät.","Poista käyttäjä",MessageBoxButton.YesNo)!=MessageBoxResult.Yes)return;
        await Guard(station.RemoveSavedUser);
        // Kirjautuminen on pakollinen, joten uloskirjautumisen jälkeen on
        // kirjauduttava uudelleen ennen mittauksen jatkua.
        if(!station.HasUser && !await EnsureLoggedInAsync()) Close();
    }
    private void ConnectHost(object sender,RoutedEventArgs e)=>_ = Guard(()=>{station.ApplyHost();return Task.CompletedTask;});
    private async void ScanNetwork(object sender,RoutedEventArgs e)=>await Guard(station.Scan);
    private void CancelScan(object sender,RoutedEventArgs e)=>station.CancelScan();
    private void ChooseHost(object sender,SelectionChangedEventArgs e) {if(sender is ListBox {SelectedItem:R1.Core.TestoCandidate candidate}){station.Host=candidate.Host;ConnectHost(sender,e);}}
    private async void SaveElectricalMeterClick(object sender,RoutedEventArgs e)=>await Guard(station.SaveElectricalMeter);
    private async void SaveRefrigerantClick(object sender,RoutedEventArgs e)=>await Guard(station.SaveRefrigerant);
    private async void ScanShellyClick(object sender,RoutedEventArgs e)=>await Guard(station.ScanShelly);
    private void ChooseShellyHost(object sender,SelectionChangedEventArgs e){if(sender is ListBox {SelectedItem:string host})station.ChooseShellyHost(host);}
    /// <summary>
    /// Avaa kirjautumisikkunan Asetukset-näkymän napista.
    ///
    /// Käytetään silloin, kun käyttäjä on poistettu tallennetun istunnon
    /// ja haluaa kirjautua uudelleen ilman sovelluksen sulkemista.
    /// </summary>
    private async void OpenLoginWindow(object sender,RoutedEventArgs e)=>await EnsureLoggedInAsync();
    private void SaveDeviceKey(object sender,RoutedEventArgs e) {try{station.ManualKey(DeviceKey.Password);DeviceKey.Clear();}catch(Exception ex){station.Message=ex.Message;}}
    private async void RePair(object sender,RoutedEventArgs e) {
        if(MessageBox.Show("Uusitaanko tämän PC:n laiteavain? PC:n nykyinen avain lakkaa toimimasta. Tabletin avainta ei muuteta.","Uusi PC:n paritus",MessageBoxButton.YesNo)==MessageBoxResult.Yes)await Guard(station.RePair);
    }
    private async void RefreshOpenMeasurements(object sender,RoutedEventArgs e)=>await Guard(station.RefreshOpenMeasurements);
    private async void RefreshProjects(object sender,RoutedEventArgs e)=>await Guard(station.RefreshProjects);
    private void OpenWeb(object sender,RoutedEventArgs e) {
        var url=station.ChosenMeasurement is {} p ? "https://bestcool.eu/etaseuranta/r1/"+Uri.EscapeDataString(p.Id) : "https://bestcool.eu/etaseuranta/r1";
        // The canonical deployment may use another host; open an editable documented URL rather than inventing an auth link.
        try{Process.Start(new ProcessStartInfo(url){UseShellExecute=true});}catch(Exception ex){station.Message=ex.Message;}
    }
    private void ImportCompressor(object sender,RoutedEventArgs e) {
        var dialog=new OpenFileDialog{Filter="Kompressoritiedot (*.json)|*.json",Title="Valitse valmistajan kompressoritiedot"};
        if(dialog.ShowDialog()==true)try{station.ImportCompressor(dialog.FileName);}catch(Exception ex){station.Message=ex.Message;}
    }
}
