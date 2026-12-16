#include "link_logic.h"
#include <string.h>

link_state_t link_state(bool have, uint32_t now_ms, uint32_t last_rx_ms)
{
    if (!have) return LINK_NEVER;
    uint32_t age = now_ms - last_rx_ms;
    if (age > 0x7FFFFFFFu) age = 0;   // kello "taaksepain": katso tuoreeksi
    if (age > LINK_LOST_MS) return LINK_LOST;
    if (age > LINK_SLOW_MS) return LINK_SLOW;
    return LINK_OK;
}
const char *link_text(link_state_t s)
{
    switch (s) {
    case LINK_OK: return "Heltec: OK";
    case LINK_SLOW: return "Heltec ei vastaa";
    case LINK_LOST: return "Heltec ei vastaa";
    default: return "Heltec: ei vielä dataa";
    }
}
const char *link_alarm_text(void) { return "Heltec ei vastaa"; }
bool link_show_alarm(link_state_t s, uint32_t uptime_ms)
{
    if (s == LINK_OK) return false;
    if (s == LINK_NEVER && uptime_ms < LINK_ALARM_GRACE_MS) return false;
    return true;   // NEVER karenssin jalkeen, SLOW, LOST
}
pw_state_t pw_state(const heltec_t *h, link_state_t link)
{
    if (link != LINK_OK || !h->has_pw) return PWS_UNKNOWN;
    if (!h->pw.ok) return PWS_FAIL;
    if (h->pw.age_ms < 0 || h->pw.age_ms >= PW_OLD_MS) return PWS_OLD;
    return PWS_OK;
}
const char *pw_text(pw_state_t s)
{
    switch (s) {
    case PWS_OK: return "Sähkö: OK";
    case PWS_OLD: return "Sähkö: vanha luku";
    case PWS_FAIL: return "Sähkö: ei lukemaa";
    default: return "Sähkö: ei tietoa";
    }
}
void link_mask_stale(const heltec_t *in, link_state_t link, heltec_t *out)
{
    *out = *in;
    if (link == LINK_OK || link == LINK_SLOW) return;   // SLOW: arvot nakyvat (ikaviesti erikseen)
    heltec_t blank; proto_init(&blank);
    // sailytetaan vain tunnistetiedot (fw, reset_reason, laskurit); mittausarvot tyhjiksi
    blank.proto = in->proto; memcpy(blank.fw, in->fw, sizeof(blank.fw)); memcpy(blank.reset_reason, in->reset_reason, sizeof(blank.reset_reason));
    blank.wdt_resets = in->wdt_resets; blank.brownouts = in->brownouts; blank.uptime_s = in->uptime_s; blank.seq = in->seq;
    *out = blank;
}
int heltec_value_count(const heltec_t *h)
{
    const float v[] = {h->p_low, h->p_high, h->t_suction, h->t_discharge, h->t_expansion, h->t_liquid, h->t_cond_in, h->t_cond_out,
                       h->t_cond_3, h->t_cond_4, h->t_evap_in, h->t_evap_out, h->t_evap_3, h->t_evap_4};
    int n = 0;
    for (size_t i = 0; i < sizeof(v) / sizeof(v[0]); i++) if (!isnan(v[i])) n++;
    return n;
}

static void pres_band(float vs, float *lo, float *hi)
{
    *lo = PRES_LOW_V * (vs / 5.0f);
    *hi = PRES_HIGH_V * (vs / 5.0f);
}

pres_st_t pressure_state(int fault, int fault_supply, float ratio, float v_supply)
{
    // 0.1.15: syottovika hystereesilla (alle 4,0 V noin 3 s, pois yli 4,1 V). Heltecin oma fault_supply (raja 4,2 V versiossa
    // 1.2.0-pw) ei yksinaan aiheuta halytysta, jos syottolukema on olemassa.
    if (!isnan(v_supply) && v_supply > 0.5f) {
        if (supply_alarm_active() || v_supply > SUPPLY_ALARM_HIGH_V) return PRES_SUPPLY;
    } else if (fault_supply == 1) return PRES_SUPPLY;
    float vs = (!isnan(v_supply) && v_supply > 0.5f) ? v_supply : 5.0f;
    if (!isnan(ratio)) {
        float v = ratio * vs, lo, hi;
        pres_band(vs, &lo, &hi);
        if (v < PRES_OPEN_V) return PRES_OPEN;
        if (v < lo - PRES_V_SLACK || v > hi + PRES_V_SLACK) return PRES_FAULT;
        return fault == 1 ? PRES_FAULT : PRES_OK;
    }
    if (fault == 1) return PRES_FAULT;
    if (fault == 0) return PRES_OK;
    return PRES_UNKNOWN;
}
const char *pressure_text(pres_st_t s)
{
    switch (s) {
    case PRES_OK: return "OK";
    case PRES_OPEN: return "ei kytketty";
    case PRES_FAULT: return "anturi vika";
    case PRES_SUPPLY: return "syöttö vika";
    default: return "ei arvoa";
    }
}

// ---------- syottovian hystereesi ----------
#include <math.h>
static supply_filter_t s_supply;
static bool s_supply_init;

void supply_filter_init(supply_filter_t *f)
{
    f->alarm = false; f->low_timing = false; f->low_since_ms = 0;
    f->avg = NAN; f->have_avg = false; f->last_ms = 0; f->seen = false;
}

bool supply_filter_update(supply_filter_t *f, float v, uint32_t now)
{
    if (isnan(v) || v <= 0.5f) return f->alarm;   // ei lukemaa: tila ei muutu
    // keskiarvo noin 1 s ajalta (eksponentiaalinen, aikavakio SUPPLY_AVG_MS)
    if (!f->have_avg) { f->avg = v; f->have_avg = true; }
    else {
        uint32_t dt = f->seen ? now - f->last_ms : 0;
        if (dt > 5000) { f->avg = v; f->low_timing = false; }   // tauko: aloita alusta
        else {
            float a = (float)dt / (float)(SUPPLY_AVG_MS + dt);
            f->avg += a * (v - f->avg);
        }
    }
    f->last_ms = now; f->seen = true;
    if (v > SUPPLY_ALARM_HIGH_V || f->avg > SUPPLY_ALARM_HIGH_V) { f->alarm = true; f->low_timing = false; return f->alarm; }
    if (!f->alarm) {
        if (f->avg < SUPPLY_ALARM_LOW_V) {
            if (!f->low_timing) { f->low_timing = true; f->low_since_ms = now; }
            else if (now - f->low_since_ms >= SUPPLY_ALARM_DELAY_MS) { f->alarm = true; f->low_timing = false; }
        } else f->low_timing = false;
    } else if (f->avg > SUPPLY_ALARM_CLEAR_V && v <= SUPPLY_ALARM_HIGH_V) {
        f->alarm = false;
    }
    return f->alarm;
}

static supply_filter_t *gs(void) { if (!s_supply_init) { supply_filter_init(&s_supply); s_supply_init = true; } return &s_supply; }
bool supply_alarm_active(void) { return gs()->alarm; }

float supply_recover_bar(float ratio, float offset)
{
    float bar = (ratio - 0.10f) / 0.80f * 45.0f + (isnan(offset) ? 0.0f : offset);
    if (bar < -1.0f) bar = -1.0f;
    if (bar > 50.0f) bar = 50.0f;
    return bar;
}

void supply_filter_apply(heltec_t *h, uint32_t now)
{
    bool alarm = supply_filter_update(gs(), h->v_supply, now);
    bool supply_only = h->fault_supply == 1 && h->adc_ok != 0 && !isnan(h->v_supply) && h->v_supply > 0.5f &&
                       h->v_supply <= SUPPLY_ALARM_HIGH_V && !alarm;
    if (!supply_only) return;
    if (isnan(h->p_low) && h->p_low_null && !isnan(h->ratio_low) && h->ratio_low >= 0.05f && h->ratio_low <= 0.95f)
        h->p_low = supply_recover_bar(h->ratio_low, h->offset_low);
    if (isnan(h->p_high) && h->p_high_null && !isnan(h->ratio_high) && h->ratio_high >= 0.05f && h->ratio_high <= 0.95f)
        h->p_high = supply_recover_bar(h->ratio_high, h->offset_high);
}
