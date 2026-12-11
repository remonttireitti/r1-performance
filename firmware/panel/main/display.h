#pragma once
#include "esp_err.h"
#include "lvgl.h"
#include "driver/i2c_master.h"

esp_err_t display_init(lv_display_t **out_disp);
void display_backlight(int percent);
i2c_master_bus_handle_t board_i2c_bus(void);
const char *display_variant(void);
uint8_t display_touch_addr(void);   // 0 = ei loydetty
const char *display_i2c_scan_text(void);
