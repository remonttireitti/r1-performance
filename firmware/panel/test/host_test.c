// Host-testit (PC): puhdas logiikka. Aja: test/run.sh
#include <stdio.h>
#include <string.h>
#include <math.h>
#include <assert.h>
#include <stdlib.h>
#include "cJSON.h"
#include "proto.h"
#include "link_logic.h"
#include "wd_logic.h"
#include "rr_logic.h"
#include "payload.h"
#include "rec_logic.h"
#include "ota_panel.h"
#include "ui_fmt.h"
#include "temp_labels.h"

static int fails, checks;
#define CHECK(c) do { checks++; if (!(c)) { fails++; printf("FAIL %s:%d  %s\n", __FILE__, __LINE__, #c); } } while (0)

static const char *TELE = "{\"v_supply\":4.93,\"ratio_low\":0.1804,\"ratio_high\":0.4218,\"fault_low\":0,\"fault_high\":0,\"fault_supply\":0,\"zeroed\":1,\"p_low\":4.52,\"p_high\":18.1,"
  "\"t_suction\":3.2,\"t_discharge\":78.5,\"t_expansion\":-2.1,\"t_liquid\":33.3,\"t_cond_in\":null,\"t_cond_out\":40.5,\"t_evap_in\":2,\"t_evap_out\":-1.5,"
  "\"pw\":{\"ok\":true,\"age_ms\":420,\"valid\":4,\"l1\":null,\"l2\":null,"
  "\"l3\":{\"v\":231.4,\"a\":2.113,\"w\":468.2,\"pf\":0.94},\"total_w\":468.2,\"total_a\":2.113,\"e_wh\":1234},\"fw\":\"1.1.0-ap\",\"proto\":1,\"uptime_s\":123,\"wdt_resets\":2,\"brownouts\":0,"
  "\"reset_reason\":\"task_wdt\",\"ap_clients\":1,\"seq\":123,\"adc_ok\":true,\"lora\":{\"cond_age_ms\":1200,\"evap_age_ms\":null},\"heap\":210000}";

static int nlines; static char lines[8][200];
static void cbl(const char *l, size_t n, void *c) { if (nlines < 8) { snprintf(lines[nlines], sizeof(lines[0]), "%.*s", (int)n, l); } nlines++; }

int main(void)
{
    heltec_t h; proto_init(&h); proto_cmd_t cmd;
    CHECK(proto_parse_line(TELE, strlen(TELE), &h, &cmd) == PROTO_TELEMETRY);
    CHECK(fabsf(h.p_low - 4.52f) < 1e-4); CHECK(isnan(h.t_cond_in)); CHECK(fabsf(h.t_cond_out - 40.5f) < 1e-4);
    CHECK(fabsf(h.ratio_low - 0.1804f) < 1e-4 && fabsf(h.v_supply - 4.93f) < 1e-4);
    CHECK(h.has_pw && h.pw.ok && fabsf(h.pw.l[2].w - 468.2f) < 1e-3); CHECK(!strcmp(h.fw, "1.1.0-ap"));
    CHECK(h.wdt_resets == 2); CHECK(!strcmp(h.reset_reason, "task_wdt")); CHECK(h.lora_evap_age_ms == -1 && h.lora_cond_age_ms == 1200); CHECK(h.adc_ok == 1);
    heltec_t g; proto_init(&g);
    CHECK(proto_parse_line("hello", 5, &g, &cmd) == PROTO_SKIP);
    CHECK(proto_parse_line("{\"a\":", 5, &g, &cmd) == PROTO_BAD);
    const char *ping = "{\"cmd\":\"ping\",\"ok\":1,\"fw\":\"1.1.0-ap\",\"proto\":1,\"uptime_s\":9,\"seq\":9}";
    CHECK(proto_parse_line(ping, strlen(ping), &g, &cmd) == PROTO_CMD && !strcmp(cmd.cmd, "ping") && cmd.ok == 1 && g.uptime_s == 9);
    // pw ok:false -> NA
    const char *sf = "{\"p_low\":1.0,\"pw\":{\"ok\":false,\"age_ms\":null,\"valid\":0,\"l1\":null,\"l2\":null,\"l3\":null,\"total_w\":null,\"total_a\":null,\"e_wh\":null}}";
    heltec_t f; proto_init(&f); CHECK(proto_parse_line(sf, strlen(sf), &f, &cmd) == PROTO_TELEMETRY);
    CHECK(f.has_pw && !f.pw.ok && isnan(f.pw.total_w) && isnan(f.pw.l[2].w));
    // rivikokooja: ROM-roska + 2 rivia + ylipitka
    proto_lines_t *pl = calloc(1, sizeof(*pl)); proto_lines_init(pl);
    const char *stream = "\xff\xfe garbage\n{\"a\":1}\r\n{\"b\":2}\n";
    proto_lines_feed(pl, (const uint8_t *)stream, strlen(stream), cbl, NULL);
    CHECK(nlines == 3 || nlines == 2);   // roskarivi viedaan callbackille, jasennys ohittaa
    nlines = 0;
    static char big[PROTO_LINE_MAX + 200]; memset(big, 'x', sizeof(big) - 2); big[0] = '{'; big[sizeof(big) - 2] = '\n'; big[sizeof(big) - 1] = 0;
    proto_lines_feed(pl, (const uint8_t *)big, sizeof(big) - 1, cbl, NULL); CHECK(nlines == 0 && pl->dropped_lines == 1);
    proto_lines_feed(pl, (const uint8_t *)"{\"ok\":1}\n", 9, cbl, NULL); CHECK(nlines == 1);
    CHECK(proto_restarted(500, 500, 3, 3)); CHECK(!proto_restarted(500, 500, 501, 501));

    // linkki
    CHECK(link_state(false, 100000, 0) == LINK_NEVER);
    CHECK(link_state(true, 1000, 500) == LINK_OK);
    CHECK(link_state(true, 7000, 500) == LINK_SLOW);
    CHECK(link_state(true, 12000, 500) == LINK_LOST);
    CHECK(link_state(true, 100, 4294967000u) == LINK_OK);   // kellon ympari
    CHECK(pw_state(&h, LINK_OK) == PWS_OK);
    CHECK(pw_state(&f, LINK_OK) == PWS_FAIL);
    CHECK(pw_state(&h, LINK_LOST) == PWS_UNKNOWN);
    heltec_t m; link_mask_stale(&h, LINK_LOST, &m); CHECK(isnan(m.p_low) && isnan(m.pw.total_w));
    link_mask_stale(&h, LINK_OK, &m); CHECK(fabsf(m.p_low - 4.52f) < 1e-4);
    CHECK(heltec_value_count(&h) >= 8);
    // 0.1.1: getter ennen initiä (s_mux == NULL) palauttaa tyhjän tilannekuvan, ei kaadu
    { heltec_t empty, shown2; proto_init(&empty); link_mask_stale(&empty, LINK_NEVER, &shown2);
      CHECK(link_state(false, 1, 0) == LINK_NEVER); CHECK(isnan(shown2.p_low) && isnan(shown2.pw.total_w)); }
    CHECK(!link_show_alarm(LINK_NEVER, 0) && !link_show_alarm(LINK_NEVER, 4999));
    CHECK(link_show_alarm(LINK_NEVER, 5000) && link_show_alarm(LINK_LOST, 0) && link_show_alarm(LINK_SLOW, 0));
    CHECK(!link_show_alarm(LINK_OK, 100000));
    CHECK(strcmp(link_alarm_text(), "Heltec ei vastaa") == 0);
    // painelähetin: ~0 V = ei kytketty (ei hälytystä); 0,2–0,5 V tai >4,6 V = vika; huono syöttö = vika
    CHECK(pressure_state(1, 0, 0.01f, 5.00f) == PRES_OPEN);
    CHECK(pressure_state(1, 0, 0.06f, 5.00f) == PRES_FAULT);   // 0,30 V @ 5 V
    CHECK(pressure_state(0, 0, 0.10f, 5.00f) == PRES_OK);      // 0,50 V @ 5 V = 0 bar
    CHECK(pressure_state(0, 0, 0.10f, 4.80f) == PRES_OK);      // 0,48 V @ 4,80 V = 10 %, ei saa hälyttää
    CHECK(pressure_state(0, 0, 0.10f, 4.93f) == PRES_OK);      // 0,493 V @ 4,93 V (vanha absoluuttinen 0,50 V -raja olisi vika)
    CHECK(pressure_state(1, 0, 0.06f, 4.80f) == PRES_FAULT);   // 0,29 V, alle 10 %
    CHECK(pressure_state(1, 0, 0.94f, 5.00f) == PRES_FAULT);   // 4,70 V @ 5 V
    CHECK(pressure_state(0, 0, 0.90f, 4.80f) == PRES_OK);      // 4,32 V @ 4,80 V = 90 %
    CHECK(pressure_state(0, 0, 0.90f, 5.00f) == PRES_OK);      // 4,50 V
    // 0.1.15: syottovika hystereesilla. Pelkka hetkellinen 3,0 V ei viela halyta; halytys tulee suodattimelta.
    CHECK(pressure_state(1, 1, 0.01f, 3.00f) != PRES_SUPPLY);
    {
        supply_filter_t f; supply_filter_init(&f);
        for (uint32_t t = 0; t <= 10000; t += 1000) supply_filter_update(&f, 4.95f, t);
        CHECK(!f.alarm);
        // 4,1-4,3 V heilunta: ei halytysta
        for (uint32_t t = 11000; t <= 30000; t += 1000) supply_filter_update(&f, (t / 1000) % 2 ? 4.10f : 4.30f, t);
        CHECK(!f.alarm);
        // alle 4,0 V alle 3 s: ei viela
        supply_filter_update(&f, 3.80f, 31000); supply_filter_update(&f, 3.80f, 32000);
        CHECK(!f.alarm);
        // takaisin yli 4,0 V: ajastus nollautuu
        supply_filter_update(&f, 4.05f, 33000);
        CHECK(!f.alarm);
        // alle 4,0 V yli 3 s -> halytys
        for (uint32_t t = 34000; t <= 40000; t += 1000) supply_filter_update(&f, 3.85f, t);
        CHECK(f.alarm);
        supply_filter_apply(&(heltec_t){.v_supply = NAN}, 0);   // ei lukemaa: yhteinen tila ei muutu
        // 4,05 V: pysyy (poistuu vasta yli 4,1 V)
        for (uint32_t t = 41000; t <= 44000; t += 1000) supply_filter_update(&f, 4.05f, t);
        CHECK(f.alarm);
        for (uint32_t t = 45000; t <= 48000; t += 1000) supply_filter_update(&f, 4.30f, t);
        CHECK(!f.alarm);
        CHECK(pressure_state(0, 0, 0.10f, 4.30f) == PRES_OK);
        // yli 5,5 V heti
        supply_filter_update(&f, 5.80f, 49000);
        CHECK(f.alarm);
    }
    CHECK(pressure_state(1, 0, NAN, 5.00f) == PRES_FAULT);     // ei suhdetta: vanha vikalippu
    CHECK(!strcmp(pressure_text(PRES_OPEN), "ei kytketty"));


    // vahtikoira
    wd_t w; wd_init(&w); int a = wd_add(&w, "ui", 5000, true, 0), b = wd_add(&w, "ota", 5000, false, 0);
    wd_note(&w, a, 1, 1000); CHECK(wd_expired(&w, 5500) == -1); CHECK(wd_expired(&w, 6500) == a);
    wd_note(&w, a, 2, 6600); CHECK(wd_expired(&w, 9000) == -1);
    CHECK(wd_expired(&w, 100000) == a); wd_arm(&w, a, false, 100000); CHECK(wd_expired(&w, 200000) == -1);
    wd_arm(&w, b, true, 200000); CHECK(wd_expired(&w, 204000) == -1); CHECK(wd_expired(&w, 206000) == b);
    // reset-syyt
    CHECK(rr_is_fault(RR_TASK_WDT) && rr_is_fault(RR_BROWNOUT) && rr_is_fault(RR_PANIC) && !rr_is_fault(RR_POWERON) && !rr_is_fault(RR_USER) && !rr_is_fault(RR_OTA_DONE));
    CHECK(rr_resolve(RR_SOFTWARE, RR_SUP_UI) == RR_SUP_UI); CHECK(rr_resolve(RR_PANIC, RR_SUP_UI) == RR_PANIC);
    for (int i = 0; i < RR_COUNT; i++) CHECK(rr_text((rr_t)i) && rr_text((rr_t)i)[0]);

    // payload
    payload_cfg_t pc = {.heating = true};
    char out[1500]; float pw = NAN;
    int n = payload_build(&h, &pc, out, sizeof(out), &pw); CHECK(n > 10); CHECK(fabsf(pw - 468.2f) < 0.1);
    // 0.1.18: raaka-avaimet, ei tyypitettyja avaimia
    CHECK(strstr(out, "\"raw_p1_bar\":4.520") != NULL); CHECK(strstr(out, "\"raw_p2_bar\":18.100") != NULL);
    CHECK(strstr(out, "\"raw_t1_c\":3.200") != NULL); CHECK(strstr(out, "\"raw_t2_c\":-2.100") != NULL);
    CHECK(strstr(out, "\"raw_t3_c\":33.300") != NULL); CHECK(strstr(out, "\"raw_t4_c\":78.500") != NULL);
    CHECK(strstr(out, "\"raw_t7_c\":null") != NULL); CHECK(strstr(out, "\"raw_t8_c\":40.500") != NULL);
    CHECK(strstr(out, "p_low_barg") == NULL); CHECK(strstr(out, "p_high_barg") == NULL); CHECK(strstr(out, "t_suction_c") == NULL);
    CHECK(strstr(out, "\"evap_") == NULL); CHECK(strstr(out, "\"cond_") == NULL);
    printf("payload: %s\n", out);
    CHECK(fabsf(payload_electrical_w(&h) - 468.2f) < 0.1);
    CHECK(isnan(payload_electrical_w(&f)));
    CHECK(strstr(out, "\"_status_electrical_channel\":3.000") != NULL);   // yksi vaihe (L3) -> kanava 3

    // ---- LoRa-sahkomittari: 1 / 2 / 3 / 0 virrallista vaihetta (Ennin saanto: virraton vaihe ei kaada mittausta) ----
    {
        struct { const char *name; const char *pw; int non; float w, a; int ch; } cs[] = {
            {"L3 vain", "{\"ok\":true,\"age_ms\":900,\"valid\":4,\"l1\":null,\"l2\":null,\"l3\":{\"v\":231.4,\"a\":2.113,\"w\":468.2,\"pf\":0.94}}", 1, 468.2f, 2.113f, 3},
            {"L1 vain", "{\"ok\":true,\"age_ms\":900,\"valid\":1,\"l1\":{\"v\":230.0,\"a\":1.0,\"w\":200.0,\"pf\":0.9},\"l2\":null,\"l3\":null}", 1, 200.0f, 1.0f, 1},
            {"L1+L3", "{\"ok\":true,\"age_ms\":900,\"valid\":5,\"l1\":{\"v\":230.0,\"a\":1.0,\"w\":200.0,\"pf\":0.9},\"l2\":null,\"l3\":{\"v\":231.4,\"a\":2.0,\"w\":468.2,\"pf\":0.94}}", 2, 668.2f, 3.0f, 0},
            {"L1+L2+L3", "{\"ok\":true,\"age_ms\":900,\"valid\":7,\"l1\":{\"v\":230.0,\"a\":1.0,\"w\":200.0,\"pf\":0.9},\"l2\":{\"v\":229.0,\"a\":0.5,\"w\":100.0,\"pf\":0.8},\"l3\":{\"v\":231.4,\"a\":2.0,\"w\":468.2,\"pf\":0.94}}", 3, 768.2f, 3.5f, 0},
            // virrallinen vaihe jonka teho on 0 ja puuttuva w-kentta: ei NaN-summaa, ei kaadu
            {"L2 w=0 + L3 ilman w", "{\"ok\":true,\"age_ms\":900,\"valid\":6,\"l2\":{\"v\":229.0,\"a\":0.0,\"w\":0.0},\"l3\":{\"v\":231.4,\"a\":2.0}}", 2, 0.0f, 2.0f, 0},
            // bittimaski ratkaisee: l1-olio mukana, mutta bitti 0 ei asetettu -> ei lasketa
            {"maski ohittaa L1:n", "{\"ok\":true,\"age_ms\":900,\"valid\":4,\"l1\":{\"v\":230.0,\"a\":9.0,\"w\":999.0},\"l3\":{\"v\":231.4,\"a\":2.0,\"w\":468.2}}", 1, 468.2f, 2.0f, 3},
        };
        for (size_t i = 0; i < sizeof(cs) / sizeof(cs[0]); i++) {
            char line[700]; snprintf(line, sizeof(line), "{\"p_low\":1.0,\"pw\":%s}", cs[i].pw);
            heltec_t x; proto_init(&x); proto_cmd_t xc;
            CHECK(proto_parse_line(line, strlen(line), &x, &xc) == PROTO_TELEMETRY);
            if (!(x.has_pw && x.pw.ok && x.pw.n_on == cs[i].non)) printf("  tapaus: %s n_on=%d\n", cs[i].name, x.pw.n_on);
            CHECK(x.has_pw && x.pw.ok && x.pw.n_on == cs[i].non);
            CHECK(!isnan(x.pw.total_w) && fabsf(x.pw.total_w - cs[i].w) < 0.05f);
            CHECK(!isnan(x.pw.total_a) && fabsf(x.pw.total_a - cs[i].a) < 0.005f);
            CHECK(pw_state(&x, LINK_OK) == PWS_OK);
            CHECK(fabsf(payload_electrical_w(&x) - cs[i].w) < 0.05f);
            float pwo = NAN; int nb = payload_build(&x, &pc, out, sizeof(out), &pwo);
            CHECK(nb > 10); CHECK(!isnan(pwo) && fabsf(pwo - cs[i].w) < 0.05f);
            cJSON *pj = cJSON_Parse(out); CHECK(pj != NULL);
            if (pj) {
                const cJSON *e;
                e = cJSON_GetObjectItem(pj, "electrical_power_w"); CHECK(cJSON_IsNumber(e) && fabs(e->valuedouble - cs[i].w) < 0.05);
                e = cJSON_GetObjectItem(pj, "electrical_total_current_a"); CHECK(cJSON_IsNumber(e) && fabs(e->valuedouble - cs[i].a) < 0.005);
                e = cJSON_GetObjectItem(pj, "_status_electrical_connected"); CHECK(cJSON_IsNumber(e) && e->valuedouble == 1.0);
                e = cJSON_GetObjectItem(pj, "_status_electrical_channel"); CHECK((cs[i].ch == 0) ? e == NULL : (cJSON_IsNumber(e) && (int)e->valuedouble == cs[i].ch));
                int numeric = 0;
                for (int k = 1; k <= 3; k++) {
                    char key[40]; snprintf(key, sizeof(key), "electrical_l%d_power_w", k);
                    e = cJSON_GetObjectItem(pj, key); CHECK(e != NULL);   // avain on aina mukana (null = virraton), ei NaN
                    if (e && cJSON_IsNumber(e)) { numeric++; CHECK(!isnan(e->valuedouble)); }
                    else CHECK(e && cJSON_IsNull(e));
                }
                CHECK(numeric == x.pw.n_on || i == 4);   // tapaus 4: L3:lta puuttuu w -> null
                cJSON_Delete(pj);
            }
        }
        // 0 virrallista vaihetta: ok:true mutta kaikki vaiheet null -> ei mittausta, ei NaN-kaatumista
        const char *z1 = "{\"p_low\":1.0,\"pw\":{\"ok\":true,\"age_ms\":900,\"valid\":0,\"l1\":null,\"l2\":null,\"l3\":null}}";
        const char *z2 = "{\"p_low\":1.0,\"pw\":{\"ok\":true,\"age_ms\":900,\"valid\":7,\"l1\":null,\"l2\":{},\"l3\":{\"v\":null,\"a\":null,\"w\":null}}}";
        const char *z3 = "{\"p_low\":1.0}";   // ei pw-oliota ollenkaan
        const char *zs[3] = {z1, z2, z3};
        for (int i = 0; i < 3; i++) {
            heltec_t x; proto_init(&x); proto_cmd_t xc;
            CHECK(proto_parse_line(zs[i], strlen(zs[i]), &x, &xc) == PROTO_TELEMETRY);
            CHECK(!x.pw.ok && x.pw.n_on == 0 && isnan(x.pw.total_w) && isnan(x.pw.total_a));
            CHECK(isnan(payload_electrical_w(&x)));
            float pwo = 1.0f; int nb = payload_build(&x, &pc, out, sizeof(out), &pwo);
            CHECK(nb > 10 && isnan(pwo));
            CHECK(strstr(out, "\"_status_electrical_connected\":0.000") != NULL);
            CHECK(strstr(out, "nan") == NULL && strstr(out, "NaN") == NULL && strstr(out, "inf") == NULL);
            cJSON *pj = cJSON_Parse(out); CHECK(pj != NULL); cJSON_Delete(pj);
            CHECK(pw_state(&x, LINK_OK) == (i == 2 ? PWS_UNKNOWN : PWS_FAIL));
        }
        // vanha luku: age_ms >= PW_OLD_MS
        heltec_t xo; proto_init(&xo); proto_cmd_t xco;
        const char *old = "{\"pw\":{\"ok\":true,\"age_ms\":20000,\"valid\":4,\"l3\":{\"v\":231.0,\"a\":1.0,\"w\":100.0}}}";
        CHECK(proto_parse_line(old, strlen(old), &xo, &xco) == PROTO_TELEMETRY && pw_state(&xo, LINK_OK) == PWS_OLD);
    }
    CHECK(payload_build(&h, &pc, out, 8, &pw) == -1);

    // ---- sahkokanavat: yksi kuluttaja / erilliset kanavat ----
    {
        const char *three = "{\"pw\":{\"ok\":true,\"age_ms\":900,\"valid\":7,\"l1\":{\"v\":230.0,\"a\":1.0,\"w\":200.0},\"l2\":{\"v\":229.0,\"a\":0.5,\"w\":100.0},\"l3\":{\"v\":231.4,\"a\":2.0,\"w\":468.2}}}";
        const char *l13 = "{\"pw\":{\"ok\":true,\"age_ms\":900,\"valid\":5,\"l1\":{\"v\":230.0,\"a\":1.0,\"w\":200.0},\"l2\":null,\"l3\":{\"v\":231.4,\"a\":2.0,\"w\":468.2}}}";
        const char *none = "{\"pw\":{\"ok\":true,\"age_ms\":900,\"valid\":0,\"l1\":null,\"l2\":null,\"l3\":null}}";
        heltec_t a, b, z; proto_cmd_t cc;
        proto_init(&a); proto_init(&b); proto_init(&z);
        CHECK(proto_parse_line(three, strlen(three), &a, &cc) == PROTO_TELEMETRY);
        CHECK(proto_parse_line(l13, strlen(l13), &b, &cc) == PROTO_TELEMETRY);
        CHECK(proto_parse_line(none, strlen(none), &z, &cc) == PROTO_TELEMETRY);
        payload_cfg_t one = {.heating = true, .el_separate = false, .el_cop_mask = 1};   // maski ei vaikuta yhden kuluttajan tilassa
        payload_cfg_t sep_all = {.heating = true, .el_separate = true, .el_cop_mask = 7};
        payload_cfg_t sep_l1 = {.heating = true, .el_separate = true, .el_cop_mask = 1};
        payload_cfg_t sep_l2 = {.heating = true, .el_separate = true, .el_cop_mask = 2};
        CHECK(fabsf(payload_electrical_cop_w(&a, &one) - 768.2f) < 0.05f);
        CHECK(fabsf(payload_electrical_cop_w(&a, &sep_all) - 768.2f) < 0.05f);
        CHECK(fabsf(payload_electrical_cop_w(&a, &sep_l1) - 200.0f) < 0.05f);
        CHECK(fabsf(payload_electrical_cop_w(&b, &sep_l2) - 0.0f) < 0.05f);      // valittu L2 ei virrallinen -> 0, ei kaadu
        CHECK(fabsf(payload_electrical_cop_w(&b, &sep_l1) - 200.0f) < 0.05f);
        CHECK(isnan(payload_electrical_cop_w(&z, &sep_all)));
        float pwo = NAN; payload_build(&a, &sep_l1, out, sizeof(out), &pwo);
        CHECK(fabsf(pwo - 200.0f) < 0.05f);
        cJSON *pj = cJSON_Parse(out); CHECK(pj != NULL);
        if (pj) {
            const cJSON *e = cJSON_GetObjectItem(pj, "electrical_power_w"); CHECK(cJSON_IsNumber(e) && fabs(e->valuedouble - 200.0) < 0.05);
            e = cJSON_GetObjectItem(pj, "electrical_l2_power_w"); CHECK(cJSON_IsNumber(e) && fabs(e->valuedouble - 100.0) < 0.05);   // raaka vaihe ennallaan
            e = cJSON_GetObjectItem(pj, "electrical_l3_power_w"); CHECK(cJSON_IsNumber(e) && fabs(e->valuedouble - 468.2) < 0.05);
            e = cJSON_GetObjectItem(pj, "electrical_total_current_a"); CHECK(cJSON_IsNumber(e) && fabs(e->valuedouble - 3.5) < 0.005);
            cJSON_Delete(pj);
        }
        payload_build(&b, &sep_l2, out, sizeof(out), &pwo);
        CHECK(strstr(out, "\"electrical_power_w\":0.000") != NULL);
        CHECK(strstr(out, "\"electrical_l2_power_w\":null") != NULL);
        CHECK(strstr(out, "\"_status_electrical_connected\":1.000") != NULL);
        payload_build(&a, &one, out, sizeof(out), &pwo);
        CHECK(strstr(out, "\"electrical_power_w\":768.200") != NULL);
    }

    // tallennuksen synkronointi (PR #411 -sopimus)
    {
        const char *P = "c5969f19-9802-5c80-c3e2-8fd74b56a3f8";
        const char *on = "{\"accepted\":3,\"recording\":{\"id\":\"e2\",\"project_id\":\"c5969f19-9802-5c80-c3e2-8fd74b56a3f8\",\"device_id\":null,\"started_at\":\"2026-12-03T06:00:00.000Z\",\"ended_at\":null}}";
        const char *off = "{\"accepted\":3,\"live\":true,\"recording\":null}";
        const char *old = "{\"accepted\":3}";
        const char *other = "{\"recording\":{\"id\":\"e2\",\"project_id\":\"zzz\",\"ended_at\":null}}";
        const char *closed = "{\"recording\":{\"id\":\"e2\",\"project_id\":\"c5969f19-9802-5c80-c3e2-8fd74b56a3f8\",\"ended_at\":\"2026-12-03T07:00:00Z\"}}";
        cJSON *j;
        j = cJSON_Parse(on);     CHECK(rec_parse_field(j, P) == REC_ON); CHECK(rec_parse_field(j, "zzz") == REC_UNKNOWN); CHECK(rec_parse_field(j, NULL) == REC_ON); cJSON_Delete(j);
        j = cJSON_Parse(off);    CHECK(rec_parse_field(j, P) == REC_OFF); cJSON_Delete(j);
        j = cJSON_Parse(old);    CHECK(rec_parse_field(j, P) == REC_UNKNOWN); cJSON_Delete(j);     // kenttaa ei: tila ei muutu
        j = cJSON_Parse(other);  CHECK(rec_parse_field(j, P) == REC_UNKNOWN); cJSON_Delete(j);
        j = cJSON_Parse(closed); CHECK(rec_parse_field(j, P) == REC_OFF); cJSON_Delete(j);
        CHECK(rec_parse_field(NULL, P) == REC_UNKNOWN);
        const char *g = "{\"hardware_id\":\"R1-X\",\"projects\":[{\"id\":\"a\",\"name\":\"A\",\"recording\":null},"
                        "{\"id\":\"c5969f19-9802-5c80-c3e2-8fd74b56a3f8\",\"name\":\"B\",\"recording\":{\"id\":\"e2\",\"project_id\":\"c5969f19-9802-5c80-c3e2-8fd74b56a3f8\",\"ended_at\":null}},"
                        "{\"id\":\"d\",\"name\":\"D\"}]}";
        j = cJSON_Parse(g);
        CHECK(rec_parse_projects(j, "a") == REC_OFF); CHECK(rec_parse_projects(j, P) == REC_ON);
        CHECK(rec_parse_projects(j, "d") == REC_UNKNOWN); CHECK(rec_parse_projects(j, "nope") == REC_UNKNOWN); CHECK(rec_parse_projects(j, "") == REC_UNKNOWN);
        cJSON_Delete(j);
        // vain yksi tallennus kerrallaan: toisen projektin avoin jakso estaa aloituksen
        {
            char nm[48];
            j = cJSON_Parse(g);
            CHECK(rec_other_open(j, "a", nm, sizeof(nm)) && !strcmp(nm, "B"));   // B tallentaa, A haluaa aloittaa
            CHECK(!rec_other_open(j, P, nm, sizeof(nm)));                         // B itse: oma jakso ei esta
            cJSON_Delete(j);
            j = cJSON_Parse("{\"projects\":[{\"id\":\"a\",\"recording\":null},{\"id\":\"b\",\"recording\":null}]}");
            CHECK(!rec_other_open(j, "a", nm, sizeof(nm)) && nm[0] == 0);
            cJSON_Delete(j);
            CHECK(!rec_other_open(NULL, "a", nm, sizeof(nm)));
        }
        // komento: live_only=1 (ei tallenna) -> start; live_only=0 -> stop
        CHECK(rec_next_cmd(true) == REC_CMD_START && rec_next_cmd(false) == REC_CMD_STOP);
        CHECK(!strcmp(rec_cmd_text(REC_CMD_START), "start") && !strcmp(rec_cmd_text(REC_CMD_STOP), "stop"));
        const char *r_st = "{\"ok\":true,\"recording\":\"started\",\"session\":{\"id\":\"s\",\"ended_at\":null}}";
        const char *r_ao = "{\"ok\":true,\"recording\":\"already_open\",\"session\":{\"id\":\"s\",\"ended_at\":null}}";
        const char *r_sp = "{\"ok\":true,\"recording\":\"stopped\",\"session\":{\"id\":\"s\",\"ended_at\":\"x\"}}";
        const char *r_as = "{\"ok\":true,\"recording\":\"already_stopped\",\"session\":null}";
        j = cJSON_Parse(r_st); CHECK(rec_parse_cmd_reply(200, j, REC_CMD_START) == REC_ON); CHECK(rec_parse_cmd_reply(200, j, REC_CMD_STOP) == REC_UNKNOWN); CHECK(rec_parse_cmd_reply(409, j, REC_CMD_START) == REC_UNKNOWN); cJSON_Delete(j);
        j = cJSON_Parse(r_ao); CHECK(rec_parse_cmd_reply(200, j, REC_CMD_START) == REC_ON); cJSON_Delete(j);
        j = cJSON_Parse(r_sp); CHECK(rec_parse_cmd_reply(200, j, REC_CMD_STOP) == REC_OFF); cJSON_Delete(j);
        j = cJSON_Parse(r_as); CHECK(rec_parse_cmd_reply(200, j, REC_CMD_STOP) == REC_OFF); cJSON_Delete(j);
        j = cJSON_Parse(old);  CHECK(rec_parse_cmd_reply(200, j, REC_CMD_START) == REC_UNKNOWN); cJSON_Delete(j);   // vanha palvelin: ei vaihda
        j = cJSON_Parse("{\"error\":\"Projekti ei ole auki\"}"); CHECK(rec_parse_cmd_reply(409, j, REC_CMD_START) == REC_UNKNOWN); cJSON_Delete(j);
        CHECK(rec_parse_cmd_reply(-1, NULL, REC_CMD_STOP) == REC_UNKNOWN);
    }


    // lämpötilanimet (ILP = webin r1ProjectMeasurementLabel; muut = yleisnimet)
    {
        const char *n[8];
        temp_labels("air_to_air_hp", true, n);
        CHECK(!strcmp(n[0], "T1 · paksu putki · kuumakaasu"));
        CHECK(!strcmp(n[1], "T4 · ulkoyksikön höyrystimen puhallus"));
        CHECK(!strcmp(n[2], "T2 · ohut putki · lauhduttimelta paluu"));
        CHECK(!strcmp(n[3], "T3 · ulkoyksikön höyrystinkenno"));
        CHECK(!strcmp(n[4], "T5 · Sisäyksikkö imu"));
        CHECK(!strcmp(n[5], "T6 · Sisäyksikkö puhallus"));
        CHECK(!strcmp(n[6], "LoRa 2 / CH1") && !strcmp(n[7], "LoRa 2 / CH2"));
        temp_labels("air_to_air_hp", false, n);
        CHECK(!strcmp(n[0], "T1 · paksu putki · imukaasu"));
        CHECK(!strcmp(n[1], "T4 · ulkoyksikön lauhduttimen puhallus"));
        CHECK(!strcmp(n[2], "T2 · ohut putki · paisunnan jälkeen"));
        CHECK(!strcmp(n[3], "T3 · ulkoyksikön lauhdutinkenno"));
        CHECK(!strcmp(n[4], "T5 · Sisäyksikkö imu") && !strcmp(n[5], "T6 · Sisäyksikkö puhallus"));
        temp_labels("ground_source_hp", true, n);
        CHECK(!strcmp(n[0], "Imuputki") && !strcmp(n[4], "T5 Keruu sis.") && !strcmp(n[6], "Lauhde sis."));
        temp_labels(NULL, true, n);
        CHECK(!strcmp(n[2], "Paisunnan jälkeen") && !strcmp(n[5], "T6 Keruu ulos"));
        temp_labels("", false, n);
        CHECK(!strcmp(n[1], "Kuumakaasu"));
    }

    // OTA-apurit
    CHECK(otap_version_cmp("0.1.10", "0.1.9") > 0); CHECK(otap_version_cmp("1.1.0-ap", "1.1.0") == 0); CHECK(otap_version_cmp("1.2.0", "1.1.0-ap") > 0); CHECK(otap_version_cmp("0.1.0", "0.1.0") == 0);
    char u[200];
    CHECK(otap_resolve_url("https://bestcool.eu/r1-mittari/panel/manifest.json", "fw/a.bin", u, sizeof(u)) == 0 && !strcmp(u, "https://bestcool.eu/r1-mittari/panel/fw/a.bin"));
    CHECK(otap_resolve_url("https://bestcool.eu/r1-mittari/panel/manifest.json", "/x/b.bin", u, sizeof(u)) == 0 && !strcmp(u, "https://bestcool.eu/x/b.bin"));
    CHECK(otap_resolve_url("https://bestcool.eu/p/m.json", "https://cdn.example/c.bin", u, sizeof(u)) == 0 && !strcmp(u, "https://cdn.example/c.bin"));
    CHECK(otap_resolve_url("https://bestcool.eu/p/m.json", "http://evil/c.bin", u, sizeof(u)) != 0);   // ei http
    // muotoilu
    char t[32]; fmt_num(t, sizeof(t), 8.424f, 2); CHECK(!strcmp(t, "8,42")); fmt_num(t, sizeof(t), NAN, 1); CHECK(!strcmp(t, "–")); fmt_num(t, sizeof(t), -0.02f, 1); CHECK(!strcmp(t, "0,0"));
    fmt_uptime(t, sizeof(t), 90061); CHECK(!strcmp(t, "1 d 01:01:01")); fmt_age(t, sizeof(t), 7200); CHECK(!strcmp(t, "2 h"));
    free(pl);
    printf("%d tarkistusta, %d virhetta\n", checks, fails);
    return fails ? 1 : 0;
}
