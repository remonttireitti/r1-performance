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
shelly_state_t shelly_state(const heltec_t *h, link_state_t link)
{
    if (link != LINK_OK || !h->has_shelly) return SHS_UNKNOWN;
    if (!h->shelly.ok) return SHS_FAIL;
    if (h->shelly.age_ms < 0 || h->shelly.age_ms >= 5000) return SHS_OLD;
    return SHS_OK;
}
const char *shelly_text(shelly_state_t s)
{
    switch (s) {
    case SHS_OK: return "Shelly: OK";
    case SHS_OLD: return "Shelly: vanha luku";
    case SHS_FAIL: return "Shelly: ei vastaa";
    default: return "Shelly: ei tietoa";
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
    if (fault_supply == 1) return PRES_SUPPLY;
    if (!isnan(v_supply) && v_supply > 0.5f && (v_supply < 4.2f || v_supply > 5.5f)) return PRES_SUPPLY;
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
