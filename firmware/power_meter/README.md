# R1 Mittari - mittasalkku (ESP32 + 3 x PZEM-004T v3.0)

Mittasalkku mittaa kompressorin sähkökulutusta ja lähettää arvot
Android-tabletille Bluetooth Low Energyn välityksellä.

## Laitteisto

| Osa | Kuvaus |
| --- | --- |
| ESP32 Mini | BLE-lähetin ja Modbus RTU -master |
| PZEM-004T v3.0 × 3 | Modbus RTU -mittausmoduulit (jännite, virta, pätöteho, energiamäärä, taajuus, cos φ) |
| RS485-väylä | DE/RE-kortti + 2 johtoa + pääteterminaattorit (120 Ω) |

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

## Vaiheetilanne

`config.h`:n `PHASE_MODE` märittää, luetaanko yksi vaihe vai kolme:

- `PHASE_MODE 1` – 1-vaiheinen syöttö. Vain PZEM #1 kytketty ja luetaan.
  Moduulien #2 ja #3 arvot ovat 0.
- `PHASE_MODE 3` – 3-vaiheinen syöttö. Kaikki kolme moduulia luetaan,
  tehot summataan yhdeksi pätötehoksi.

Vaihdon jälkeen: `pio run -t clean && pio run -e esp32dev -t upload`.

## BLE

| Osake | Arvo |
| --- | --- |
| Laitteen nimi | `R1-POWER` |
| Palvelu | `0000ffe0-0000-1000-8000-00805f9b34fb` |
| Ominaisuus | `0000ffe1-0000-1000-8000-00805f9b34fb` (notify) |

Palvelu on tarkoituksella **eri** kuin Testo Smart Probe -antureiden
`FFF0`, jotta tabletti ei sekoita mittasalkun ja antureiden skannaukseen.

## Lähetettävä viesti

```json
{"p":12.340,"tp":12.340,
 "u1":231.0,"u2":229.5,"u3":230.8,
 "i1":18.20,"i2":17.90,"i3":18.40,
 "pf1":0.94,"pf2":0.93,"pf3":0.94,
 "e":145230}
```

| Avain | Yksikkö | Selitys |
| --- | --- | --- |
| `p` | kW | Kokonaispätöteho |
| `tp` | kW | Kokonaispätöteho (alias `p`:lle) |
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

Sarjailmennuksesta näkyy käynnistys, BLE-palvelun tila ja lukupiikät.

## Vianetsinta

| Oire | Syy |
| --- | --- |
| Ei BLE-laitetta skannauksessa | Nimi ei täsmää (`R1-POWER`), tai tabletti ei pyydä BLE-lupaa |
| Kaikki arvot 0 | RS485-johdot väärin, tai moduulien Modbus-osoitteet eivät ole 0xA0–0xA2 |
| Virheelliset jännitteet | Kytkentä on 1-vaihetilassa, mutta `PHASE_MODE 3` päällä (tai päinvastoin) |
| Taajuus 0 | PZEM-moduulit eivät saa vaadittua jänniteviittauksen (vaihe ja nolla väärin) |
