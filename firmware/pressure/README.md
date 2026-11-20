# R1 Mittari – Heltec WiFi LoRa 32 V4 -pääyksikkö

Heltec WiFi LoRa 32 V4 (ESP32-S3) lukee kaksi Carel-painelähetintä
ADS1015-muuntimella ja neljä 2-johtimista PT1000-lämpöanturia
MAX31865-moduuleilla (erillinen SPI, ei LoRan väylä). Etäsolmut
(keruu / lauhde) lähettävät väliaineen lämpötilat LoRalla 869,525 MHz.
Tulos lähtee tabletille **samalla UDP-protokollalla** kuin PZEM-mittasalkku
(portti `47811`). Vanhoja tehokenttiä ei lähetetä. Uudet kentät ovat lisäys.

Nollausta **ei** tehdä käynnistyksessä. Se tehdään tabletista, kun anturit
ovat irti ja ilmanpaineessa. Korjaus jää ESP32:n muistiin (NVS).

## Laitteisto

| Osa | Kuvaus |
| --- | --- |
| Heltec WiFi LoRa 32 V4 | ESP32-S3, SX1262, 0,96" OLED (WiFi-tila ja IP), WiFi + LoRa |
| ADS1015 | 12-bittinen ADC, I2C-osoite `0x48` (ADDR maahan), **3,3 V**, PGA ±4,096 V, oma I2C GPIO4/6 |
| Carel SPKT00B6P0 × 2 | 0–45 bar (gauge), syöttö 5 V, lähtö 0,5–4,5 V (10–90 % syötöstä) |
| Jakovastukset | 10 kΩ + 20 kΩ joka signaalille (kerroin 2/3) |
| MAX31865 × 4 | Adafruit PT1000-versio, referenssi **4300 Ω**, juotossillat 2-johtimiselle |
| PT1000 × 4 | Imuputki, kuumakaasu, paisuntaventtiilin jälkeen, nesteputki |

## Kytkentä

```
5 V syöttö ──┬── lähettimen V+          (molemmat lähettimet)
             └── 10 kΩ ── A2 ── 20 kΩ ── GND

Matala (imu) lähtö ── 10 kΩ ── A0 ── 20 kΩ ── GND
Korkea         lähtö ── 10 kΩ ── A1 ── 20 kΩ ── GND

ADS1015 VDD ── V4 3V3
ADS1015 GND ── V4 GND ── lähettimien maa
ADS1015 ADDR ── GND
ADS1015 SDA ── GPIO4          (ei OLED:n GPIO17)
ADS1015 SCL ── GPIO6          (ei OLED:n GPIO18)

MAX31865 VIN ── V4 3V3          (kaikki neljä)
MAX31865 GND ── V4 GND
MAX31865 CLK ── GPIO33          (yhteinen, ei LoRan SPI)
MAX31865 SDO ── GPIO34
MAX31865 SDI ── GPIO40         (J3 nasta 9; ei GPIO26, PSRAM CS)
MAX31865 CS   ── GPIO47 imuputki
              ── GPIO48 kuumakaasu
              ── GPIO38 paisuntaventtiilin jälkeen
              ── GPIO39 nesteputki
```

OLED (toinen I2C-väylä, ei ADS1015:n kanssa): SDA GPIO17, SCL GPIO18,
RST GPIO21. Vext GPIO36 LOW kytkee näytön 3,3 V:n päälle. Näyttö näyttää
vain WiFi-tilan (`WiFi OK` / `Ei yhteytta`) ja IP-osoitteen.

Näitä nastoja ei käytetä antureihin: LoRa GPIO8–14, USB GPIO19/20,
FEM GPIO2/5/7, GPIO26 (S3R2 PSRAM CS).

Kytkentäkuva: `heltec-v4-kytkenta.png` (lähde `draw_kytkenta.py`).

10 kΩ on lähteen ja ADC-nastan välissä, 20 kΩ nastan ja maan välissä.
ADC näkee 2/3 jännitteestä. 4,5 V lähtö on jaon jälkeen 3,0 V, mikä mahtuu
3,3 V syöttöön ja ±4,096 V alueeseen.

Älä kytke lähettimen 0,5–4,5 V lähtöä suoraan ADS1015:een.

## Laskenta

Jako on sama anturilla ja syötöllä, joten se supistuu:

```
suhde  = V_A0 / V_A2
p_bar  = (suhde - 0,10) / 0,80 × 45 + korjaus
```

Tulos rajataan −1…50 bar (`CLAMP_MIN_BAR` / `CLAMP_MAX_BAR`).

Vika, jos suhde on alle 0,05 tai yli 0,95 (anturi irti tai oikosulussa)
tai syöttö on alle 4,5 V tai yli 5,5 V. Viallista painetta ei lähetetä
(`null`). Lähetys on noin 1 Hz, ja yksi lähetys on kahdeksan muunnoksen
keskiarvo.

Kanavat, alue, jaon vastukset ja tehdaskorjaus ovat vakioita tiedostossa
`src/config.h` (`CH_LOW`, `CH_HIGH`, `CH_SUPPLY`, `PRESSURE_RANGE_BAR`,
`CAL_OFFSET_LOW_BAR`, `CAL_OFFSET_HIGH_BAR`).

## Nollaus

Tabletin Laitteet-välilehden **Nollaa anturit** lähettää komennon siihen
osoitteeseen ja porttiin, josta painepaketit tulevat (oletus UDP `47812`):

```json
{"cmd":"zero","t":1731840000}
```

ESP32 keskiarvoistaa noin 2 s. Kanava hylätään, jos sen korjaamaton lukema
(ilman aiempaa nollaa) on yli ±0,5 bar, syöttö on vialla tai muunnos
epäonnistuu. Silloin mitään ei tallenneta ja vastaus on:

```json
{"cmd":"zero","ok":0,"err":"pressure","fault_low":1,"fault_high":0,"fault_supply":0}
```

Jos molemmat kanavat kelpaavat, korjaus tallennetaan NVS:ään
(`Preferences`, nimiavaruus `r1pressure`) ja se säilyy uudelleenkäynnistyksen
yli. Vastausta:

```json
{"cmd":"zero","ok":1,"offset_low":-0.1200,"offset_high":0.0400,"zero_at":1731840000}
```

`t` on tabletin unix-aika. ESP32 ei hae kelloa verkosta.

## Viesti tabletille

Noin kerran sekunnissa porttiin `47811`. Tehokenttiä (`p`, `tp`, `u1`…)
ei ole mukana.

```json
{"v_supply":5.012,"ratio_low":0.1382,"ratio_high":0.4271,
 "fault_low":0,"fault_high":0,"fault_supply":0,
 "offset_low":-0.1200,"offset_high":0.0400,"zeroed":1,"zero_at":1731840000,
 "p_low":2.150,"p_high":18.400,
 "t_suction":8.25,"t_discharge":78.10,"t_expansion":6.50,"t_liquid":32.10,
 "t_cond_in":32.10,"t_cond_out":37.40,"t_cond_3":null,"t_cond_4":null,
 "t_evap_in":4.20,"t_evap_out":1.10,"t_evap_3":null,"t_evap_4":null}
```

| Avain | Yksikkö | Selitys |
| --- | --- | --- |
| `p_low` / `p_high` | bar (gauge) | Matala- ja korkeapaine. `null`, jos kanava on vialla. |
| `v_supply` | V | Lähettimien 5 V syöttö jaon jälkeen palautettuna |
| `ratio_low` / `ratio_high` | – | ADC-jännitteiden suhde |
| `fault_low` / `fault_high` / `fault_supply` | 0/1 | Anturi tai syöttö vialla |
| `offset_low` / `offset_high` | bar | Käytössä oleva korjaus (tehdas + nollaus) |
| `zeroed` | 0/1 | Onko nollaus tehty |
| `zero_at` | s | Nollauksen unix-aika, 0 jos ei ole nollattu |
| `t_suction` | °C | Imuputken lämpötila. `null`, jos anturi on vialla tai irti. |
| `t_discharge` | °C | Kuumakaasun lämpötila. `null`, jos anturi on vialla tai irti. |
| `t_expansion` | °C | Lämpötila paisuntaventtiilin jälkeen. `null`, jos anturi on vialla tai irti. |
| `t_liquid` | °C | Nesteputken lämpötila. `null`, jos anturi on vialla tai irti. |
| `t_cond_in` / `t_cond_out` | °C | Lauhdetinpuolen väliaine sisään/ulos (solmu *lauhde*). `null`, jos puuttuu tai yli 30 s vanha. |
| `t_cond_3` / `t_cond_4` | °C | Lauhdesolmun valinnaiset kanavat 3 ja 4. Oletuksena `null`. |
| `t_evap_in` / `t_evap_out` | °C | Höyrystin-/keruupuolen väliaine sisään/ulos (solmu *keruu*). `null`, jos puuttuu tai yli 30 s vanha. |
| `t_evap_3` / `t_evap_4` | °C | Keruusolmun valinnaiset kanavat 3 ja 4. Oletuksena `null`. |

## Asetukset (`src/config.h`)

```c
#define WIFI_SSID "4G-modeemin-verkko"
#define WIFI_PASSWORD "salasana"
#define UDP_TARGET_IP "192.168.4.2"
#define UDP_TARGET_PORT 47811
#define UDP_LOCAL_PORT 47812
#define UDP_BROADCAST 0
```

`UDP_BROADCAST 1` lähettää osoitteeseen `255.255.255.255`. Tabletti ja
ESP32 ovat silloin samassa aliverkossa.

## Käännös ja flash

```bash
cd firmware/pressure
pio run -e heltec_v4
pio run -e heltec_v4 -t upload
pio device monitor -e heltec_v4
```

Sarjaportti on 115200 baud. Käynnistyksessä tulostuu, onko aiempi nollaus
ladattu. Uutta nollausta ei tehdä sillä hetkellä.

`platformio.ini` lukitsee alustan `espressif32@6.12.0`, samaan tapaan kuin
mittasalkku. Uudempi 55.x-alusta ei toimi PlatformIO 6.1:n kanssa.

## Vianetsintä

| Oire | Syy |
| --- | --- |
| Tabletti ei näe painetta | WiFi tai kohde-IP väärin, tai tabletti ei kuuntele porttia 47811 |
| Molemmat paineet `null` | Syöttö alle 4,5 V tai yli 5,5 V, tai ADS1015 ei vastaa I2C:ssä |
| Nollaus hylätään | Anturi on vielä linjassa, tai suhde on vika-alueella |
| Lukema hyppää nollaan sähkömittarissa | Tähän firmwareen ei pidä lisätä kenttiä `p` tai `tp` |
