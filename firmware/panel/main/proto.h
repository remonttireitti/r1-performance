#pragma once
// Heltec -> paneeli UART-protokolla (ks. ../../PROTOCOL.md, versio 1). Puhdas C: kaantyy myos PC:lla (host-testit, simulaattori).
#include <stdbool.h>
#include <stdint.h>
#include <stddef.h>
#include <math.h>

#define PROTO_NA NAN          // null / puuttuu (kaikki luvut voivat olla null)
#define PROTO_ISNA(x) isnan(x)

typedef struct { float v, a, w, pf; bool on; } pw_phase_t;   // sahkomittari (LoRa): vaihe. NAN = ei arvoa; on = vaihe kytketty ja virrallinen

typedef struct {
    bool ok;                  // true = tuore LoRa-paketti ja vahintaan yksi virrallinen vaihe
    int32_t age_ms;           // -1 = null (ei koskaan / yli 30 s)
    pw_phase_t l[3];          // L1..L3 (pw_recalc asettaa on-lipun)
    int n_on;                 // virrallisten vaiheiden maara 0..3
    float total_w;            // virrallisten vaiheiden summa (NAN jos ei yhtaan)
    float total_a;            // virrallisten vaiheiden virtojen summa (NAN jos ei yhtaan)
} pw_data_t;
// Laskee on-liput, n_on, total_w, total_a. Puuttuva / null / virraton vaihe ei kaada eika tee NaN-summaa.
// valid_mask: Heltecin bittimaski (bit0=L1..bit2=L3); -1 = ei kenttaa (kaikki sallittu).
void pw_recalc(pw_data_t *p, int valid_mask);

typedef struct {
    // paineet (bar, gauge) ja lampotilat (C)
    float p_low, p_high;
    float t_suction, t_discharge, t_expansion, t_liquid;
    float t_cond_in, t_cond_out, t_cond_3, t_cond_4;
    float t_evap_in, t_evap_out, t_evap_3, t_evap_4;
    float v_supply;
    float ratio_low, ratio_high;              // kanavan jannite / syotto (PROTOCOL.md); NAN = ei kenttaa
    int fault_low, fault_high, fault_supply;   // 0/1, -1 = ei kenttaa
    int zeroed;
    float offset_low, offset_high;
    bool p_low_null, p_high_null;     // Heltec lahetti paineen nullina; offset_low/high = Heltecin kalibrointi + nollaus, NAN = ei kenttaa
    int adc_ok;               // -1 = ei kenttaa
    pw_data_t pw;
    bool has_pw;
    char fw[24];
    int proto;
    int32_t uptime_s;         // -1 = ei kenttaa
    int32_t seq;              // -1 = ei kenttaa
    int wdt_resets, brownouts;   // -1 = ei kenttaa
    char reset_reason[16];
    char ota_slot[12], ota_state[12];   // "" = ei kenttaa (ota_state: valid / pending / ...)
    int ap_clients;           // -1 = ei kenttaa
    int32_t lora_cond_age_ms, lora_evap_age_ms;   // -1 = null / ei koskaan
    int32_t heap;
} heltec_t;

typedef enum {
    PROTO_SKIP = 0,           // rivi ei alkanut '{' (ROM-roska, tyhja) -> ohitettu
    PROTO_BAD,                // alkoi '{' mutta JSON-jasennys epaonnistui / ei olio
    PROTO_TELEMETRY,          // telemetria (ei cmd-kenttaa) -> out taytetty
    PROTO_CMD,                // komentovastaus (cmd-kentta) -> cmd/ok/out.fw/uptime/seq
} proto_kind_t;

typedef struct { char cmd[12]; int ok; } proto_cmd_t;

void proto_init(heltec_t *h);   // kaikki NA / -1
// Jasentaa yhden rivin (ilman \n). out saa pysya koskemattomana kun tulos != PROTO_TELEMETRY (CMD paivittaa vain fw/proto/uptime/seq).
proto_kind_t proto_parse_line(const char *line, size_t len, heltec_t *out, proto_cmd_t *cmd);

// Rivinkokooja UART-tavuvirrasta: syota tavut, saat valmiit rivit takaisin callbackilla. Yli max rivin -> hylataan rivinvaihtoon asti.
#define PROTO_LINE_MAX 1600
typedef struct { char buf[PROTO_LINE_MAX + 1]; size_t n; bool overflow; uint32_t dropped_lines; } proto_lines_t;
typedef void (*proto_line_cb)(const char *line, size_t len, void *ctx);
void proto_lines_init(proto_lines_t *l);
void proto_lines_feed(proto_lines_t *l, const uint8_t *data, size_t n, proto_line_cb cb, void *ctx);

// Heltecin uudelleenkaynnistyksen havainto: uptime_s tai seq pienenee
bool proto_restarted(int32_t prev_uptime, int32_t prev_seq, int32_t uptime, int32_t seq);
