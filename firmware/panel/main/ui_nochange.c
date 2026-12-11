// v0.2.30 Ei turhia uudelleenpiirtoja: UI:n 250 ms ajastin asetti tekstit, tyylit, koot ja sijainnit
// joka kerta uudelleen, vaikka mikaan ei muuttunut -> LVGL mitatoi ja piirsi ison osan naytosta 4 kertaa
// sekunnissa (simulaattori: ~7 nayton alaa/s). Linkkerin --wrap ohjaa kutsut tanne: sama arvo -> ei mitaan.
#include <string.h>
#include <stdarg.h>
#include "lvgl.h"

void __real_lv_obj_set_local_style_prop(lv_obj_t *obj, lv_style_prop_t prop, lv_style_value_t value, lv_style_selector_t selector);
void __real_lv_label_set_text(lv_obj_t *obj, const char *text);

static bool is_color(lv_style_prop_t p)
{
    switch (p) {
    case LV_STYLE_ARC_COLOR: case LV_STYLE_BG_COLOR: case LV_STYLE_BG_GRAD_COLOR: case LV_STYLE_BORDER_COLOR:
    case LV_STYLE_DROP_SHADOW_COLOR: case LV_STYLE_LINE_COLOR: case LV_STYLE_OUTLINE_COLOR: case LV_STYLE_SHADOW_COLOR:
    case LV_STYLE_TEXT_COLOR: case LV_STYLE_TEXT_OUTLINE_STROKE_COLOR: case LV_STYLE_BG_IMAGE_RECOLOR:
    case LV_STYLE_IMAGE_RECOLOR: case LV_STYLE_RECOLOR:
        return true;
    default:
        return false;
    }
}

void __wrap_lv_obj_set_local_style_prop(lv_obj_t *obj, lv_style_prop_t prop, lv_style_value_t value, lv_style_selector_t selector)
{
    lv_style_value_t cur;
    if (obj && lv_obj_get_local_style_prop(obj, prop, &cur, selector) == LV_STYLE_RES_FOUND) {
        if (is_color(prop) ? lv_color_eq(cur.color, value.color) : cur.num == value.num) return;
    }
    __real_lv_obj_set_local_style_prop(obj, prop, value, selector);
}

void __wrap_lv_label_set_text(lv_obj_t *obj, const char *text)
{
    if (obj && text) {
        const char *cur = lv_label_get_text(obj);
        if (cur && cur != text && !strcmp(cur, text)) return;
    }
    __real_lv_label_set_text(obj, text);
}

void __wrap_lv_label_set_text_fmt(lv_obj_t *obj, const char *fmt, ...)
{
    char b[192];
    va_list a; va_start(a, fmt);
    int n = lv_vsnprintf(b, sizeof(b), fmt, a);
    va_end(a);
    if (n >= 0 && n < (int)sizeof(b)) { __wrap_lv_label_set_text(obj, b); return; }
    char *h = lv_malloc((size_t)(n > 0 ? n : 0) + 1);
    if (!h) return;
    va_start(a, fmt); lv_vsnprintf(h, (size_t)n + 1, fmt, a); va_end(a);
    __wrap_lv_label_set_text(obj, h);
    lv_free(h);
}
