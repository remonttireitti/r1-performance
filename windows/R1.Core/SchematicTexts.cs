namespace R1.Core;

/// <summary>Tekstin varattu alue kaavion koordinaateissa.</summary>
public sealed record SchematicTextArea(double X1,double Y1,double X2,double Y2) {
    /// <summary>Koskettaako kaksi aluetta toisiaan.</summary>
    public bool Hits(SchematicTextArea other)=>X1<other.X2&&other.X1<X2&&Y1<other.Y2&&other.Y1<Y2;
}

/// <summary>
/// Kaavion tekstien sijainnit.
///
/// Sama logiikka kuin verkkokäyttöliittymässä: mittarilaatikon otsikko on
/// mittausavain, käyttäjän antama paikan nimi on erillinen teksti mittarin
/// vieressä ja symbolin nimi on oma rivinsä. Jos teksti osuu toisen tekstin
/// päälle, se siirretään omaan riviinsä, joten kaksi tekstiä eivät koskaan
/// mene päällekkäin.
/// </summary>
public static class SchematicTexts {
    /// <summary>Mittarilaatikon leveys.</summary>
    public const double BoxW=80;
    /// <summary>Käsinsyötetyn mittarilaatikon leveys.</summary>
    public const double BoxWManual=108;
    /// <summary>Mittarilaatikon korkeus.</summary>
    public const double BoxH=28;
    /// <summary>
    /// Mittarilaatikon korkeus, kun laatikossa on lähdemerkintä.
    ///
    /// Lähdemerkintä on omalla rivillään, joten laatikko tarvitsee kolmas
    /// rivin, jotta otsikko, arvo ja lähdemerkintä eivät peitä toisiaan.
    /// </summary>
    public const double BoxHKind=40;
    /// <summary>Symbolin nimen fonttikoko.</summary>
    public const double CaptionSize=8.5;
    /// <summary>Mittarilaatikon otsikon fonttikoko.</summary>
    public const double BoxCaptionSize=7.5;
    /// <summary>Käyttäjän antaman paikannimen fonttikoko.</summary>
    public const double UserLabelSize=8;

    /// <summary>
    /// Tekstin leveys nykyisellä fontilla (arvio).
    ///
    /// Leveys arvioidaan kuten verkkokäyttöliittymässä, joten tekstien
    /// päällekkäisyys löytyy molemmissa alustoissa samalla tavalla.
    /// </summary>
    public static double Width(string text,double size)=>text.Length*size*0.58+text.Length*0.6;
    /// <summary>Tekstin alue kaavion koordinaateissa.</summary>
    public static SchematicTextArea Rect(string text,double x,double y,double size,string anchor) {
        var width=Width(text,size);
        var left=anchor=="end"?x-width:anchor=="start"?x:x-width/2;
        return new(left,y-size*0.62,left+width,y+size*0.45);
    }
    /// <summary>
    /// Mittarilaatikon otsikko: sama nimi kuin verkkokäyttöliittymässä.
    ///
    /// Näin kaavion arvolaatikot näyttävät molemmissa alustoissa samalta.
    /// </summary>
    public static string CaptionFor(string metricKey)=>metricKey switch {
        "p_low_barg"=>"IMUPAINE",
        "p_high_barg"=>"KORKEAPAINE",
        "t_suction_header_c"=>"IMUKOLEKTORI",
        "t_suction_c"=>"IMUPUTKI",
        "t_discharge_c"=>"KUUMAKAASU",
        "t_liquid_c"=>"NESTE",
        "t_expansion_out_c"=>"TXV JÄLKEEN",
        "evap_coil_c"=>"HÖYRYSTIN KENNO",
        "cond_coil_c"=>"LAUHDUTIN KENNO",
        _=>NumberedLabel(metricKey)};
    /// <summary>
    /// Numeroitu mittausavain: "IMUPUTKI 2", "KUUMAKAASU 2", "ULOSTULO 1" ja
    /// niin edelleen.
    /// </summary>
    private static string NumberedLabel(string metricKey) {
        var match=System.Text.RegularExpressions.Regex.Match(metricKey,@"^(t_suction|t_discharge|evap_outlet|evap_coil|cond_coil)_(\d+)_c$");
        if(!match.Success)return metricKey.ToUpper();
        var name=match.Groups[1].Value switch {
            "t_suction"=>"imuputki","t_discharge"=>"kuumakaasu","evap_outlet"=>"ulostulo",
            "evap_coil"=>"kenno","cond_coil"=>"kenno",_=>match.Groups[1].Value};
        return (name+" "+match.Groups[2].Value).ToUpper();
    }
    /// <summary>
    /// Symbolin nimi: sama nimi kuin verkkokäyttöliittymässä.
    ///
    /// Lämmönvaihdin piirtää oman nimensä sisään, joten nimi näkyy vain
    /// numeroituna. Keskuskoneikon osat numeroidaan tunnuksen lopun mukaan.
    /// </summary>
    public static string SymbolTitle(SchematicSymbol symbol) {
        var match=System.Text.RegularExpressions.Regex.Match(symbol.Id,@"(\d+)$");
        var ordinal=match.Success?match.Groups[1].Value:null;
        return symbol.Kind switch {
            "evaporator"=>ordinal!=null?"Höyrystin "+ordinal:"",
            "condenser"=>"",
            "compressor"=>ordinal!=null?"Kompressori "+ordinal:"Kompressori",
            "expansion_valve"=>ordinal!=null?"Paisuntaventtiili "+ordinal:"Paisuntaventtiili",
            // Keskuskoneikossa jokaisella höyrystimmellä on oma
            // magneettiventtiili, joten ne on numeroitava.
            "solenoid"=>ordinal!=null?"Magneettiventtiili "+ordinal:"Magneettiventtiili",
            "receiver"=>"Nestesäiliö",
            "filter_drier"=>"Kuivain",
            "suction_filter"=>"Imusuodatin",
            _=>""};
    }
    /// <summary>Mittarilaatikon leveys: käsinsyötetty arvo tekee laatikosta leveämmän.</summary>
    public static double BoxWidth(string metricKey,IReadOnlySet<string>? manualKeys)=>manualKeys?.Contains(metricKey)==true?BoxWManual:BoxW;
    /// <summary>Mittarilaatikon otsikko: käsinsyötetyssä arvossa näkyy merkki.</summary>
    public static string BoxCaption(string metricKey,IReadOnlySet<string>? manualKeys)=>CaptionFor(metricKey)+(manualKeys?.Contains(metricKey)==true?" · KÄSIN":"");

    /// <summary>
    /// Kaavion tekstien sijaintisuunnitelma.
    ///
    /// Suunnitelma kertoo, mihin kohtiin kukin nimi piirtyy, joten piirros ja
    /// päällekkäisyyden tarkistus käyttävät samaa laskentaa.
    /// </summary>
    public sealed record TextPlan(
        /// <summary>Symbolin nimen korkeus kaavion koordinaateissa (symbolin tunnuksen mukaan).</summary>
        IReadOnlyDictionary<string,double> SymbolCaptionY,
        /// <summary>Symbolin nimen leveyskohtaan kaavion koordinaateissa.</summary>
        IReadOnlyDictionary<string,double> SymbolCaptionX,
        /// <summary>Symbolin nimen ankkuri: "middle" tai "start".</summary>
        IReadOnlyDictionary<string,string> SymbolCaptionAnchor,
        /// <summary>Käyttäjän paikannimen korkeus (mittausavaimen mukaan).</summary>
        IReadOnlyDictionary<string,double> UserLabelY,
        /// <summary>Mittarilaatikon otsikko (mittausavaimen mukaan).</summary>
        IReadOnlyDictionary<string,string> BoxCaptions,
        /// <summary>Kaikki kaavion tekstit ja niiden alueet.</summary>
        IReadOnlyList<(string Text,SchematicTextArea Area)> Texts);

    /// <summary>
    /// Sijoittaa kaavion tekstit.
    ///
    /// Symbolin nimi ja käyttäjän paikannimi piirtyvät omaan riviinsä, jos
    /// muu teksti on samalla kohdalla.
    /// </summary>
    public static TextPlan Plan(SchematicLayout layout,HydronicDrawing? hydronic,IReadOnlyDictionary<string,string>? userLabels=null,IReadOnlySet<string>? manualKeys=null) {
        var reserved=new List<SchematicTextArea>();
        var texts=new List<(string Text,SchematicTextArea Area)>();
        var boxCaptions=new Dictionary<string,string>();
        // Mittarilaatikot, niiden otsikot sekä lämmitys- ja kerupiirin nimet.
        foreach(var instrument in layout.Instruments) {
            if(instrument.Kind=="pressure")continue;
            var below=instrument.Place=="below";
            var tagY=below?instrument.Y+22:instrument.Y-62;
            var boxWidth=BoxWidth(instrument.MetricKey,manualKeys);
            reserved.Add(new(instrument.X-boxWidth/2,tagY,instrument.X+boxWidth/2,tagY+BoxH));
            var caption=BoxCaption(instrument.MetricKey,manualKeys);
            boxCaptions[instrument.MetricKey]=caption;
            var captionArea=Rect(caption,instrument.X,tagY+8,BoxCaptionSize,"middle");
            reserved.Add(captionArea);
            texts.Add((caption,captionArea));
        }
        if(hydronic!=null) {
            foreach(var symbol in hydronic.Symbols) {
                if(string.IsNullOrEmpty(symbol.Label))continue;
                if(symbol.LabelLines is {Count:>0} lines) {
                    for(var i=0;i<lines.Count;i++)reserved.Add(Rect(lines[i],symbol.LabelX,symbol.LabelY+i*11,UserLabelSize,symbol.LabelAnchor));
                    continue;
                }
                reserved.Add(Rect(symbol.Label,symbol.LabelX,symbol.LabelY,CaptionSize,symbol.LabelAnchor));
            }
            foreach(var text in hydronic.Texts)reserved.Add(Rect(text.Text,text.X,text.Y,text.Size,text.Anchor));
            foreach(var box in hydronic.Boxes)reserved.Add(new(box.X,box.Y,box.X+box.W,box.Y+box.H));
        }
        // Symbolin nimet: ne sidotaan symboliin, joten ne siirretään tarvittaessa.
        var symbolCaptionY=new Dictionary<string,double>();
        var symbolCaptionX=new Dictionary<string,double>();
        var symbolCaptionAnchor=new Dictionary<string,string>();
        foreach(var symbol in layout.Symbols) {
            var title=SymbolTitle(symbol);
            if(title=="")continue;
            var (w,h)=SchematicLayoutEngine.SymbolSize(symbol.Kind,symbol.Orientation);
            // Pystysuunnassa oleva venttiili on käännetty, joten sen nimi
            // piirtyy symbolin oikealle puolelle eikä keskitetysti. Muissa
            // symboleissa nimi on keskitetty: kompressorin nimi on alla ja
            // muiden yllä.
            var vertical=symbol.Orientation=="vertical"&&(symbol.Kind=="expansion_valve"||symbol.Kind=="solenoid");
            var anchor=vertical?"start":"middle";
            var x=vertical?symbol.X+w+12:symbol.X+w/2;
            var baseY=vertical?symbol.Y+h/2:symbol.Y+(symbol.Kind=="compressor"?h+12:-10);
            var y=Place(title,x,baseY,CaptionSize,anchor,reserved);
            symbolCaptionY[symbol.Id]=y;
            symbolCaptionX[symbol.Id]=x;
            symbolCaptionAnchor[symbol.Id]=anchor;
            var area=Rect(title,x,y,CaptionSize,anchor);
            reserved.Add(area);
            texts.Add((title,area));
        }
        // Käyttäjän antamat paikannimet mittareiden vieressä.
        var userLabelY=new Dictionary<string,double>();
        if(userLabels!=null)foreach(var instrument in layout.Instruments) {
            if(instrument.Kind=="pressure")continue;
            // Kuumakaasun paikannimeä käytetään kompressorin omaa nimeä, joten
            // sitä ei piirretä uudelleen (sama sääntö kuin webissä).
            if(instrument.MetricKey.StartsWith("t_discharge"))continue;
            if(!userLabels.TryGetValue(instrument.MetricKey,out var label)||string.IsNullOrEmpty(label))continue;
            var below=instrument.Place=="below";
            var x=instrument.X;
            var y=Place(label,x,below?instrument.Y+60:instrument.Y-70,UserLabelSize,"middle",reserved);
            userLabelY[instrument.MetricKey]=y;
            var area=Rect(label,x,y,UserLabelSize,"middle");
            reserved.Add(area);
            texts.Add((label,area));
        }
        return new(symbolCaptionY,symbolCaptionX,symbolCaptionAnchor,userLabelY,boxCaptions,texts);
    }
    /// <summary>
    /// Sijoittaa tekstin omaan riviinsä, jos paikka on varattu.
    ///
    /// Rivit ovat samat kuin kaavion muu teksti, joten nimi ei peitä mitään.
    /// </summary>
    private static double Place(string text,double x,double y,double size,string anchor,List<SchematicTextArea> reserved) {
        foreach(var offset in new[]{0.0,-13.0,13.0,-26.0,26.0}) {
            var candidate=y+offset;
            var area=Rect(text,x,candidate,size,anchor);
            if(!reserved.Any(r=>r.Hits(area)))return candidate;
        }
        return y;
    }
}
