#pragma once
// Tallennuksen synkronointi palvelimen kanssa (puhdas C, host-testattava). Palvelimen avoin r1_recording_sessions-rivi
// (ended_at null) on ainoa totuus: paneeli ei paata historiasta itse (r1-monitor-ingest, PR #411).
#include <stdbool.h>
#include "cJSON.h"

typedef enum { REC_UNKNOWN = 0, REC_OFF, REC_ON } rec_obs_t;      // UNKNOWN = kenttaa ei ollut: ala muuta paikallista tilaa
typedef enum { REC_CMD_NONE = 0, REC_CMD_START, REC_CMD_STOP } rec_cmd_t;

// "recording"-kentta objektista o: puuttuu -> UNKNOWN; null -> OFF; sessio-olio (ended_at null) -> ON.
// Jos pid ei ole NULL ja session.project_id on eri projekti -> UNKNOWN.
rec_obs_t rec_parse_field(cJSON *o, const char *pid);
// GET-vastaus: etsi projects[]-listasta pid ja lue sen recording. Projektia ei loydy / kenttaa ei ole -> UNKNOWN.
rec_obs_t rec_parse_projects(cJSON *root, const char *pid);
// Komennon valinta: paikallinen tila (live_only 1 = ei tallenna) -> seuraava komento.
rec_cmd_t rec_next_cmd(bool live_only);
const char *rec_cmd_text(rec_cmd_t c);                 // "start" / "stop"
// GET-vastaus: etsi projects[]-listasta MUU projekti (id != pid), jonka recording on auki.
// Palauttaa true ja kirjoittaa projektin nimen name-puskuriin (voi olla tyhja).
bool rec_other_open(cJSON *root, const char *pid, char *name, size_t n);
// Komennon vastaus: HTTP 200 + recording started/already_open -> ON; stopped/already_stopped -> OFF; muu -> UNKNOWN (virhe).
rec_obs_t rec_parse_cmd_reply(int http, cJSON *root, rec_cmd_t c);
