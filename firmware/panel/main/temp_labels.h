#pragma once
#include <stdbool.h>

// Mittaus-sivun 8 lämpötilanimeä, sama järjestys kuin näytöllä:
// t_suction, t_discharge, t_expansion, t_liquid, t_evap_in, t_evap_out, t_cond_in, t_cond_out.
// ILP (air_to_air_hp): web-sovelluksen r1ProjectMeasurementLabel -nimet (lämmitys/jäähdytys).
// Muut laitetyypit: paneelin nykyiset yleisnimet (webillä ei ole tyyppikohtaisia nimiä näille).
void temp_labels(const char *equipment_type, bool heating, const char *out[8]);
