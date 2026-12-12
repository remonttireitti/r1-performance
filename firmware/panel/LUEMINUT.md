# R1-paneeli (Guition JC1060P470C_I_W_Y, ESP32-P4 + C6) – firmware 0.1.10

Erillinen projekti (EI kameravalvonnan firmwarea). Paneeli puhuu Heltec V4:n kanssa UART:lla (`../PROTOCOL.md`), näyttää mittauksen ja hakee analyysin Supabasesta (`r1-monitor-assess`); kaikki laskenta palvelimella.

**0.1.11:** Shelly poistettu paneelilta (ei pollausta, asetusta eikä tekstiä). Sähköteho tulee LoRa-sähkömittarilta (3 × PZEM, `power_lora_node`) Heltecin kautta: UART-rivin `pw`-olio (Heltec ≥ 1.2.0-pw). 1, 2 tai 3 virrallista vaihetta toimii: teho ja virta lasketaan yhteen vain virrallisista vaiheista, virraton / puuttuva vaihe ei kaada mittausta (pilveen `electrical_lN_*` = null virrattomalle). Asetuksista poistettu Shellyn vaihevalinta.
**0.1.10:** korjaus: sivunvaihto (pyyhkäisy) ei toiminut 0.1.9:ssä, koska piilotettu Shelly-popup (`lv_layer_top`, aina CLICKABLE) esti `swipe_page`:n, mutta kosketussuodatin oli jo pysäyttänyt vedon (`lv_indev_reset`) → tileview jäi puoliväliin, otsikko (Asetukset) ja sisältö (Mittaus) eri sivuilla. `swipe_page` ohittaa nyt piilotetut objektit. Asetuksista poistettu «Vain live / Tallenna historiaan» -valinta (kaksoiskappale yläpalkin record-napista; tallennus vain yläpalkista).

**0.1.8:** Mittaus-sivun 8 lämpötilanimeä seuraavat projektin laitetyyppiä ja lämmitys/jäähdytys-tilaa (ILP: webin `r1ProjectMeasurementLabel`-nimet; muut tyypit: entiset yleisnimet). 1-vaihe-Shelly käyttää edelleen L3:a (näkyy Mittaus-sivulla).

**0.1.7:** tallennus synkassa webin kanssa: record-nappi ja Asetusten live/tallennus-valinta aloittavat/lopettavat palvelimen tallennusjakson (`recording: start|stop` r1-monitor-ingestiin), ja paneeli seuraa jaksoa (lähetys-/GET-vastauksen `recording`) eli webistä aloitus/lopetus näkyy paneelissa; tila vaihtuu vasta palvelimen vahvistuksella.

**0.1.6:** OTA-manifestin oletusosoite palautettu samaan kuin 0.1.3 (`https://bestcool.eu/r1-mittari/panel/manifest.json`). Muuten sama kuin 0.1.5.

**0.1.5:** tallennus siirretty yläpalkin pieneen pyöreään record-nappiin (harmaa rengas = ei tallenneta, punainen täytetty/vilkkuva = tallennetaan; ilman projektia avaa valinnan). Iso rivi poistettu Mittaus-sivulta, jotta lämpötilakortin alarivi mahtuu.

**0.1.4:** laitetunnus on pysyvä `R1-` + P4-tehtaan MAC (USB-sarjanumero), ei C6/STA-MACia (`R1PANEL-00E0F14F0000` oli väärä). Refresh-tunnuksen NVS-luku käytti 8 tavun puskuria ja kirjasin katosi uudelleenkäynnistyksessä. Mittaus-sivulla tallennustila ja Aloita/Lopeta («Tallennetaan → projekti» / «Ei tallenneta»; ilman projektia nappi avaa valinnan). Sarjalokiin projektin id/nimi ja lähetyksen HTTP-koodi. Historia syntyy vasta kun tallennus on käynnissä (`live_only=false`).

**0.1.3:** painelähettimen vikakynnys skaalataan syöttöjännitteellä (Carel 10/90 %; «0,5 V / 4,6 V» @ 5 V). Absoluuttinen 0,50 V hälytti 0 barin lukeman, kun syöttö oli alle 5 V.

**0.1.2:** painelähetin irti (~0 V, 22 kΩ alasveto) näytetään harmaana «ei kytketty», ei hälytystä; selvä vika (noin 0,2–0,5 V tai yli 4,6 V, tai huono syöttö) hälyttää edelleen. Projektivalinta: NVS-luku käytti 8 tavun puskuria (UUID ei mahtunut) joten tila jäi «valitse projekti»; korjattu 40 tavuun. Muistutus ei ole hälytys Mittaus-sivulla.

**0.1.1:** boot-kaatuminen korjattu (`heltec_snapshot` / muut getterit ennen `heltec_init`:iä: mutexit luodaan ennen `ui_init`:iä, getterit sietävät NULL-mutexin). Ilman Helteciä (irti/pois päältä) punainen hälytys yläpalkissa ja Mittaus-sivulla «Heltec ei vastaa» (5 s karenssi käynnistyksessä); poistuu kun data palaa. Ääntä ei ole (ES8311-ajuria ei ole paneelissa). Ensimmäinen UI-tick siirretty LVGL-tehtävään (main-pino 8 kB ei riitä tickille).

## Mitä on kopioitu kameravalvonnasta (v0.2.52, bf62d64) – EI muutettu
`board.h`, `display.c/h` (DSI 2 kaistaa 750 Mbps, LDO3 2500 mV, DPI 52 MHz, LCD RST=GPIO0, taustavalo GPIO23, I2C SDA7/SCL8, GT911 0x5D→0x14, rev<3 → PLL_F20M), `lcd_init_cmds.h` (vain `CONFIG_KV_LCD_V2` → `CONFIG_R1P_LCD_V2`), `touch_filter.c/h`, `components/esp_lvgl_port` (0.2.30), `variants/*` (R1P_LCD_V1/V2 -nimi), `sdkconfig.defaults` (SPIRAM 32 MB @200 MHz, esp_hosted C6 SDIO, LVGL 9.5, `CONFIG_LCD_DSI_ISR_CACHE_SAFE=y`), `partitions.csv` (ota_0 0x20000 / ota_1 0x480000, 4,375 MB; ilman model/storage), `hosted_info.c/h`, `wifi_mgr.c/h` (Wi-Fi-tunnukset NVS:ään vasta GOT_IP:n jälkeen; `evlog`/`flashwrite` poistettu), `ui_wifi.c`, `ui_theme.c`, `ui_nochange.c`, fontit.
sdkconfig-erot kameravalvontaan (varmistettu `diff` rev_lt3 + lcd_v1): vain paneelin vahtikoira (task-WDT 15 s + panic, paniikin uudelleenkäynnistys 2 s, brownout, IDLE0/1 valvonta, TLS-varmennepaketti, QR pois). Näyttö/PSRAM/Hosted-asetukset identtiset.

## Rakennus
`./build_all.sh` (4 varianttia: LCD V1/V2 × P4 rev1/rev3; ESP-IDF v5.5.6 `~/esp/esp-idf-v5.5.6`) tai yksi: `../b.sh rev_lt3 lcd_v1`.
Variantti: **LCD V1/V2** (tarra / kameravalvonnassa sama valinta) ja **P4 rev1 (`rev_lt3`) / rev3** (näkyy bootlokissa `ESP32-P4 piirirevisio vX.Y`). Väärä LCD-valinta → valkoinen ruutu/kohinaraita; väärä P4-rev → boot-abort (DSI PHY).
USB-flash: kirjoita VAIN app: `esptool.py --chip esp32p4 write_flash 0x20000 build-<rev>-<lcd>/r1panel.bin`. Ensimmäisellä kerralla (tyhjä flash) myös bootloader 0x2000 (rev3: ks. `flash_args`) + partitions + ota_data. `merge_bin 0x0` pyyhkii NVS:n (Wi-Fi-tunnukset, pilvikirjautuminen).

## Sivut (pyyhkäisy, suomi, isot kosketusalueet)
1. **Mittaus**: sähköteho (LoRa-sähkömittari, virrallisten vaiheiden summa), lämmitys-/jäähdytysteho ja COP (palvelimelta), paineet, 8 lämpötilaa. Tallennus: yläpalkin record-nappi.
2. **Analyytikko**: palvelimen `r1-monitor-assess`-havainnot ja ARVIO-merkintä.
3. **Yhdistetyt anturit**: Heltec/UART, paineanturit, PT1000, LoRa-solmut, LoRa-sähkömittari (tila, ikä, vaiheet, summa).
4. **Asetukset**: Wi-Fi-haku/yhdistys, pilvi (kirjautuminen, projekti, lämmitys/jäähdytys), paneelin OTA, Heltecin OTA, tiedot (versiot, resetin syy, vikaresetit, RAM, Hosted P4/C6), uudelleenkäynnistys.
Arvot tyhjennetään (–) jos Heltec ei ole vastannut 10 s (ei vanhaa arvoa tuoreena).

## Vahtikoira
Laitteisto task-WDT 15 s (LVGL-, UART-, valvoja- ja OTA-tehtävät), ohjelmistovalvoja (`supervisor.c`: UI, UART, verkko, OTA – oma aikaraja per kohde), brownout-nollaus, paniikki → reboot. Resetin syy (RTC + esp_reset_reason) näkyy Asetuksissa. Heltec: Heltec-puolen oma vahtikoira; paneeli ei resetoi Heltecia.

## OTA
Manifesti (`CONFIG_R1P_OTA_MANIFEST_URL`, vaihdettavissa NVS:stä): `variants.<LCDvX-P4revY>` + `heltec`. ECDSA P-256/SHA-256, avain `keys/ota_priv.pem` (vain boxilla!), julkinen `main/ota_pub.pem`. Viestit `r1pnl1|<variantti>|<versio>|<koko>|<sha>` ja `r1hlt1|<versio>|<koko>|<sha>` (oma etuliite, ei `kvota1`, jottei kameravalvonnan avain/allekirjoitus sekoitu). Lataus PSRAMiin → SHA → allekirjoitus → flash taustavalo pois → rollback (`valid_task`: UI pyörinyt ≥5 s ja UART-tehtävä elossa, max 5 min). `make_manifest.py` / `verify_manifest.py` tekevät paikallisen manifestin. Julkaisu: `./publish_ota.sh` → Worker `r1-panel-ota` (`https://r1-panel-ota.young-breeze-062b.workers.dev/manifest.json` ja `https://bestcool.eu/r1-mittari/panel/manifest.json`, reitti vain tuohon polkuun). Yksityisavainta ei kopioida julkaisuun.
Heltec-päivitys: sama manifesti, lähetys UART:lla (`PROTOCOL.md` OTA-osio, pysäytä-ja-odota, 256 t kehys, CRC32+base64), sitten odotetaan `fw`=uusi + `ota_state:valid`.

## Testit (PC)
`test/run.sh` (proto, linkki, vahtikoira, payload, versio/URL, muotoilu; ASan/UBSan), `test/run_ota_sender.sh` (paneelin kehykset Heltecin vastaanottajaa vastaan), `sim/build.sh` (LVGL-simulaattori → `shots/*.png`).
Laitetestit: `../TESTLIST_PANEL.md`.
