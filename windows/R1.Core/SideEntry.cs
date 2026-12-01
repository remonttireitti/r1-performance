namespace R1.Core;

/// <summary>
/// Lämmönvaihtimen puolen käsinsyötön mittausavaimet.
///
/// Samat avaimet kuin verkkokäyttöliittymässä, joten käsinarvo tallentuu samaan
/// paikkaan kaikilla alustoilla. Ilmapuolella ilmamäärän avain on
/// evap_airflow_m3h tai cond_airflow_m3h, nestepuolella virtaaman avain on
/// evap_flow tai cond_flow.
/// </summary>
public static class SideEntry {
    /// <summary>Ilmamäärän (ilmapuoli) tai virtaaman (nestepuoli) mittausavain.</summary>
    public static string FlowKey(string side,bool air)=>air?(side=="evap"?"evap_airflow_m3h":"cond_airflow_m3h"):(side=="evap"?"evap_flow":"cond_flow");
    /// <summary>Ilman suhteellisen kosteuden mittausavain.</summary>
    public static string HumidityKey(string side,bool inlet)=>inlet?(side=="evap"?"evap_air_humidity_in_pct":"cond_air_humidity_in_pct"):(side=="evap"?"evap_air_humidity_out_pct":"cond_air_humidity_out_pct");
    /// <summary>Käsinsyötön rooli mittausavaimen mukaan. Null, jos avaimella ei ole roolia.</summary>
    public static string? Role(string key)=>Measurement.RoleForField(key);
}
