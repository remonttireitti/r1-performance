using System.Diagnostics;
using System.IO;
using System.Text.Json;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using Microsoft.Win32;
namespace R1.PC;
public partial class MainWindow : Window {
    private readonly Station station;
    private bool smoke;
    public MainWindow() {
        InitializeComponent();var args=Environment.GetCommandLineArgs();var index=Array.IndexOf(args,"--smoke");smoke=index>=0;
        try{station=new Station(smoke);DataContext=station;}
        catch(Exception e){MessageBox.Show("R1 Mittari PC ei voinut avata paikallisia asetuksia. Tiedostoja ei poistettu.\n"+e.Message,"R1 Mittari PC");throw;}
        Loaded+=async(_,_)=> {
            station.Start();
            if(smoke) {
                // Reproducible, read-only live test of the real window; never starts recording or uploads.
                var folder=index+1<args.Length ? args[index+1] : Environment.CurrentDirectory;
                await Task.Delay(9000);
                try {
                    Directory.CreateDirectory(folder);UpdateLayout();
                    var content=(FrameworkElement)Content;
                    var dpi=VisualTreeHelper.GetDpi(content); var visual=new DrawingVisual(); using(var dc=visual.RenderOpen()){dc.DrawRectangle(new SolidColorBrush(Color.FromRgb(16,22,27)),null,new Rect(0,0,content.ActualWidth,content.ActualHeight));dc.DrawRectangle(new VisualBrush(content),null,new Rect(0,0,content.ActualWidth,content.ActualHeight));} var bmp=new RenderTargetBitmap((int)Math.Ceiling(content.ActualWidth*dpi.DpiScaleX),(int)Math.Ceiling(content.ActualHeight*dpi.DpiScaleY),dpi.PixelsPerInchX,dpi.PixelsPerInchY,PixelFormats.Pbgra32);bmp.Render(visual);
                    var png=new PngBitmapEncoder();png.Frames.Add(BitmapFrame.Create(bmp));using(var stream=File.Create(Path.Combine(folder,"r1pc-window.png")))png.Save(stream);
                    var report=new {hardware_id=station.HardwareId,station.TestoStatus,station.TestoDetail,station.PowerStatus,station.PowerDetail,station.CloudStatus,upload_attempted=false,channels=station.Rows.Select(r=>new {r.Channel.Serial,r.Channel.Model,r.Channel.Name,r.Channel.Value,r.Channel.Unit,r.Role,r.Stability}),station.Hint};
                    File.WriteAllText(Path.Combine(folder,"live-window-check.json"),JsonSerializer.Serialize(report,new JsonSerializerOptions {WriteIndented=true}));
                }catch(Exception e){File.WriteAllText(Path.Combine(folder,"window-error.txt"),e.ToString());}
                Close();
            }
        };
        Closing+=(_,e)=> {if(!smoke && station.Running && MessageBox.Show("Mittaus on käynnissä. Pysäytetäänkö mittaus ja suljetaanko ohjelma? Lähettämättömät näytteet säilyvät.","R1 Mittari PC",MessageBoxButton.YesNo)!=MessageBoxResult.Yes)e.Cancel=true;};
        Closed+=(_,_)=>station.Dispose();
    }
    private async Task Guard(Func<Task> action) {try{await action();}catch(Exception e){station.Message=e.Message;}}
    private void ConnectHost(object sender,RoutedEventArgs e)=>_ = Guard(()=>{station.ApplyHost();return Task.CompletedTask;});
    private void PauseMeasurement(object sender,RoutedEventArgs e)=>station.TogglePause();
    private async void ScanNetwork(object sender,RoutedEventArgs e)=>await Guard(station.Scan);
    private void CancelScan(object sender,RoutedEventArgs e)=>station.CancelScan();
    private void ChooseHost(object sender,SelectionChangedEventArgs e) {if(sender is ListBox {SelectedItem:string host}){station.Host=host;ConnectHost(sender,e);}}
    private async void Login(object sender,RoutedEventArgs e) {
        if(string.IsNullOrWhiteSpace(EmailBox.Text) || Password.Password.Length==0){station.Message="Anna bc-smartappin sähköposti ja salasana.";return;}
        if(MessageBox.Show("Kirjautuminen parittaa tämän Windows-PC:n omaksi R1-laitteeksi bc-smartappiin. Jatketaanko?","PC:n paritus",MessageBoxButton.YesNo)!=MessageBoxResult.Yes)return;
        var email=EmailBox.Text;var password=Password.Password;Password.Clear();await Guard(()=>station.Login(email,password));
    }
    private void SaveDeviceKey(object sender,RoutedEventArgs e) {try{station.ManualKey(DeviceKey.Password);DeviceKey.Clear();}catch(Exception ex){station.Message=ex.Message;}}
    private async void RePair(object sender,RoutedEventArgs e) {
        if(MessageBox.Show("Uusitaanko tämän PC:n laiteavain? PC:n nykyinen avain lakkaa toimimasta. Tabletin avainta ei muuteta.","Uusi PC:n paritus",MessageBoxButton.YesNo)==MessageBoxResult.Yes)await Guard(station.RePair);
    }
    private async void RefreshOpenMeasurements(object sender,RoutedEventArgs e)=>await Guard(station.RefreshOpenMeasurements);
    private async void RefreshProjects(object sender,RoutedEventArgs e)=>await Guard(station.RefreshProjects);
    private void OpenWeb(object sender,RoutedEventArgs e) {
        var url=station.SelectedProject is {} p ? "https://bestcool.eu/etaseuranta/r1/"+Uri.EscapeDataString(p.id) : "https://bestcool.eu/etaseuranta/r1";
        // The canonical deployment may use another host; open an editable documented URL rather than inventing an auth link.
        try{Process.Start(new ProcessStartInfo(url){UseShellExecute=true});}catch(Exception ex){station.Message=ex.Message;}
    }
    private void ImportCompressor(object sender,RoutedEventArgs e) {
        var dialog=new OpenFileDialog{Filter="Kompressoritiedot (*.json)|*.json",Title="Valitse valmistajan kompressoritiedot"};
        if(dialog.ShowDialog()==true)try{station.ImportCompressor(dialog.FileName);}catch(Exception ex){station.Message=ex.Message;}
    }
}
