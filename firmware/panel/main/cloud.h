#pragma once
// Pilviyhteys (Supabase): kirjautuminen, laiterekisteroi, projektilista, raakadatan lahetys (r1-monitor-ingest)
// ja analyysin haku (r1-monitor-assess). Kaikki laskenta palvelimella. Ei blokkaavia kutsuja UI:sta: komennot jonoon.
#include <stdbool.h>
#include <stdint.h>
#include <stddef.h>
#include <math.h>

typedef enum { CL_NO_WIFI = 0, CL_NO_TIME, CL_NEED_LOGIN, CL_BUSY, CL_NEED_PROJECT, CL_OK, CL_ERROR } cl_state_t;
typedef struct {
    cl_state_t state;
    char msg[112];                 // suomenkielinen tila / virhe
    char email[64];
    char project[48];
    char hw_id[24];
    bool registered;
    bool live_only;
    bool rec_busy;                 // tallennuskomento kesken palvelimella (ohita napautukset)
    uint32_t ingest_age_s;         // UINT32_MAX = ei onnistunutta lahetysta
    uint32_t sent_total, queued, fails;
    int last_http;                 // viimeisen ingest-kutsun HTTP-koodi (-1 = verkko)
} cl_status_t;

typedef struct { char id[40]; char name[48]; char customer[32]; char eq[24]; } cl_project_t;
#define CL_MAX_PROJECTS 20

typedef struct { char level[12]; char title[100]; char text[260]; char action[160]; } cl_item_t;
#define CL_MAX_ITEMS 12
typedef struct {
    bool valid;
    uint32_t age_s;                // sekuntia viimeisesta onnistuneesta haustasta
    char recorded_at[28];
    char source[12];
    float cop, heating_kw, cooling_kw, power_w, superheat, subcool, evap_sat, cond_sat;   // NAN = ei
    bool estimated;                // cop_basis.estimated
    char flow_src[12];             // measured / manual / estimated
    int mode;                      // palvelimen cop_basis.mode: 1 = lammitys, 0 = jaahdytys, -1 = ei tietoa
    int n;
    cl_item_t it[CL_MAX_ITEMS];
} cl_assess_t;

void cloud_prepare(void);                 // mutex + oletustila, ennen ui_init (tick kutsuu cloud_status)
void cloud_init(void);                    // MAC + pilvitehtava (wifin jalkeen)
void cloud_hardware_id(char *out, size_t n); // pysyvä R1-<P4-tehdastunnus>, ei C6/STA-MACia

void cloud_status(cl_status_t *s);
// Komennot (asynkroniset; tulos nakyy cloud_status():ssa)
void cloud_cmd_login(const char *email, const char *password);
void cloud_cmd_logout(void);
void cloud_cmd_fetch_projects(void);
int cloud_projects(cl_project_t *out, int max, uint32_t *seq);   // palauttaa lukumaaran
void cloud_select_project(const cl_project_t *p);
void cloud_settings_changed(void);                // UI muutti kayttotilaa / vaihetta / live-asetusta
bool cloud_recording_set(bool start);              // true = aloita, false = lopeta palvelimen jakso; false paluu = komento kesken
bool cloud_assess(cl_assess_t *out);              // false = ei viela analyysia
uint32_t cloud_beat(void);
// Nayton lammitys/jaahdytys palvelimen laskennasta: cop_basis.mode, muuten kumpi teho on laskettu,
// muuten laitetyypin mukaan (kylmaa tuottavat laitteet = jaahdytys).
bool assess_heating(const cl_assess_t *a, const char *equipment_type);
