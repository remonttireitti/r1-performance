# Testo Smart -lähde: iPhone 16 → tabletti

Tablet ei lue Testo Smart Probe -antureita itse. **iPhone 16** lukee
anturit Bluetoothilla Testo Smart -sovelluksessa ja **jakaa arvot
lähiverkossa**. R1 Mittari -sovellus tabletilla lukee ne verkon yli.

Teston verkkorajapinta on virallinen ja dokumentoitu:
<https://developers.testo.dev/smart/device-to-device/>

```
┌────────────────────┐  discovery UDP :53955  ┌─────────────────────┐
│  iPhone 16         │ ──────────────────────► │  tabletti           │
│  Testo Smart app   │                         │  R1 Mittari         │
│   └ BLE → anturit  │  HTTP :54000            │   └ COP → bc-smartapp│
│   └ HTTP :54000    │ ◄────────────────────── │                      │
└────────────────────┘                         └─────────────────────┘
        │                                          ▲
        └─ live values UDP :53957 (beta) ─────────┘
```

## Kolme kanavaa

| Kanava | Portti | Toimii mittauksen aikana | Vaatii |
| --- | --- | --- | --- |
| Discovery-broadcast | UDP `53955` | **ei** | – |
| Live values -broadcast (beta) | UDP `53957` | **kyllä** | Testo Smart -sovelluksen beta-asetus |
| HTTP | TCP `54000` | kyllä | tunnettu IP-osoite |

1. **Discovery (`53955`)** – Testo Smart lähettää kerran sekunnissa
   broadcastin, jossa on `HttpServerIPv4` eli sovelluksen IP-osoite.
   Tabletti kuuntelee tätä ja oppii iPhonen osoitteen.
2. **Live values (`53957`)** – sama JSON-muoto kuin HTTP, mutta push.
   Lähetetään myös mittauksen ollessa käynnissä. Otetaan käyttöön Testo
   Smart -sovelluksessa: *Asetukset → Lisäasetukset → Test beta features →
   Live values UDP broadcast* (sovellus on käynnistettävä uudelleen).
3. **HTTP (`54000`)** – `GET /api/data/live` palauttaa arvot JSONina.
   Tämä on varma peruspolku.

## Varavaihtoehto: lähiverkon skannaus

Broadcastit ovat usein estettyjä wLAN-ympäristöissä (AP-isolointi,
4G-modeemit, suuret yritysverkot). Siksi tabletti etsii palvelimen itse:

- jos discovery-broadcastia ei ole tullut 8 sekunnin aikana, tabletti
  skannaa oman /24-verkkonsa portin `54000` varalta ja tarkistaa, onko
  vastauksessa Testo Smart -dataa,
- skannaus toistuu 30 sekunnin välein, kunnes palvelin löytyy.

Skannaus tehdään vain, jos mitään muuta ei ole löytynyt, ja se lopetetaan
heti löytyksen jälkeen.

## iPhonen asetukset

1. Asenna **Testo Smart** App Storesta.
2. Anna sovellukselle **Paikallinen verkkosuojaus** -lupa
   (iOS pyytää tätä ensimmäisellä käyttökerralla).
3. Yhdistä anturit Testo Smartissa.
4. Pidä Testo Smart **etualanalla** koko mittauksen ajan – rajapinta on
   käytettävissä vain etualanalla.

## Mittauksen aikana

Testo Smart **ei lähetä discovery-broadcastia mittauksen ollessa käynnissä**.
Sovellus ratkaisee tämän:

- viimeisin löydetty IP-osoite tallennetaan pysyvästi (DataStore),
- ja sitä käytetään HTTP-pollin kohteena,
- jos beta-live-broadcast on päällä, arvot tulevat suoraan pushina.

Jos iPhonen IP muuttuu (esim. vaihdat WiFi-verkkoa), tabletti löytää
uuden osoitteen discovery-broadcastista heti kun mittaus on pysäytetty.

## Käsin annettu IP-osoite

Tabletin **Yhteydet**-paneelissa on Testo Smart -lähteen kenttä:

- **Hae autom.** – käyttää discovery-broadcastia (oletus).
- **Yhdistä** – käyttää syötettyä IP-osoitetta.

Käsin syötetty osoite tallennetaan ja se on etusijalla automaattista
hakua kohti. Hyödyllinen, jos verkko estää broadcastit (AP:n
"client isolation").

## Vianetsinta

```bash
# 1. Onko iPhone näkyvissä discovery-broadcastissa?
nc -ulp 53955
# {"AppVersion":"33.1.0","DeviceId":"SmartProbesApp","HttpServerIPv4":"192.168.178.34",...}

# 2. Toimiiko HTTP-rajapinta?
curl http://192.168.178.34:54000/api/data/live

# 3. Onko live values -broadcast päällä?
nc -ulp 53957
```

| Oire | Syy | Korjaus |
| --- | --- | --- |
| Discovery ei löydä iPhonea | Broadcast estetty verkkossa | Syötä IP käsin |
| HTTP ei vastaa | iPhone ei ole samassa WiFi-verkossa | Tarkista verkot |
| HTTP toimii vain ennen mittausta | Testo Smart suljettu taustalle | Pidä sovellus auki |
| Ei arvoja mittauksen aikana | Discovery hiljenee | Ota beta-broadcast päälle tai käytä tallennettua IP:tä |

## Mittausarvot

Arvot ovat **merkkijonoja** ja desimaalierotin noudattaa Testo Smart
-sovelluksen kieltä (`21.4°C` englanniksi, `21,4°C` saksaksi). Siksi
jäsentäjä on omassa tiedostossa `testo/TestoLiveParser.kt`.

**549i-paine** näkyy differentiaalipaineena (`DifferentialPressure`,
hPa). Kylmäaineen absoluuttipaineen laskentaan tarvitaan absoluuttipaine –
varmista asennus tai käytä painelukemaa, joka on mitattu oikeasta
liitäntäkohdasta.
