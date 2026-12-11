#include "display.h"
#include <string.h>
#include <stdio.h>
#include "board.h"
#include "lcd_init_cmds.h"
#include "esp_log.h"
#include "esp_check.h"
#include "esp_ldo_regulator.h"
#include "esp_lcd_mipi_dsi.h"
#include "esp_lcd_panel_ops.h"
#include "esp_lcd_panel_io.h"
#include "esp_lcd_jd9165.h"
#include "esp_lcd_touch_gt911.h"
#include "esp_lvgl_port.h"
#include "touch_filter.h"
#include "driver/ledc.h"
#include "esp_heap_caps.h"
#include "esp_timer.h"

static const char *TAG = "naytto";
static i2c_master_bus_handle_t s_i2c;
static uint8_t s_touch_addr;
#define SCAN_SZ 256
static char *s_scan_txt;   // v0.2.8: PSRAM (sisainen staattinen RAM ei kasva)
const char *display_i2c_scan_text(void) { return s_scan_txt ? s_scan_txt : ""; }

i2c_master_bus_handle_t board_i2c_bus(void) { return s_i2c; }
const char *display_variant(void) { return LCD_VARIANT_NAME; }
uint8_t display_touch_addr(void) { return s_touch_addr; }

// v0.2.30 diagnostiikka: DPI-kehykset (IRAM-keskeytys) ja LVGL-piirrot minuutissa -> nakyy, etta kuvavirta
// ja LVGL kayvat ja ettei joutokaytossa piirreta turhaan. Ensimmaiset 10 min joka minuutti, sitten tunnin valein.
extern volatile uint32_t lvgl_port_dpi_frames;
static volatile uint32_t s_renders, s_refr;
static void diag_ev(lv_event_t *e) { if (lv_event_get_code(e) == LV_EVENT_RENDER_START) s_renders++; else s_refr++; }
static void diag_tick(void *arg)
{
    static uint32_t lf, lr, lq, n;
    uint32_t f = lvgl_port_dpi_frames, r = s_renders, q = s_refr;
    n++;
    if (n <= 10 || n % 60 == 0)
        ESP_LOGI(TAG, "Naytto %lu min: %lu kehysta/min (%.1f Hz), LVGL-kierroksia %lu, piirtoja %lu", (unsigned long)n,
                 (unsigned long)(f - lf), (f - lf) / 60.0, (unsigned long)(q - lq), (unsigned long)(r - lr));
    lf = f; lr = r; lq = q;
}

void display_backlight(int percent)
{
    if (percent < 0) percent = 0;
    if (percent > 100) percent = 100;
    // v0.2.30: 100 % = taysi 1024 (jatkuva, ei PWM-katkoa); 25 kHz ei nay vilkkumisena eika kuulu
    ledc_set_duty(LEDC_LOW_SPEED_MODE, LEDC_CHANNEL_0, (1024 * percent) / 100);
    ledc_update_duty(LEDC_LOW_SPEED_MODE, LEDC_CHANNEL_0);
}

static void backlight_init(void)
{
    ledc_timer_config_t t = {
        .speed_mode = LEDC_LOW_SPEED_MODE, .duty_resolution = LEDC_TIMER_10_BIT,
        .timer_num = LEDC_TIMER_0, .freq_hz = 25000, .clk_cfg = LEDC_AUTO_CLK,
    };
    if (ledc_timer_config(&t) != ESP_OK) { t.freq_hz = 5000; ledc_timer_config(&t); }   // varalla vanha 5 kHz
    ESP_LOGI(TAG, "Taustavalo PWM %lu Hz", (unsigned long)t.freq_hz);
    ledc_channel_config_t c = {
        .gpio_num = LCD_BL_GPIO, .speed_mode = LEDC_LOW_SPEED_MODE, .channel = LEDC_CHANNEL_0,
        .timer_sel = LEDC_TIMER_0, .duty = 0, .hpoint = 0,
    };
    ledc_channel_config(&c);
}

static void i2c_scan(void)
{
    ESP_LOGI(TAG, "I2C-skannaus (SDA%d SCL%d):", I2C_SDA_GPIO, I2C_SCL_GPIO);
    int n = 0;
    for (uint8_t a = 0x08; a < 0x78; a++) {
        if (i2c_master_probe(s_i2c, a, 30) == ESP_OK) {
            const char *what = "tuntematon";
            switch (a) {
            case 0x18: what = "ES8311 audiokoodekki"; break;
            case 0x40: case 0x41: case 0x42: case 0x43: what = "ES7210 mikrofoni-ADC?"; break;
            case 0x36: what = "OV02C10 kamera (SCCB)?"; break;
            case 0x5D: what = "GT911 kosketus"; break;
            case 0x14: what = "GT911 kosketus (vara-osoite) tai RTC?"; break;
            case 0x32: what = "RX8025T/RX8130 RTC?"; break;
            case 0x51: what = "RTC (PCF85063/BM8563)?"; break;
            }
            ESP_LOGI(TAG, "  0x%02X  %s", a, what);
            if (!s_scan_txt) s_scan_txt = heap_caps_calloc(1, SCAN_SZ, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
            if (!s_scan_txt) continue;
            size_t L = strlen(s_scan_txt);
            snprintf(s_scan_txt + L, SCAN_SZ - L, "0x%02X %s\n", a, what);
            n++;
        }
    }
    ESP_LOGI(TAG, "I2C: %d laitetta", n);
}


// v0.2.4: GT911:n oma resoluutio (konfiguraatiorekisterit 0x8048..0x804B). Jos se eroaa paneelista,
// koordinaatit skaalataan -> ei x/y-siirtymaa tai venymaa.
static void gt911_resolution(esp_lcd_panel_io_handle_t tio, float *sx, float *sy)
{
    uint8_t b[4] = {0};
    *sx = *sy = 1.0f;
    if (esp_lcd_panel_io_rx_param(tio, 0x8048, b, 4) != ESP_OK) { ESP_LOGW(TAG, "GT911-resoluution luku epaonnistui"); return; }
    int xm = b[0] | (b[1] << 8), ym = b[2] | (b[3] << 8);
    ESP_LOGI(TAG, "GT911 konfiguroitu resoluutio %dx%d (paneeli %dx%d)", xm, ym, LCD_H_RES, LCD_V_RES);
    if (xm >= 320 && xm <= 4096 && ym >= 240 && ym <= 4096 && (xm != LCD_H_RES || ym != LCD_V_RES)) {
        *sx = (float)LCD_H_RES / xm; *sy = (float)LCD_V_RES / ym;
        ESP_LOGW(TAG, "GT911-skaalaus %.3f x %.3f", *sx, *sy);
    }
}

static esp_err_t touch_init(lv_display_t *disp)
{
    // GT911: ensin 0x5D, sitten 0x14
    const uint8_t cand[] = {ESP_LCD_TOUCH_IO_I2C_GT911_ADDRESS, ESP_LCD_TOUCH_IO_I2C_GT911_ADDRESS_BACKUP};
    for (int i = 0; i < 2 && !s_touch_addr; i++) {
        if (i2c_master_probe(s_i2c, cand[i], 50) == ESP_OK) s_touch_addr = cand[i];
    }
    if (!s_touch_addr) {
        ESP_LOGE(TAG, "GT911 ei vastaa (0x5D/0x14) - kosketus ei toimi");
        return ESP_ERR_NOT_FOUND;
    }
    esp_lcd_panel_io_handle_t tio = NULL;
    esp_lcd_panel_io_i2c_config_t iocfg = ESP_LCD_TOUCH_IO_I2C_GT911_CONFIG();
    iocfg.dev_addr = s_touch_addr;
    iocfg.scl_speed_hz = I2C_HZ;
    ESP_RETURN_ON_ERROR(esp_lcd_new_panel_io_i2c(s_i2c, &iocfg, &tio), TAG, "GT911 IO");
    esp_lcd_touch_io_gt911_config_t gtcfg = {.dev_addr = s_touch_addr};
    esp_lcd_touch_config_t tcfg = {
        .x_max = LCD_H_RES, .y_max = LCD_V_RES,
        .rst_gpio_num = TOUCH_RST_GPIO, .int_gpio_num = TOUCH_INT_GPIO,
        .levels = {.reset = 0, .interrupt = 0},
        .flags = {.swap_xy = 0, .mirror_x = 0, .mirror_y = 0},
        .driver_data = &gtcfg,
    };
    esp_lcd_touch_handle_t th = NULL;
    ESP_RETURN_ON_ERROR(esp_lcd_touch_new_i2c_gt911(tio, &tcfg, &th), TAG, "GT911");
    float sx, sy;
    gt911_resolution(tio, &sx, &sy);
    const lvgl_port_touch_cfg_t lt = {.disp = disp, .handle = th, .scale = {.x = sx, .y = sy}};
    lvgl_port_lock(0);
    lv_indev_t *ind = lvgl_port_add_touch(&lt);
    if (ind) touch_filter_attach(ind);   // napautus/vieritys-tulkinta, 10 ms lukujakso, 15 px kynnys
    lvgl_port_unlock();
    if (!ind) return ESP_FAIL;
    ESP_LOGI(TAG, "GT911 kosketus OK osoitteessa 0x%02X", s_touch_addr);
    return ESP_OK;
}

esp_err_t display_init(lv_display_t **out_disp)
{
    ESP_LOGI(TAG, "[1/9] Taustavalo LEDC GPIO%d", LCD_BL_GPIO);
    backlight_init();

    // I2C-vayla (kosketus, ES8311, RTC)
    i2c_master_bus_config_t bcfg = {
        .i2c_port = I2C_NUM_0, .sda_io_num = I2C_SDA_GPIO, .scl_io_num = I2C_SCL_GPIO,
        .clk_source = I2C_CLK_SRC_DEFAULT, .glitch_ignore_cnt = 7,
        .flags.enable_internal_pullup = true,
    };
    ESP_LOGI(TAG, "[2/9] I2C-vayla");
    if (i2c_new_master_bus(&bcfg, &s_i2c) == ESP_OK) i2c_scan();
    else { ESP_LOGE(TAG, "I2C-vayla epaonnistui"); s_i2c = NULL; }

    // MIPI D-PHY virta
    esp_ldo_channel_handle_t ldo = NULL;
    esp_ldo_channel_config_t lcfg = {.chan_id = LCD_DSI_PHY_LDO_CHAN, .voltage_mv = LCD_DSI_PHY_LDO_MV};
    ESP_LOGI(TAG, "[3/9] MIPI D-PHY LDO%d %d mV", LCD_DSI_PHY_LDO_CHAN, LCD_DSI_PHY_LDO_MV);
    ESP_RETURN_ON_ERROR(esp_ldo_acquire_channel(&lcfg, &ldo), TAG, "LDO3");

    esp_lcd_dsi_bus_handle_t dsi = NULL;
    esp_lcd_dsi_bus_config_t bus = {
        .bus_id = 0, .num_data_lanes = LCD_DSI_LANES,
        // HUOM: P4 rev <3.0 tukee vain PLL_F20M/F25M/RC_FAST. MIPI_DSI_PHY_PLLREF_CLK_SRC_DEFAULT = XTAL
        // (vain rev >=3.0) -> HAL kutsuu abort() rev v1.3 -piirilla. (v0.1:n kaatumisen syy)
#if CONFIG_ESP32P4_SELECTS_REV_LESS_V3
        .phy_clk_src = MIPI_DSI_PHY_PLLREF_CLK_SRC_PLL_F20M,
#else
        .phy_clk_src = MIPI_DSI_PHY_PLLREF_CLK_SRC_DEFAULT,
#endif
        .lane_bit_rate_mbps = LCD_DSI_LANE_MBPS,
    };
    ESP_LOGI(TAG, "[4/9] MIPI-DSI-vayla (%d kaistaa, %d Mbps)", LCD_DSI_LANES, LCD_DSI_LANE_MBPS);
    ESP_RETURN_ON_ERROR(esp_lcd_new_dsi_bus(&bus, &dsi), TAG, "DSI");

    esp_lcd_panel_io_handle_t io = NULL;
    esp_lcd_dbi_io_config_t dbi = JD9165_PANEL_IO_DBI_CONFIG();
    ESP_LOGI(TAG, "[5/9] DBI-komentokanava");
    ESP_RETURN_ON_ERROR(esp_lcd_new_panel_io_dbi(dsi, &dbi, &io), TAG, "DBI");

    esp_lcd_dpi_panel_config_t dpi = {
        .virtual_channel = 0,
        .dpi_clk_src = MIPI_DSI_DPI_CLK_SRC_DEFAULT,
        .dpi_clock_freq_mhz = LCD_DPI_CLK_MHZ,
        .pixel_format = LCD_COLOR_PIXEL_FORMAT_RGB565,
        .num_fbs = 2,          // v0.2.6: kaksoispuskuri + vaihto vsyncissa (ei repeilya/valkkya selatessa)
        .video_timing = {
            .h_size = LCD_H_RES, .v_size = LCD_V_RES,
            .hsync_back_porch = LCD_HBP, .hsync_pulse_width = 24, .hsync_front_porch = 160,
            .vsync_back_porch = 21, .vsync_pulse_width = 2, .vsync_front_porch = 12,
        },
        .flags.use_dma2d = true,
    };
    jd9165_vendor_config_t vendor = {
        .init_cmds = lcd_init_cmds,
        .init_cmds_size = sizeof(lcd_init_cmds) / sizeof(lcd_init_cmds[0]),
        .mipi_config = {.dsi_bus = dsi, .dpi_config = &dpi},
    };
    esp_lcd_panel_dev_config_t pcfg = {
        .reset_gpio_num = LCD_RST_GPIO,
        .rgb_ele_order = LCD_RGB_ELEMENT_ORDER_RGB,
        .bits_per_pixel = 16,
        .vendor_config = &vendor,
    };
    esp_lcd_panel_handle_t panel = NULL;
    ESP_LOGI(TAG, "[6/9] JD9165 %s paneeli (reset GPIO%d, HBP %d)", LCD_VARIANT_NAME, LCD_RST_GPIO, LCD_HBP);
    ESP_RETURN_ON_ERROR(esp_lcd_new_panel_jd9165(io, &pcfg, &panel), TAG, "JD9165");
    ESP_RETURN_ON_ERROR(esp_lcd_panel_reset(panel), TAG, "reset");
    ESP_RETURN_ON_ERROR(esp_lcd_panel_init(panel), TAG, "init");
    ESP_LOGI(TAG, "JD9165 %s OK (%dx%d, %d MHz, HBP %d, reset GPIO%d)", LCD_VARIANT_NAME,
             LCD_H_RES, LCD_V_RES, LCD_DPI_CLK_MHZ, LCD_HBP, LCD_RST_GPIO);

    ESP_LOGI(TAG, "[7/9] LVGL");
    lvgl_port_cfg_t lp = ESP_LVGL_PORT_INIT_CONFIG();
    lp.task_stack = 16384;
    lp.task_affinity = 1;
    ESP_RETURN_ON_ERROR(lvgl_port_init(&lp), TAG, "lvgl_port");

    const lvgl_port_display_cfg_t dcfg = {
        .io_handle = io,
        .panel_handle = panel,
        .buffer_size = LCD_H_RES * LCD_V_RES,   // v0.2.6: direct mode piirtaa suoraan DPI:n kehyspuskureihin
        .double_buffer = true,
        .hres = LCD_H_RES, .vres = LCD_V_RES,
        .monochrome = false,
        .color_format = LV_COLOR_FORMAT_RGB565,
        .flags = {.buff_spiram = true, .buff_dma = false, .swap_bytes = false, .direct_mode = true},
    };
    // v0.2.6: v0.2.5:ssa num_fbs=1 + osittaiset 100 rivin PSRAM-piirtopuskurit -> DMA2D kopioi suoraan
    // NAKYVAAN kehykseen kesken DPI-luvun; selatessa koko ruutu piirretaan ~6 palassa >16 ms aikana ->
    // vanha/uusi sisalto nakyy sekaisin (repeily/valkynta). Nyt LVGL piirtaa takapuskuriin ja puskurit
    // vaihdetaan vsyncissa (on_refresh_done) -> naytetaan vain valmiita kehyksia.
    const lvgl_port_display_dsi_cfg_t dsicfg = {.flags = {.avoid_tearing = true}};
    lv_display_t *disp = lvgl_port_add_disp_dsi(&dcfg, &dsicfg);
    if (!disp) return ESP_FAIL;
#if CONFIG_LCD_DSI_ISR_CACHE_SAFE
    // v0.2.30: oma esp_lvgl_port-kopio (components/esp_lvgl_port) rekisteroi IRAM-takaisinkutsun; jos rekisterointi
    // epaonnistuu, lvgl_port_add_disp_dsi palauttaa NULL (ei jumiutuvaa LVGL:aa kuten v0.2.3/v0.2.4)
    ESP_LOGI(TAG, "DSI cache-safe: paalla (DPI-DMA kaynnistyy uudelleen myos flash-kirjoituksen aikana)");
#else
    ESP_LOGI(TAG, "DSI cache-safe: pois");
#endif
    ESP_LOGI(TAG, "DSI: 2 kehyspuskuria, avoid_tearing + direct mode (vaihto vsyncissa)");

    if (lvgl_port_lock(0)) {
        lv_display_add_event_cb(disp, diag_ev, LV_EVENT_RENDER_START, NULL);
        lv_display_add_event_cb(disp, diag_ev, LV_EVENT_REFR_READY, NULL);
        lvgl_port_unlock();
    }
    { const esp_timer_create_args_t ta = {.callback = diag_tick, .name = "nayttodiag"}; esp_timer_handle_t th;
      if (esp_timer_create(&ta, &th) == ESP_OK) esp_timer_start_periodic(th, 60 * 1000000LL); }

    ESP_LOGI(TAG, "[8/9] GT911-kosketus");
    if (s_i2c) touch_init(disp);   // ei kaada, vaikka kosketus puuttuisi
    ESP_LOGI(TAG, "[9/9] Taustavalo paalle");
    display_backlight(100);
    *out_disp = disp;
    return ESP_OK;
}
