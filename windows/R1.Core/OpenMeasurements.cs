using System.Text.Json;
namespace R1.Core;
public record OpenMeasurement(string Id,string Name,string Customer,string Site,string EquipmentType) {
    public override string ToString()=>Label;
    public string Label=>$"{Customer} · {Site} · {EquipmentType} · {Name}";
}
// The device-key endpoint and request/response contract will be supplied by the web PR.
// This adapter intentionally performs no network request and invents no endpoint URL.
public interface IOpenMeasurementProvider {
    Task<IReadOnlyList<OpenMeasurement>> ListAsync(string hardwareId,CancellationToken cancellationToken=default);
}
public sealed class PendingOpenMeasurementProvider : IOpenMeasurementProvider {
    public Task<IReadOnlyList<OpenMeasurement>> ListAsync(string hardwareId,CancellationToken cancellationToken=default)=>Task.FromResult<IReadOnlyList<OpenMeasurement>>(Array.Empty<OpenMeasurement>());
}
public interface IMeasurementSelectionStore { string? ProjectId {get;set;} }
public sealed class LocalMeasurementSelectionStore : IMeasurementSelectionStore {
    private readonly string path;private string? projectId;
    public LocalMeasurementSelectionStore(string path) {this.path=path;if(File.Exists(path)){using var json=JsonDocument.Parse(File.ReadAllText(path));projectId=json.RootElement.GetProperty("project_id").GetString();}}
    public string? ProjectId {get=>projectId;set{projectId=value;Directory.CreateDirectory(Path.GetDirectoryName(Path.GetFullPath(path))!);File.WriteAllText(path+".tmp",JsonSerializer.Serialize(new {project_id=value}));File.Move(path+".tmp",path,true);}}
}
