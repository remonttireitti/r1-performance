# R1 Mittari — teollisen kylmäprosessin suorituskykyanalyysi

Järjestelmä mittaa kylmäpiirin suorituskykyä (COP) ja raportoi tulokset
bc-smartappiin. Tavoitetasona on Climacheck-kaltainen tarkkuus.

```
┌──────────────────┐  HTTP :54000  ┌────────────────────┐
│  Testo Smart     │ ─────────────► │                    │
│  (samalla        │  127.0.0.1    │   R1 Mittari       │
│   tabletilla)    │               │   (Android)        │
└──────────────────┘               │                    │
                                   │                    │
┌──────────────────┐   UDP :47811  │                    │
│  ESP32 + 3x      │ ─────────────► │                    │
│  PZEM-004T v3.0  │               └─────────┬──────────┘
└──────────────────┘                             │
                                   Supabase  │  r1-monitor-ingest
                                   (bc-       ▼
                               smartapp)  r1_device_readings
```

**Testo Smart pyörii samalla tabletilla kuin R1 Mittari**, joten anturit
luetaan tabletin sisäisestä osoitteesta `http://127.0.0.1:54000`. iPhone ei
ole välittäjänä eikä sitä tarvita lainkaan. Jos Testo Smart joskus pyörii
toisella laitteella (esim. iPhonella), R1 Mittari löytää sen
discovery-broadcastista tai käsin annetulla IP-osoitteella.

## Osat

| Hakemisto | Sisältö |
| --- | --- |
| `android/app/` | Tablet-sovellus, moderni versio (Kotlin + Jetpack Compose, Android 8+) |
| `android/legacy/` | Legacy-versio vanhoille laitteille (Android 4.4, Galaxy Tab 3) |
| `firmware/power_meter/` | ESP32-mittasalkun firmware (3 × PZEM-004T v3.0) |
| `firmware/pressure/` | Heltec WiFi LoRa 32 V4 -pääyksikkö: paineet, kylmäaineen PT1000 ja LoRa |
| `firmware/lora_node/` | Heltec Wireless Stick Lite V3 -etäsolmu (lauhde / keruu) |
| `worker/` | Cloudflare Worker + D1 -backend (erillinen pilvipalvelin) |
| `web/` | Cloudflare Pages -web-UI |
| `docs/` | API-sopimus ja suunnitteludokumentit |
| `tools/` | Työkalut: taulukkogeneraattori, diagnostiikka, asennus |

## Kaksi versiota

| | `app/` (moderni) | `legacy/` (Galaxy Tab 3) |
| --- | --- | --- |
| Android | 8.0+ (API 26) | 4.4 (API 19) |
| Käyttöliittymä | Jetpack Compose | Tavalliset Android-näkymät |
| Riippuvuudet | AndroidX, Compose | Ei AndroidX:ää |
| Tallennus | DataStore | SharedPreferences |

Mittauslogiikka (COP-laskenta, Testo-jäsentäjä, Supabase-asiakas) on
**yhteistä koodia**: legacy-moduuli kääntää samat lähdetiedostot, joten
molemmat laskevat täsmälleen samat luvut.

### Käyttöliittymän ulkoasu

Molemmissa versioissa on sama periaate: **tummalla otsikolla ja navigoinnilla,
vaalealla sisällöllä ja selkeillä luvuilla**.

**Legacy (Galaxy Tab 3):**

- tumma otsikkorivi ja viiden napin segmenttipalkki (Mittaus, Anturit,
  Yhteydet, Kylmäaine, Raportit) – aktiivinen välilehti on sinisellä
- otsikkorivissä näkyy koko ajan yhteyden ja mittauksen tila
- mittausnäkymän yläreunassa KPI-pillerit: COP, kylmäteho, sähköteho,
  ilmapuolen teho, ylikuuma/alijäähdytys ja kylmäaineen määrä sekä
  lauhdutinpuolen teho, ilman kosteus ja ilmapuolen COP
- KPI-pillereiden alla **trendikaavio**: napit valitsevat mittarin
  (Jäähdytys, COP, Höyrystin, Lauhdutin, Sähkö) ja käyrä täyttyy mittauksen
  aikana
- tilatekstit (yhteys, mittaus, synkki, raportin tulos) väreillä korostetuissa
  "pilleissä": vihreä = kunnossa, keltainen = varoitus, punainen = virhe
- **Tallenna lukema** -nappi lähettää hetkellisen lukeman bc-smartappiin
  ilman jatkuvaa synkkiä

**Moderni (Compose):**

- tumma sivupalkki ja valkoinen yläreuna, jossa näkymän nimi ja
  tilachipit (mittaus käynnissä / Testo yhdetetty)
- paneelikortit, joissa sininen korostusviiva, ja KPI-tiilit, joissa
  lukeman väri kertoo COP:n tason
- mittausnäkymässä KPI-tiilit ja niiden alla **trendikaavio** (Canvas),
  jossa mittarin valinta omilla napeilla
- kirjautumisnäkymä tumman taustan päällä

**Yhteyden tila (molemmat versiot):**

- tila perustuu viimeisimmän datan ikään, ei yksittäiseen virheeseen:
  yhteys on voimassa, kunnes dataa ei ole saatu 15 sekuntiin
- tilanäytössä kerrotaan myös datan ikä: "Yhdetetty · data 3 s sitten" tai
  "Ei yhteyttä · viimeisin data 40 s sitten"
- yksittäinen lukuvirhe ei kytke yhteyttä pois eikä poista antureita
  listasta – käyttäjä näkee viimeisimmät kanavat ja arvot myös katkoksen
  jälkeen
- mittauksen voi käynnistää myös ilman Testo-yhteyttä: näytöllä kerrotaan
  "ei anturidataa" -varoitus

**Anturit eivät "heilu" päänäytöllä (molemmat versiot):**

- jokainen Testo-kanava on kompakti rivi: laite · kanava, live-arvo, rooli ja
  avausnuoli
- roolivalitsin ja ilmanvirtauksen mittauskohta näkyvät **vasta avatussa
  rivissä**, ja vain yksi rivi kerrallaan saa olla auki
- live-arvot päivittyvät ilman että listaa rakennetaan uudelleen
- kun Testo on yhdetetty, yhteysnäkymässä näkyy vain tila ja
  "Vaihda lähde" -nappi – käsinkirjoitettavaa IP-kenttää ei ole näkyvissä
- modernissa versiossa **Kylmäaine** on oma välilehtinsä (Mittaus, Anturit,
  Kylmäaine, Raportit, Yhteydet, Asetukset)


## Tablet-sovellus

### Tietolähteet

**Testo Smart → HTTP (samalta tabletilta).** Testo Smart -sovellus on
asennettu **samalle tabletille**, jolla R1 Mittari pyörii. Se yhdistää
anturit Bluetoothilla ja avaa verkkorajapinnan, jota R1 Mittari lukee
(<https://developers.testo.dev/smart/device-to-device/>):

1. **Lukeminen.** `GET http://127.0.0.1:54000/api/data/live` palauttaa
   kaikkien kytkettyjen antureiden arvot JSON-muodossa. Tämä on
   perustapa.
2. **Löytäminen (jos Testo Smart on toisella laitteella).** Testo Smart
   lähettää UDP-broadcastin porttiin `53955`, jossa on sen IP-osoite
   verkkossa. R1 Mittari käyttää tätä automaattisesti ja muistaa osoitteen.
3. **Push (beta).** Testo Smart voi lähettää arvot suoraan broadcastina
   porttiin `53957` – tämä toimii myös mittauksen aikana, jolloin
   discovery-broadcast hiljenee.
4. **Varavaihtoehto.** Jos broadcast ei tule lainkaan perille (wLAN estää
   broadcastit), tabletti skannaa oman /24-verkkonsa portin `54000` varalta.

Arvot ovat **merkkijonoja** (`"21.4°C"`, `"12.35hPa"`) ja desimaalierotin
noudattaa Testo Smart -sovelluksen kieltä. Siksi tiedostossa
`testo/TestoLiveParser.kt` on oma jäsentäjä, joka käsittelee yksiköt ja
kielikohtaiset erottimet.

**Rajoite:** rajapinta on käytettävissä vain, kun Testo Smart on
etualanalla. Android 4.4:lla kannattaa kytkeä akun optimointi pois päältä,
ettei järjestelmä sulje Testo Smartia taustalla. Testo Smart yhdistää
anturit Bluetoothilla, joten R1 Mittari ei tarvitse BLE-yhteyksiä lainkaan.

**R1 Mittari** tallentaa viimeisimmän löydetyn IP-osoitteen pysyvästi,
koska discovery-broadcastia ei lähetetä mittauksen aikana. Käsin syötetty
IP-osoite onnistuu myös. Ks.
[`docs/testo-lahde.md`](docs/testo-lahde.md).

**549i-paine** tulee kanavasta `PressureT549i` yksiköllä **bar**. Anturin
mittausalue −1…+60 bar tarkoittaa, että luku on suhteellinen paine
ilmanpaineeseen nähden (**bar g**) – suoraan bc-smartappin `p_low_barg` /
`p_high_barg`-kenttiin. Huomioi myös, että Testo kirjoittaa negatiiviset
arvot **Unicode-miinuksella** (U+2212) ja suomeksi pilkkudesimaalilla.

**Vianetsintä ilman tablettia:**

```powershell
.\tools\testo-diagnose.ps1                 # kuuntele broadcast + hae data
.\tools\testo-diagnose.ps1 -Ip 192.168.1.5 # hakee suoraan
.\tools\testo-diagnose.ps1 -Serve          # ellisimoi Testo Smart
```

**ESP32 → UDP.** Mittasalkku (ESP32 Mini + 3 × PZEM-004T v3.0 Modbus
RTU -ketjutus) liittyy 4G-modeemin WiFi-verkkoon ja lähettää
mittausarvot UDP-datagrammeina porttiin `47811`.

**ESP32-paine → sama UDP.** Erillinen ESP32 + ADS1015 lukee kaksi
Carel-painelähetintä ja lisää samaan protokollaan kentät `p_low`,
`p_high`, syöttöjännitteen ja vikatilan. Tehokentät säilyvät ennallaan.
Ks. [`firmware/pressure/README.md`](firmware/pressure/README.md).

### COP-laskenta

```
Q_kylmä = ṁ · (h₁ − h₄)
COP     = Q_kylmä / P_sähkö
```

- **h₁, h₄** – kylmäaineen entalpiat, joista saadaan paine- ja
  lämpötilat CoolPropilla generoiduista taulukoista
  (`assets/refrigerant-tables.json`).
- **ṁ** – massavirta. Lähde:
  - *EN12900-kertoimet* (10 kerrointa) valitulle kompressorille → tarkka,
  - *pyyhkäisytilavuus + ηv-arvio* → karkea vaihtoehto.
- **P_sähkö** – ESP32-mittasalkun mitattu pätöteho (1 vaihe tai summa
  kolmesta vaiheesta riippuen syötöstä).

Massavirtaa **ei** mitata putkesta, vaan se lasketaan kompressorin
ominaisuuksista. Putken lämpötila- ja painemittaukset riittävät
kylmätehon laskentaan vain, jos massavirta tunnetaan.

### Anturikanavat ja roolit

R1 Mittari ei rajoita Testo-antureita: **jokainen Testo Smart -sovelluksen
mittauskanava** tulkitaan omaksi mittaukseksi (lämpötila, paine, alipaine,
ilman nopeus, tilavirtaus, kosteus, kastepiste, teho, energia, virta,
jännite). Kanavat on jaettu rooleille **kanavakohtaisesti**, joten esimerkiksi
510i:n differentiaalipaine ja tilavirtaus voivat olla eri rooleissa.

Roolivalikko rajataan kanavan tyypin mukaan: paineanturiin tarjotaan vain
painerooleja (matalapaine, korkeapaine, **alipaine** tyhjennystä varten) ja
lämpötilaanturiin vain lämpötilarooleja (imukaasu, kuumakaasu, nestelinja,
kento, höyrystin/lauhdutin ilma ja vesi).

Kosteus- ja kastepistekanaville on oma roolinsa **molemmille puolille**:
höyrystin ja lauhdutin, ilma sisään ja ulos. Näin voidaan mitata esimerkiksi
ilmalauhduttimen tehoa märän ilman entalpiasta (ks. alla). Yleinen "Kosteus"-
ja "Kastepiste"-rooli täyttävät vain yleiset kentät.

### Ilmanvirtauksen mittauskohta (pihtimittari)

Pihtimittarilla (Testo 405i/510i) mitataan ilman **nopeus**. Ilman määrä
saadaan, kun mittauskohta tiedetään:

- **suunta** – imu vai ulospuhallus
- **aukon muoto** – pyöreä (halkaisija) tai ruutukko (leveys × korkeus)
- **poikkipinta** – lasketaan mitasta

```
V̇ = v · A        (m³/h = m/s · m² · 3600)
Q  = ṁ · cp · ΔT   (ilmalle cp = 1,005 kJ/(kg·K), ρ = 1,2 kg/m³)
```

Höyrystin- ja lauhdutinpuolen ilman lämpötilaerosta saadaan lämpöteho, ja
lämpötehon ja sähkötehon suhteesta **ilmapuolen COP** – näin saadaan esimerkiksi
ilmalauhduttimen teho ilman kylmäpiirin massavirran arviointia.

### Ilmapuolen teho märän ilman entaliasta (kosteusanturit)

Kun ilman **suhteellinen kosteus** tunnetaan molemmilta puolilta, lämpöteho
lasketaan märän ilman entalpiaerona pelkkän lämpötilaeron sijaan. Näin saa
esimerkiksi **ilmalauhduttimen lämpötehon**, jota käytetään lämmönluovutusasteen
tarkistukseen.

```
p_ws  = 6,112 · exp(17,62 · t / (243,12 + t))      (Magnus, hPa)
w     = 0,62198 · φ · p_ws / (p − φ · p_ws)       (kg/kg kuivaa ilmaa)
h     = 1,005 · t + w · (2501 + 1,86 · t)          (kJ/kg kuivaa ilmaa)
ṁ_dry = (p − φ_in · p_ws_in) · V̇ / (R_d · T_in)  (kg/s)
Q     = ṁ_dry · (h_in − h_out)                   (kW)
```

Merkki on sama kuin kuivassa laskennassa: positiivinen arvo tarkoittaa, että
ilma jäähtyy (lämpöä poistuu ilmasta), negatiivinen että ilma lämpiää.
Ilman kosteutta mittaus käyttää vanhaa ΔT-laskentaa, ja käyttöliittymä
kertoo käytetyn menetelmän ("märä ilma (entalpia)" tai "kuiva ilma (ΔT)").

Kosteus- ja kastepiste-arvot sekä molempien puolten ilmapuolen tehot
lähetetään bc-smartappiin (`evap_air_humidity_*_pct`, `cond_air_humidity_*_pct`,
`evap_air_dewpoint_*_c`, `cond_air_dewpoint_*_c`, `evap_air_capacity_kw`,
`cond_air_capacity_kw`).

### Sähkötehon lähteet

Sähköteho voidaan ottaa neljästä lähteestä:

| Lähde | Kuvaus |
| --- | --- |
| ESP32-mittasalkku | 3-vaiheessa kolmen vaiheen summa, **1-vaiheessa vaiheen 1 pätöteho** |
| Teston tehokanava | Anturi raportoi tehon suoraan (W) |
| Käsilukema | Käyttäjä syöttää pätötehon (kW) |
| Arvio ilmanvirtauksesta | P = Q_ilma / vertailu-COP (arvio, ei mittaus) |

### Kylmäaine (vaaka)

Kylmäaineen määrää seurataan vaa'an avulla: vaaalta luettu paino, nollapiste
tyhjälle järjestelmälle ja erillinen **lisäys- ja talteenottomerkintä**.
Järjestelmässä oleva määrä (kg), lisätty ja talteenotettu määrä lähetetään
mittauksen mukana bc-smartappiin, jolloin mittaus ja kylmäaineen määrä
kulkevat yhdessä.

### Palveluraportit: tyhjennys ja tiiveyskoe

Sovelluksessa on kaksi palveluraporttia, jotka tallennetaan laitteelle ja
voidaan jakaa **PDF-muodossa**:

- **Tyhjennys** – seuraa absoluuttipaineen laskua alipainemittarilla
  (gauge → absoluutti + 1,01325 bar). Raportti kertoo aloituspaineen, syvimmän
  tyhjennyksen (mbar ja µmHg), tavoitetasoon kuluneen ajan ja sen, pidettiinkö
  tyhjiötasoa vaadittu aika. Tavoite (mbar) ja pidätysaika ovat säädettävissä.
- **Tiiveyskoe** – seuraa paineen pudotusta typellä täytetyssä järjestelmässä.
  Pudutusnopeus (mbar/h) lasketaan ja verrataan sallittuun rajaan; lämpötilan
  muutos korjataan ihanteellisen kaasun mukaan, jottei lämpötilan aiheuttama
  paineenmuutos vääristä tulosta. Raportti sisältää testipaineen, pudotuksen,
  nopeuden ja hyväksymisratkaisun.

### Laitetunnus

Jokainen tabletti saa vakaan tunnuksen, jolla bc-smartappi erottaa
laitteet toisistaan:

```
TAB-<sha256(ANDROID_ID + sovellustunnus)[0:8]>-<[8:16]>
```

Tunnus on sama kaikilla asennuksilla ja sovelluksen päivityksillä.
Laitteen rekisteröinti tapahtuu bc-smartappin **olemassa olevaan**
`r1_devices`-rekisteriin – ei erilliseen tauluun.

Rekisteröinti tehdään **kerran kirjautumista kohti**
(`r1_register_device`-RPC). Yritys on valinnainen: laite voi olla
käyttäjäkohtainen, ja rekisteröinti onnistuu myös ilman yritystä.
RPC kiertää laitteen avaimen joka kerta, joten turha rekisteröinti rikkoo
muualla käytössä olevan avaimen. Avain kierretään siksi vain virhetilanteessa,
kun palvelin hylkää sen (401).

### Kirjautuminen ja käyttäjähallinta

Kirjautuminen bc-smartappiin on kertaluonteinen: tunnukset tallennetaan
laitteelle ja istunto uudistetaan itse.

| Tilanne | Tapahtuu |
| --- | --- |
| Käynnistys | Tallennetut tunnukset uudistetaan refresh tokenilla → kirjautumista ei tarvita uudelleen |
| Tunnukset hylätty (401) | Kirjautumisnäkymä näyttää "Istunto on vanhentunut – kirjaudu uudelleen" |
| Pilvi ei tavoitettavissa | Kirjautuminen **säilyy**, mittaus ja COP-laskenta jatkuvat, synkki alkaa kun yhteys palaa |
| Lähetysvirhe (401) | Istunto uudistetaan kerran ja lähetystä yritetään uudelleen |

Käyttäjän voi vaihtaa ilman, että laitteen asetukset katoavat:

- **Moderni versio**: sivupalkin "Tämä laite" -kortti näyttää kirjautuneen
  käyttäjän sähköpostin, tilan "Yhdistetty / Ei yhdistetty bc-smartappiin"
  ja painikkeen **Vaihda käyttäjä**.
- **Legacy-versio**: Yhteydet-näkymässä on kortti **Käyttäjä**, jossa näkyvät
  kirjautunut käyttäjä, laitteen nimi ja tunnus, rekisteröinnin tila sekä
  painike **Vaihda käyttäjä**.

"Vaihda käyttäjä" poistaa vain kirjautumistiedot. Laitteen avain, anturikanavien
roolit ja Testo Smart -lähde säilyvät, joten uusi käyttäjä pääsee heti
mittaamaan. Sama sääntö on yhteinen molemmissa versioissa
(`data/SessionKeys.kt`).

### Synkki bc-smartappiin

Näytteet lähetetään olemassa olevaan `r1-monitor-ingest`-edge-funktioon
headerilla `x-device-key`. Avaimet vastaavat bc-smartappin odotuksia:

| Avain | Yksikkö | Lähde |
| --- | --- | --- |
| `p_low_barg` | bar(g) | Testo matalapaineanturi |
| `p_high_barg` | bar(g) | Testo korkeapaineanturi |
| `t_suction_c` | °C | Testo imukaasu |
| `t_discharge_c` | °C | Testo kuumakaasu |
| `t_liquid_c` | °C | Testo nestelinja |
| `electrical_power_w` | **W** | ESP32-mittasalkku |

**Yksiköt ovat kriittisiä** – paineissa baarit (gauge), tehos watit.

### Käännös

```bash
cd android
$env:JAVA_HOME="C:\Users\Administrator\tools\jdk-17.0.21+9"
$env:ANDROID_HOME="C:\Users\Administrator\tools\android-sdk"
.\gradlew.bat assembleDebug        # APK
.\gradlew.bat testDebugUnitTest    # 127 testiä
```

Tarvitaan JDK 17 ja Android SDK (compileSdk 35, build-tools 35.0.0).

Supabase-parametrit ohitetaan buildissä:

```bash
.\gradlew.bat assembleDebug -PSUPABASE_URL=https://xxx.supabase.co -PSUPABASE_ANON_KEY=sb_publishable_xxx
```

## Mittasalkun firmware

Ks. [`firmware/power_meter/README.md`](firmware/power_meter/README.md).

- ESP32 Mini + 3 × PZEM-004T v3.0 (Modbus RTU, RS485-ketjutus)
- Lähetys **BLE:llä** (NimBLE) ja/tai **UDP:lla** WiFi-verkossa
- Asetukset `firmware/power_meter/src/config.h`:tiedostossa
  (`PHASE_MODE` 1 tai 3 vaihe, WiFi-verkkotiedot, UDP-osoite ja -portti)
- Käännös: `cd firmware/power_meter; pio run -e esp32dev`

## Tabletille asentaminen

Release-APK allekirjoitetaan ja se voidaan asentaa suoraan:

```bash
cd android
.\gradlew.bat assembleRelease
# -> app/build/outputs/apk/release/app-release.apk
```

**Asennus USB:n kautta (Windows):**

```bash
adb devices                      # tabletin on oltava USB-debug-tilassa
adb install -r app/build/outputs/apk/release/app-release.apk
```

**Asennus ilman USB:ta:** kopioi APK esimerkiksi USB-muistiin, avaa se
tabletilla ja salli "asenna tuntemattomista lähteistä" -asetus.

Tabletin on oltava **vaakanäytöllä**. Mittauksen ajaksi **Testo Smart on
pidettävä etualanalla**, jotta anturitiedot ovat luettavissa.

### Laitteen vaatimukset

| Vaatimus | `app/` (moderni) | `legacy/` (Galaxy Tab 3) |
| --- | --- | --- |
| Android | **8.0 (API 26)**+ | **4.4 (API 19)** |
| Näyttö | vaakanäyttö | vaakanäyttö |
| WiFi | sama verkko kuin Testo Smart ja ESP32 | sama verkko kuin ESP32 |

Molemmat versiot lukevat Testo Smart -dataa lähiverkosta
(`http://<ip>:54000/api/data/live`). Jos Testo Smart pyörii **samalla
laitteella**, riittää `127.0.0.1` -osoite.

### Asennus

```powershell
# Moderni versio (Android 8+)
cd android
.\gradlew.bat :app:assembleRelease
# -> app/build/outputs/apk/release/app-release.apk

# Legacy-versio (Galaxy Tab 3, Android 4.4)
.\gradlew.bat :legacy:assembleRelease
# -> legacy/build/outputs/apk/release/legacy-release.apk
```

**Asennus USB:n kautta (Windows):**

```powershell
# Odottaa tabletin valtuutusta ja asentaa oikean APK:n automaattisesti
.\tools\install-tablet.ps1
```

Tabletilla pitää hyväksyä "Salli USB-vianmääritys" -ikkuna. Jos sitä ei
tule näkyviin, vaihda Asetukset → Sovellukset → Kehittajasetukset →
USB-vianmääritys pois ja takaisin päälle.

**Asennus ilman USB:ta:** kopioi APK esimerkiksi USB-muistiin, avaa se
tabletilla ja salli "asenna tuntemattomista lähteistä" -asetus.
Vaihtoehtona ladataan APK selaimella:

```powershell
cd android/legacy/build/outputs/apk/release
python -m http.server 8000
# tabletilla: http://<tietokoneen-IP>:8000/legacy-release.apk
```

### Mittauksen ajaksi

Testo Smart on pidettävä **etualanalla**, jotta sen HTTP-palvelin on
käytettävissä. Android 4.4:lla kannattaa kytkeä akun optimointi pois
päältä, ettei järjestelmä sulje sovellusta taustalla.


## Työkalut

```bash
python tools/generate_refrigerant_tables.py
```

Generoi CoolPropilla kylmäaineiden kylläisyys- ja ylikuumen taulukot
(R410A, R32, R290, R134a, R407C) tiedostoon
`android/app/src/main/assets/refrigerant-tables.json` ja
`web/src/data/refrigerant-tables.json`. Samaa dataa käyttää sekä tabletti
etti pilvipalvelu, joten molemmat raporttoivat samat luvut.
