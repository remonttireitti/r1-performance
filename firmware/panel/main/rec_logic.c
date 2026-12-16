#include "rec_logic.h"
#include <string.h>

static const char *js(cJSON *o, const char *k)
{
    cJSON *v = o ? cJSON_GetObjectItemCaseSensitive(o, k) : NULL;
    return cJSON_IsString(v) ? v->valuestring : NULL;
}

rec_obs_t rec_parse_field(cJSON *o, const char *pid)
{
    if (!cJSON_IsObject(o)) return REC_UNKNOWN;
    cJSON *r = cJSON_GetObjectItemCaseSensitive(o, "recording");
    if (!r) return REC_UNKNOWN;
    if (cJSON_IsNull(r)) return REC_OFF;
    if (!cJSON_IsObject(r)) return REC_UNKNOWN;
    const char *sp = js(r, "project_id");
    if (pid && pid[0] && sp && strcmp(sp, pid) != 0) return REC_UNKNOWN;
    cJSON *e = cJSON_GetObjectItemCaseSensitive(r, "ended_at");
    return (!e || cJSON_IsNull(e)) ? REC_ON : REC_OFF;
}

rec_obs_t rec_parse_projects(cJSON *root, const char *pid)
{
    if (!root || !pid || !pid[0]) return REC_UNKNOWN;
    cJSON *arr = cJSON_GetObjectItemCaseSensitive(root, "projects"), *p;
    cJSON_ArrayForEach(p, arr) {
        const char *id = js(p, "id");
        if (id && !strcmp(id, pid)) return rec_parse_field(p, pid);
    }
    return REC_UNKNOWN;
}

bool rec_other_open(cJSON *root, const char *pid, char *name, size_t n)
{
    if (name && n) name[0] = 0;
    if (!root || !pid || !pid[0]) return false;
    cJSON *arr = cJSON_GetObjectItemCaseSensitive(root, "projects"), *p;
    cJSON_ArrayForEach(p, arr) {
        const char *id = js(p, "id");
        if (!id || !strcmp(id, pid)) continue;
        if (rec_parse_field(p, NULL) == REC_ON) {
            const char *nm = js(p, "name");
            if (name && n && nm) { strncpy(name, nm, n - 1); name[n - 1] = 0; }
            return true;
        }
    }
    return false;
}

rec_cmd_t rec_next_cmd(bool live_only) { return live_only ? REC_CMD_START : REC_CMD_STOP; }
const char *rec_cmd_text(rec_cmd_t c) { return c == REC_CMD_START ? "start" : c == REC_CMD_STOP ? "stop" : ""; }

rec_obs_t rec_parse_cmd_reply(int http, cJSON *root, rec_cmd_t c)
{
    if (http != 200 || !root || c == REC_CMD_NONE) return REC_UNKNOWN;
    cJSON *ok = cJSON_GetObjectItemCaseSensitive(root, "ok");
    if (ok && !cJSON_IsTrue(ok)) return REC_UNKNOWN;
    const char *r = js(root, "recording");
    if (!r) return REC_UNKNOWN;
    if (c == REC_CMD_START && (!strcmp(r, "started") || !strcmp(r, "already_open"))) return REC_ON;
    if (c == REC_CMD_STOP && (!strcmp(r, "stopped") || !strcmp(r, "already_stopped"))) return REC_OFF;
    return REC_UNKNOWN;
}
