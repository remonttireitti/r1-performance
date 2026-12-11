#pragma once
// Resetin syyn nimet (puhdas C). Alusta-riippumaton koodi; esp_reset_reason() kuvataan rr_t:ksi rr_logic_esp.c:ssa (laite).
#include <stdint.h>
typedef enum {
    RR_UNKNOWN = 0, RR_POWERON, RR_SOFTWARE, RR_PANIC, RR_INT_WDT, RR_TASK_WDT, RR_OTHER_WDT, RR_BROWNOUT, RR_EXT, RR_DEEPSLEEP,
    // omat (RTC-merkinta ennen esp_restart): valvoja
    RR_SUP_UI, RR_SUP_UART, RR_SUP_NET, RR_SUP_OTA, RR_SUP_OTHER, RR_USER, RR_OTA_DONE, RR_COUNT
} rr_t;
const char *rr_text(rr_t r);              // suomeksi, Asetuksiin
int rr_is_fault(rr_t r);                  // 1 = vika (punainen), 0 = normaali
// Valitse nayttosyy: jos RTC:ssa on oma merkinta (>0) ja esp-syy on SOFTWARE, kayta omaa; muuten esp-syy.
rr_t rr_resolve(rr_t esp_reason, rr_t custom);
