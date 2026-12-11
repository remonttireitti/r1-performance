#include "temp_labels.h"
#include <string.h>

static const char *kGeneric[8] = {
    "Imuputki",
    "Kuumakaasu",
    "Paisunnan jälkeen",
    "Neste",
    "T5 Keruu sis.",
    "T6 Keruu ulos",
    "Lauhde sis.",
    "Lauhde ulos",
};

// Web: r1ProjectMeasurementLabel (air_to_air_hp). T5/T6: "T5 · Sisäyksikkö imu" / "T6 · Sisäyksikkö puhallus".
// t_cond_in/out: "LoRa 2 / CH1" / "LoRa 2 / CH2".
static const char *kIlpHeat[8] = {
    "T1 · paksu putki · kuumakaasu",
    "T4 · ulkoyksikön höyrystimen puhallus",
    "T2 · ohut putki · lauhduttimelta paluu",
    "T3 · ulkoyksikön höyrystinkenno",
    "T5 · Sisäyksikkö imu",
    "T6 · Sisäyksikkö puhallus",
    "LoRa 2 / CH1",
    "LoRa 2 / CH2",
};

static const char *kIlpCool[8] = {
    "T1 · paksu putki · imukaasu",
    "T4 · ulkoyksikön lauhduttimen puhallus",
    "T2 · ohut putki · paisunnan jälkeen",
    "T3 · ulkoyksikön lauhdutinkenno",
    "T5 · Sisäyksikkö imu",
    "T6 · Sisäyksikkö puhallus",
    "LoRa 2 / CH1",
    "LoRa 2 / CH2",
};

void temp_labels(const char *equipment_type, bool heating, const char *out[8])
{
    const char *const *src = kGeneric;
    if (equipment_type && !strcmp(equipment_type, "air_to_air_hp")) src = heating ? kIlpHeat : kIlpCool;
    for (int i = 0; i < 8; i++) out[i] = src[i];
}
