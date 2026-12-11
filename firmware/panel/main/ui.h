#pragma once
#include "lvgl.h"
void ui_init(lv_display_t *disp);
int ui_current_page(void);
void ui_goto_page(int i);
