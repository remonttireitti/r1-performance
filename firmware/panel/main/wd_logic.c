#include "wd_logic.h"
#include <string.h>

void wd_init(wd_t *w) { memset(w, 0, sizeof(*w)); }
int wd_add(wd_t *w, const char *name, uint32_t limit_ms, bool armed, uint32_t now_ms)
{
    if (w->n >= WD_MAX) return -1;
    wd_item_t *i = &w->it[w->n];
    i->name = name; i->limit_ms = limit_ms; i->armed = armed; i->last_count = 0; i->last_change_ms = now_ms;
    return w->n++;
}
void wd_arm(wd_t *w, int idx, bool armed, uint32_t now_ms)
{
    if (idx < 0 || idx >= w->n) return;
    w->it[idx].armed = armed;
    w->it[idx].last_change_ms = now_ms;
}
void wd_note(wd_t *w, int idx, uint32_t count, uint32_t now_ms)
{
    if (idx < 0 || idx >= w->n) return;
    wd_item_t *i = &w->it[idx];
    if (count != i->last_count) { i->last_count = count; i->last_change_ms = now_ms; }
}
int wd_expired(const wd_t *w, uint32_t now_ms)
{
    for (int k = 0; k < w->n; k++) {
        const wd_item_t *i = &w->it[k];
        if (!i->armed) continue;
        uint32_t age = now_ms - i->last_change_ms;
        if (age > 0x7FFFFFFFu) continue;
        if (age > i->limit_ms) return k;
    }
    return -1;
}
