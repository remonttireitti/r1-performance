#include "proto.h"
#include <string.h>
#include <stdlib.h>
#include "cJSON.h"

static float num(const cJSON *o, const char *k)
{
    const cJSON *v = cJSON_GetObjectItemCaseSensitive((cJSON *)o, k);
    if (!v || cJSON_IsNull(v)) return PROTO_NA;
    if (cJSON_IsNumber(v)) return (float)v->valuedouble;
    return PROTO_NA;
}
// kokonaisluku: puuttuu / null -> def; bool hyvaksytaan
static int32_t inum(const cJSON *o, const char *k, int32_t def)
{
    const cJSON *v = cJSON_GetObjectItemCaseSensitive((cJSON *)o, k);
    if (!v || cJSON_IsNull(v)) return def;
    if (cJSON_IsBool(v)) return cJSON_IsTrue(v) ? 1 : 0;
    if (cJSON_IsNumber(v)) return (int32_t)v->valuedouble;
    return def;
}
static void str(const cJSON *o, const char *k, char *dst, size_t n)
{
    const cJSON *v = cJSON_GetObjectItemCaseSensitive((cJSON *)o, k);
    if (v && cJSON_IsString(v) && v->valuestring) { strncpy(dst, v->valuestring, n - 1); dst[n - 1] = 0; }
}

void proto_init(heltec_t *h)
{
    memset(h, 0, sizeof(*h));
    float *f[] = {&h->p_low, &h->p_high, &h->t_suction, &h->t_discharge, &h->t_expansion, &h->t_liquid, &h->t_cond_in, &h->t_cond_out,
                  &h->t_cond_3, &h->t_cond_4, &h->t_evap_in, &h->t_evap_out, &h->t_evap_3, &h->t_evap_4, &h->v_supply, &h->ratio_low, &h->ratio_high, &h->shelly.total_w};
    for (size_t i = 0; i < sizeof(f) / sizeof(f[0]); i++) *f[i] = PROTO_NA;
    for (int i = 0; i < 3; i++) h->shelly.l[i].v = h->shelly.l[i].a = h->shelly.l[i].w = PROTO_NA;
    h->shelly.age_ms = -1;
    h->fault_low = h->fault_high = h->fault_supply = h->zeroed = h->adc_ok = -1;
    h->uptime_s = h->seq = -1; h->wdt_resets = h->brownouts = h->ap_clients = -1;
    h->lora_cond_age_ms = h->lora_evap_age_ms = -1; h->heap = -1;
}

static void parse_shelly(const cJSON *s, sh_data_t *o)
{
    const cJSON *ok = cJSON_GetObjectItemCaseSensitive((cJSON *)s, "ok");
    o->ok = cJSON_IsTrue(ok);
    str(s, "ip", o->ip, sizeof(o->ip));
    o->age_ms = inum(s, "age_ms", -1);
    static const char *k[3] = {"l1", "l2", "l3"};
    for (int i = 0; i < 3; i++) {
        const cJSON *p = cJSON_GetObjectItemCaseSensitive((cJSON *)s, k[i]);
        if (cJSON_IsObject(p)) { o->l[i].v = num(p, "v"); o->l[i].a = num(p, "a"); o->l[i].w = num(p, "w"); }
    }
    o->total_w = num(s, "total_w");
    // ok:false -> teho puuttuvana, ei nollana (PROTOCOL.md): pakota NA varmuuden vuoksi
    if (!o->ok) {
        for (int i = 0; i < 3; i++) o->l[i].v = o->l[i].a = o->l[i].w = PROTO_NA;
        o->total_w = PROTO_NA;
    }
}

proto_kind_t proto_parse_line(const char *line, size_t len, heltec_t *out, proto_cmd_t *cmd)
{
    while (len && (line[len - 1] == '\r' || line[len - 1] == ' ')) len--;
    if (len < 2 || line[0] != '{') return PROTO_SKIP;
    cJSON *j = cJSON_ParseWithLength(line, len);
    if (!j || !cJSON_IsObject(j)) { cJSON_Delete(j); return PROTO_BAD; }
    proto_kind_t kind;
    const cJSON *c = cJSON_GetObjectItemCaseSensitive(j, "cmd");
    if (c && cJSON_IsString(c)) {
        kind = PROTO_CMD;
        if (cmd) { memset(cmd, 0, sizeof(*cmd)); strncpy(cmd->cmd, c->valuestring, sizeof(cmd->cmd) - 1); cmd->ok = inum(j, "ok", 0); }
        int32_t u = inum(j, "uptime_s", -1), s = inum(j, "seq", -1);
        if (u >= 0) out->uptime_s = u;
        if (s >= 0) out->seq = s;
        str(j, "fw", out->fw, sizeof(out->fw));
        int p = inum(j, "proto", -1); if (p >= 0) out->proto = p;
    } else {
        kind = PROTO_TELEMETRY;
        heltec_t n; proto_init(&n);
        n.p_low = num(j, "p_low"); n.p_high = num(j, "p_high");
        n.t_suction = num(j, "t_suction"); n.t_discharge = num(j, "t_discharge");
        n.t_expansion = num(j, "t_expansion"); n.t_liquid = num(j, "t_liquid");
        n.t_cond_in = num(j, "t_cond_in"); n.t_cond_out = num(j, "t_cond_out");
        n.t_cond_3 = num(j, "t_cond_3"); n.t_cond_4 = num(j, "t_cond_4");
        n.t_evap_in = num(j, "t_evap_in"); n.t_evap_out = num(j, "t_evap_out");
        n.t_evap_3 = num(j, "t_evap_3"); n.t_evap_4 = num(j, "t_evap_4");
        n.v_supply = num(j, "v_supply");
        n.ratio_low = num(j, "ratio_low"); n.ratio_high = num(j, "ratio_high");
        n.fault_low = inum(j, "fault_low", -1); n.fault_high = inum(j, "fault_high", -1); n.fault_supply = inum(j, "fault_supply", -1);
        n.zeroed = inum(j, "zeroed", -1); n.adc_ok = inum(j, "adc_ok", -1);
        // vikatilassa paine pakotetaan puuttuvaksi (Heltec lahettaa null, mutta ei luoteta)
        if (n.fault_low == 1 || n.fault_supply == 1) n.p_low = PROTO_NA;
        if (n.fault_high == 1 || n.fault_supply == 1) n.p_high = PROTO_NA;
        const cJSON *sh = cJSON_GetObjectItemCaseSensitive(j, "shelly");
        if (cJSON_IsObject(sh)) { n.has_shelly = true; parse_shelly(sh, &n.shelly); }
        str(j, "fw", n.fw, sizeof(n.fw));
        n.proto = inum(j, "proto", 0);
        n.uptime_s = inum(j, "uptime_s", -1); n.seq = inum(j, "seq", -1);
        n.wdt_resets = inum(j, "wdt_resets", -1); n.brownouts = inum(j, "brownouts", -1);
        str(j, "reset_reason", n.reset_reason, sizeof(n.reset_reason));
        str(j, "ota_slot", n.ota_slot, sizeof(n.ota_slot)); str(j, "ota_state", n.ota_state, sizeof(n.ota_state));
        n.ap_clients = inum(j, "ap_clients", -1);
        n.heap = inum(j, "heap", -1);
        const cJSON *lo = cJSON_GetObjectItemCaseSensitive(j, "lora");
        if (cJSON_IsObject(lo)) { n.lora_cond_age_ms = inum(lo, "cond_age_ms", -1); n.lora_evap_age_ms = inum(lo, "evap_age_ms", -1); }
        *out = n;
    }
    cJSON_Delete(j);
    return kind;
}

void proto_lines_init(proto_lines_t *l) { memset(l, 0, sizeof(*l)); }

void proto_lines_feed(proto_lines_t *l, const uint8_t *d, size_t n, proto_line_cb cb, void *ctx)
{
    for (size_t i = 0; i < n; i++) {
        uint8_t c = d[i];
        if (c == '\n') {
            if (l->overflow) { l->dropped_lines++; }
            else if (l->n) { l->buf[l->n] = 0; cb(l->buf, l->n, ctx); }
            l->n = 0; l->overflow = false;
        } else if (!l->overflow) {
            if (l->n >= PROTO_LINE_MAX) { l->overflow = true; l->n = 0; }
            else l->buf[l->n++] = (char)c;
        }
    }
}

bool proto_restarted(int32_t pu, int32_t ps, int32_t u, int32_t s)
{
    if (pu < 0 || u < 0) return false;
    if (u + 2 < pu) return true;                 // uptime pieneni
    if (ps >= 0 && s >= 0 && s < ps && u <= pu) return true;
    return false;
}
