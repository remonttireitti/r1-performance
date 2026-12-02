using System;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
namespace R1.PC;

/// <summary>
/// ILP:n toimintatilan käsinvalinta kaaviosta: Auto, lämmitys tai jäähdytys.
/// </summary>
public sealed class OperatingModeWindow : Window {
    /// <summary>Valittu tila: auto, heating tai cooling. Null, jos peruutettiin.</summary>
    public string? Result {get;private set;}

    public OperatingModeWindow(string current) {
        Title="Toimintatila";
        Width=360;SizeToContent=SizeToContent.Height;ResizeMode=ResizeMode.NoResize;
        WindowStartupLocation=WindowStartupLocation.CenterOwner;
        Background=Brush("#12151C");Foreground=Brush("#FFFFFF");
        var selected=current is "heating" or "cooling"?current:"auto";
        var root=new StackPanel{Margin=new Thickness(16,14,16,16)};
        root.Children.Add(Label("TOIMINTATILA",11,Brush("#A0AAB8"),true));
        root.Children.Add(new TextBlock{
            Text="Käsin valittu lämmitys tai jäähdytys voittaa automaattisen tunnistuksen ja merkitään KÄSIN. Auto palauttaa tunnistuksen.",
            TextWrapping=TextWrapping.Wrap,Foreground=Brush("#C6B68B"),FontSize=11,Margin=new Thickness(0,6,0,12),
        });
        var group=new StackPanel{Margin=new Thickness(0,0,0,12)};
        RadioButton Heat, Cool;
        RadioButton Radio(string caption,string value,bool on) {
            var button=new RadioButton{
                Content=caption,IsChecked=on,Foreground=Brush("#FFFFFF"),FontSize=14,Margin=new Thickness(0,0,0,8),
                GroupName="ilp-mode",Tag=value,
            };
            group.Children.Add(button);
            return button;
        }
        Radio("Auto (tunnista)", "auto", selected=="auto");
        Heat=Radio("Lämmitys (käsin)", "heating", selected=="heating");
        Cool=Radio("Jäähdytys (käsin)", "cooling", selected=="cooling");
        root.Children.Add(group);
        var buttons=new StackPanel{Orientation=Orientation.Horizontal,HorizontalAlignment=HorizontalAlignment.Right};
        buttons.Children.Add(ActionButton("Peruuta",false,()=>{Result=null;DialogResult=false;Close();}));
        buttons.Children.Add(ActionButton("Tallenna",true,()=>{
            Result=Heat.IsChecked==true?"heating":Cool.IsChecked==true?"cooling":"auto";
            DialogResult=true;Close();
        }));
        root.Children.Add(buttons);
        Content=root;
        PreviewKeyDown+=(s,e)=>{
            if(e.Key==Key.Enter){
                Result=Heat.IsChecked==true?"heating":Cool.IsChecked==true?"cooling":"auto";
                DialogResult=true;Close();e.Handled=true;
            } else if(e.Key==Key.Escape){Result=null;DialogResult=false;Close();e.Handled=true;}
        };
    }

    /// <summary>Avaa ikkunan. Palauttaa auto, heating, cooling, tai null jos peruutettiin.</summary>
    public static string? Ask(Window? owner,string current) {
        var window=new OperatingModeWindow(current){Owner=owner};
        return window.ShowDialog()==true?window.Result:null;
    }

    static TextBlock Label(string text,double size,Brush color,bool bold)=>new(){
        Text=text,FontSize=size,Foreground=color,FontWeight=bold?FontWeights.SemiBold:FontWeights.Normal,
    };
    static Button ActionButton(string caption,bool primary,Action click) {
        var button=new Button{
            Content=caption,Padding=new Thickness(12,6,12,6),Margin=new Thickness(8,0,0,0),
            MinWidth=primary?96:80,Foreground=Brush("#FFFFFF"),
            Background=Brush(primary?"#2563EB":"#1C212B"),BorderBrush=Brush("#475569"),
        };
        button.Click+=(_,_)=>click();
        return button;
    }
    static SolidColorBrush Brush(string hex)=>new((Color)ColorConverter.ConvertFromString(hex));
}
