#include "ui_common.h"
#include <string.h>

lv_obj_t *ui_mk_card(lv_obj_t *parent, int x, int y, int w, int h)
{
    lv_obj_t *c = ui_card(parent);
    lv_obj_set_pos(c, x, y); lv_obj_set_size(c, w, h);
    lv_obj_set_style_pad_all(c, 14, 0);
    return c;
}
lv_obj_t *ui_mk_lbl(lv_obj_t *parent, const char *txt, const lv_font_t *f, lv_color_t c, int x, int y)
{
    lv_obj_t *l = ui_label(parent, txt, f, c);
    lv_obj_set_pos(l, x, y);
    return l;
}
void ui_set_text(lv_obj_t *l, const char *txt)
{
    const char *cur = lv_label_get_text(l);
    if (cur && !strcmp(cur, txt)) return;
    lv_label_set_text(l, txt);
}
void ui_set_color(lv_obj_t *l, lv_color_t c)
{
    lv_color_t cur = lv_obj_get_style_text_color(l, 0);
    if (lv_color_eq(cur, c)) return;
    lv_obj_set_style_text_color(l, c, 0);
}
