using System.Threading;
using System.Windows;
namespace R1.PC;
public partial class App : Application {
    private Mutex? mutex;private bool ownsMutex;
    protected override void OnStartup(StartupEventArgs e) {
        mutex=new Mutex(true,"Local\\R1.Mittari.PC",out ownsMutex);
        if(!ownsMutex){MessageBox.Show("R1 Mittari PC on jo käynnissä. Käytä avoinna olevaa mittausasemaa.","R1 Mittari PC");Shutdown();return;}
        base.OnStartup(e);
    }
    protected override void OnExit(ExitEventArgs e){if(ownsMutex)mutex?.ReleaseMutex();mutex?.Dispose();base.OnExit(e);}
}
