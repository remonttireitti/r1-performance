#pragma once
// Yhteiset UI-maaritykset: teema, fontit, apuwidgetit, PIN-nappaimisto, modaalit.
#include "lvgl.h"
#include <stdbool.h>
#include <stdint.h>
#include "icons.h"
#ifdef ESP_PLATFORM
#include "esp_log.h"
#else
#include <stdio.h>
#define ESP_LOGI(tag, fmt, ...) printf("I %s: " fmt "\n", tag, ##__VA_ARGS__)
#define ESP_LOGW ESP_LOGI
#define ESP_LOGE ESP_LOGI
#endif

LV_FONT_DECLARE(font_inter_16);
LV_FONT_DECLARE(font_inter_20);
LV_FONT_DECLARE(font_inter_24);
LV_FONT_DECLARE(font_inter_32);
LV_FONT_DECLARE(font_inter_48);
LV_FONT_DECLARE(font_inter_88);
#define F16 (&font_inter_16)
#define F20 (&font_inter_20)
#define F24 (&font_inter_24)
#define F32 (&font_inter_32)
#define F48 (&font_inter_48)
#define F88 (&font_inter_88)

// Paletti (tumma teema)
#define C_BG       lv_color_hex(0x0F1419)
#define C_CARD     lv_color_hex(0x1A2129)
#define C_CARD2    lv_color_hex(0x222B35)
#define C_BORDER   lv_color_hex(0x2A3440)
#define C_TEXT     lv_color_hex(0xE6EAEF)
#define C_DIM      lv_color_hex(0x8B97A6)
#define C_FAINT    lv_color_hex(0x5B6675)
#define C_GREEN    lv_color_hex(0x22C55E)
#define C_BLUE     lv_color_hex(0x3B82F6)
#define C_ORANGE   lv_color_hex(0xF59E0B)
#define C_RED      lv_color_hex(0xEF4444)
#define C_RED_BG   lv_color_hex(0x5A1A1A)
#define C_AMBER_BG lv_color_hex(0x3A2D10)

#define UI_W 1024
#define UI_H 600
#define UI_TOP_H 64
#define UI_DOTS_H 36
#define UI_PAD 24
#define UI_R_CARD 18
#define UI_R_BTN 14

// teema / apurit
void ui_theme_init(void);
lv_obj_t *ui_card(lv_obj_t *parent);
lv_obj_t *ui_label(lv_obj_t *parent, const char *txt, const lv_font_t *f, lv_color_t col);
lv_obj_t *ui_btn(lv_obj_t *parent, const char *txt, const lv_font_t *f, lv_color_t bg, lv_event_cb_t cb, void *ud);
lv_obj_t *ui_btn_label(lv_obj_t *btn);
lv_obj_t *ui_flex(lv_obj_t *parent, lv_flex_flow_t flow, int gap);   // lapinakyva flex-sailio
void ui_add_press_fx(lv_obj_t *obj);          // tummennus + skaalaus + nappainaani
lv_color_t ui_state_color(int alarm_state);
void ui_toast(const char *txt, lv_color_t col);
lv_obj_t *ui_modal(const char *icon, const char *title, const char *text, int w);   // palauttaa paneelin
void ui_modal_close(lv_obj_t *panel);
lv_obj_t *ui_modal_btnrow(lv_obj_t *panel);
typedef void (*ui_confirm_cb)(void *ctx);
void ui_confirm(const char *icon, const char *title, const char *text, const char *ok_txt, lv_color_t ok_col,
                ui_confirm_cb cb, void *ctx);
typedef void (*ui_text_cb)(const char *text, void *ctx);
void ui_text_input(const char *title, const char *initial, int max_len, ui_text_cb cb, void *ctx);
void ui_text_input_ex(const char *title, const char *initial, int max_len, bool password, ui_text_cb cb, void *ctx);   // v0.2.9

// Askellin (- arvo +), muuttaa arvoa suoraan muistiin ja kutsuu on_change
typedef enum { STV_U16, STV_I16, STV_F32X100 } stv_type_t;
typedef enum { STF_SEC, STF_MIN, STF_MIN_SIGNED, STF_CLOCK_OPT, STF_COORD, STF_TIMES, STF_NEG_DB, STF_MS, STF_MIN_OFF, STF_SPL_DB } stf_fmt_t;
lv_obj_t *ui_stepper(lv_obj_t *parent, const char *label, const char *hint, void *ptr, stv_type_t t,
                     int min, int max, int step, stf_fmt_t fmt, void (*on_change)(void));
lv_obj_t *ui_section_title(lv_obj_t *parent, const char *icon, const char *txt, const char *sub);
lv_obj_t *ui_keyboard(lv_obj_t *parent);
lv_obj_t *ui_segmented(lv_obj_t *parent, const char **items, int n, int sel, lv_event_cb_t cb, int item_w);
void ui_segmented_select(lv_obj_t *seg, int sel);

// Taustaosat: ui_backend.c (laite) / sim (PC)
void ui_be_click(void);
void ui_be_restart(void);
// Koko ruudun "odota"-spinneri (estaa kosketukset)
void ui_busy_show(const char *msg);
void ui_busy_hide(void);

// sivut (v0.1)
void ui_page_diagram_build(lv_obj_t *tile);
void ui_page_diagram_tick(void);
void ui_page_measure_build(lv_obj_t *tile);
void ui_page_measure_tick(void);
void ui_page_analyst_build(lv_obj_t *tile);
void ui_page_analyst_tick(void);
void ui_page_sensors_build(lv_obj_t *tile);
void ui_page_sensors_tick(void);
void ui_page_sensors_hide_pw(void);   // sulje vaihepikkunäyttö, jos sivu vaihtuu
void ui_page_settings_build(lv_obj_t *tile);
void ui_page_settings_tick(void);
void ui_open_project_picker(void);        // Mittaus-sivun tallennusnappi, jos projektia ei ole
void ui_wifi_open(void);
void ui_wifi_tick(void);
lv_obj_t *ui_main_screen(void);

// v0.2.20: lyhyt vuoronanto UI:n rakentamisen aikana (task_wdt / IDLE0). Simulaattorissa ei mitaan.
#ifdef ESP_PLATFORM
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
static inline void ui_build_yield(void) { vTaskDelay(1); }
#else
static inline void ui_build_yield(void) {}
#endif

// Apurit sivuille (ui_pages_common.c)
lv_obj_t *ui_mk_card(lv_obj_t *parent, int x, int y, int w, int h);       // kortti absoluuttisessa sijainnissa (pad 14)
lv_obj_t *ui_mk_lbl(lv_obj_t *parent, const char *txt, const lv_font_t *f, lv_color_t c, int x, int y);
void ui_set_text(lv_obj_t *l, const char *txt);                           // vain jos muuttui
void ui_set_color(lv_obj_t *l, lv_color_t c);
