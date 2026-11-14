using System.Text.Json;
namespace R1.Core;
/// <summary>
/// Paikallinen sidonta mittauspaikan ja anturikanavan välille.
///
/// Sidonta tehdään paikan tunnuksen (esim. suction_line_2) perusteella, joten
/// sama paikka löytää oman kanavansa vaikka web muuttaisi kokoonpanoa.
/// Tiedosto on probe-slots.json ja se on samassa kansiosa kuin
/// probe-roles.json (katso LocalProbeRoleStore).
///
/// Klassinen roolisidonta jää fallbackiksi: kun kokoonpanoa ei ole tai kun
/// paikalle ei ole sidontaa, arvo tulee roolin mukaan.
/// </summary>
public sealed class SlotStore {
    /// <summary>Tallennetun sidonnan kanavatunnus.</summary>
    private sealed record SavedSlot(string Model,string Serial,string Name,Kind Kind,string Unit);
    private readonly string path;
    private readonly Dictionary<string,SavedSlot> slots=new();
    /// <summary>Kanavan tunnus: sama identiteetti kuin roolisidonnassa.</summary>
    public static string ChannelId(Channel channel)=>channel.Model+"|"+channel.Serial+"|"+channel.Name;
    /// <summary>Uusi sidontatiedosto. Olemassa oleva sisältö luetaan heti.</summary>
    public SlotStore(string path){this.path=path;Load();}
    /// <summary>Sidonta tallennetaan heti, jottei valinta hukkaudu uudelleenkäynnistyksessä.</summary>
    public void Bind(string slotId,Channel channel) {
        if(string.IsNullOrWhiteSpace(slotId)||channel==null)return;
        slots[slotId]=new(channel.Model,channel.Serial,channel.Name,channel.Kind,channel.Unit??"");
        Save();
    }
    /// <summary>Purkee sidonnan.</summary>
    public void Unbind(string slotId) {
        if(slots.Remove(slotId))Save();
    }
    /// <summary>Onko paikalle sidottu kanava.</summary>
    public bool TryGet(string slotId,out Channel? channel) {
        channel=null;
        if(string.IsNullOrWhiteSpace(slotId)||!slots.TryGetValue(slotId,out var saved))return false;
        channel=new Channel(saved.Serial,saved.Model,saved.Name,"",saved.Kind,null,saved.Unit);
        return true;
    }
    /// <summary>Sidonnat paikan tunnuksen mukaan.</summary>
    public IReadOnlyDictionary<string,Channel> All {
        get {
            var result=new Dictionary<string,Channel>();
            foreach(var slot in slots)if(TryGet(slot.Key,out var channel)&&channel!=null)result[slot.Key]=channel;
            return result;
        }
    }
    /// <summary>Tallentaa sidonnat levylle (väliaikainen tiedosto + siirto).</summary>
    public void Save() {
        var data=slots.ToDictionary(slot=>slot.Key,slot=>new {model=slot.Value.Model,serial=slot.Value.Serial,name=slot.Value.Name,kind=slot.Value.Kind.ToString(),unit=slot.Value.Unit});
        Directory.CreateDirectory(Path.GetDirectoryName(Path.GetFullPath(path))!);
        File.WriteAllText(path+".tmp",JsonSerializer.Serialize(data,new JsonSerializerOptions {WriteIndented=true}));
        File.Move(path+".tmp",path,true);
    }
    /// <summary>
    /// Lukee sidonnat levyltä. Virheellinen tiedosto ei kaata mittausta:
    /// sidonnat jäävät tyhjiksi ja käyttäjä tekee valinnat uudelleen.
    /// </summary>
    public void Load() {
        slots.Clear();
        if(!File.Exists(path))return;
        try {
            using var document=JsonDocument.Parse(File.ReadAllText(path));
            if(document.RootElement.ValueKind!=JsonValueKind.Object)return;
            foreach(var entry in document.RootElement.EnumerateObject()) {
                var model=Text(entry.Value,"model");var serial=Text(entry.Value,"serial");var name=Text(entry.Value,"name");
                if(serial==""&&name=="")continue;
                var kind=Enum.TryParse<Kind>(Text(entry.Value,"kind"),out var parsed)?parsed:Kind.Unknown;
                slots[entry.Name]=new(model,serial,name,kind,Text(entry.Value,"unit"));
            }
        } catch(Exception) {
            // Lukuvirhe: sidonta alkaa tyhjästä, mittaus jatkuu.
        }
    }
    /// <summary>Tekstikenttä: muu kuin merkkijono on tyhjä.</summary>
    private static string Text(JsonElement item,string key)=>item.TryGetProperty(key,out var x)&&x.ValueKind==JsonValueKind.String?x.GetString()??"":"";
}
