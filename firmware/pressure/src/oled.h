#ifndef PRESSURE_OLED_H
#define PRESSURE_OLED_H

// Sisäinen 0,96" OLED: WiFi-tila ja IP. Ei anturilukemia.
void beginOled();
void updateOled(bool wifiOk, const char *ip);

#endif
