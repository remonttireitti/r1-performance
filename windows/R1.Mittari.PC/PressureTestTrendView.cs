using System.Globalization;
using System.Windows;
using System.Windows.Media;
namespace R1.PC;
public sealed record PressureTestTrendPoint(long TMillis,double Value);
public sealed record PressureTestTrendSeries(string Key,string Label,string Unit,IReadOnlyList<PressureTestTrendPoint> Points);
/// <summary>Yksinkertainen trendiviiva tiiveys- ja tyhjiöintikokeelle.</summary>
public sealed class PressureTestTrendView : FrameworkElement {
    public static readonly DependencyProperty SeriesProperty=DependencyProperty.Register(nameof(Series),typeof(IEnumerable<PressureTestTrendSeries>),typeof(PressureTestTrendView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public IEnumerable<PressureTestTrendSeries>? Series {get=> (IEnumerable<PressureTestTrendSeries>?)GetValue(SeriesProperty);set=>SetValue(SeriesProperty,value);}
    static readonly Color[] Palette=[Color.FromRgb(0x4F,0xB0,0xC6),Color.FromRgb(0xE0,0x8A,0x4C),Color.FromRgb(0x7C,0xC9,0x8B),Color.FromRgb(0xC7,0x8B,0xD3),Color.FromRgb(0xE6,0xD7,0xA8),Color.FromRgb(0x8D,0xA0,0xAD)];
    protected override void OnRender(DrawingContext dc) {
        var width=ActualWidth;var height=ActualHeight;
        if(width<=1 || height<=1)return;
        dc.DrawRectangle(new SolidColorBrush(Color.FromRgb(0x12,0x15,0x1C)),new Pen(new SolidColorBrush(Color.FromRgb(0x48,0x54,0x5D)),1),new Rect(0,0,width,height));
        var series=(Series??Array.Empty<PressureTestTrendSeries>()).Where(s=>s.Points.Count>0).ToList();
        if(series.Count==0) {
            var text=Fmt("Ei vielä trendipisteitä");
            dc.DrawText(text,new Point(12,12));
            return;
        }
        var padL=44;var padR=12;var padT=28;var padB=22;
        var plot=new Rect(padL,padT,Math.Max(width-padL-padR,1),Math.Max(height-padT-padB,1));
        var tMin=series.SelectMany(s=>s.Points).Min(p=>p.TMillis);
        var tMax=series.SelectMany(s=>s.Points).Max(p=>p.TMillis);
        if(tMax<=tMin)tMax=tMin+1;
        double X(long t)=>plot.X+ (t-tMin)/(double)(tMax-tMin)*plot.Width;
        var legendX=12.0;
        for(var i=0;i<series.Count;i++) {
            var item=series[i];
            var color=Palette[i%Palette.Length];
            var values=item.Points.Select(p=>p.Value).ToList();
            var min=values.Min();var max=values.Max();
            if(Math.Abs(max-min)<1e-9){min-=0.5;max+=0.5;}
            var span=max-min;
            min-=span*0.08;max+=span*0.08;
            double Y(double v)=>plot.Y+plot.Height-(v-min)/(max-min)*plot.Height;
            var geo=new StreamGeometry();
            using(var ctx=geo.Open()) {
                var first=true;
                foreach(var point in item.Points) {
                    var p=new Point(X(point.TMillis),Y(point.Value));
                    if(first){ctx.BeginFigure(p,false,false);first=false;}
                    else ctx.LineTo(p,true,true);
                }
            }
            geo.Freeze();
            dc.DrawGeometry(null,new Pen(new SolidColorBrush(color),1.6){LineJoin=PenLineJoin.Round},geo);
            var swatch=new Rect(legendX,8,10,10);
            dc.DrawRectangle(new SolidColorBrush(color),null,swatch);
            var label=Fmt($"{item.Label} {item.Points[^1].Value.ToString("0.##",CultureInfo.GetCultureInfo("fi-FI"))} {item.Unit}",11,color);
            dc.DrawText(label,new Point(legendX+14,5));
            legendX+=label.Width+32;
        }
        var startLabel=Fmt(Time(tMin),10,Color.FromRgb(0x9B,0xAA,0xB6));
        var endLabel=Fmt(Time(tMax),10,Color.FromRgb(0x9B,0xAA,0xB6));
        dc.DrawText(startLabel,new Point(plot.X,plot.Bottom+4));
        dc.DrawText(endLabel,new Point(plot.Right-endLabel.Width,plot.Bottom+4));
    }
    static FormattedText Fmt(string text,double size=13,Color? color=null)=>new(text,CultureInfo.GetCultureInfo("fi-FI"),FlowDirection.LeftToRight,new Typeface("Segoe UI"),size,new SolidColorBrush(color??Color.FromRgb(0x9B,0xAA,0xB6)),1.25);
    static string Time(long ms) {
        var t=DateTimeOffset.FromUnixTimeMilliseconds(ms).ToLocalTime();
        return t.ToString("HH:mm:ss",CultureInfo.GetCultureInfo("fi-FI"));
    }
}
