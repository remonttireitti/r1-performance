#include <stdio.h>
#include "touch_filter.h"
#include "esp_log.h"
#include <stdlib.h>

static const char *TAG = "kosketus";
static lv_indev_read_cb_t s_orig;
static bool s_dbg;
static bool s_moved, s_check, s_cancel, s_long, s_scrolled;
static lv_point_t s_p0, s_last;
static int s_maxd;
static uint32_t s_t0;
static bool s_tap_ok = true;
static volatile uint32_t s_act_tick;   // viimeisin kosketus (lv_tick)
static bool s_down;
uint32_t touch_idle_ms(void) { return s_down ? 0 : lv_tick_elaps(s_act_tick); }
static bool (*s_wake_fn)(void);
static bool s_swallow;   // v0.2.8: herattava painallus ei mene kayttoliittymalle
void touch_filter_set_wake_fn(bool (*fn)(void)) { s_wake_fn = fn; }
static bool s_drag;   // painettu kohde on liukusaadin/kaari -> liike kuuluu sille, ei perutaan
// v0.2.29 sivupyyhkaisy: vaakasuuntainen veto >= SWIPE_MIN_PX missa tahansa (myos vieritettavan listan paalla)
static void (*s_swipe_fn)(int dir);
void touch_filter_set_swipe_fn(void (*fn)(int dir)) { s_swipe_fn = fn; }
// v0.2.29 diagnostiikka (kosketusloki paalla): naytteet, lukuvalit ja piirtoajat eleen aikana
#define TR_MAX 24
static struct { uint16_t t; int16_t x, y; } s_tr[TR_MAX];
static int s_trn, s_reads;
static uint32_t s_prev_read, s_maxgap;
static uint32_t s_refr_t0, s_refr_max, s_refr_n, s_refr_sum;
static void refr_cb(lv_event_t *e)
{
    if (lv_event_get_code(e) == LV_EVENT_REFR_START) { s_refr_t0 = lv_tick_get(); return; }
    uint32_t d = lv_tick_elaps(s_refr_t0);
    if (s_down) { if (d > s_refr_max) s_refr_max = d; s_refr_sum += d; s_refr_n++; }
}

static bool is_drag_widget(const lv_point_t *p)
{
    lv_obj_t *o = lv_indev_search_obj(lv_layer_top(), (lv_point_t *)p);
    if (!o) o = lv_indev_search_obj(lv_screen_active(), (lv_point_t *)p);
    for (int i = 0; o && i < 3; i++, o = lv_obj_get_parent(o))
        if (lv_obj_check_type(o, &lv_slider_class) || lv_obj_check_type(o, &lv_arc_class)) return true;
    return false;
}

void touch_filter_set_debug(bool on) { s_dbg = on; ESP_LOGI(TAG, "Kosketusloki %s", on ? "paalla" : "pois"); }
bool touch_filter_debug(void) { return s_dbg; }
bool ui_tap_valid(void) { return s_tap_ok; }

static void guard_cb(lv_event_t *e)
{
    // ohjelmallinen CLICKED (ei aktiivista indeviä) paasee aina lapi
    if (lv_indev_active() && !s_tap_ok) {
        if (s_dbg) ESP_LOGI(TAG, "CLICKED estetty (ei napautus)");
        lv_event_stop_processing(e);
    }
}
void ui_tap_guard(lv_obj_t *obj) { lv_obj_add_event_cb(obj, guard_cb, LV_EVENT_CLICKED, NULL); }

static void read_cb(lv_indev_t *indev, lv_indev_data_t *data)
{
    // edellisen kierroksen liike on nyt kasitelty: jos vieritys ei alkanut, perutaan painallus
    if (s_check) {
        s_check = false;
        if (lv_indev_get_scroll_obj(indev)) s_scrolled = true;
        else if (!s_cancel && !s_drag) { s_cancel = true; lv_indev_wait_release(indev); }
    }
    s_orig(indev, data);
    // rajaus naytolle (ei x/y-ylivuotoa reunoilla)
    lv_display_t *d = lv_indev_get_display(indev);
    if (d) {
        int w = lv_display_get_horizontal_resolution(d), h = lv_display_get_vertical_resolution(d);
        if (data->point.x < 0) data->point.x = 0;
        if (data->point.y < 0) data->point.y = 0;
        if (data->point.x >= w) data->point.x = w - 1;
        if (data->point.y >= h) data->point.y = h - 1;
    }
    uint32_t now = lv_tick_get();
    if (data->state == LV_INDEV_STATE_PRESSED && !s_down && !s_swallow && s_wake_fn && s_wake_fn()) {
        s_swallow = true;
        if (s_dbg) ESP_LOGI(TAG, "Herätys: painallus niellään");
    }
    if (s_swallow) {
        s_act_tick = now;
        if (data->state == LV_INDEV_STATE_PRESSED) { data->state = LV_INDEV_STATE_RELEASED; return; }
        s_swallow = false;
        return;
    }
    if (data->state == LV_INDEV_STATE_PRESSED || s_down) s_act_tick = now;
    if (data->state == LV_INDEV_STATE_PRESSED) {
        if (!s_down) {
            s_down = true; s_moved = s_check = s_cancel = s_long = s_scrolled = false;
            s_p0 = data->point; s_t0 = now; s_maxd = 0; s_tap_ok = false;
            s_drag = is_drag_widget(&s_p0);
            s_trn = 0; s_reads = 0; s_maxgap = 0; s_prev_read = now; s_refr_max = s_refr_sum = s_refr_n = 0;
        }
        uint32_t gap = lv_tick_diff(now, s_prev_read); if (gap > s_maxgap) s_maxgap = gap; s_prev_read = now; s_reads++;
        if (s_trn < TR_MAX && (s_trn == 0 || data->point.x != s_tr[s_trn - 1].x || data->point.y != s_tr[s_trn - 1].y)) {
            s_tr[s_trn].t = (uint16_t)lv_tick_diff(now, s_t0); s_tr[s_trn].x = data->point.x; s_tr[s_trn].y = data->point.y; s_trn++;
        }
        s_last = data->point;
        int dx = abs(data->point.x - s_p0.x), dy = abs(data->point.y - s_p0.y);
        int dd = dx > dy ? dx : dy;
        if (dd > s_maxd) s_maxd = dd;
        if (!s_moved && dd > TAP_SLOP_PX) { s_moved = true; s_check = true; }
        if (lv_tick_diff(now, s_t0) > TAP_MAX_MS) s_long = true;
    } else if (s_down) {
        s_down = false;
        if (lv_indev_get_scroll_obj(indev)) s_scrolled = true;
        uint32_t dur = lv_tick_diff(now, s_t0);
        s_tap_ok = !s_moved && dur <= TAP_MAX_MS;
        // v0.2.29: vaakapyyhkaisy (vaaka hallitsee: |dx| >= 2|dy|) -> sivunvaihto, vaikka liike alkoi vieritettavan
        // listan tai ei-vieritettavan kohteen paalta (LVGL ei aina ketjuta vetoa tileviewlle / perumislogiikka nielee sen)
        int sdx = s_last.x - s_p0.x, sdy = s_last.y - s_p0.y;
        bool swipe = !s_drag && s_swipe_fn && abs(sdx) >= SWIPE_MIN_PX && abs(sdx) >= 2 * abs(sdy);
        if (s_dbg) {
            ESP_LOGI(TAG, "(%d,%d)->(%d,%d) liike %d px, %lu ms -> %s", (int)s_p0.x, (int)s_p0.y, (int)s_last.x, (int)s_last.y,
                     s_maxd, (unsigned long)dur,
                     swipe ? "SIVUPYYHKAISY" : s_tap_ok ? "NAPAUTUS" : s_scrolled ? "VIERITYS" : s_cancel ? "PERUTTU (liike)" : "PITKA PAINALLUS");
            char b[TR_MAX * 16 + 1]; int n = 0;
            for (int i = 0; i < s_trn && n < (int)sizeof(b) - 16; i++) n += snprintf(b + n, sizeof(b) - n, " %u:%d,%d", s_tr[i].t, s_tr[i].x, s_tr[i].y);
            ESP_LOGI(TAG, "  lukuja %d, pisin lukuvali %lu ms, piirto %lu kpl max %lu ms ka %lu ms; naytteet%s", s_reads, (unsigned long)s_maxgap,
                     (unsigned long)s_refr_n, (unsigned long)s_refr_max, (unsigned long)(s_refr_n ? s_refr_sum / s_refr_n : 0), b);
        }
        if (swipe) {
            s_tap_ok = false;
            lv_indev_reset(indev, NULL);   // ei LVGL:n heittoa/paluuta eika klikkia
            s_swipe_fn(sdx < 0 ? 1 : -1);
        }
    }
}

void touch_filter_attach(lv_indev_t *indev)
{
    if (!indev || lv_indev_get_read_cb(indev) == read_cb) return;
    s_orig = lv_indev_get_read_cb(indev);
    lv_indev_set_read_cb(indev, read_cb);
    lv_indev_set_scroll_limit(indev, SCROLL_START_PX);   // v0.2.27: vieritys alkaa aiemmin (15 -> 12 px)
    lv_indev_set_long_press_time(indev, TAP_MAX_MS);
    lv_indev_set_scroll_throw(indev, 5);          // v0.2.27: pidempi liuku heitossa (oli 8, LVGL-oletus 10)
    lv_indev_set_gesture_min_velocity(indev, 2);  // v0.2.27 eleet herkemmiksi (oletus 3)
    lv_display_t *disp = lv_indev_get_display(indev);
    if (!disp) disp = lv_display_get_default();
    if (disp) { lv_display_add_event_cb(disp, refr_cb, LV_EVENT_REFR_START, NULL); lv_display_add_event_cb(disp, refr_cb, LV_EVENT_REFR_READY, NULL); }
    lv_timer_t *t = lv_indev_get_read_timer(indev);
    if (t) lv_timer_set_period(t, TOUCH_READ_MS);
}
