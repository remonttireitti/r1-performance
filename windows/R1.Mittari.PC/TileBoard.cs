using System.ComponentModel;
using System.Globalization;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Markup;
using System.Windows.Media;
using R1.Core;
namespace R1.PC;

/// <summary>
/// Mittausnäkymän ruudukko (Molaplanin periaate).
///
/// Näkymä on projektikohtainen järjestetty lista ruutuja (kaavio, arvo,
/// trendi). Ruudukko asettelee ruudut koon mukaan ilman koordinaatteja.
/// Muokkaustilassa ruutuja voi lisätä, poistaa, siirtää ja muuttaa niiden
/// kokoa ja väriä. Oletusnäkymä on aiempi näkymä: koko tilan piirikaavio.
/// Asettelu tallennetaan paikallisesti tiedostoon tile-layouts.json.
/// </summary>
[ContentProperty(nameof(Schematic))]
public sealed class TileBoard : Grid {
    public UIElement? Schematic {get;set;}
    static readonly CultureInfo Fi=CultureInfo.GetCultureInfo("fi-FI");
    static readonly Brush Surface=Brush("#191F25"),Line=Brush("#48545D"),Muted=Brush("#8DA0AD"),Text=Brush("#E5EBEF"),Accent=Brush("#65B8AA");
    static readonly Dictionary<TileColor,Brush> Colors=new(){[TileColor.Blue]=Brush("#4FB0C6"),[TileColor.Green]=Brush("#7CC98B"),[TileColor.Orange]=Brush("#E08A4C"),[TileColor.Red]=Brush("#D9534F")};
    static readonly Dictionary<TileSize,string> SizeNames=new(){[TileSize.Normal]="Normaali",[TileSize.Wide]="Leveä",[TileSize.Tall]="Korkea"};
    static readonly Dictionary<TileColor,string> ColorNames=new(){[TileColor.Default]="Oletus",[TileColor.Blue]="Sininen",[TileColor.Green]="Vihreä",[TileColor.Orange]="Oranssi",[TileColor.Red]="Punainen"};

    readonly Grid tiles=new();
    readonly DockPanel editBar=new(){Margin=new Thickness(0,0,0,8),Visibility=Visibility.Collapsed};
    readonly Button editButton=new(){Content="MUOKKAA NÄKYMÄÄ",Padding=new Thickness(8,3,8,3),FontSize=10,HorizontalAlignment=HorizontalAlignment.Left,VerticalAlignment=VerticalAlignment.Bottom,Margin=new Thickness(8,0,0,8),Opacity=.75,ToolTip="Lisää, poista, järjestä ja muuta mittausnäkymän ruutuja"};
    readonly ComboBox addChoice=new(){MinWidth=240,Margin=new Thickness(0,0,6,0)};
    readonly Dictionary<string,TextBlock> values=new();
    readonly Dictionary<string,PressureTestTrendView> trendViews=new();
    readonly Dictionary<string,List<PressureTestTrendPoint>> trendPoints=new();
    Station? station;string? projectId;ProjectLayout layout=TileLayouts.Default();bool editing;int columns;

    public TileBoard() {
        RowDefinitions.Add(new RowDefinition{Height=GridLength.Auto});
        RowDefinitions.Add(new RowDefinition{Height=new GridLength(1,GridUnitType.Star)});
        SetRow(editBar,0);SetRow(tiles,1);SetRow(editButton,1);
        Children.Add(editBar);Children.Add(tiles);Children.Add(editButton);
        foreach(var (key,label,_) in TileLayouts.ValueSources)addChoice.Items.Add(new ComboBoxItem{Content="Arvo: "+label,Tag=(TileType.Value,key)});
        foreach(var (key,label,_) in TileLayouts.ValueSources)addChoice.Items.Add(new ComboBoxItem{Content="Trendi: "+label,Tag=(TileType.Trend,key)});
        addChoice.Items.Add(new ComboBoxItem{Content="Piirikaavio",Tag=(TileType.Schematic,(string?)null)});
        addChoice.SelectedIndex=0;
        var add=Action("Lisää ruutu",()=>{if(addChoice.SelectedItem is ComboBoxItem{Tag:ValueTuple<TileType,string?> pick})Change(TileLayouts.Add(layout,pick.Item1,pick.Item2));});
        var reset=Action("Palauta oletus",()=>{if(station!=null)TileLayouts.Save(station.Store.Root,projectId,null);layout=TileLayouts.Default();Rebuild();});
        var done=Action("Valmis",()=>SetEditing(false));
        var buttons=new StackPanel{Orientation=Orientation.Horizontal};
        buttons.Children.Add(addChoice);buttons.Children.Add(add);buttons.Children.Add(reset);buttons.Children.Add(done);
        DockPanel.SetDock(buttons,Dock.Right);editBar.Children.Add(buttons);
        editBar.Children.Add(new TextBlock{Text="MITTAUSNÄKYMÄN MUOKKAUS · ruudut asettuvat järjestyksen ja koon mukaan",FontSize=10,Foreground=Muted,VerticalAlignment=VerticalAlignment.Center});
        editButton.Click+=(_,_)=>SetEditing(true);
        SizeChanged+=(_,_)=>{if(ColumnsFor(ActualWidth)!=columns)Rebuild();};
    }

    /// <summary>Kytkee ruudukon mittausasemaan ja lataa valitun projektin näkymän.</summary>
    public void Attach(Station source) {
        station=source;
        station.PropertyChanged+=OnStationChanged;
        Load(station.ChosenMeasurement?.Id);
    }

    void OnStationChanged(object? sender,PropertyChangedEventArgs e) {
        if(station==null)return;
        if(station.ChosenMeasurement?.Id!=projectId)Load(station.ChosenMeasurement?.Id);
        if(e.PropertyName is null or nameof(Station.DisplayReading) or nameof(Station.Current) or nameof(Station.Cop) or nameof(Station.Watts))UpdateValues();
    }

    void Load(string? id) {
        projectId=id;
        layout=station==null?TileLayouts.Default():TileLayouts.Load(station.Store.Root,id);
        trendPoints.Clear();
        Rebuild();
    }

    void Change(ProjectLayout next) {
        layout=next;
        if(station!=null)TileLayouts.Save(station.Store.Root,projectId,next);
        Rebuild();
    }

    void SetEditing(bool on){editing=on;editBar.Visibility=on?Visibility.Visible:Visibility.Collapsed;editButton.Visibility=on?Visibility.Collapsed:Visibility.Visible;Rebuild();}

    static int ColumnsFor(double width)=>width<=0?1:Math.Clamp((int)(width/260),1,6);

    void Rebuild() {
        columns=ColumnsFor(ActualWidth);
        if(Schematic is FrameworkElement {Parent:Border old})old.Child=null;
        tiles.Children.Clear();tiles.RowDefinitions.Clear();tiles.ColumnDefinitions.Clear();values.Clear();trendViews.Clear();
        for(var c=0;c<columns;c++)tiles.ColumnDefinitions.Add(new ColumnDefinition{Width=new GridLength(1,GridUnitType.Star)});
        var rows=TileLayouts.Rows(layout.Tiles,columns);var stretches=false;
        for(var r=0;r<rows.Count;r++) {
            var stretch=TileLayouts.RowStretches(rows[r]);stretches|=stretch;
            tiles.RowDefinitions.Add(new RowDefinition{Height=stretch?new GridLength(1,GridUnitType.Star):GridLength.Auto});
            for(var c=0;c<rows[r].Count;c++) {
                var tile=rows[r][c];var element=Frame(tile);
                element.Margin=new Thickness(c>0?8:0,r>0?8:0,0,0);
                SetRow(element,r);SetColumn(element,c);
                if(tile.Size==TileSize.Wide)SetColumnSpan(element,columns);
                tiles.Children.Add(element);
            }
        }
        // Ruudut pysyvät ylhäällä, jos mikään rivi ei veny.
        if(!stretches)tiles.RowDefinitions.Add(new RowDefinition{Height=new GridLength(1,GridUnitType.Star)});
        UpdateValues();
    }

    FrameworkElement Frame(TileConfig tile) {
        var content=Content(tile);
        if(tile.Color!=TileColor.Default)content=new Border{BorderBrush=Colors[tile.Color],BorderThickness=new Thickness(2),Child=content};
        if(!editing)return content;
        var bar=new DockPanel{Margin=new Thickness(0,0,0,4)};
        var tools=new StackPanel{Orientation=Orientation.Horizontal};
        tools.Children.Add(Action("◀",()=>Change(TileLayouts.Move(layout,tile.Id,-1)),"Siirrä aiemmaksi"));
        tools.Children.Add(Action("▶",()=>Change(TileLayouts.Move(layout,tile.Id,1)),"Siirrä myöhemmäksi"));
        tools.Children.Add(Action(SizeNames[tile.Size],()=>Change(TileLayouts.CycleSize(layout,tile.Id)),"Koko: normaali → leveä → korkea"));
        tools.Children.Add(Action(ColorNames[tile.Color],()=>Change(TileLayouts.CycleColor(layout,tile.Id)),"Korostusväri"));
        tools.Children.Add(Action("✕",()=>Change(TileLayouts.Remove(layout,tile.Id)),"Poista ruutu"));
        DockPanel.SetDock(tools,Dock.Right);bar.Children.Add(tools);
        bar.Children.Add(new TextBlock{Text=Title(tile),Foreground=Text,FontSize=11,VerticalAlignment=VerticalAlignment.Center,TextTrimming=TextTrimming.CharacterEllipsis});
        var dock=new DockPanel();DockPanel.SetDock(bar,Dock.Top);dock.Children.Add(bar);dock.Children.Add(content);
        return new Border{BorderBrush=Accent,BorderThickness=new Thickness(1),Padding=new Thickness(6),Child=dock};
    }

    static string Title(TileConfig tile)=>tile.Type switch {
        TileType.Schematic=>"Piirikaavio",
        TileType.Trend=>"Trendi: "+TileLayouts.SourceLabel(tile.Source),
        _=>TileLayouts.SourceLabel(tile.Source)};

    FrameworkElement Content(TileConfig tile) {
        switch(tile.Type) {
            case TileType.Schematic:
                if(Schematic is UIElement s && VisualTreeHelper.GetParent(s)==null && LogicalTreeHelper.GetParent(s)==null)return new Border{Child=s};
                return Placeholder("Piirikaavio on jo näkymässä");
            case TileType.Trend: {
                var view=new PressureTestTrendView{MinHeight=160};trendViews[tile.Id]=view;
                return view;
            }
            default: {
                var value=new TextBlock{Text="—",FontSize=24,FontWeight=FontWeights.SemiBold,Foreground=Text,Margin=new Thickness(0,2,0,0)};values[tile.Id]=value;
                var panel=new StackPanel();
                panel.Children.Add(new TextBlock{Text=TileLayouts.SourceLabel(tile.Source),FontSize=10,Foreground=Muted});
                panel.Children.Add(value);
                var unit=TileLayouts.SourceUnit(tile.Source);
                if(unit!="")panel.Children.Add(new TextBlock{Text=unit,FontSize=10,Foreground=Muted});
                return new Border{Background=Surface,BorderBrush=Line,BorderThickness=new Thickness(1),Padding=new Thickness(12),Child=panel};
            }
        }
    }

    static FrameworkElement Placeholder(string text)=>new Border{Background=Surface,BorderBrush=Line,BorderThickness=new Thickness(1),Padding=new Thickness(12),Child=new TextBlock{Text=text,Foreground=Muted}};

    void UpdateValues() {
        if(station==null)return;
        foreach(var tile in layout.Tiles) {
            if(values.TryGetValue(tile.Id,out var text))text.Text=Format(tile.Source);
            if(tile.Type==TileType.Trend)Track(tile);
        }
    }

    /// <summary>Arvo samasta lukemasta kuin kaavio ja laskentaikkuna.</summary>
    string Format(string? key)=>key switch {
        "cop"=>station!.Cop,
        "power_kw"=>station!.Watts,
        _=>Number(key) is double v ? v.ToString("0.00",Fi) : "—"};

    double? Number(string? key) {
        if(station?.DisplayReading is not {} reading || key==null)return null;
        if(key=="power_kw")return double.TryParse(station.Watts,NumberStyles.Float,Fi,out var kw)?kw:null;
        return reading.payload.GetValueOrDefault(key) ?? reading.calculated.GetValueOrDefault(key);
    }

    /// <summary>Trendi kerää tämän ajon lukemat (enintään 30 min, kerran sekunnissa).</summary>
    void Track(TileConfig tile) {
        var key=tile.Source??"";
        if(!trendPoints.TryGetValue(key,out var points))trendPoints[key]=points=new();
        var now=DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        if(Number(key) is double v && double.IsFinite(v) && (points.Count==0||now-points[^1].TMillis>=1000)) {
            points.Add(new(now,v));
            points.RemoveAll(p=>now-p.TMillis>30*60*1000);
        }
        if(trendViews.TryGetValue(tile.Id,out var view))view.Series=new[]{new PressureTestTrendSeries(key,TileLayouts.SourceLabel(key),TileLayouts.SourceUnit(key),points.ToArray())};
    }

    static Button Action(string text,Action click,string? tip=null){var b=new Button{Content=text,Padding=new Thickness(8,3,8,3),Margin=new Thickness(4,0,0,0),ToolTip=tip};b.Click+=(_,_)=>click();return b;}
    static Brush Brush(string hex){var b=(SolidColorBrush)new BrushConverter().ConvertFromString(hex)!;b.Freeze();return b;}
}
