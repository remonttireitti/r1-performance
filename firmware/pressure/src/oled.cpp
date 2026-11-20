#include "oled.h"

#include <Arduino.h>
#include <string.h>
#include <Wire.h>
#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>

#include "config.h"

namespace {

Adafruit_SSD1306 display(128, 64, &Wire1, OLED_RST_PIN);
bool ready = false;
bool haveFrame = false;
bool shownOk = false;
char shownIp[16] = "";

void paint(bool wifiOk, const char *ip) {
    display.clearDisplay();
    display.setTextColor(SSD1306_WHITE);
    display.setTextWrap(false);
    display.setTextSize(2);
    display.setCursor(0, 10);
    display.print(wifiOk ? "WiFi OK" : "Ei yhteytta");
    display.setTextSize(1);
    display.setCursor(0, 40);
    if (wifiOk && ip != nullptr && ip[0] != '\0') {
        display.print(ip);
    }
    display.display();
}

}  // namespace

void beginOled() {
    pinMode(OLED_VEXT_PIN, OUTPUT);
    digitalWrite(OLED_VEXT_PIN, LOW);
    delay(50);
    Wire1.begin(OLED_SDA_PIN, OLED_SCL_PIN);
    if (!display.begin(SSD1306_SWITCHCAPVCC, OLED_I2C_ADDRESS)) {
        Serial.println("[R1-PAINE] OLED-alustus epaonnistui");
        return;
    }
    ready = true;
    haveFrame = false;
    updateOled(false, "");
}

void updateOled(bool wifiOk, const char *ip) {
    if (!ready) return;
    const char *addr = (wifiOk && ip != nullptr) ? ip : "";
    if (haveFrame && wifiOk == shownOk && strncmp(shownIp, addr, sizeof(shownIp)) == 0) {
        return;
    }
    haveFrame = true;
    shownOk = wifiOk;
    strncpy(shownIp, addr, sizeof(shownIp) - 1);
    shownIp[sizeof(shownIp) - 1] = '\0';
    paint(shownOk, shownIp);
}
