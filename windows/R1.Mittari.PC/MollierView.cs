using System.Globalization;
using System.Windows;
using System.Windows.Media;
using R1.Core;
namespace R1.PC;
/// <summary>
/// Mollier-kaavio (h, x -diagrammi) kostealle ilmalä.
///
/// Vaakakselillä on ilman kosteusluku (g/kg kuivaa ilmaa) ja pystyakselilla
/// entalpia (kJ/kg kuivaa ilmaa). Käyrä oikealla on kylläinen käyrä (100 %
/// suhteellinen kosteus): ilma ei voi mennä sen oikealle puolelle, koska siellä
/// alkaa tiistyä.
///
/// Piirros näyttää kaksi pistettä: 1 tuloilma ja 2 puhallusilma. Höyrystin
/// jäähdyttää ja kuivattaa ilmaa (piste 2 on vasemmalla ja alhaalla), lauhdutin
/// lämmittää sitä (piste 2 on oikealla ja ylhäällä).
///
/// Piirros on portattu verkkosovelluksesta (bc-smartapp:
/// components/r1/R1MollierDiagram.tsx), joten kuva on sama kuin webissä.
/// </summary>
public sealed class MollierView : FrameworkElement {
    /// <summary>Piirrettävä kaavio.</summary>
    public static readonly DependencyProperty ResultProperty=DependencyProperty.Register(nameof(Result),typeof(MollierResult),typeof(MollierView),new FrameworkPropertyMetadata(null,FrameworkPropertyMetadataOptions.AffectsRender));
    public MollierResult? Result {get=>(MollierResult?)GetValue(ResultProperty);set=>SetValue(ResultProperty,value);}
    private static Brush B(string s)=>new SolidColorBrush((Color)ColorConverter.ConvertFromString(s));
    /// <summary>
    /// Kaavion tumma teema: tausta #12151C, kylläinen käyrä sinisellä ja
    /// ilman prosessi oranssilla. Sama jaotus kuin verkkosovelluksessa.
    /// </summary>
    private static readonly Brush Ink=B("#E2E8F0"),Muted=B("#94A3B8"),Grid=B("#263041"),Background=B("#12151C"),Saturation=B("#38BDF8"),Process=B("#F97316"),Rh=B("#475569"),Plot=B("#0F172A");
    private static readonly CultureInfo Fi=CultureInfo.GetCultureInfo("fi-FI");
    private static FormattedText Format(string text,double size,Brush brush,bool mono,bool bold)=>new(text,Fi,FlowDirection.LeftToRight,new Typeface(new FontFamily(mono?"Consolas":"Segoe UI"),FontStyles.Normal,bold?FontWeights.SemiBold:FontWeights.Normal,FontStretches.Normal),size,brush,1);
    private static void Text(DrawingContext dc,string text,double x,double y,double size,Brush brush,bool mono=false,bool bold=false){var f=Format(text,size,brush,mono,bold);dc.DrawText(f,new(x-f.Width/2,y-f.Height/2));}
    /// <summary>Teksti vasemman reunan mukaan.</summary>
    private static void TextLeft(DrawingContext dc,string text,double x,double y,double size,Brush brush,bool mono=false,bool bold=false){var f=Format(text,size,brush,mono,bold);dc.DrawText(f,new(x,y-f.Height/2));}
    /// <summary>Teksti ankkurin mukaan (keskitys vasen tai oikea).</summary>
    private static void TextAt(DrawingContext dc,string text,double x,double y,double size,Brush brush,string anchor,bool bold=false,bool mono=false){var f=Format(text,size,brush,mono,bold);var dx=anchor=="middle"?-f.Width/2:anchor=="end"?-f.Width:0;dc.DrawText(f,new(x+dx,y-f.Height/2));}
    private static void Segment(DrawingContext dc,double x,double y,double xx,double yy,Brush brush,double width=1.5)=>dc.DrawLine(new Pen(brush,width),new(x,y),new(xx,yy));
    /// <summary>Katkoviiva, jota käytetään ruudukossa ja RH-käyrissä.</summary>
    private static Pen Dashed(Brush brush,double width,double dash=3,double gap=3)=>new(brush,width){DashStyle=new DashStyle(new[]{dash,gap},0)};
    /// <summary>Viiva pisteiden läpi.</summary>
    private static void Polyline(DrawingContext dc,IEnumerable<Point> points,Pen pen) {
        var list=points.ToList();if(list.Count<2)return;
        var geometry=new StreamGeometry();
        using(var c=geometry.Open()) {c.BeginFigure(list[0],false,false);for(var i=1;i<list.Count;i++)c.LineTo(list[i],true,false);}
        geometry.Freeze();
        dc.DrawGeometry(null,pen,geometry);
    }
    /// <summary>Luku suomalaisella desimaalipilkulla.</summary>
    private static string F(double? value,int digits=1)=>value is {} number&&double.IsFinite(number)?number.ToString("F"+digits,Fi):"—";
    protected override void OnRender(DrawingContext dc) {
        base.OnRender(dc);
        dc.DrawRectangle(Background,null,new Rect(0,0,ActualWidth,ActualHeight));
        var result=Result;
        if(result==null)return;
        if(!result.Available) {
            // Kaaviota ei voi piirtää: syy kerrotaan selvästi, jotta käyttäjä
            // tietää mitä mittauksia puuttuu.
            Text(dc,"Mollier-kaaviota ei voi piirtää",ActualWidth/2,ActualHeight/2-10,14,Ink,false,true);
            Text(dc,result.Reason??"Mittauksesta puuttuu tarvittavat tiedot.",ActualWidth/2,ActualHeight/2+12,11,Muted);
            return;
        }
        const double marginLeft=66,marginRight=26,marginTop=26,marginBottom=56;
        var innerWidth=ActualWidth-marginLeft-marginRight;var innerHeight=ActualHeight-marginTop-marginBottom;
        if(innerWidth<120||innerHeight<120)return;
        // Akselien rajat pisteiden ympärille. Kylläinen käyrä piirretään
        // leikkausruudun avulla, joten se ei venytä kuvaa turhaan.
        var hValues=result.Points.Select(point=>point.EnthalpyKJkg).ToArray();
        if(hValues.Length==0)return;
        var hMinRaw=hValues.Min();var hMaxRaw=hValues.Max();
        var hSpan=Math.Max(24,hMaxRaw-hMinRaw);
        var hMin=hMinRaw-hSpan*0.28;var hMax=hMaxRaw+hSpan*0.34;
        var saturationInRange=result.Saturation.Where(point=>point.Y>=hMin&&point.Y<=hMax).ToArray();
        var xMaxRaw=Math.Max(result.Points.Max(point=>point.HumidityRatioGkg),saturationInRange.Length>0?saturationInRange.Max(point=>point.X):0);
        var xMax=xMaxRaw*1.18+1;
        double X(double grams)=>marginLeft+grams/xMax*innerWidth;
        double Y(double enthalpy)=>marginTop+(hMax-enthalpy)/(hMax-hMin)*innerHeight;
        // Piirtoalue ja ruudukko.
        dc.DrawRectangle(Plot,new Pen(Grid,1),new Rect(marginLeft,marginTop,innerWidth,innerHeight));
        var xStep=xMax>24?5:xMax>12?2:1;
        for(var value=0.0;value<=xMax;value+=xStep) {
            dc.DrawLine(Dashed(Grid,0.8,4,4),new(X(value),marginTop),new(X(value),marginTop+innerHeight));
            TextAt(dc,value.ToString("0",Fi),X(value),marginTop+innerHeight+16,11,Muted,"middle");
        }
        var yStep=hMax-hMin>60?20:hMax-hMin>30?10:5;
        for(var value=Math.Ceiling(hMin/yStep)*yStep;value<=hMax;value+=yStep) {
            dc.DrawLine(Dashed(Grid,0.8,4,4),new(marginLeft,Y(value)),new(marginLeft+innerWidth,Y(value)));
            TextAt(dc,value.ToString("0",Fi),marginLeft-8,Y(value),11,Muted,"end");
        }
        // Käyrät piirretään leikkausalueen sisällä, joten ne eivät läike
        // akselien päälle.
        dc.PushClip(new RectangleGeometry(new Rect(marginLeft,marginTop,innerWidth,innerHeight)));
        foreach(var curve in result.RhCurves)Polyline(dc,curve.Points.Select(point=>new Point(X(point.X),Y(point.Y))),Dashed(Rh,1,3,3));
        Polyline(dc,result.Saturation.Select(point=>new Point(X(point.X),Y(point.Y))),new Pen(Saturation,2.4){LineJoin=PenLineJoin.Round});
        var inPoint=result.Points.FirstOrDefault(point=>point.Key=="in")??result.Points[0];
        // Kastepistekonstruktio: tuloilmasta vaakaviiva kylläiselle käyrälle.
        var dewTarget=result.Saturation.OrderBy(point=>Math.Abs(point.Y-inPoint.EnthalpyKJkg)).FirstOrDefault();
        var dewVisible=dewTarget!=null&&dewTarget.X<=xMax&&dewTarget.Y>=hMin&&dewTarget.Y<=hMax;
        if(dewVisible&&dewTarget!=null)dc.DrawLine(Dashed(Muted,1,5,4),new(X(inPoint.HumidityRatioGkg),Y(inPoint.EnthalpyKJkg)),new(X(dewTarget.X),Y(dewTarget.Y)));
        dc.Pop();
        // Ilman prosessi: tuloilmasta puhallusilmaan.
        if(result.Points.Count>=2) {
            var outPoint=result.Points[1];
            var pen=new Pen(Process,2.6){StartLineCap=PenLineCap.Round,EndLineCap=PenLineCap.Round};
            dc.DrawLine(pen,new(X(inPoint.HumidityRatioGkg),Y(inPoint.EnthalpyKJkg)),new(X(outPoint.HumidityRatioGkg),Y(outPoint.EnthalpyKJkg)));
        }
        // Pisteet 1 ja 2 sekä niiden arvot.
        foreach(var point in result.Points) {
            var isIn=point.Key=="in";
            var cx=X(point.HumidityRatioGkg);var cy=Y(point.EnthalpyKJkg);
            dc.DrawEllipse(isIn?Saturation:Process,new Pen(Plot,1.5),new(cx,cy),5.5,5.5);
            var dx=isIn?-12:12;var dy=isIn?-12:18;
            var anchor=isIn?"end":"start";
            TextAt(dc,point.Label,cx+dx,cy+dy,13,Ink,anchor,true);
            TextAt(dc,F(point.TempC,1)+" °C · "+F(point.RhPct,0)+" %RH",cx+dx,cy+(isIn?4:34),11,Muted,anchor,false,true);
            TextAt(dc,"x "+F(point.HumidityRatioGkg,1)+" g/kg · h "+F(point.EnthalpyKJkg,1)+" kJ/kg",cx+dx,cy+(isIn?19:49),11,Muted,anchor,false,true);
        }
        // Kastepisteviivan otsikko piirretään vain, kun viiva on tarpeeksi pitkä,
        // muuten se menisi pistetekstin päälle.
        if(dewVisible&&dewTarget!=null&&Math.Abs(X(dewTarget.X)-X(inPoint.HumidityRatioGkg))>70)
            TextAt(dc,"kastepiste",(X(inPoint.HumidityRatioGkg)+X(dewTarget.X))/2,Y(dewTarget.Y)-7,10,Muted,"middle");
        // Akselien nimet.
        Text(dc,"Ilman kosteusluku x (g/kg kuivaa ilmaa)",marginLeft+innerWidth/2,ActualHeight-14,12,Ink);
        dc.PushTransform(new RotateTransform(-90,16,marginTop+innerHeight/2));
        Text(dc,"Entalpia h (kJ/kg kuivaa ilmaa)",16,marginTop+innerHeight/2,12,Ink);
        dc.Pop();
        // Väriselite piirretään kuva-alueen vasempaan yläkulmaan, jossa ei ole
        // käyriä.
        Legend(dc,marginLeft+14,marginTop+16);
    }
    /// <summary>
    /// Selite: kylläinen käyrä, suhteellisen kosteuden käyrät ja ilman prosessi.
    /// </summary>
    private void Legend(DrawingContext dc,double x,double y) {
        var items=new (string Text,Brush Brush,bool Dashed)[] {
            ("Kylläinen käyrä (100 % RH)",Saturation,false),
            ("Suhteellinen kosteus 20–80 %",Rh,true),
            ("Ilman prosessi",Process,false),
        };
        var width=0.0;foreach(var item in items)width=Math.Max(width,Format(item.Text,9.5,Muted,false,false).Width+40);
        dc.DrawRectangle(new SolidColorBrush(Color.FromArgb(190,0x12,0x15,0x1C)),null,new Rect(x-8,y-12,width,3*18+8));
        var row=y;
        foreach(var item in items) {
            if(item.Dashed)dc.DrawLine(Dashed(item.Brush,1.6,3,3),new(x,row),new(x+22,row));
            else dc.DrawLine(new Pen(item.Brush,2.4),new(x,row),new(x+22,row));
            TextLeft(dc,item.Text,x+28,row,9.5,Muted);
            row+=18;
        }
    }
}
