#include "payload.h"
#include <stdio.h>
#include <string.h>
#include <math.h>

typedef struct { char *p; size_t n, len; bool over; } sb_t;
static void put(sb_t *s, const char *key, float v)
{
    if (s->over) return;
    int w;
    if (isnan(v) || isinf(v)) w = snprintf(s->p + s->len, s->n - s->len, "%s\"%s\":null", s->len > 1 ? "," : "", key);
    else w = snprintf(s->p + s->len, s->n - s->len, "%s\"%s\":%.3f", s->len > 1 ? "," : "", key, (double)v);
    if (w < 0 || (size_t)w >= s->n - s->len) { s->over = true; return; }
    s->len += w;
}

float payload_electrical_w(const heltec_t *h)
{
    if (!h->has_pw || !h->pw.ok) return NAN;
    return h->pw.total_w;   // pw_recalc: vain virrallisten vaiheiden summa
}

float payload_electrical_cop_w(const heltec_t *h, const payload_cfg_t *c)
{
    float all = payload_electrical_w(h);
    if (!c || !c->el_separate || isnan(all)) return all;
    float sum = 0.0f;
    for (int i = 0; i < 3; i++) {
        const pw_phase_t *ph = &h->pw.l[i];
        if ((c->el_cop_mask & (1u << i)) && ph->on && !isnan(ph->w)) sum += ph->w;
    }
    return sum;
}

int payload_build(const heltec_t *h, const payload_cfg_t *c, char *out, size_t n, float *power_w)
{
    sb_t s = {out, n, 0, false};
    if (n < 4) return -1;
    out[0] = '{'; out[1] = 0; s.len = 1;
    // 0.1.18: aina raakana tunnuksittain, laitetyypista riippumatta. Pilvi/web sijoittaa anturit projektin laitetyypin mukaan.
    // T1 = t_suction, T2 = t_expansion, T3 = t_liquid, T4 = t_discharge (fyysiset PT1000-kanavat, kuten ILP-tunnukset),
    // T5/T6 = keruusolmu kanavat 1/2, T7/T8 = lauhdesolmu kanavat 1/2. P1 = p_low (huoltoyhde), P2 = p_high (toinen anturi).
    put(&s, "raw_t1_c", h->t_suction);
    put(&s, "raw_t2_c", h->t_expansion);
    put(&s, "raw_t3_c", h->t_liquid);
    put(&s, "raw_t4_c", h->t_discharge);
    put(&s, "raw_t5_c", h->t_evap_in);
    put(&s, "raw_t6_c", h->t_evap_out);
    put(&s, "raw_t7_c", h->t_cond_in);
    put(&s, "raw_t8_c", h->t_cond_out);
    put(&s, "raw_p1_bar", h->p_low);
    put(&s, "raw_p2_bar", h->p_high);
    float pw = payload_electrical_cop_w(h, c);
    if (power_w) *power_w = pw;
    put(&s, "electrical_power_w", pw);
    if (h->has_pw && h->pw.ok) {
        // Vain virralliset vaiheet (1..3) saavat arvon; virraton vaihe lahtee null:ina. Web summaa ja nayttaa 3-vaihe-kortin
        // sen verran vaiheita kuin on mitattu (avaimet kuten Shelly Pro 3EM: electrical_lN_*).
        const pw_phase_t *l = h->pw.l;
        put(&s, "electrical_total_current_a", h->pw.total_a);
        if (h->pw.n_on == 1) {   // yksi vaihe: nimea mitattu vaihe + sen virta/jannite (web: yhden vaiheen mittaus)
            for (int i = 0; i < 3; i++) if (l[i].on) {
                put(&s, "electrical_current_a", l[i].a);
                put(&s, "electrical_voltage_v", l[i].v);
                put(&s, "_status_electrical_channel", (float)(i + 1));
            }
        }
        put(&s, "electrical_l1_voltage_v", l[0].v); put(&s, "electrical_l2_voltage_v", l[1].v); put(&s, "electrical_l3_voltage_v", l[2].v);
        put(&s, "electrical_l1_current_a", l[0].a); put(&s, "electrical_l2_current_a", l[1].a); put(&s, "electrical_l3_current_a", l[2].a);
        put(&s, "electrical_l1_power_w", l[0].w); put(&s, "electrical_l2_power_w", l[1].w); put(&s, "electrical_l3_power_w", l[2].w);
        put(&s, "electrical_l1_power_factor", l[0].pf); put(&s, "electrical_l2_power_factor", l[1].pf); put(&s, "electrical_l3_power_factor", l[2].pf);
    }
    put(&s, "_status_electrical_source", isnan(pw) ? 0.0f : 1.0f);   // 1 = ESP32-sahkomittari (LoRa), kuten PC/Android
    // Kayttotila ei tule enaa paneelin naytolta: ILP:n tila on projektikohtainen (web) tai tunnistetaan.
    put(&s, "_status_defrost", 0.0f);
    if (c->panel_info) {
        put(&s, "reset_reason", (float)c->reset_reason);
        put(&s, "uptime_s", (float)c->uptime_s);
        put(&s, "boot_count", (float)c->boot_count);
        put(&s, "fault_resets", (float)c->fault_resets);
    }
    put(&s, "v_supply", h->v_supply);
    int pc = (!isnan(h->p_low) ? 1 : 0) + (!isnan(h->p_high) ? 1 : 0);
    int tc = (!isnan(h->t_suction) ? 1 : 0) + (!isnan(h->t_discharge) ? 1 : 0) + (!isnan(h->t_expansion) ? 1 : 0) + (!isnan(h->t_liquid) ? 1 : 0);
    put(&s, "_status_pressure_connected", (float)pc); put(&s, "_status_pressure_total", 2.0f);
    put(&s, "_status_refrigerant_temp_connected", (float)tc); put(&s, "_status_refrigerant_temp_total", 4.0f);
    put(&s, "_status_electrical_connected", isnan(pw) ? 0.0f : 1.0f); put(&s, "_status_electrical_enabled", 1.0f);
    if (s.over || s.len + 2 > n) return -1;
    out[s.len++] = '}'; out[s.len] = 0;
    return (int)s.len;
}
