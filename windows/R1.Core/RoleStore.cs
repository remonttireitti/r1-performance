using System.Text.Json;
namespace R1.Core;
// A server-backed implementation can replace this without changing measurement or UI code.
public interface IProbeRoleStore {
    string? RoleFor(Channel channel);
    bool IsRoleAssigned(string role);
    void Assign(Channel channel,string role);
}
public sealed class SavedProbeRoles {
    public string DeviceId {get;set;}="";
    public Dictionary<string,string> Channels {get;set;}=new();
}
public sealed class LocalProbeRoleStore : IProbeRoleStore {
    private readonly string path;
    private readonly Dictionary<string,SavedProbeRoles> probes;
    public LocalProbeRoleStore(string path) {
        this.path=path;
        probes=File.Exists(path) ? JsonSerializer.Deserialize<Dictionary<string,SavedProbeRoles>>(File.ReadAllText(path)) ?? new() : new();
    }
    public string? RoleFor(Channel channel)=>probes.TryGetValue(channel.Serial,out var saved) && saved.DeviceId==channel.Model ? saved.Channels.GetValueOrDefault(channel.Name) : null;
    public bool IsRoleAssigned(string role)=>probes.Values.Any(p=>p.Channels.Values.Contains(role));
    public void Assign(Channel channel,string role) {
        if(!Roles.All.Any(r=>r.Id==role && (r.Id=="None" || r.Kind==channel.Kind)))throw new ArgumentException("Rooli ei sovi anturikanavan tyyppiin.");
        // A role has exactly one owner, including currently disconnected serials.
        if(role!="None")foreach(var probe in probes.Values)foreach(var name in probe.Channels.Keys.ToArray())if(probe.Channels[name]==role)probe.Channels[name]="None";
        if(!probes.TryGetValue(channel.Serial,out var record) || record.DeviceId!=channel.Model)probes[channel.Serial]=record=new(){DeviceId=channel.Model};
        record.Channels[channel.Name]=role;
        Directory.CreateDirectory(Path.GetDirectoryName(Path.GetFullPath(path))!);
        File.WriteAllText(path+".tmp",JsonSerializer.Serialize(probes,new JsonSerializerOptions {WriteIndented=true}));File.Move(path+".tmp",path,true);
    }
}
