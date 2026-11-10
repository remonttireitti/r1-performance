# R1 Mittari - mittasalkku (ESP32 + 3 x PZEM-004T v3.0)

Mittasalkku mittaa kompressorin sähkökulutusta ja lähettää arvot
Android-tabletille kahdella tavalla: **BLE:llä** ja **UDP:lla WiFi-verkossa**.

## Laitteisto

| Osa | Kuvaus |
| --- | --- |
| ESP32 Mini | Lähetin ja Modbus RTU -master (NimBLE + WiFi) |
| PZEM-004T v3.0 × 3 | Modbus RTU -mittausmoduulit (jännite, virta, pätöteho, energiamäärä, taajuus, cos φ) |
| RS485-väylä | DE/RE-kortti + 2 johtoa + pääteterminaattorit (120 Ω) |

## Tiedoston rakenne

```
firmware/power_meter/
├── platformio.ini      # PlatformIO-projekti
├── README.md
└── src/
    ├── power_meter.ino # pääohjelma: BLE + WiFi + UDP
    ├── pzem004t.h/.cpp # PZEM-004T v3.0 Modbus RTU -lukija
    └── config.h        # kaikki asennuksesta riippuvat asetukset
```

## Kytkentä

```
PZEM #1 (L1) TX ──┐
PZEM #2 (L2) TX ──┼── RS485-väylä (A/B) ── ESP32
PZEM #3 (L3) TX ──┘
```

| ESP32 | RS485-kortti | PZEM |
| --- | --- | --- |
| GPIO16 (RX) | RO | – |
| GPIO17 (TX) | DI | – |
| GPIO5 | DE/RE | – |
| GND | GND | GND |

PZEM-moduulit kytketään **ketjuttamalla** (RS485 on väylä, ei tähtöverkkö):
PZEM #1 A → PZEM #2 A → PZEM #3 A, samoin B. Viimeisen moduulin päässä
120 Ω pääteterminaattori.

## Modbus-asetukset

PZEM-004T v3.0 on oletuksena **Modbus RTU -slave**, 9600 baud, 8N1.
Osoitteet on asetettava moduuleittain (oletusosoite on kaikilla sama):

| Moduuli | Osoite | Vaihe |
| --- | --- | --- |
| #1 | 0xA0 | L1 |
| #2 | 0xA1 | L2 |
| #3 | 0xA2 | L3 |

Osoitteen vaihto tehdään PZEM-moduulin omasta painikkeesta:
paine 5 s → laite näyttää osoitteen → paine lyhyesti vaihtaa
(0xA0 → 0xA1 → 0xA2 → ...), vahvista painamalla lyhyesti.

## BLE ja UDP -vertailu

| | BLE (NimBLE) | UDP (WiFi) |
| --- | --- | --- |
| Vaatii | ei mitään tabletista | tabletin ja ESP32:n samassa WiFi-verkossa |
| Viive | ~1–2 s | ~1 s |
| Yhteys | tabletti yhdistää itse | ESP32 lähettää, tabletti kuuntelee |
| IP-riippuvuus | ei | kyllä (broadcastilla ei) |
| Käyttö | varakulje, kun verkko ei toimi | ensisijainen 4G-modeemiverkossa |

**Molemmat ovat käytössä rinnakkain.** BLE toimii aina, UDP vain kun WiFi on
konfiguroitu. Molemmat lähettävät saman JSON-viestin.

Palvelu on tarkoituksella **eri** kuin Testo Smart Probe -antureiden `FFF0`,
jotta tabletti ei sekoita mittasalkun ja antureiden skannaukseen.

| Osake | Arvo |
| --- | --- |
| Laitteen nimi | `R1-POWER` |
| Palvelu | `0000ffe0-0000-1000-8000-00805f9b34fb` |
| Ominaisuus | `0000ffe1-0000-1000-8000-00805f9b34fb` (notify) |

## Asetukset (`src/config.h`)

```c
#define WIFI_SSID "4G-modeemin-verkko"   // tyhjä = WiFi/UDP ohitetaan
#define WIFI_PASSWORD "salasana"

#define UDP_TARGET_IP "192.168.4.2"      // tabletin IP
#define UDP_TARGET_PORT 47811            // tabletin kuunteluportti
#define UDP_LOCAL_PORT 47812             // ESP32:n lähettoportti
#define UDP_BROADCAST 0                  // 1 = lähetä 255.255.255.255

#define PHASE_MODE 3                     // 1 = 1-vaihe, 3 = 3-vaihe
```

### Vaiheetilanne

`PHASE_MODE` märittää, luetaanko yksi vaihe vai kolme:

- `PHASE_MODE 1` – 1-vaiheinen syöttö. Vain PZEM #1 kytketty ja luetaan.
  Moduulien #2 ja #3 arvot ovat 0.
- `PHASE_MODE 3` – 3-vaiheinen syöttö. Kaikki kolme moduulia luetaan,
  tehot summataan yhdeksi pätötehoksi.

Vaihdon jälkeen: `pio run -t clean && pio run -e esp32dev -t upload`.

### Broadcast vai unicast

`UDP_BROADCAST = 1` lähettää osoitteeseen `255.255.255.255`, jolloin tabletti
löytää mittasalkan myös silloin kun ESP32:n IP-osoite vaihtuu (4G-modeemin
DHCP antaa uuden osoitteen yhdistyksen yhteydessä). Broadcast vaatii, että
tabletti ja ESP32 ovat samassa aliverkossa.

`UDP_BROADCAST = 0` lähettää suoraan `UDP_TARGET_IP`-osoitteeseen. Tällöin
tabletin IP on tiedettävä, mutta viestit eivät näy verkon kaikille laitteille.

## Lähetettävä viesti

```json
{"p":12.340,"tp":12.340,
 "p1":4.100,"p2":4.120,"p3":4.120,
 "u1":231.0,"u2":229.5,"u3":230.8,
 "i1":18.20,"i2":17.90,"i3":18.40,
 "pf1":0.94,"pf2":0.93,"pf3":0.94,
 "e":145230}
```

| Avain | Yksikkö | Selitys |
| --- | --- | --- |
| `p` | kW | Kokonaispätöteho |
| `tp` | kW | Kokonaispätöteho (alias `p`:lle) |
| `p1..p3` | kW | Vaihekohtaiset pätötehot |
| `u1..u3` | V | Vaihejännitteet |
| `i1..i3` | A | Vaihevirrat |
| `pf1..pf3` | – | Tehotoimijat (cos φ) |
| `e` | Wh | Kertynyt energiamäärä |

Viesti lähetetään kerran sekunnissa (`PUBLISH_INTERVAL_MS`).

## Käännös ja flash

```bash
pio run -e esp32dev              # käännös
pio run -e esp32dev -t upload    # flash
pio device monitor               # sarjailmennus 115200 baud
```

Sarjailmennuksesta näkyy käynnistys, BLE-palvelun tila, WiFi-yhteyden IP ja
mittauslukemat.

> **HUOM:** `platformio.ini` lukitsee platformiversion (`espressif32@6.12.0`).
> Uusimmat 55.x-versiot eivät toimi PlatformIO 6.1.19:n kanssa
> (`MissingPackageManifestError`).

## Vianetsinta

| Oire | Syy |
| --- | --- |
| Ei BLE-laitetta skannauksessa | Nimi ei täsmää (`R1-POWER`), tai tabletti ei pyydä BLE-lupaa |
| Kaikki arvot 0 | RS485-johdot väärin, tai moduulien Modbus-osoitteet eivät ole 0xA0–0xA2 |
| Ei UDP-yhteyttä | WiFi ei yhdistä (katso sarjailmennus), tai tabletti ja ESP32 eri aliverkoissa |
| UDP ei tavoita tablettia | Tabletin palomuuri estää portin 47811 |
| Virheelliset jännitteet | Kytkentä on 1-vaihetilassa, mutta `PHASE_MODE 3` päällä (tai päinvastoin) |
| Taajuus 0 | PZEM-moduulit eivät saa vaadittua jänniteviittauksen (vaihe ja nolla väärin) |
| Muisti loppuu | NimBLE on jo kevyt; jos vaihdat Bluedroidiin, RAM käy lähelle rajaa |
