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
    put(&s, "p_low_barg", h->p_low);
    put(&s, "p_high_barg", h->p_high);
    put(&s, "t_suction_c", h->t_suction);
    put(&s, "t_discharge_c", h->t_discharge);
    put(&s, "t_liquid_c", h->t_liquid);
    put(&s, "t_expansion_out_c", h->t_expansion);
    // LoRa-solmut: keruu (evap) T5/T6 ja lauhde (cond). Android: ILP:n T5/T6 ovat sisayksikon ilmapisteet, kayttotila vaihtaa roolin.
    if (c->ilp) {
        // T5/T6 aina hoyrystimen avaimiin; web kohdistaa ne ILP:n tilan mukaan (r1IlpMeasurementPayload).
        put(&s, "evap_air_in_c", h->t_evap_in); put(&s, "evap_air_out_c", h->t_evap_out);
        // 0.1.16: T7/T8 (lauhdesolmu) myos ILP-projektille, samat avaimet kuin muille tyypeille.
        put(&s, "cond_in_c", h->t_cond_in); put(&s, "cond_out_c", h->t_cond_out);
        put(&s, "cond_air_in_c", h->t_cond_in); put(&s, "cond_air_out_c", h->t_cond_out);
    } else {
        // Projektin vaihdinpuolten tyyppi ei ole paneelin tiedossa (ingest-lista ei kerro) -> molemmat avainsarjat samoista antureista
        put(&s, "evap_in_c", h->t_evap_in); put(&s, "evap_out_c", h->t_evap_out);
        put(&s, "cond_in_c", h->t_cond_in); put(&s, "cond_out_c", h->t_cond_out);
        put(&s, "evap_air_in_c", h->t_evap_in); put(&s, "evap_air_out_c", h->t_evap_out);
        put(&s, "cond_air_in_c", h->t_cond_in); put(&s, "cond_air_out_c", h->t_cond_out);
    }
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
