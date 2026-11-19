# R1 Mittari – Heltec Wireless Stick Lite V3 -etäsolmu

Yksi ohjelma, kaksi käännöstä: **lauhde** (lauhdutinpuolen väliaine) ja
**keruu** (höyrystinpuolen väliaine, ilma tai liuos). Molemmat lähettävät
lukemat LoRalla 869,525 MHz pääyksikölle (Heltec WiFi LoRa 32 V4).

Oletuksena kaksi PT1000-kanavaa: väliaine sisään (CS1) ja ulos (CS2).
Kanavat 3 ja 4 voi ottaa käyttöön (`-DNODE_CHANNELS=4`).

## Kytkentä

| MAX31865 | Nastat |
| --- | --- |
| VIN | 3V3 |
| GND | GND |
| CLK / SDO / SDI | GPIO33 / GPIO34 / GPIO26 (yhteinen, ei LoRan SPI) |
| CS1 väliaine sisään | GPIO4 |
| CS2 väliaine ulos | GPIO5 |
| CS3 valinnainen | GPIO6 |
| CS4 valinnainen | GPIO7 |

PT1000-versio (Rref 4300 Ω), juotossillat 2-johtimiselle.

Älä käytä LoRan nastoja (GPIO8–14, myös 12 ja 14 pinnirivissä).

Kytkentäkuva: `heltec-wsl-v3-kytkenta.png` (lähde `draw_kytkenta.py`).

## Käännös ja flash

```bash
cd firmware/lora_node
pio run -e lauhde
pio run -e keruu
pio run -e lauhde -t upload
pio run -e keruu -t upload
```

Lähetys noin 5 s välein. Viallinen tai kytkemätön anturi jätetään pois
(`valid`-bitti), eikä nollaa lähetetä lukemana.
