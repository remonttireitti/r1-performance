// ESP-Hosted -versiot: P4-host (kaannetty sisaan) ja C6-slave (RPC).
#include "hosted_info.h"
#include "app_state.h"
#include <stdio.h>
#include <string.h>
#include "esp_log.h"
#include "esp_hosted.h"

static const char *TAG = "hosted";

void hosted_info_read(void)
{
    app_state_t *s = app_state_lock();
    snprintf(s->host_ver, sizeof(s->host_ver), "%d.%d.%d", ESP_HOSTED_VERSION_MAJOR_1,
             ESP_HOSTED_VERSION_MINOR_1, ESP_HOSTED_VERSION_PATCH_1);
    app_state_unlock();

    esp_hosted_coprocessor_fwver_t v = {0};
    int r = esp_hosted_get_coprocessor_fwversion(&v);
    s = app_state_lock();
    if (r == 0 /* ESP_OK */) {
        snprintf(s->slave_ver, sizeof(s->slave_ver), "%lu.%lu.%lu", (unsigned long)v.major1,
                 (unsigned long)v.minor1, (unsigned long)v.patch1);
        s->hosted_slave_unknown = false;
        s->hosted_mismatch = (v.major1 != ESP_HOSTED_VERSION_MAJOR_1) || (v.minor1 != ESP_HOSTED_VERSION_MINOR_1);
    } else {
        strlcpy(s->slave_ver, "tuntematon (vanha?)", sizeof(s->slave_ver));
        s->hosted_slave_unknown = true;
        s->hosted_mismatch = true;
    }
    ESP_LOGI(TAG, "==== ESP-Hosted ====");
    ESP_LOGI(TAG, "P4 host  : %s", s->host_ver);
    ESP_LOGI(TAG, "C6 slave : %s", s->slave_ver);
    if (s->hosted_mismatch) {
        ESP_LOGW(TAG, "VAROITUS: versiot eivat tasmaa (major.minor). C6:n firmware pitaa paivittaa "
                      "versioon %s -> WiFi voi toimia huonosti tai ei ollenkaan.", s->host_ver);
    } else {
        ESP_LOGI(TAG, "Versiot tasmaavat (major.minor).");
    }
    app_state_unlock();
}
