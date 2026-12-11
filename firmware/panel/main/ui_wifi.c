// WiFi-asetusnakyma (oma ruutu, fade-siirtyma)
#include "ui_common.h"
#include "wifi_mgr.h"
#include "app_state.h"
#include <string.h>
#include <stdio.h>

static lv_obj_t *s_scr, *s_list, *s_ta_ssid, *s_ta_pass, *s_kb, *s_status, *s_scan_lbl;
static char s_ssids[WIFI_SCAN_MAX][33];

static void back_cb(lv_event_t *e) { lv_screen_load_anim(ui_main_screen(), LV_SCREEN_LOAD_ANIM_FADE_IN, 180, 0, false); }
static void scan_cb(lv_event_t *e) { lv_label_set_text(s_scan_lbl, LV_SYMBOL_REFRESH "  Skannataan…"); wifi_mgr_scan_start(); }
static void forget_cb(lv_event_t *e) { wifi_mgr_forget(); lv_label_set_text(s_status, "Tallennettu verkko poistettu."); }
static void ap_cb(lv_event_t *e)
{
    lv_textarea_set_text(s_ta_ssid, lv_event_get_user_data(e));
    lv_textarea_set_text(s_ta_pass, "");
    lv_obj_remove_state(s_ta_ssid, LV_STATE_FOCUSED);
    lv_obj_add_state(s_ta_pass, LV_STATE_FOCUSED);
    lv_keyboard_set_textarea(s_kb, s_ta_pass);
}
static void ta_focus_cb(lv_event_t *e) { lv_keyboard_set_textarea(s_kb, lv_event_get_target(e)); }
static void show_cb(lv_event_t *e) { lv_textarea_set_password_mode(s_ta_pass, !lv_obj_has_state(lv_event_get_target(e), LV_STATE_CHECKED)); }
static void connect_cb(lv_event_t *e)
{
    const char *ssid = lv_textarea_get_text(s_ta_ssid), *pass = lv_textarea_get_text(s_ta_pass);
    if (!ssid[0]) { lv_label_set_text(s_status, "Valitse tai kirjoita verkon nimi."); return; }
    if (pass[0] && strlen(pass) < 8) { lv_label_set_text(s_status, "Salasanassa on oltava vähintään 8 merkkiä."); return; }
    wifi_mgr_connect(ssid, pass);
    lv_label_set_text_fmt(s_status, "Yhdistetään verkkoon %s…", ssid);
}
static void kb_cb(lv_event_t *e)
{
    lv_event_code_t c = lv_event_get_code(e);
    if (c == LV_EVENT_VALUE_CHANGED) ui_be_click();
    else if (c == LV_EVENT_READY) connect_cb(e);
}

static lv_obj_t *field(lv_obj_t *p, const char *label, int y, int w, lv_obj_t **ta)
{
    ui_label(p, label, F16, C_DIM);
    lv_obj_set_pos(lv_obj_get_child(p, -1), 0, y);
    *ta = lv_textarea_create(p);
    lv_textarea_set_one_line(*ta, true);
    lv_obj_set_style_text_font(*ta, F20, 0);
    lv_obj_set_style_bg_color(*ta, C_CARD2, 0);
    lv_obj_set_style_text_color(*ta, C_TEXT, 0);
    lv_obj_set_style_border_color(*ta, C_BORDER, 0);
    lv_obj_set_style_border_color(*ta, C_BLUE, LV_STATE_FOCUSED);
    lv_obj_set_style_radius(*ta, 12, 0);
    lv_obj_set_size(*ta, w, 52);
    lv_obj_set_pos(*ta, 0, y + 22);
    lv_obj_add_event_cb(*ta, ta_focus_cb, LV_EVENT_FOCUSED, NULL);
    return *ta;
}

static void build(void)
{
    s_scr = lv_obj_create(NULL);
    lv_obj_set_style_bg_color(s_scr, C_BG, 0);
    lv_obj_set_style_text_color(s_scr, C_TEXT, 0);
    lv_obj_set_style_text_font(s_scr, F20, 0);
    lv_obj_remove_flag(s_scr, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_t *b = ui_btn(s_scr, LV_SYMBOL_LEFT "  Takaisin", F20, C_CARD2, back_cb, NULL);
    lv_obj_set_size(b, 170, 52); lv_obj_set_pos(b, UI_PAD, 14);
    lv_obj_t *t = ui_label(s_scr, "WiFi-asetukset", F32, C_TEXT);
    lv_obj_set_pos(t, UI_PAD + 190, 20);
    b = ui_btn(s_scr, LV_SYMBOL_REFRESH "  Skannaa", F20, C_CARD2, scan_cb, NULL);
    lv_obj_set_size(b, 200, 52); lv_obj_align(b, LV_ALIGN_TOP_RIGHT, -UI_PAD - 216, 14);
    s_scan_lbl = ui_btn_label(b);
    b = ui_btn(s_scr, LV_SYMBOL_TRASH "  Unohda", F20, C_CARD2, forget_cb, NULL);
    lv_obj_set_size(b, 200, 52); lv_obj_align(b, LV_ALIGN_TOP_RIGHT, -UI_PAD, 14);

    s_list = lv_list_create(s_scr);
    lv_obj_set_pos(s_list, UI_PAD, 80); lv_obj_set_size(s_list, 460, 250);
    lv_obj_set_style_bg_color(s_list, C_CARD, 0);
    lv_obj_set_style_border_color(s_list, C_BORDER, 0);
    lv_obj_set_style_radius(s_list, UI_R_CARD, 0);
    lv_obj_set_style_pad_all(s_list, 8, 0);

    lv_obj_t *c = ui_card(s_scr);
    lv_obj_set_pos(c, UI_PAD + 460 + 16, 80); lv_obj_set_size(c, UI_W - 2 * UI_PAD - 460 - 16, 250);
    lv_obj_set_style_pad_all(c, 20, 0);
    field(c, "Verkon nimi (SSID)", 0, 470, &s_ta_ssid);
    lv_textarea_set_max_length(s_ta_ssid, 32);
    field(c, "Salasana", 82, 340, &s_ta_pass);
    lv_textarea_set_max_length(s_ta_pass, 64);
    lv_textarea_set_password_mode(s_ta_pass, true);
    lv_obj_t *cb = lv_checkbox_create(c);
    lv_checkbox_set_text(cb, "Näytä");
    lv_obj_set_pos(cb, 356, 116);
    lv_obj_add_event_cb(cb, show_cb, LV_EVENT_VALUE_CHANGED, NULL);
    b = ui_btn(c, LV_SYMBOL_OK "  Yhdistä", F20, C_BLUE, connect_cb, NULL);
    lv_obj_set_size(b, 170, 52); lv_obj_set_pos(b, 0, 166);
    s_status = ui_label(c, "Valitse verkko listasta.", F16, C_DIM);
    lv_label_set_long_mode(s_status, LV_LABEL_LONG_WRAP);
    lv_obj_set_width(s_status, 270);
    lv_obj_set_pos(s_status, 186, 170);

    s_kb = ui_keyboard(s_scr);
    lv_keyboard_set_textarea(s_kb, s_ta_ssid);
    lv_obj_add_event_cb(s_kb, kb_cb, LV_EVENT_ALL, NULL);
}

static void fill(const wifi_ap_t *aps, int n)
{
    lv_obj_clean(s_list);
    if (!n) { lv_obj_t *l = lv_list_add_text(s_list, "Ei verkkoja – skannaa uudelleen"); lv_obj_set_style_bg_opa(l, 0, 0); return; }
    for (int i = 0; i < n; i++) {
        strlcpy(s_ssids[i], aps[i].ssid, 33);
        char txt[80]; snprintf(txt, sizeof(txt), "%.32s   %d dBm%s", aps[i].ssid, aps[i].rssi, aps[i].secure ? "" : " · avoin");
        lv_obj_t *b = lv_list_add_button(s_list, aps[i].secure ? IC_LOCK : LV_SYMBOL_WIFI, txt);
        lv_obj_set_style_bg_color(b, C_CARD, 0);
        lv_obj_set_style_text_color(b, C_TEXT, 0);
        lv_obj_set_style_border_color(b, C_BORDER, 0);
        lv_obj_set_style_text_font(b, F20, 0);
        lv_obj_set_style_radius(b, 10, 0);
        ui_add_press_fx(b);
        lv_obj_add_event_cb(b, ap_cb, LV_EVENT_CLICKED, s_ssids[i]);
    }
}

void ui_wifi_open(void)
{
    if (!s_scr) build();
    lv_obj_clean(s_list);
    lv_obj_t *l = lv_list_add_text(s_list, "Skannataan…"); lv_obj_set_style_bg_opa(l, 0, 0);
    lv_screen_load_anim(s_scr, LV_SCREEN_LOAD_ANIM_FADE_IN, 180, 0, false);
    lv_label_set_text(s_scan_lbl, LV_SYMBOL_REFRESH "  Skannataan…");
    wifi_mgr_scan_start();
}

void ui_wifi_tick(void)
{
    if (!s_scr || lv_screen_active() != s_scr) return;
    wifi_ap_t aps[WIFI_SCAN_MAX]; int n;
    if (wifi_mgr_scan_results(aps, &n)) { fill(aps, n); lv_label_set_text(s_scan_lbl, LV_SYMBOL_REFRESH "  Skannaa"); }
    app_state_t st; app_state_get(&st);
    static int last = -1;
    if ((int)st.wifi != last) {
        last = st.wifi;
        if (st.wifi == WIFI_ST_CONNECTED) lv_label_set_text_fmt(s_status, "Yhdistetty: %s · IP %s. Tallennettu.", st.ssid, st.ip);
        else if (st.wifi == WIFI_ST_FAILED) lv_label_set_text(s_status, "Yhdistäminen epäonnistui. Tarkista salasana.");
    }
}
