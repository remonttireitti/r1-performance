// Teema ja apuwidgetit (LVGL 9)
#include "ui_common.h"
#include "touch_filter.h"
#include <string.h>
#include <stdio.h>
#include <stdlib.h>

static lv_style_t st_card, st_btn, st_btn_pr, st_round_pr;
static lv_style_transition_dsc_t s_tr;

void ui_theme_init(void)
{
    static const lv_style_prop_t props[] = {LV_STYLE_TRANSFORM_WIDTH, LV_STYLE_TRANSFORM_HEIGHT, LV_STYLE_BG_COLOR, 0};
    lv_style_transition_dsc_init(&s_tr, props, lv_anim_path_ease_out, 150, 0, NULL);

    lv_style_init(&st_card);
    lv_style_set_bg_color(&st_card, C_CARD);
    lv_style_set_bg_opa(&st_card, LV_OPA_COVER);
    lv_style_set_border_color(&st_card, C_BORDER);
    lv_style_set_border_width(&st_card, 1);
    lv_style_set_radius(&st_card, UI_R_CARD);
    lv_style_set_pad_all(&st_card, UI_PAD);
    lv_style_set_text_color(&st_card, C_TEXT);
    lv_style_set_shadow_width(&st_card, 0);

    lv_style_init(&st_btn);
    lv_style_set_radius(&st_btn, UI_R_BTN);
    lv_style_set_shadow_width(&st_btn, 0);
    lv_style_set_border_width(&st_btn, 0);
    lv_style_set_text_color(&st_btn, C_TEXT);
    lv_style_set_pad_hor(&st_btn, 20);
    lv_style_set_pad_ver(&st_btn, 12);
    lv_style_set_transition(&st_btn, &s_tr);

    lv_style_init(&st_btn_pr);
    lv_style_set_transform_width(&st_btn_pr, -3);
    lv_style_set_transform_height(&st_btn_pr, -3);
    lv_style_set_bg_opa(&st_btn_pr, LV_OPA_80);

    lv_style_init(&st_round_pr);
    lv_style_set_transform_width(&st_round_pr, -4);
    lv_style_set_transform_height(&st_round_pr, -4);
}

static void click_cb(lv_event_t *e) { ui_be_click(); }

void ui_add_press_fx(lv_obj_t *o)
{
    ui_tap_guard(o);   // v0.2.4: CLICKED vain aidosta napautuksesta (ennen muita kasittelijoita)
    lv_obj_add_style(o, &st_btn_pr, LV_STATE_PRESSED);
    lv_obj_set_style_transition(o, &s_tr, 0);
    lv_obj_add_event_cb(o, click_cb, LV_EVENT_PRESSED, NULL);
}

lv_obj_t *ui_card(lv_obj_t *parent)
{
    lv_obj_t *c = lv_obj_create(parent);
    lv_obj_remove_style_all(c);
    lv_obj_add_style(c, &st_card, 0);
    lv_obj_remove_flag(c, LV_OBJ_FLAG_SCROLLABLE);
    return c;
}

lv_obj_t *ui_flex(lv_obj_t *parent, lv_flex_flow_t flow, int gap)
{
    lv_obj_t *c = lv_obj_create(parent);
    lv_obj_remove_style_all(c);
    lv_obj_set_flex_flow(c, flow);
    lv_obj_set_style_pad_row(c, gap, 0);
    lv_obj_set_style_pad_column(c, gap, 0);
    lv_obj_set_size(c, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
    lv_obj_remove_flag(c, LV_OBJ_FLAG_SCROLLABLE);
    return c;
}

lv_obj_t *ui_label(lv_obj_t *parent, const char *txt, const lv_font_t *f, lv_color_t col)
{
    lv_obj_t *l = lv_label_create(parent);
    lv_label_set_text(l, txt ? txt : "");
    lv_obj_set_style_text_font(l, f, 0);
    lv_obj_set_style_text_color(l, col, 0);
    return l;
}

lv_obj_t *ui_btn(lv_obj_t *parent, const char *txt, const lv_font_t *f, lv_color_t bg, lv_event_cb_t cb, void *ud)
{
    lv_obj_t *b = lv_button_create(parent);
    ui_tap_guard(b);   // v0.2.4: ensimmainen CLICKED-kasittelija
    lv_obj_add_style(b, &st_btn, 0);
    lv_obj_set_style_bg_color(b, bg, 0);
    lv_obj_set_style_bg_color(b, lv_color_darken(bg, 40), LV_STATE_PRESSED);
    lv_obj_set_style_bg_color(b, C_CARD2, LV_STATE_DISABLED);
    lv_obj_set_style_text_color(b, C_FAINT, LV_STATE_DISABLED);
    lv_obj_add_style(b, &st_btn_pr, LV_STATE_PRESSED);
    if (txt) {
        lv_obj_t *l = lv_label_create(b);
        lv_label_set_text(l, txt);
        lv_obj_set_style_text_font(l, f, 0);
        lv_obj_set_style_text_align(l, LV_TEXT_ALIGN_CENTER, 0);
        lv_obj_center(l);
    }
    if (cb) lv_obj_add_event_cb(b, cb, LV_EVENT_CLICKED, ud);
    lv_obj_add_event_cb(b, click_cb, LV_EVENT_PRESSED, NULL);
    return b;
}

lv_obj_t *ui_btn_label(lv_obj_t *btn) { return lv_obj_get_child(btn, 0); }

lv_color_t ui_state_color(int s)
{
    switch (s) {
    case 0: return C_GREEN;               // Valvonta pois
    case 1: case 3: return C_ORANGE;      // kytkeytyy / tuloviive
    case 2: return C_RED;                 // v0.2.14: Valvonta aktiivinen = punainen
    default: return C_RED;
    }
}

// ---------- toast ----------
void ui_toast(const char *txt, lv_color_t col)
{
    lv_obj_t *t = lv_obj_create(lv_layer_top());
    lv_obj_remove_style_all(t);
    // v0.2.3: ilmoitus ei saa niella kosketuksia (lv_obj on oletuksena CLICKABLE -> 2,8 s 'kuollut' alue)
    lv_obj_remove_flag(t, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_remove_flag(t, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_add_flag(t, LV_OBJ_FLAG_EVENT_BUBBLE);
    lv_obj_set_style_bg_color(t, C_CARD2, 0);
    lv_obj_set_style_bg_opa(t, LV_OPA_COVER, 0);
    lv_obj_set_style_radius(t, 14, 0);
    lv_obj_set_style_border_side(t, LV_BORDER_SIDE_LEFT, 0);
    lv_obj_set_style_border_width(t, 6, 0);
    lv_obj_set_style_border_color(t, col, 0);
    lv_obj_set_style_pad_hor(t, 24, 0);
    lv_obj_set_style_pad_ver(t, 14, 0);
    lv_obj_set_size(t, LV_SIZE_CONTENT, LV_SIZE_CONTENT);
    lv_obj_t *l = ui_label(t, txt, F20, C_TEXT);
    lv_obj_center(l);
    lv_obj_align(t, LV_ALIGN_BOTTOM_MID, 0, -UI_DOTS_H - 16);
    lv_obj_fade_in(t, 180, 0);
    lv_obj_fade_out(t, 300, 2400);
    lv_obj_delete_delayed(t, 2800);
}

// ---------- odota-spinneri ----------
static lv_obj_t *s_busy;
void ui_busy_show(const char *msg)
{
    if (s_busy) return;
    s_busy = lv_obj_create(lv_layer_top());
    lv_obj_remove_style_all(s_busy);
    lv_obj_set_size(s_busy, UI_W, UI_H);
    lv_obj_set_style_bg_color(s_busy, lv_color_black(), 0);
    lv_obj_set_style_bg_opa(s_busy, LV_OPA_60, 0);
    lv_obj_add_flag(s_busy, LV_OBJ_FLAG_CLICKABLE);          // nielee kosketukset laskennan ajan
    lv_obj_t *c = ui_card(s_busy);
    lv_obj_set_size(c, 360, 200);
    lv_obj_center(c);
    lv_obj_t *sp = lv_spinner_create(c);
    lv_spinner_set_anim_params(sp, 1000, 270);
    lv_obj_set_size(sp, 72, 72);
    lv_obj_set_style_arc_width(sp, 8, 0);
    lv_obj_set_style_arc_width(sp, 8, LV_PART_INDICATOR);
    lv_obj_set_style_arc_color(sp, C_CARD2, 0);
    lv_obj_set_style_arc_color(sp, C_BLUE, LV_PART_INDICATOR);
    lv_obj_align(sp, LV_ALIGN_TOP_MID, 0, 10);
    lv_obj_t *l = ui_label(c, msg, F20, C_TEXT);
    lv_obj_align(l, LV_ALIGN_BOTTOM_MID, 0, -8);
}
void ui_busy_hide(void)
{
    if (!s_busy) return;
    lv_obj_delete_async(s_busy);
    s_busy = NULL;
}

// ---------- modaali ----------
static void modal_bg_del(lv_obj_t *bg) { lv_obj_delete_async(bg); }

lv_obj_t *ui_modal(const char *icon, const char *title, const char *text, int w)
{
    lv_obj_t *bg = lv_obj_create(lv_layer_top());
    lv_obj_remove_style_all(bg);
    lv_obj_set_size(bg, UI_W, UI_H);
    lv_obj_set_style_bg_color(bg, lv_color_black(), 0);
    lv_obj_set_style_bg_opa(bg, LV_OPA_70, 0);
    lv_obj_add_flag(bg, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_remove_flag(bg, LV_OBJ_FLAG_SCROLLABLE);
    lv_obj_fade_in(bg, 160, 0);
    lv_obj_t *p = ui_card(bg);
    lv_obj_set_width(p, w);
    lv_obj_set_height(p, LV_SIZE_CONTENT);
    lv_obj_set_style_bg_color(p, C_CARD, 0);
    lv_obj_set_style_pad_all(p, 32, 0);
    lv_obj_set_flex_flow(p, LV_FLEX_FLOW_COLUMN);
    lv_obj_set_flex_align(p, LV_FLEX_ALIGN_START, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
    lv_obj_set_style_pad_row(p, 14, 0);
    lv_obj_center(p);
    if (icon) ui_label(p, icon, F48, C_DIM);
    if (title) ui_label(p, title, F32, C_TEXT);
    if (text) {
        lv_obj_t *l = ui_label(p, text, F20, C_DIM);
        lv_label_set_long_mode(l, LV_LABEL_LONG_WRAP);
        lv_obj_set_width(l, lv_pct(100));
        lv_obj_set_style_text_align(l, LV_TEXT_ALIGN_CENTER, 0);
    }
    return p;
}

void ui_modal_close(lv_obj_t *panel) { if (panel) modal_bg_del(lv_obj_get_parent(panel)); }

lv_obj_t *ui_modal_btnrow(lv_obj_t *p)
{
    lv_obj_t *r = ui_flex(p, LV_FLEX_FLOW_ROW, 16);
    lv_obj_set_width(r, lv_pct(100));
    lv_obj_set_flex_align(r, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
    lv_obj_set_style_pad_top(r, 10, 0);
    return r;
}

typedef struct { ui_confirm_cb cb; void *ctx; lv_obj_t *panel; } confirm_t;
static void confirm_ok(lv_event_t *e)
{
    confirm_t *c = lv_event_get_user_data(e);
    ui_modal_close(c->panel);
    if (c->cb) c->cb(c->ctx);
    free(c);
}
static void confirm_cancel(lv_event_t *e)
{
    confirm_t *c = lv_event_get_user_data(e);
    ui_modal_close(c->panel);
    free(c);
}

void ui_confirm(const char *icon, const char *title, const char *text, const char *ok_txt, lv_color_t ok_col,
                ui_confirm_cb cb, void *ctx)
{
    confirm_t *c = calloc(1, sizeof(*c));
    c->cb = cb; c->ctx = ctx;
    c->panel = ui_modal(icon, title, text, 560);
    lv_obj_t *r = ui_modal_btnrow(c->panel);
    lv_obj_t *b = ui_btn(r, "Peruuta", F24, C_CARD2, confirm_cancel, c);
    lv_obj_set_size(b, 220, 64);
    b = ui_btn(r, ok_txt, F24, ok_col, confirm_ok, c);
    lv_obj_set_size(b, 220, 64);
}

// ---------- tekstinsyotto (suomalainen nappaimisto) ----------
static const char *const kb_lc[] = {
    "1#", "q", "w", "e", "r", "t", "y", "u", "i", "o", "p", "å", LV_SYMBOL_BACKSPACE, "\n",
    "ABC", "a", "s", "d", "f", "g", "h", "j", "k", "l", "ö", "ä", LV_SYMBOL_NEW_LINE, "\n",
    "_", "-", "z", "x", "c", "v", "b", "n", "m", ".", ",", ":", "\n",
    LV_SYMBOL_KEYBOARD, LV_SYMBOL_LEFT, " ", LV_SYMBOL_RIGHT, LV_SYMBOL_OK, ""};
static const char *const kb_uc[] = {
    "1#", "Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P", "Å", LV_SYMBOL_BACKSPACE, "\n",
    "abc", "A", "S", "D", "F", "G", "H", "J", "K", "L", "Ö", "Ä", LV_SYMBOL_NEW_LINE, "\n",
    "_", "-", "Z", "X", "C", "V", "B", "N", "M", ".", ",", ":", "\n",
    LV_SYMBOL_KEYBOARD, LV_SYMBOL_LEFT, " ", LV_SYMBOL_RIGHT, LV_SYMBOL_OK, ""};
#define K4 (LV_BUTTONMATRIX_CTRL_POPOVER | 4)
#define KF(w) (LV_KEYBOARD_CTRL_BUTTON_FLAGS | (w))
static const lv_buttonmatrix_ctrl_t kb_ctrl[] = {
    KF(5), K4, K4, K4, K4, K4, K4, K4, K4, K4, K4, K4, KF(6),
    KF(5), K4, K4, K4, K4, K4, K4, K4, K4, K4, K4, K4, KF(6),
    4, 4, K4, K4, K4, K4, K4, K4, K4, 4, 4, 4,
    KF(3), KF(3), 12, KF(3), KF(4)};

lv_obj_t *ui_keyboard(lv_obj_t *parent)
{
    lv_obj_t *kb = lv_keyboard_create(parent);
    lv_keyboard_set_map(kb, LV_KEYBOARD_MODE_TEXT_LOWER, kb_lc, kb_ctrl);
    lv_keyboard_set_map(kb, LV_KEYBOARD_MODE_TEXT_UPPER, kb_uc, kb_ctrl);
    lv_obj_set_size(kb, UI_W, 260);
    lv_obj_set_style_text_font(kb, F24, 0);
    lv_obj_set_style_bg_color(kb, C_BG, 0);
    lv_obj_set_style_border_width(kb, 0, 0);
    lv_obj_set_style_pad_all(kb, 8, 0);
    lv_obj_set_style_pad_gap(kb, 8, 0);
    lv_obj_set_style_bg_color(kb, C_CARD2, LV_PART_ITEMS);
    lv_obj_set_style_text_color(kb, C_TEXT, LV_PART_ITEMS);
    lv_obj_set_style_radius(kb, 10, LV_PART_ITEMS);
    lv_obj_set_style_border_width(kb, 0, LV_PART_ITEMS);
    lv_obj_set_style_shadow_width(kb, 0, LV_PART_ITEMS);
    lv_obj_set_style_bg_color(kb, C_BORDER, LV_PART_ITEMS | LV_STATE_CHECKED);
    lv_obj_set_style_bg_color(kb, C_BLUE, LV_PART_ITEMS | LV_STATE_PRESSED);
    lv_obj_align(kb, LV_ALIGN_BOTTOM_MID, 0, 0);
    return kb;
}

typedef struct { ui_text_cb cb; void *ctx; lv_obj_t *bg, *ta; } textin_t;
static void textin_done(textin_t *t, bool ok)
{
    char buf[168];   // v0.2.17: myos paivitysosoite
    strlcpy(buf, lv_textarea_get_text(t->ta), sizeof(buf));
    lv_obj_delete_async(t->bg);
    if (ok && t->cb) t->cb(buf, t->ctx);
    free(t);
}
static void textin_kb_cb(lv_event_t *e)
{
    textin_t *t = lv_event_get_user_data(e);
    lv_event_code_t c = lv_event_get_code(e);
    if (c == LV_EVENT_VALUE_CHANGED) ui_be_click();
    else if (c == LV_EVENT_READY) textin_done(t, true);
    else if (c == LV_EVENT_CANCEL) textin_done(t, false);
}
static void textin_cancel(lv_event_t *e) { textin_done(lv_event_get_user_data(e), false); }
static void textin_ok(lv_event_t *e) { textin_done(lv_event_get_user_data(e), true); }

void ui_text_input(const char *title, const char *initial, int max_len, ui_text_cb cb, void *ctx)
{
    ui_text_input_ex(title, initial, max_len, false, cb, ctx);
}

void ui_text_input_ex(const char *title, const char *initial, int max_len, bool password, ui_text_cb cb, void *ctx)
{
    textin_t *t = calloc(1, sizeof(*t));
    t->cb = cb; t->ctx = ctx;
    t->bg = lv_obj_create(lv_layer_top());
    lv_obj_remove_style_all(t->bg);
    lv_obj_set_size(t->bg, UI_W, UI_H);
    lv_obj_set_style_bg_color(t->bg, C_BG, 0);
    lv_obj_set_style_bg_opa(t->bg, LV_OPA_COVER, 0);
    lv_obj_add_flag(t->bg, LV_OBJ_FLAG_CLICKABLE);
    lv_obj_fade_in(t->bg, 160, 0);
    lv_obj_t *h = ui_label(t->bg, title, F32, C_TEXT);
    lv_obj_set_pos(h, UI_PAD, 28);
    lv_obj_t *b = ui_btn(t->bg, "Peruuta", F20, C_CARD2, textin_cancel, t);
    lv_obj_set_size(b, 160, 56); lv_obj_set_pos(b, UI_W - UI_PAD - 160 - 16 - 160, 20);
    b = ui_btn(t->bg, LV_SYMBOL_OK " Valmis", F20, C_BLUE, textin_ok, t);
    lv_obj_set_size(b, 160, 56); lv_obj_set_pos(b, UI_W - UI_PAD - 160, 20);
    t->ta = lv_textarea_create(t->bg);
    lv_textarea_set_one_line(t->ta, true);
    lv_textarea_set_max_length(t->ta, max_len);
    lv_textarea_set_text(t->ta, initial ? initial : "");
    lv_obj_set_style_text_font(t->ta, F32, 0);
    lv_obj_set_style_bg_color(t->ta, C_CARD, 0);
    lv_obj_set_style_text_color(t->ta, C_TEXT, 0);
    lv_obj_set_style_border_color(t->ta, C_BLUE, LV_STATE_FOCUSED);
    lv_obj_set_style_border_color(t->ta, C_BORDER, 0);
    lv_obj_set_style_radius(t->ta, 14, 0);
    lv_obj_set_style_pad_all(t->ta, 18, 0);
    lv_obj_set_size(t->ta, UI_W - 2 * UI_PAD, 84);
    lv_obj_set_pos(t->ta, UI_PAD, 110);
    if (password) lv_textarea_set_password_mode(t->ta, true);
    lv_obj_add_state(t->ta, LV_STATE_FOCUSED);
    lv_obj_t *kb = ui_keyboard(t->bg);
    lv_keyboard_set_textarea(kb, t->ta);
    lv_obj_add_event_cb(kb, textin_kb_cb, LV_EVENT_ALL, t);
}

// ---------- otsikko, askellin, valintapalkki ----------
lv_obj_t *ui_section_title(lv_obj_t *parent, const char *icon, const char *txt, const char *sub)
{
    lv_obj_t *col = ui_flex(parent, LV_FLEX_FLOW_COLUMN, 4);
    lv_obj_set_width(col, lv_pct(100));
    lv_obj_t *row = ui_flex(col, LV_FLEX_FLOW_ROW, 14);
    lv_obj_set_flex_align(row, LV_FLEX_ALIGN_START, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
    if (icon) ui_label(row, icon, F24, C_DIM);
    ui_label(row, txt, F32, C_TEXT);
    if (sub) {
        lv_obj_t *l = ui_label(col, sub, F16, C_DIM);
        lv_label_set_long_mode(l, LV_LABEL_LONG_WRAP);
        lv_obj_set_width(l, lv_pct(100));
    }
    return col;
}

typedef struct {
    void *ptr; stv_type_t t; int min, max, step; stf_fmt_t fmt; void (*on_change)(void); lv_obj_t *val;
} stepper_t;

static int st_get(stepper_t *s)
{
    switch (s->t) {
    case STV_U16: return *(uint16_t *)s->ptr;
    case STV_I16: return *(int16_t *)s->ptr;
    default: return (int)(*(float *)s->ptr * 100.0f + (*(float *)s->ptr >= 0 ? 0.5f : -0.5f));
    }
}
static void st_set(stepper_t *s, int v)
{
    switch (s->t) {
    case STV_U16: *(uint16_t *)s->ptr = v; break;
    case STV_I16: *(int16_t *)s->ptr = v; break;
    default: *(float *)s->ptr = v / 100.0f; break;
    }
}
static void st_show(stepper_t *s)
{
    int v = st_get(s);
    char b[32];
    switch (s->fmt) {
    case STF_SEC:
        if (v >= 120 && v % 60 == 0) snprintf(b, sizeof(b), "%d min", v / 60);
        else if (v >= 60) snprintf(b, sizeof(b), "%d:%02d min", v / 60, v % 60);
        else snprintf(b, sizeof(b), "%d s", v);
        break;
    case STF_MIN: snprintf(b, sizeof(b), "%d min", v); break;
    case STF_MIN_OFF: if (v <= 0) snprintf(b, sizeof(b), "Pois"); else snprintf(b, sizeof(b), "%d min", v); break;
    case STF_MIN_SIGNED: snprintf(b, sizeof(b), v == 0 ? "±0 min" : "%+d min", v); break;
    case STF_CLOCK_OPT:
        if (v < 0) snprintf(b, sizeof(b), "Ei");
        else snprintf(b, sizeof(b), "%02d:%02d", v / 60, v % 60);
        break;
    case STF_COORD:
        snprintf(b, sizeof(b), "%s%d.%02d°", v < 0 ? "-" : "", abs(v) / 100, abs(v) % 100);
        break;
    case STF_TIMES: snprintf(b, sizeof(b), "%d kertaa", v); break;
    case STF_NEG_DB: snprintf(b, sizeof(b), "-%d dB", v); break;
    case STF_MS: snprintf(b, sizeof(b), "%d ms", v); break;
    case STF_SPL_DB: snprintf(b, sizeof(b), "%d dB", v); break;   // v0.2.28 arvo = -dBFS, naytto dB
    }
    lv_label_set_text(s->val, b);
}
static void st_btn_cb(lv_event_t *e)
{
    stepper_t *s = lv_obj_get_user_data(lv_obj_get_parent(lv_event_get_target(e)));
    int dir = (int)(intptr_t)lv_event_get_user_data(e);
    if (s->fmt == STF_SPL_DB) dir = -dir;   // + = suurempi dB = pienempi -dBFS-arvo
    int v = st_get(s) + dir * s->step;
    if (s->fmt == STF_CLOCK_OPT) {      // -1 (ei) <-> 0..1425
        int cur = st_get(s);
        if (cur < 0 && dir > 0) v = s->min < 0 ? 18 * 60 : s->min;
        else if (cur >= 0 && v < 0) v = -1;
        if (v > s->max) v = -1;
    }
    if (v < s->min) v = s->min;
    if (v > s->max) v = s->max;
    st_set(s, v);
    st_show(s);
    if (s->on_change) s->on_change();
}
static void st_del_cb(lv_event_t *e) { free(lv_event_get_user_data(e)); }

lv_obj_t *ui_stepper(lv_obj_t *parent, const char *label, const char *hint, void *ptr, stv_type_t t,
                     int min, int max, int step, stf_fmt_t fmt, void (*on_change)(void))
{
    stepper_t *s = calloc(1, sizeof(*s));
    *s = (stepper_t){ptr, t, min, max, step, fmt, on_change, NULL};
    lv_obj_t *row = ui_flex(parent, LV_FLEX_FLOW_ROW, 12);
    lv_obj_set_width(row, lv_pct(100));
    lv_obj_set_flex_align(row, LV_FLEX_ALIGN_SPACE_BETWEEN, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
    lv_obj_set_style_pad_ver(row, 10, 0);
    lv_obj_set_style_border_side(row, LV_BORDER_SIDE_BOTTOM, 0);
    lv_obj_set_style_border_width(row, 1, 0);
    lv_obj_set_style_border_color(row, C_BORDER, 0);
    lv_obj_t *col = ui_flex(row, LV_FLEX_FLOW_COLUMN, 2);
    lv_obj_set_flex_grow(col, 1);
    ui_label(col, label, F20, C_TEXT);
    if (hint) { lv_obj_t *h = ui_label(col, hint, F16, C_DIM); lv_label_set_long_mode(h, LV_LABEL_LONG_WRAP); lv_obj_set_width(h, 340); }
    lv_obj_t *ctl = ui_flex(row, LV_FLEX_FLOW_ROW, 10);
    lv_obj_set_flex_align(ctl, LV_FLEX_ALIGN_END, LV_FLEX_ALIGN_CENTER, LV_FLEX_ALIGN_CENTER);
    lv_obj_set_user_data(ctl, s);
    lv_obj_t *m = ui_btn(ctl, LV_SYMBOL_MINUS, F20, C_CARD2, NULL, NULL);
    lv_obj_set_size(m, 60, 56);
    lv_obj_add_event_cb(m, st_btn_cb, LV_EVENT_CLICKED, (void *)(intptr_t)-1);
    lv_obj_add_event_cb(m, st_btn_cb, LV_EVENT_LONG_PRESSED_REPEAT, (void *)(intptr_t)-1);
    s->val = ui_label(ctl, "", F24, C_TEXT);
    lv_obj_set_width(s->val, 130);
    lv_obj_set_style_text_align(s->val, LV_TEXT_ALIGN_CENTER, 0);
    lv_obj_t *p = ui_btn(ctl, LV_SYMBOL_PLUS, F20, C_CARD2, NULL, NULL);
    lv_obj_set_size(p, 60, 56);
    lv_obj_add_event_cb(p, st_btn_cb, LV_EVENT_CLICKED, (void *)(intptr_t)1);
    lv_obj_add_event_cb(p, st_btn_cb, LV_EVENT_LONG_PRESSED_REPEAT, (void *)(intptr_t)1);
    lv_obj_add_event_cb(row, st_del_cb, LV_EVENT_DELETE, s);
    st_show(s);
    return row;
}

static void seg_cb(lv_event_t *e)
{
    lv_obj_t *b = lv_event_get_current_target(e);
    ui_segmented_select(lv_obj_get_parent(b), lv_obj_get_index(b));
}

void ui_segmented_select(lv_obj_t *seg, int sel)
{
    uint32_t n = lv_obj_get_child_count(seg);
    for (uint32_t i = 0; i < n; i++) {
        lv_obj_t *b = lv_obj_get_child(seg, i);
        bool on = (int)i == sel;
        lv_obj_set_style_bg_color(b, on ? C_BLUE : C_CARD2, 0);
        lv_obj_set_style_text_color(b, on ? lv_color_white() : C_DIM, 0);
    }
}

lv_obj_t *ui_segmented(lv_obj_t *parent, const char **items, int n, int sel, lv_event_cb_t cb, int item_w)
{
    lv_obj_t *seg = ui_flex(parent, LV_FLEX_FLOW_ROW, 6);
    lv_obj_set_style_bg_color(seg, C_BG, 0);
    lv_obj_set_style_bg_opa(seg, LV_OPA_COVER, 0);
    lv_obj_set_style_radius(seg, 16, 0);
    lv_obj_set_style_pad_all(seg, 6, 0);
    for (int i = 0; i < n; i++) {
        lv_obj_t *b = ui_btn(seg, items[i], F20, C_CARD2, NULL, NULL);
        lv_obj_set_size(b, item_w, 52);
        lv_obj_set_style_radius(b, 12, 0);
        lv_obj_add_event_cb(b, seg_cb, LV_EVENT_CLICKED, NULL);
        if (cb) lv_obj_add_event_cb(b, cb, LV_EVENT_CLICKED, (void *)(intptr_t)i);
    }
    ui_segmented_select(seg, sel);
    return seg;
}

