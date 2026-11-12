using System.Threading;
using System.Windows;
namespace R1.PC;
public partial class App : Application {
    private Mutex? mutex;private bool ownsMutex;
    protected override void OnStartup(StartupEventArgs e) {
        mutex=new Mutex(true,"Local\\R1.Mittari.PC",out ownsMutex);
        if(!ownsMutex){MessageBox.Show("R1 Mittari PC on jo käynnissä. Käytä avoinna olevaa mittausasemaa.","R1 Mittari PC");Shutdown();return;}
        base.OnStartup(e);
        // Mittausasemaa käytetään vain kirjautuneena. Kirjautumisikkuna on
        // modaalinen, joten pääikkunan näyttäminen odottaa kirjautumista.
        // Explicit-sulkutila estää sovelluksen sammumisen kirjautumisen
        // aikana, ja normaali sulkeminen palautetaan pääikkunan näytön jälkeen.
        ShutdownMode=ShutdownMode.OnExplicitShutdown;
        var window=new MainWindow();
        this.MainWindow=window;
        if(window.SmokeMode) { ShutdownMode=ShutdownMode.OnLastWindowClose; window.Show(); return; }
        _ = StartWithLoginAsync(window);
    }
    /// <summary>
    /// Kirjaa käyttäjän sisään ennen mittausaseman näyttämistä.
    ///
    /// Jos kirjautuminen jää tekemättä, sovellus sulkeutuu.
    /// </summary>
    private async Task StartWithLoginAsync(MainWindow window) {
        try {
            if(!await window.EnsureLoggedInAsync()) { Shutdown(); return; }
        } catch(Exception ex) {
            MessageBox.Show("Kirjautuminen epäonnistui: "+ex.Message,"R1 Mittari PC");
            Shutdown();
            return;
        }
        ShutdownMode=ShutdownMode.OnLastWindowClose;
        window.Show();
    }
    protected override void OnExit(ExitEventArgs e){if(ownsMutex)mutex?.ReleaseMutex();mutex?.Dispose();base.OnExit(e);}
}
