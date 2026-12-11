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

float payload_electrical_w(const heltec_t *h, int ch)
{
    if (!h->has_shelly || !h->shelly.ok) return NAN;
    if (ch >= 1 && ch <= 3) return h->shelly.l[ch - 1].w;
    if (!isnan(h->shelly.total_w)) return h->shelly.total_w;
    float s = 0; int k = 0;
    for (int i = 0; i < 3; i++) if (!isnan(h->shelly.l[i].w)) { s += h->shelly.l[i].w; k++; }
    return k ? s : NAN;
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
        if (c->heating) { put(&s, "cond_air_in_c", h->t_evap_in); put(&s, "cond_air_out_c", h->t_evap_out); }
        else { put(&s, "evap_air_in_c", h->t_evap_in); put(&s, "evap_air_out_c", h->t_evap_out); }
    } else {
        // Projektin vaihdinpuolten tyyppi ei ole paneelin tiedossa (ingest-lista ei kerro) -> molemmat avainsarjat samoista antureista
        put(&s, "evap_in_c", h->t_evap_in); put(&s, "evap_out_c", h->t_evap_out);
        put(&s, "cond_in_c", h->t_cond_in); put(&s, "cond_out_c", h->t_cond_out);
        put(&s, "evap_air_in_c", h->t_evap_in); put(&s, "evap_air_out_c", h->t_evap_out);
        put(&s, "cond_air_in_c", h->t_cond_in); put(&s, "cond_air_out_c", h->t_cond_out);
    }
    float pw = payload_electrical_w(h, c->shelly_channel);
    if (power_w) *power_w = pw;
    put(&s, "electrical_power_w", pw);
    if (h->has_shelly && h->shelly.ok) {
        const sh_phase_t *l = h->shelly.l;
        if (c->shelly_channel >= 1 && c->shelly_channel <= 3) {
            const sh_phase_t *p = &l[c->shelly_channel - 1];
            put(&s, "electrical_current_a", p->a);
            put(&s, "electrical_voltage_v", p->v);
            put(&s, "_status_electrical_channel", (float)c->shelly_channel);
        }
        put(&s, "electrical_l1_voltage_v", l[0].v); put(&s, "electrical_l2_voltage_v", l[1].v); put(&s, "electrical_l3_voltage_v", l[2].v);
        put(&s, "electrical_l1_current_a", l[0].a); put(&s, "electrical_l2_current_a", l[1].a); put(&s, "electrical_l3_current_a", l[2].a);
        put(&s, "electrical_l1_power_w", l[0].w); put(&s, "electrical_l2_power_w", l[1].w); put(&s, "electrical_l3_power_w", l[2].w);
    }
    put(&s, "_status_electrical_source", isnan(pw) ? 0.0f : 4.0f);   // 4 = Shelly (kuten Android/PC)
    put(&s, "_status_operating_mode", c->heating ? 1.0f : 0.0f);
    put(&s, "_status_defrost", 0.0f);
    int pc = (!isnan(h->p_low) ? 1 : 0) + (!isnan(h->p_high) ? 1 : 0);
    int tc = (!isnan(h->t_suction) ? 1 : 0) + (!isnan(h->t_discharge) ? 1 : 0) + (!isnan(h->t_expansion) ? 1 : 0) + (!isnan(h->t_liquid) ? 1 : 0);
    put(&s, "_status_pressure_connected", (float)pc); put(&s, "_status_pressure_total", 2.0f);
    put(&s, "_status_refrigerant_temp_connected", (float)tc); put(&s, "_status_refrigerant_temp_total", 4.0f);
    put(&s, "_status_electrical_connected", isnan(pw) ? 0.0f : 1.0f); put(&s, "_status_electrical_enabled", 1.0f);
    if (s.over || s.len + 2 > n) return -1;
    out[s.len++] = '}'; out[s.len] = 0;
    return (int)s.len;
}
