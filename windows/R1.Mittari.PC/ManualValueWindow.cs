using System;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
namespace R1.PC;

/// <summary>
/// Pieni ikkuna kaavion arvoruudun käsinarvon asettamiseen tai poistamiseen.
/// </summary>
public sealed class ManualValueWindow : Window {
    readonly TextBox field;
    /// <summary>Syötetty teksti, tai tyhjä jos käsinarvo poistetaan. Null, jos peruutettiin.</summary>
    public string? Result {get;private set;}

    public ManualValueWindow(string caption,string unit,string current,bool hasManual,string? note=null) {
        Title="Käsinarvo";
        Width=360;SizeToContent=SizeToContent.Height;ResizeMode=ResizeMode.NoResize;
        WindowStartupLocation=WindowStartupLocation.CenterOwner;
        Background=Brush("#12151C");Foreground=Brush("#FFFFFF");
        var root=new StackPanel{Margin=new Thickness(16,14,16,16)};
        root.Children.Add(Label(caption.ToUpperInvariant(),11,Brush("#A0AAB8"),true));
        if(!string.IsNullOrWhiteSpace(note)) {
            root.Children.Add(new TextBlock{
                Text=note.Trim(),
                TextWrapping=TextWrapping.Wrap,Foreground=Brush("#E8D48B"),FontSize=12,Margin=new Thickness(0,8,0,0),
            });
        }
        root.Children.Add(new TextBlock{
            Text="Anturin lukema voittaa käsinarvon. Poisto palauttaa mittaukseen tai arvioon. Arvoa ei lähetetä anturimittauksena.",
            TextWrapping=TextWrapping.Wrap,Foreground=Brush("#C6B68B"),FontSize=11,Margin=new Thickness(0,6,0,10),
        });
        var row=new DockPanel{LastChildFill=true,Margin=new Thickness(0,0,0,12)};
        var unitLabel=Label(unit,13,Brush("#A0AAB8"),false);
        unitLabel.Margin=new Thickness(8,0,0,0);
        unitLabel.VerticalAlignment=VerticalAlignment.Center;
        DockPanel.SetDock(unitLabel,Dock.Right);
        row.Children.Add(unitLabel);
        field=new TextBox{
            Text=current,FontSize=16,Padding=new Thickness(8,6,8,6),
            Background=Brush("#0F172A"),Foreground=Brush("#FFFFFF"),
            BorderBrush=Brush("#475569"),CaretBrush=Brush("#FFFFFF"),
        };
        field.SelectAll();
        row.Children.Add(field);
        root.Children.Add(row);
        var buttons=new StackPanel{Orientation=Orientation.Horizontal,HorizontalAlignment=HorizontalAlignment.Right};
        if(hasManual||!string.IsNullOrWhiteSpace(current)) {
            buttons.Children.Add(ActionButton("Poista käsinarvo",false,()=>{Result="";DialogResult=true;Close();}));
        }
        buttons.Children.Add(ActionButton("Peruuta",false,()=>{Result=null;DialogResult=false;Close();}));
        buttons.Children.Add(ActionButton("Tallenna",true,()=>{Result=field.Text;DialogResult=true;Close();}));
        root.Children.Add(buttons);
        Content=root;
        PreviewKeyDown+=(s,e)=>{
            if(e.Key==Key.Enter){Result=field.Text;DialogResult=true;Close();e.Handled=true;}
            else if(e.Key==Key.Escape){Result=null;DialogResult=false;Close();e.Handled=true;}
        };
        Loaded+=(_,_)=>field.Focus();
    }

    /// <summary>Avaa ikkunan. Palauttaa uuden tekstin, tyhjän poistoa varten, tai null jos peruutettiin.</summary>
    public static string? Ask(Window? owner,string caption,string unit,string current,bool hasManual,string? note=null) {
        var window=new ManualValueWindow(caption,unit,current,hasManual,note){Owner=owner};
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
