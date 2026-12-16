#include "heltec.h"
#include <string.h>
#include <stdio.h>
#include <stdlib.h>
#include <time.h>
#include "sdkconfig.h"
#include "esp_log.h"
#include "esp_timer.h"
#include "esp_task_wdt.h"
#include "driver/uart.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"
#include "freertos/semphr.h"

static const char *TAG = "heltec";
#define UART_N ((uart_port_t)CONFIG_R1P_UART_NUM)
#define RXBUF 4096

static SemaphoreHandle_t s_mux;
static bool h_take(void) { if (!s_mux) return false; xSemaphoreTake(s_mux, portMAX_DELAY); return true; }
static void h_give(void) { if (s_mux) xSemaphoreGive(s_mux); }
static heltec_t s_last;
static uint32_t s_last_rx_ms;
static bool s_have;
static volatile uint32_t s_beat;
static heltec_stats_t s_st;
static proto_lines_t *s_lines;
static uint32_t s_last_cmd_rx_ms;

static uint32_t now_ms(void) { return (uint32_t)(esp_timer_get_time() / 1000); }

uint32_t heltec_beat(void) { return s_beat; }
void heltec_stats(heltec_stats_t *s)
{
    if (!h_take()) { memset(s, 0, sizeof(*s)); return; }
    *s = s_st; h_give();
}

link_state_t heltec_snapshot(heltec_t *raw, heltec_t *shown, uint32_t *age_ms)
{
    // Ennen heltec_init:iä (UI-tick voi ehtia ensin): ei NULL-mutex-assertia, tyhja tilannekuva.
    if (!s_mux) {
        heltec_t z; proto_init(&z);
        if (raw) *raw = z;
        if (shown) link_mask_stale(&z, LINK_NEVER, shown);
        if (age_ms) *age_ms = 0;
        return LINK_NEVER;
    }
    if (!h_take()) {
        heltec_t z; proto_init(&z);
        if (raw) *raw = z;
        if (shown) link_mask_stale(&z, LINK_NEVER, shown);
        if (age_ms) *age_ms = 0;
        return LINK_NEVER;
    }
    heltec_t c = s_last; bool have = s_have; uint32_t rx = s_last_rx_ms;
    h_give();
    uint32_t n = now_ms();
    link_state_t ls = link_state(have, n, rx);
    if (age_ms) *age_ms = have ? n - rx : 0;
    if (raw) *raw = c;
    if (shown) link_mask_stale(&c, ls, shown);
    return ls;
}

static volatile heltec_ota_hook_t s_ota_hook;
static volatile bool s_hold_ping;
static volatile bool s_uart_open;
void heltec_set_ota_hook(heltec_ota_hook_t cb) { s_ota_hook = cb; }
void heltec_hold_ping(bool on) { s_hold_ping = on; }

static void on_line(const char *line, size_t len, void *ctx)
{
    if (len > 12 && !strncmp(line, "{\"cmd\":\"ota_", 12)) {   // OTA-kuittaus: ei kosketa telemetriaan
        heltec_ota_hook_t hk = s_ota_hook;
        if (hk) hk(line, len);
        return;
    }
    heltec_t h; proto_cmd_t cmd;
    if (!h_take()) return;
    heltec_t cur = s_last;
    h_give();
    proto_kind_t k = proto_parse_line(line, len, &cur, &cmd);
    if (!h_take()) return;
    if (k == PROTO_TELEMETRY) {
        h = cur;
        if (s_have && proto_restarted(s_last.uptime_s, s_last.seq, h.uptime_s, h.seq)) {
            s_st.restarts++;
            ESP_LOGW(TAG, "Heltec kaynnistyi uudelleen (uptime %ld s, seq %ld, wdt_resets %d, syy '%s')", (long)h.uptime_s, (long)h.seq, h.wdt_resets, h.reset_reason);
        }
        supply_filter_apply(&h, now_ms());
        s_last = h; s_have = true; s_last_rx_ms = now_ms(); s_st.lines++;
    } else if (k == PROTO_CMD) {
        s_last.uptime_s = cur.uptime_s; s_last.seq = cur.seq;
        if (cur.fw[0]) memcpy(s_last.fw, cur.fw, sizeof(s_last.fw));
        s_last_cmd_rx_ms = now_ms();
        ESP_LOGI(TAG, "komentovastaus '%s' ok=%d", cmd.cmd, cmd.ok);
    } else if (k == PROTO_BAD) s_st.bad++;
    else s_st.skipped++;
    h_give();
}

static esp_err_t uart_open(void)
{
    uart_config_t c = {.baud_rate = CONFIG_R1P_UART_BAUD, .data_bits = UART_DATA_8_BITS, .parity = UART_PARITY_DISABLE,
                       .stop_bits = UART_STOP_BITS_1, .flow_ctrl = UART_HW_FLOWCTRL_DISABLE, .source_clk = UART_SCLK_DEFAULT};
    esp_err_t e = uart_driver_install(UART_N, RXBUF, 512, 0, NULL, 0);
    if (e != ESP_OK) return e;
    e = uart_param_config(UART_N, &c);
    if (e == ESP_OK) e = uart_set_pin(UART_N, CONFIG_R1P_UART_TX_GPIO, CONFIG_R1P_UART_RX_GPIO, UART_PIN_NO_CHANGE, UART_PIN_NO_CHANGE);
    if (e != ESP_OK) uart_driver_delete(UART_N);
    return e;
}

static void send_line(const char *s)
{
    uart_write_bytes(UART_N, s, strlen(s));   // TX-puskuri 512 t: ei blokkaa
}

int heltec_write_line(const char *line, size_t len)
{
    if (!s_uart_open || len > 480) return -1;
    if (uart_write_bytes(UART_N, line, len) < 0) return -1;
    if (uart_write_bytes(UART_N, "\n", 1) < 0) return -1;
    return 0;
}

void heltec_send_zero(void)
{
    char b[64]; snprintf(b, sizeof(b), "{\"cmd\":\"zero\",\"t\":%lu}\n", (unsigned long)time(NULL));
    send_line(b);
}

static void rx_task(void *arg)
{
    uint8_t buf[256];
    uint32_t last_ping = 0, last_data = now_ms(), last_reopen = now_ms(), last_log = 0;
    uint32_t prev_lines = 0;
    esp_task_wdt_add(NULL);
    bool open = false;
    while (1) {
        esp_task_wdt_reset();
        s_beat++;
        uint32_t n = now_ms();
        if (!open) {
            if (n - last_reopen > 2000 || last_reopen == 0) {
                last_reopen = n;
                esp_err_t e = uart_open();
                if (e == ESP_OK) { open = true; s_uart_open = true; last_data = n; ESP_LOGI(TAG, "UART%d auki: RX GPIO%d, TX GPIO%d, %d baud", CONFIG_R1P_UART_NUM, CONFIG_R1P_UART_RX_GPIO, CONFIG_R1P_UART_TX_GPIO, CONFIG_R1P_UART_BAUD); }
                else ESP_LOGE(TAG, "UART-avaus epaonnistui: %s", esp_err_to_name(e));
            }
            vTaskDelay(pdMS_TO_TICKS(100));
            continue;
        }
        int r = uart_read_bytes(UART_N, buf, sizeof(buf), pdMS_TO_TICKS(100));
        if (r > 0) {
            last_data = n;
            if (!h_take()) return;
            s_st.bytes += r; h_give();
            proto_lines_feed(s_lines, buf, r, on_line, NULL);
            if (!h_take()) return;
            s_st.dropped = s_lines->dropped_lines; h_give();
        } else if (r < 0) {
            if (!h_take()) return;
            s_st.uart_errs++; h_give();
            vTaskDelay(pdMS_TO_TICKS(50));
        }
        // ping: 5 s valein kun yhteys ei ole OK, muuten 30 s valein (Heltec ei vaadi, mutta tarkistaa linkin molempiin suuntiin)
        link_state_t ls; { heltec_t t; ls = heltec_snapshot(&t, NULL, NULL); }
        uint32_t pi = ls == LINK_OK ? 30000 : 5000;
        if (!s_hold_ping && n - last_ping > pi) { last_ping = n; send_line("{\"cmd\":\"ping\"}\n"); }
        // automaattinen uudelleenyhteys: ei tavuja 15 s -> UART uusiksi (pinnit ja puskurit alusta)
        if (n - last_data > 15000 && n - last_reopen > 15000) {
            if (!h_take()) return;
            s_st.resyncs++; h_give();
            ESP_LOGW(TAG, "Ei tavuja 15 s -> UART avataan uudelleen");
            s_uart_open = false; uart_driver_delete(UART_N); open = false; last_reopen = 0; proto_lines_init(s_lines);
            continue;
        }
        if (n - last_log > 60000) {
            last_log = n;
            heltec_stats_t st; heltec_stats(&st);
            ESP_LOGI(TAG, "Heltec: %s, rivit %lu (+%lu/min), huonot %lu, ohitetut %lu, restartit %lu, resync %lu", link_text(ls), (unsigned long)st.lines,
                     (unsigned long)(st.lines - prev_lines), (unsigned long)st.bad, (unsigned long)st.skipped, (unsigned long)st.restarts, (unsigned long)st.resyncs);
            prev_lines = st.lines;
        }
    }
}

void heltec_init(void)
{
    s_mux = xSemaphoreCreateMutex();
    proto_init(&s_last);
    s_lines = calloc(1, sizeof(*s_lines));
    proto_lines_init(s_lines);
    xTaskCreatePinnedToCore(rx_task, "heltec_rx", 6144, NULL, 6, NULL, 1);
}
