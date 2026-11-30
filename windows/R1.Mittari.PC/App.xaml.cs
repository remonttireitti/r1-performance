using System.Threading;
using System.Windows;
namespace R1.PC;
public partial class App : Application {
    private Mutex? mutex;private bool ownsMutex;
    protected override void OnStartup(StartupEventArgs e) {
        mutex=new Mutex(true,Environment.GetEnvironmentVariable("R1_UI_PREVIEW_ROOT")!=null?"Local\\R1.Mittari.PC.Preview":"Local\\R1.Mittari.PC",out ownsMutex);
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
        // Kaatumisen jälkeen asema käynnistetään uudelleen, jotta mittausjakso
        // jatkuu keskeytyneestä kohdasta. Smoke-tila jätetään tarkoituksella
        // ilman automaattia.
        DispatcherUnhandledException+=OnDispatcherUnhandledException;
        AppDomain.CurrentDomain.UnhandledException+=OnDomainUnhandledException;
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
    /// <summary>
    /// Kaatumisen käsittely käyttöliittymässä.
    /// </summary>
    private void OnDispatcherUnhandledException(object sender,System.Windows.Threading.DispatcherUnhandledExceptionEventArgs e) {
        HandleCrash(e.Exception);
        e.Handled=true;
        Shutdown();
    }
    /// <summary>
    /// Kaatumisen käsittely taustasäikeellä.
    /// </summary>
    private void OnDomainUnhandledException(object sender,UnhandledExceptionEventArgs e)=>HandleCrash(e.ExceptionObject as Exception);
    /// <summary>
    /// Kirjaa virheen ja käynnistää sovelluksen uudelleen.
    /// </summary>
    /// Uudelleenkäynnistys estetään, jos edellinen kaatuminen tapahtui alle
    /// minuutin päässä: muuten käynnistysketju jatkuisi loputtomiin.
    /// </summary>
    private void HandleCrash(Exception? error) {
        try {
            var root=new Storage().Root;
            var previous=CrashRecovery.Read(root);
            CrashRecovery.Record(root,error?.Message??"Tuntematon virhe");
            if(!CrashRecovery.ShouldRestart(previous?.At,DateTimeOffset.UtcNow))return;
            CrashRecovery.ScheduleRestart(AutoStart.ExecutablePath());
        } catch { }
    }
    protected override void OnExit(ExitEventArgs e){if(ownsMutex)mutex?.ReleaseMutex();mutex?.Dispose();base.OnExit(e);}
}
