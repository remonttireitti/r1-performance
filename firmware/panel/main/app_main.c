// R1-paneeli: kaynnistys. Jarjestys kuten kameravalvonnassa (v0.2.52): NVS -> naytto -> lwIP -> UI -> WiFi (C6) -> Hosted-versiot;
// sen lisaksi R1:n omat: valvoja (resetin syy), Heltec-UART, pilvi, OTA (paneeli + Heltec).
#include <stdlib.h>
#include <time.h>
#include <string.h>
#include "sdkconfig.h"
#include "esp_log.h"
#include "esp_err.h"
#include "esp_system.h"
#include "esp_chip_info.h"
#include "esp_app_desc.h"
#include "esp_idf_version.h"
#include "esp_heap_caps.h"
#include "nvs_flash.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "freertos/semphr.h"
#include "board.h"
#include "display.h"
#include "wifi_mgr.h"
#include "hosted_info.h"
#include "app_state.h"
#include "esp_lvgl_port.h"
#include "ui.h"
#include "cfg.h"
#include "supervisor.h"
#include "heltec.h"
#include "cloud.h"
#include "ota_panel.h"
#include "heltec_ota.h"

static const char *TAG = "main";
static app_state_t s_state;
static SemaphoreHandle_t s_state_mux;

app_state_t *app_state_lock(void)
{
    if (s_state_mux) xSemaphoreTake(s_state_mux, portMAX_DELAY);
    return &s_state;
}
void app_state_unlock(void) { if (s_state_mux) xSemaphoreGive(s_state_mux); }
void app_state_get(app_state_t *out)
{
    if (!s_state_mux) { *out = s_state; return; }
    app_state_lock(); *out = s_state; app_state_unlock();
}
void app_state_update(void (*fn)(app_state_t *s, void *arg), void *arg)
{
    app_state_t *s = app_state_lock(); fn(s, arg); app_state_unlock();
}

static void status_task(void *arg)
{
    while (1) {
        wifi_mgr_poll_rssi();
        vTaskDelay(pdMS_TO_TICKS(5000));
    }
}

extern int _bss_start, _bss_end, _data_start, _data_end;   // linkkerisymbolit

void app_main(void)
{
    s_state_mux = xSemaphoreCreateMutex();
    const esp_app_desc_t *app = esp_app_get_description();
    esp_chip_info_t ci; esp_chip_info(&ci);
    ESP_LOGI(TAG, "=================================================");
    ESP_LOGI(TAG, " R1-paneeli %s  (%s %s)", app->version, app->date, app->time);
    ESP_LOGI(TAG, " ESP-IDF %s, LCD-variantti %s", esp_get_idf_version(), display_variant());
    ESP_LOGI(TAG, " ESP32-P4 piirirevisio v%d.%d, %d ydinta, PSRAM %u kB vapaana", ci.revision / 100, ci.revision % 100, ci.cores,
             (unsigned)(heap_caps_get_free_size(MALLOC_CAP_SPIRAM) / 1024));
    ESP_LOGI(TAG, " Sisainen DMA-RAM: vapaa %u t, suurin lohko %u t, staattinen .bss+.data %u t",
             (unsigned)heap_caps_get_free_size(MALLOC_CAP_INTERNAL | MALLOC_CAP_DMA),
             (unsigned)heap_caps_get_largest_free_block(MALLOC_CAP_INTERNAL | MALLOC_CAP_DMA),
             (unsigned)(((char *)&_bss_end - (char *)&_bss_start) + ((char *)&_data_end - (char *)&_data_start)));
    ESP_LOGI(TAG, "=================================================");

    esp_err_t err = nvs_flash_init();
    if (err == ESP_ERR_NVS_NO_FREE_PAGES || err == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        ESP_LOGW(TAG, "NVS tyhjennetaan (%s)", esp_err_to_name(err));
        nvs_flash_erase();
        err = nvs_flash_init();
    }
    if (err != ESP_OK) ESP_LOGE(TAG, "NVS ei kaytossa: %s", esp_err_to_name(err));
    setenv("TZ", CONFIG_R1P_TZ, 1);
    tzset();

    cfg_init();
    supervisor_init();     // lukee resetin syyn ja laskurit; valvoja virittyy vasta kun UI on valmis
    otap_init();           // osion tila + "toimivaksi"-merkinta (UI valmis + 5 s)
    // Mutexit ja tyhja tila ennen UI:ta: ui_init kutsuu tick_cb:n heti, joka lukee Heltec/pilvi/OTA-tilan.
    ESP_LOGI(TAG, "--- Vaihe: Heltec-UART ---");
    heltec_init();         // UART-tehtava + mutex (heltec_snapshot)
    hota_init();
    cloud_prepare();       // mutex + oletustila; tehtava kaynnistyy wifin jalkeen

    ESP_LOGI(TAG, "--- Vaihe: naytto ---");
    lv_display_t *disp = NULL;
    err = display_init(&disp);
    if (err != ESP_OK) ESP_LOGE(TAG, "Naytto epaonnistui: %s", esp_err_to_name(err));

    if (wifi_mgr_tcpip_init() != ESP_OK) ESP_LOGW(TAG, "esp_netif ei kaynnistynyt viela");
    app_state_t *s = app_state_lock();
    strlcpy(s->host_ver, "?", sizeof(s->host_ver));
    app_state_unlock();

    ESP_LOGI(TAG, "--- Vaihe: kayttoliittyma (Heltec-UART jo kaynnissa) ---");
    if (disp && lvgl_port_lock(0)) {
        ui_init(disp);
        lvgl_port_unlock();
        sv_ui_ready();
    }

    ESP_LOGI(TAG, "--- Vaihe: WiFi (C6) ---");
    err = wifi_mgr_init();
    hosted_info_read();
    if (err != ESP_OK) ESP_LOGE(TAG, "WiFi ei kaynnistynyt: %s", esp_err_to_name(err));
    cloud_init();          // MAC + pilvitehtava (mutex luotiin jo cloud_prepare:ssa)

    xTaskCreate(status_task, "status", 4096, NULL, 2, NULL);
    ESP_LOGI(TAG, "Kaynnistys valmis. Vapaa sisainen RAM %u kB, PSRAM %u kB",
             (unsigned)(heap_caps_get_free_size(MALLOC_CAP_INTERNAL) / 1024), (unsigned)(heap_caps_get_free_size(MALLOC_CAP_SPIRAM) / 1024));
}
