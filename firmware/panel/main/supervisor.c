#include "supervisor.h"
#include <string.h>
#include "esp_log.h"
#include "esp_system.h"
#include "esp_attr.h"
#include "esp_timer.h"
#include "esp_task_wdt.h"
#include "esp_heap_caps.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "cfg.h"
#include "wd_logic.h"
#include "heltec.h"

static const char *TAG = "valvoja";
#define MAGIC 0x52315031u
static RTC_NOINIT_ATTR uint32_t s_magic;
static RTC_NOINIT_ATTR uint32_t s_custom;   // rr_t ennen esp_restart
static rr_t s_boot_reason = RR_UNKNOWN;
static int s_wdt_count;
static int s_boot_count;
static volatile uint32_t s_ui, s_net, s_ota;
static wd_t s_wd;
static int w_ui, w_uart, w_net, w_ota;
static volatile bool s_ota_active;

uint32_t sv_uptime_s(void) { return (uint32_t)(esp_timer_get_time() / 1000000); }
static uint32_t now_ms(void) { return (uint32_t)(esp_timer_get_time() / 1000); }
void sv_beat_ui(void) { s_ui++; }
uint32_t sv_ui_beats(void) { return s_ui; }
void sv_beat_net(void) { s_net++; }
void sv_beat_ota(void) { s_ota++; }
void sv_ota_active(bool on) { s_ota_active = on; wd_arm(&s_wd, w_ota, on, now_ms()); }
void sv_ui_ready(void) { wd_arm(&s_wd, w_ui, true, now_ms()); }
rr_t sv_boot_reason(void) { return s_boot_reason; }
int sv_wdt_resets(void) { return s_wdt_count; }
int sv_boot_count(void) { return s_boot_count; }

static rr_t map_esp(esp_reset_reason_t r)
{
    switch (r) {
    case ESP_RST_POWERON: return RR_POWERON;
    case ESP_RST_SW: return RR_SOFTWARE;
    case ESP_RST_PANIC: return RR_PANIC;
    case ESP_RST_INT_WDT: return RR_INT_WDT;
    case ESP_RST_TASK_WDT: return RR_TASK_WDT;
    case ESP_RST_WDT: return RR_OTHER_WDT;
    case ESP_RST_BROWNOUT: return RR_BROWNOUT;
    case ESP_RST_EXT: return RR_EXT;
    case ESP_RST_DEEPSLEEP: return RR_DEEPSLEEP;
    default: return RR_UNKNOWN;
    }
}

void sv_restart(rr_t why)
{
    s_magic = MAGIC; s_custom = (uint32_t)why;
    ESP_LOGW(TAG, "Uudelleenkaynnistys: %s", rr_text(why));
    vTaskDelay(pdMS_TO_TICKS(100));
    esp_restart();
}

static void sv_task(void *arg)
{
    esp_task_wdt_add(NULL);
    uint32_t last_log = 0;
    while (1) {
        esp_task_wdt_reset();
        uint32_t n = now_ms();
        wd_note(&s_wd, w_ui, s_ui, n);
        wd_note(&s_wd, w_uart, heltec_beat(), n);
        wd_note(&s_wd, w_net, s_net, n);
        wd_note(&s_wd, w_ota, s_ota, n);
        int x = wd_expired(&s_wd, n);
        if (x >= 0) {
            rr_t why = x == w_ui ? RR_SUP_UI : x == w_uart ? RR_SUP_UART : x == w_net ? RR_SUP_NET : x == w_ota ? RR_SUP_OTA : RR_SUP_OTHER;
            ESP_LOGE(TAG, "VAHTIKOIRA: '%s' ei ole edennyt %u ms -> uudelleenkaynnistys", s_wd.it[x].name, (unsigned)s_wd.it[x].limit_ms);
            cfg_set_int("wdt_n", s_wdt_count + 1);
            sv_restart(why);
        }
        if (n - last_log > 300000 || last_log == 0) {
            last_log = n;
            ESP_LOGI(TAG, "elossa %us, vapaa sisainen RAM %u t (pienin %u t), PSRAM %u t", (unsigned)sv_uptime_s(),
                     (unsigned)heap_caps_get_free_size(MALLOC_CAP_INTERNAL), (unsigned)heap_caps_get_minimum_free_size(MALLOC_CAP_INTERNAL),
                     (unsigned)heap_caps_get_free_size(MALLOC_CAP_SPIRAM));
        }
        vTaskDelay(pdMS_TO_TICKS(1000));
    }
}

void supervisor_init(void)
{
    rr_t esp = map_esp(esp_reset_reason());
    rr_t custom = RR_UNKNOWN;
    if (s_magic == MAGIC && s_custom < RR_COUNT) custom = (rr_t)s_custom;
    s_magic = 0; s_custom = 0;
    s_boot_reason = rr_resolve(esp, custom);
    s_wdt_count = cfg_get_int("wdt_n", 0);
    s_boot_count = cfg_get_int("boot_n", 0) + 1; cfg_set_int("boot_n", s_boot_count);
    if (rr_is_fault(s_boot_reason) && custom == RR_UNKNOWN) { s_wdt_count++; cfg_set_int("wdt_n", s_wdt_count); }
    ESP_LOGW(TAG, "Edellinen kaynnistys: %s (esp-syy %d); vikaresetteja yhteensa %d", rr_text(s_boot_reason), (int)esp_reset_reason(), s_wdt_count);

    uint32_t n = now_ms();
    wd_init(&s_wd);
    w_ui = wd_add(&s_wd, "kayttoliittyma", 10000, false, n);   // viritetaan kun UI on rakennettu
    w_uart = wd_add(&s_wd, "heltec-lukija", 5000, true, n);
    w_net = wd_add(&s_wd, "verkko", 120000, true, n);
    w_ota = wd_add(&s_wd, "paivitys", 120000, false, n);
    xTaskCreatePinnedToCore(sv_task, "valvoja", 4096, NULL, 7, NULL, 0);
}
