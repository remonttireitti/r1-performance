#pragma once
// Pysyvat asetukset (NVS, nimiavaruus "r1p"). Simulaattorissa RAM-taulukko.
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
void cfg_init(void);
bool cfg_get_str(const char *key, char *out, size_t n);          // false = ei asetettu
int  cfg_set_str(const char *key, const char *val);              // "" poistaa avaimen; 0 = ok
int  cfg_get_int(const char *key, int def);
int  cfg_set_int(const char *key, int v);

// Avaimet (NVS-avain max 15 merkkia)
#define CFG_PROJ_ID    "proj_id"
#define CFG_PROJ_NAME  "proj_name"
#define CFG_PROJ_EQ    "proj_eq"        // equipment_type (esim. air_to_air_hp)
#define CFG_HEATING    "heating"        // 1 = lammitys, 0 = jaahdytys
#define CFG_LIVE_ONLY  "live_only"      // 1 = vain live (ei historiaan), oletus 1
#define CFG_OTA_URL    "ota_url"
#define CFG_EMAIL      "email"
#define CFG_REFRESH    "refresh"        // Supabase refresh token (ei salasanaa)
#define CFG_DEV_KEY    "dev_key"        // r1_devices.device_key (64 hex)
#define CFG_DEV_ID     "dev_id"
#define CFG_HW_ID      "hw_id"         // viimeksi rekisteröity laitetunnus (R1-<MAC>)
#define CFG_EL_MODE    "el_mode"       // sahkokanavat: 0 = yksi kuluttaja (oletus), 1 = erilliset kanavat
#define CFG_EL_COP     "el_cop"        // erilliset kanavat: COP-maski bit0=L1..bit2=L3 (oletus 7 = kaikki)
#define CFG_EL_NAME1   "el_name1"      // kanavan L1 nimi (oletus "L1")
#define CFG_EL_NAME2   "el_name2"
#define CFG_EL_NAME3   "el_name3"

// Sahkokanavien asetus (ladataan NVS:sta)
bool cfg_el_separate(void);
uint8_t cfg_el_cop_mask(void);
void cfg_el_name(int ch, char *out, size_t n);   // ch 0..2; nimi tai oletus "L1".."L3"
