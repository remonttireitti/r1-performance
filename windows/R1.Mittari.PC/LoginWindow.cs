using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;

namespace R1.PC;

/// <summary>
/// Pakollinen kirjautumisikkuna.
///
/// Mittausasemaa saa käyttää vain kirjautuneena: näytteet tallentuvat
/// bc-smartappiin ja laite liitetään yrityksen laitteeksi. Siksi ikkuna
/// avataan ennen mittauksen käynnistystä, ja sulkeminen lopettaa ohjelman.
///
/// </summary>
public sealed class LoginWindow : Window {
    private readonly Station station;
    private readonly TextBox emailBox=new();
    private readonly PasswordBox passwordBox=new();
    private readonly TextBlock errorBlock=new();
    private readonly Button loginButton=new();
    private bool busy;

    public LoginWindow(Station station) {
        this.station=station;
        Title="R1 Mittari PC · kirjautuminen";
        Width=470;Height=430;
        MinWidth=440;MinHeight=400;
        WindowStartupLocation=WindowStartupLocation.CenterScreen;
        ResizeMode=ResizeMode.NoResize;
        Background=Brush("#12151C");
        // Kentät tyhjennetään, jotta vanha täytös ei jäisi näkyviin.
        emailBox.Text="";passwordBox.Clear();
        Content=BuildLayout();
        Loaded+=(_,_)=>emailBox.Focus();
    }

    /// <summary>Luo ikkunan sisältö koodilla, jotta ulkoasu vastaa pääikkunaa.</summary>
    private FrameworkElement BuildLayout() {
        var root=new StackPanel{Margin=new Thickness(30,26,30,26)};
        root.Children.Add(new TextBlock{Text="R1 Mittari PC",FontSize=24,FontWeight=FontWeights.SemiBold,Foreground=Brush("#E5EBEF")});
        root.Children.Add(new TextBlock{Text="Kirjaudu bc-smartappin tunnuksilla",FontSize=13,Foreground=Brush("#9BAAB6"),Margin=new Thickness(0,4,0,18),TextWrapping=TextWrapping.Wrap});
        root.Children.Add(new TextBlock{Text="Sähköposti",FontSize=11,Foreground=Brush("#9BAAB6"),Margin=new Thickness(0,0,0,5)});
        root.Children.Add(emailBox);
        root.Children.Add(new TextBlock{Text="Salasana",FontSize=11,Foreground=Brush("#9BAAB6"),Margin=new Thickness(0,14,0,5)});
        root.Children.Add(passwordBox);
        // Kirjautuminen onnistuu vasta, kun molemmat kentät on täytetty.
        emailBox.TextChanged+=(_,_)=>UpdateLoginState();
        passwordBox.PasswordChanged+=(_,_)=>UpdateLoginState();
        errorBlock.Text="";errorBlock.Foreground=Brush("#E2A0A0");errorBlock.FontSize=12;errorBlock.TextWrapping=TextWrapping.Wrap;errorBlock.Margin=new Thickness(0,12,0,0);
        root.Children.Add(errorBlock);
        var buttons=new StackPanel{Orientation=Orientation.Horizontal,Margin=new Thickness(0,20,0,0)};
        loginButton.Content="Kirjaudu";loginButton.Background=Brush("#65B8AA");loginButton.Foreground=Brush("#12151C");loginButton.Cursor=Cursors.Hand;loginButton.IsEnabled=false;loginButton.Click+=LoginClick;
        buttons.Children.Add(loginButton);
        var closeButton=new Button{Content="Sulje ohjelma",Margin=new Thickness(10,0,0,0),Cursor=Cursors.Hand};
        // DialogResult sulkee modaalisen ikkunan; Close()a ei tarvita.
        closeButton.Click+=(_,_)=>DialogResult=false;
        buttons.Children.Add(closeButton);
        root.Children.Add(buttons);
        root.Children.Add(new TextBlock{Text="Salasanaa ei tallenneta. Tunnus ja laiteavain tallennetaan vain Windows-käyttäjäkohtaisesti salattuina.",FontSize=11,Foreground=Brush("#8DA0AD"),TextWrapping=TextWrapping.Wrap,Margin=new Thickness(0,18,0,0)});
        return root;
    }

    /// <summary>Tekee värit app.xaml-tyylisestä tumman teemasta.</summary>
    private static Brush Brush(string hex)=>new SolidColorBrush((Color)ColorConverter.ConvertFromString(hex));

    /// <summary>Aktivoi kirjautumisnapin, kun tunnukset on annettu.</summary>
    private void UpdateLoginState()=>loginButton.IsEnabled=!busy&&emailBox.Text.Trim().Length>0&&passwordBox.Password.Length>0;

    /// <summary>Kirjautuu sisään annetuilla tunnuksilla.</summary>
    private async void LoginClick(object sender,RoutedEventArgs e) {
        if(busy)return;
        var email=emailBox.Text.Trim();var password=passwordBox.Password;
        if(email.Length==0||password.Length==0){errorBlock.Text="Anna sähköposti ja salasana.";return;}
        busy=true;loginButton.IsEnabled=false;loginButton.Content="Kirjaudutaan…";errorBlock.Text="";
        try {
            // Kirjautuminen tehdään ennen mittauksen käynnistystä, joten
            // paritusta ei tarvitse erikseen tauottaa.
            await station.Login(email,password,allowWhilePaired:true);
            passwordBox.Clear();
            // DialogResult sulkee modaalisen ikkunan.
            DialogResult=true;
        } catch(Exception ex) {
            errorBlock.Text=ex.Message;
        } finally {
            busy=false;loginButton.Content="Kirjaudu";UpdateLoginState();
        }
    }
}
