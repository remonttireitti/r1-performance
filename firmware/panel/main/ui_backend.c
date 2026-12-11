// Laitepuolen taustaosat UI:lle (ei aanta: ui_be_click on tyhja)
#include "ui_common.h"
#include "sysinfo.h"
#include "supervisor.h"
#include "app_state.h"
#include "display.h"
#include "wifi_mgr.h"
#include "cloud.h"
#include <stdio.h>
#include <string.h>
#include "esp_app_desc.h"
#include "esp_chip_info.h"
#include "esp_idf_version.h"
#include "esp_heap_caps.h"
#include "esp_mac.h"

void ui_be_click(void) {}
void ui_be_restart(void) { sv_restart(RR_USER); }

void sysinfo_get(sysinfo_t *s)
{
    memset(s, 0, sizeof(*s));
    const esp_app_desc_t *a = esp_app_get_description();
    strlcpy(s->fw, a->version, sizeof(s->fw));
    snprintf(s->built, sizeof(s->built), "%s %s", a->date, a->time);
    strlcpy(s->idf, esp_get_idf_version(), sizeof(s->idf));
    esp_chip_info_t ci; esp_chip_info(&ci);
    snprintf(s->chip, sizeof(s->chip), "ESP32-P4 rev v%d.%d", ci.revision / 100, ci.revision % 100);
    strlcpy(s->lcd, display_variant(), sizeof(s->lcd));
    app_state_t st; app_state_get(&st);
    strlcpy(s->hosted_host, st.host_ver, sizeof(s->hosted_host));
    snprintf(s->hosted_slave, sizeof(s->hosted_slave), "%s%s", st.slave_ver, st.hosted_mismatch ? " (EI TÄSMÄÄ)" : "");
    cloud_hardware_id(s->hw_id, sizeof(s->hw_id));
    s->uptime_s = sv_uptime_s();
    s->heap_int = heap_caps_get_free_size(MALLOC_CAP_INTERNAL);
    s->heap_psram = heap_caps_get_free_size(MALLOC_CAP_SPIRAM);
    s->rssi = st.rssi;
}
