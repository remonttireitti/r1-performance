// Paanakyma: ylapalkki, 5 pyyhkaistavaa sivua (tileview) ja sivuindikaattori.
// Sivut: 0 Mittaus, 1 Analyytikko, 2 Yhdistetyt anturit, 3 Asetukset
#include "ui.h"
#include "ui_common.h"
#include "esp_log.h"
#include "app_state.h"
#include "heltec.h"
#include "touch_filter.h"
#include "supervisor.h"
#include "heltec_ota.h"
#include "cloud.h"
#include "cfg.h"
#include <stdio.h>
#include <string.h>
#include <time.h>
#include <stdlib.h>
#ifdef ESP_PLATFORM
#include "esp_task_wdt.h"
#endif

static const char *TAG = "ui";
#define PAGES 5
static const char *s_page_names[PAGES] = {"Kaavio", "Mittaus", "Analyytikko", "Yhdistetyt anturit", "Asetukset"};
static lv_obj_t *s_scr, *s_tv, *s_tiles[PAGES], *s_dots[PAGES], *s_page_lbl, *s_top_bar, *s_top_link, *s_top_wifi, *s_top_clock, *s_rec_btn, *s_rec_dot, *s_rec_name;

lv_obj_t *ui_main_screen(void) { return s_scr; }


static void rec_cb(lv_event_t *e)
{
    (void)e;
    cl_status_t cs; cloud_status(&cs);
    if (!cs.project[0]) {
        ui_goto_page(4);
        ui_open_project_picker();
        return;
    }
    if (cs.rec_busy) return;                        // komento kesken: ei tuplaaloitusta
    cloud_recording_set(cs.live_only);              // tila vaihtuu vasta kun palvelin vahvistaa
}

static void build_topbar(void)
{
    lv_obj_t *bar = lv_obj_create(s_scr);
    s_top_bar = bar;
    lv_obj_remove_style_all(bar);
    lv_obj_set_size(bar, UI_W, UI_TOP_H);
    lv_obj_set_style_bg_color(bar, C_BG, 0);
    lv_obj_set_style_bg_opa(bar, LV_OPA_COVER, 0);
    lv_obj_set_style_border_side(bar, LV_BORDER_SIDE_BOTTOM, 0);
    lv_obj_set_style_border_width(bar, 1, 0);
    lv_obj_set_style_border_color(bar, C_BORDER, 0);
    lv_obj_set_style_pad_hor(bar, UI_PAD, 0);
    lv_obj_remove_flag(bar, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_t *l = ui_label(bar, IC_TACH, F24, C_DIM);
    lv_obj_align(l, LV_ALIGN_LEFT_MID, 0, 0);
    s_page_lbl = ui_label(bar, "Mittaus", F24, C_TEXT);
    lv_obj_align(s_page_lbl, LV_ALIGN_LEFT_MID, 44, 0);
    s_top_link = ui_label(bar, "Heltec: –", F20, C_DIM);
    lv_obj_align(s_top_link, LV_ALIGN_CENTER, 120, 0);
    s_top_clock = ui_label(bar, "--:--", F24, C_TEXT);
    lv_obj_align(s_top_clock, LV_ALIGN_RIGHT_MID, 0, 0);
    s_rec_btn = lv_obj_create(bar);
    lv_obj_remove_style_all(s_rec_btn);
    lv_obj_set_size(s_rec_btn, 48, 48);
    lv_obj_align(s_rec_btn, LV_ALIGN_RIGHT_MID, -96, 0);
    lv_obj_set_style_bg_opa(s_rec_btn, LV_OPA_TRANSP, 0);
    lv_obj_set_style_radius(s_rec_btn, 24, 0);
    lv_obj_add_flag(s_rec_btn, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_remove_flag(s_rec_btn, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_add_event_cb(s_rec_btn, rec_cb, LV_EVENT_CLICKED, NULL);
    s_rec_dot = lv_obj_create(s_rec_btn);
    lv_obj_remove_style_all(s_rec_dot);
    lv_obj_set_size(s_rec_dot, 22, 22);
    lv_obj_center(s_rec_dot);
    lv_obj_set_style_radius(s_rec_dot, LV_RADIUS_CIRCLE, 0);
    lv_obj_set_style_bg_color(s_rec_dot, C_FAINT, 0);
    lv_obj_set_style_bg_opa(s_rec_dot, LV_OPA_TRANSP, 0);
    lv_obj_set_style_border_width(s_rec_dot, 3, 0);
    lv_obj_set_style_border_color(s_rec_dot, C_DIM, 0);
    lv_obj_set_style_border_opa(s_rec_dot, LV_OPA_COVER, 0);
    lv_obj_remove_flag(s_rec_dot, LV_OBJ_FLAG_CLICKABLE | LV_OBJ_FLAG_SCROLLABLE);
    s_rec_name = ui_label(bar, "", F16, C_DIM);
    lv_obj_set_size(s_rec_name, 120, 22);
    lv_obj_set_style_text_align(s_rec_name, LV_TEXT_ALIGN_RIGHT, 0);
    lv_label_set_long_mode(s_rec_name, LV_LABEL_LONG_DOT);
    lv_obj_align(s_rec_name, LV_ALIGN_RIGHT_MID, -188, 0);
    lv_obj_add_flag(s_rec_name, LV_OBJ_FLAG_HIDDEN);
    s_top_wifi = ui_label(bar, LV_SYMBOL_WIFI, F24, C_DIM);
    lv_obj_align(s_top_wifi, LV_ALIGN_RIGHT_MID, -152, 0);
}

// ---- sivunvaihto: sama toimiva kosketuslogiikka kuin kameravalvonnassa (v0.2.29) ----
#define SWIPE_PX 60
#define SWIPE_FLICK_PX 24
#define SWIPE_FLICK_V 5
int ui_current_page(void) { lv_obj_t *a = lv_tileview_get_tile_active(s_tv); for (int i = 0; i < PAGES; i++) if (s_tiles[i] == a) return i; return 0; }
void ui_goto_page(int i) { if (i >= 0 && i < PAGES) lv_tileview_set_tile(s_tv, s_tiles[i], LV_ANIM_OFF); }

static void tv_throw_cb(lv_event_t *e)
{
    lv_indev_t *in = lv_event_get_param(e);
    if (!in) return;
    int cur = ui_current_page();
    int w = lv_obj_get_content_width(s_tv);
    int off = lv_obj_get_scroll_x(s_tv) - cur * w;
    lv_point_t v; lv_indev_get_vect(in, &v);
    int tgt = cur;
    if (off >= SWIPE_PX || (off >= SWIPE_FLICK_PX && v.x <= -SWIPE_FLICK_V)) tgt = cur + 1;
    else if (off <= -SWIPE_PX || (off <= -SWIPE_FLICK_PX && v.x >= SWIPE_FLICK_V)) tgt = cur - 1;
    if (tgt < 0) tgt = 0;
    if (tgt > PAGES - 1) tgt = PAGES - 1;
    if (tgt == cur || off > w / 2 || off < -w / 2) return;
    lv_indev_reset(in, s_tv);
    lv_tileview_set_tile(s_tv, s_tiles[tgt], LV_ANIM_ON);
}
static void tv_changed_cb(lv_event_t *e)
{
    int cur = ui_current_page();
    for (int i = 0; i < PAGES; i++) {
        bool on = i == cur;
        lv_obj_set_width(s_dots[i], on ? 28 : 10);
        lv_obj_set_style_bg_color(s_dots[i], on ? C_TEXT : C_FAINT, 0);
    }
    lv_label_set_text(s_page_lbl, s_page_names[cur]);
}
static void swipe_page(int dir)
{
    if (lv_screen_active() != s_scr) return;
    lv_obj_t *top = lv_layer_top();
    for (uint32_t i = 0; i < lv_obj_get_child_count(top); i++) { lv_obj_t *c = lv_obj_get_child(top, i); if (lv_obj_has_flag(c, LV_OBJ_FLAG_CLICKABLE) && !lv_obj_has_flag(c, LV_OBJ_FLAG_HIDDEN)) return; }   // piilotettu Shelly-popup (aina CLICKABLE) ei saa estaa pyyhkaisya
    int t = ui_current_page() + dir;
    if (t >= 0 && t < PAGES) lv_tileview_set_tile(s_tv, s_tiles[t], LV_ANIM_ON);
    else lv_tileview_set_tile(s_tv, s_tiles[ui_current_page()], LV_ANIM_ON);
}

static void update_topbar(void)
{
    heltec_t raw, shown; uint32_t age;
    link_state_t ls = heltec_snapshot(&raw, &shown, &age);
    bool hb = hota_busy();
    uint32_t up_ms = sv_uptime_s() * 1000u;
    bool alarm = !hb && link_show_alarm(ls, up_ms);
    static int prev_alarm = -1;
    if (alarm && prev_alarm != 1) ESP_LOGW(TAG, "Heltec ei vastaa");
    else if (!alarm && prev_alarm == 1) ESP_LOGI(TAG, "Heltec-yhteys palautui");
    prev_alarm = alarm ? 1 : 0;
    if (hb) {
        ui_set_text(s_top_link, "Heltec: päivitetään");
        lv_obj_set_style_text_color(s_top_link, C_BLUE, 0);
    } else if (alarm) {
        ui_set_text(s_top_link, link_alarm_text());
        lv_obj_set_style_text_color(s_top_link, C_RED, 0);
    } else {
        ui_set_text(s_top_link, link_text(ls));
        lv_obj_set_style_text_color(s_top_link, ls == LINK_OK ? C_GREEN : C_DIM, 0);
    }
    lv_obj_set_style_bg_color(s_top_bar, alarm ? C_RED_BG : C_BG, 0);
    lv_obj_set_style_border_color(s_top_bar, alarm ? C_RED : C_BORDER, 0);
    app_state_t st; app_state_get(&st);
    lv_obj_set_style_text_color(s_top_wifi, st.wifi == WIFI_ST_CONNECTED ? C_GREEN : st.wifi == WIFI_ST_CONNECTING ? C_ORANGE : C_FAINT, 0);
    time_t t = time(NULL);
    if (t > 1700000000) { struct tm tm; localtime_r(&t, &tm); char b[8]; snprintf(b, sizeof(b), "%02d:%02d", tm.tm_hour, tm.tm_min); lv_label_set_text(s_top_clock, b); }
    else lv_label_set_text(s_top_clock, "--:--");

    cl_status_t cs; cloud_status(&cs);
    bool rec = cs.project[0] && !cs.live_only;
    if (rec) {
        lv_obj_set_style_bg_color(s_rec_dot, C_RED, 0);
        lv_obj_set_style_bg_opa(s_rec_dot, ((lv_tick_get() / 400) % 2) ? LV_OPA_COVER : LV_OPA_70, 0);
        lv_obj_set_style_border_opa(s_rec_dot, LV_OPA_TRANSP, 0);
        lv_label_set_text(s_rec_name, cs.project);
        lv_obj_remove_flag(s_rec_name, LV_OBJ_FLAG_HIDDEN);
    } else {
        lv_obj_set_style_bg_opa(s_rec_dot, LV_OPA_TRANSP, 0);
        lv_obj_set_style_border_color(s_rec_dot, C_DIM, 0);
        lv_obj_set_style_border_opa(s_rec_dot, LV_OPA_COVER, 0);
        lv_obj_add_flag(s_rec_name, LV_OBJ_FLAG_HIDDEN);
    }
}

static void tick_cb(lv_timer_t *t)
{
#ifdef ESP_PLATFORM
    static bool wdt_added;
    if (!wdt_added) { esp_task_wdt_add(NULL); wdt_added = true; }   // LVGL-tehtava tilaa laitteiston task-WDT:n
    esp_task_wdt_reset();
#endif
    sv_beat_ui();
    update_topbar();
    int cur = ui_current_page();
    // paivita vain nakyva sivu (+ viereiset kevyesti): sivun tick on halpa, mutta ei turhaa tyota
    if (cur != 3) ui_page_sensors_hide_pw();
    if (cur == 0) ui_page_diagram_tick();
    else if (cur == 1) ui_page_measure_tick();
    else if (cur == 2) ui_page_analyst_tick();
    else if (cur == 3) ui_page_sensors_tick();
    else ui_page_settings_tick();
    ui_wifi_tick();
}

void ui_init(lv_display_t *disp)
{
    ui_theme_init();
    lv_theme_t *th = lv_theme_default_init(disp, C_BLUE, C_GREEN, true, F20);
    lv_display_set_theme(disp, th);
    s_scr = lv_obj_create(NULL);
    lv_obj_set_style_bg_color(s_scr, C_BG, 0);
    lv_obj_set_style_text_color(s_scr, C_TEXT, 0);
    lv_obj_set_style_text_font(s_scr, F20, 0);
    lv_obj_remove_flag(s_scr, LV_OBJ_FLAG_SCROLLABLE);
    build_topbar();

    s_tv = lv_tileview_create(s_scr);
    lv_obj_set_size(s_tv, UI_W, UI_H - UI_TOP_H - UI_DOTS_H);
    lv_obj_set_pos(s_tv, 0, UI_TOP_H);
    lv_obj_set_style_bg_opa(s_tv, LV_OPA_TRANSP, 0);
    lv_obj_set_scrollbar_mode(s_tv, LV_SCROLLBAR_MODE_OFF);
    for (int i = 0; i < PAGES; i++) {
        s_tiles[i] = lv_tileview_add_tile(s_tv, i, 0, (i > 0 ? LV_DIR_LEFT : 0) | (i < PAGES - 1 ? LV_DIR_RIGHT : 0));
        lv_obj_set_style_pad_hor(s_tiles[i], UI_PAD, 0);
        lv_obj_set_style_pad_top(s_tiles[i], 12, 0);
        lv_obj_set_style_pad_bottom(s_tiles[i], 4, 0);
        lv_obj_remove_flag(s_tiles[i], LV_OBJ_FLAG_SCROLLABLE);
    }
    lv_obj_add_event_cb(s_tv, tv_changed_cb, LV_EVENT_VALUE_CHANGED, NULL);
    lv_obj_add_event_cb(s_tv, tv_throw_cb, LV_EVENT_SCROLL_THROW_BEGIN, NULL);
    touch_filter_set_swipe_fn(swipe_page);

    lv_obj_t *dots = ui_flex(s_scr, LV_FLEX_FLOW_ROW, 10);
    lv_obj_set_flex_align(dots, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
    lv_obj_set_size(dots, 200, UI_DOTS_H);
    lv_obj_align(dots, LV_ALIGN_BOTTOM_MID, 0, 0);
    for (int i = 0; i < PAGES; i++) {
        s_dots[i] = lv_obj_create(dots);
        lv_obj_remove_style_all(s_dots[i]);
        lv_obj_set_size(s_dots[i], 10, 10);
        lv_obj_set_style_radius(s_dots[i], 5, 0);
        lv_obj_set_style_bg_opa(s_dots[i], LV_OPA_COVER, 0);
    }
    ui_page_diagram_build(s_tiles[0]); ui_build_yield();
    ui_page_measure_build(s_tiles[1]); ui_build_yield();
    ui_page_analyst_build(s_tiles[2]); ui_build_yield();
    ui_page_sensors_build(s_tiles[3]); ui_build_yield();
    ui_page_settings_build(s_tiles[4]);
    lv_tileview_set_tile(s_tv, s_tiles[0], LV_ANIM_OFF);
    tv_changed_cb(NULL);
    lv_screen_load(s_scr);
    lv_timer_create(tick_cb, 250, NULL);
    // Ensimmainen tick LVGL-tehtavassa (16 kB), ei mainissa (8 kB): tick + heltec-snapshot + snprintf ylivuotivat main-pinon.
    ESP_LOGI(TAG, "UI valmis (%d sivua)", PAGES);
}
