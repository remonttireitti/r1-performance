# Testo Smart -lähde R1 Mittari -sovellukselle

Testo Smart pyörii **samalla tabletilla** kuin R1 Mittari. Se yhdistää
anturit Bluetoothilla ja avaa verkkorajapinnan, jota R1 Mittari lukee.
iPhone ei ole välittäjänä eikä sitä tarvita lainkaan.

Teston verkkorajapinta on virallinen ja dokumentoitu:
<https://developers.testo.dev/smart/device-to-device/>

```
┌──────────────────────┐  127.0.0.1:54000  ┌─────────────────────┐
│  Testo Smart (tablet)│ ─────────────────► │  R1 Mittari         │
│   └ BLE → anturit    │                    │   └ COP → bc-smartapp│
└──────────────────────┘                    └─────────────────────┘
```

## Perustapa: localhost

R1 Mittari kysyy ensin osoitetta `http://127.0.0.1:54000/api/data/live`.
Testo Smart avaa HTTP-palvelimen porttiin `54000` **kaikilla
verkkoliitännöillä**, joten sama laite pääsee siihen myös loopbackin
kautta.

Vastaus sisältää kaikkien kytkettyjen antureiden arvot:

```json
{"40123456":{"DeviceId":"T115i","Serial":"40123456","Temperature":"21,4°C"},
 "51234567":{"DeviceId":"T549i","Serial":"51234567","PressureT549i":"−0,13bar"},
 "AppVersion":"32.1.8.108231"}
```

**HUOM:** Testo Smart on pidettävä **etualanalla**. Teston dokumentaatio
sanoo, että rajapinta on käytettävissä vain etualanalla ollessa. Android
4.4:lla kannattaa kytkeä akun optimointi pois päältä, ettei järjestelmä
sulje Testo Smartia taustalla.

## Jos Testo Smart pyörii toisella laitteella

Esimerkiksi kun anturit ovat kytketty iPhoneen ja tabletti toimii vain
näyttönä. Silloin R1 Mittari käyttää kolmea kanavaa:

| Kanava | Portti | Toimii mittauksen aikana |
| --- | --- | --- |
| Discovery-broadcast (IP-osoite) | UDP `53955` | ei |
| Live values -broadcast (beta, push) | UDP `53957` | **kyllä** |
| HTTP | TCP `54000` | kyllä |

1. **Discovery (`53955`)** – Testo Smart lähettää kerran sekunnissa
   broadcastin, jossa on `HttpServerIPv4` eli sovelluksen IP-osoite.
2. **Live values (`53957`)** – sama JSON-muoto kuin HTTP, mutta push.
   Otetaan käyttöön Testo Smart -sovelluksessa: *Asetukset → Lisäasetukset →
   Test beta features → Live values UDP broadcast* (sovellus käynnistettävä
   uudelleen).
3. **HTTP (`54000`)** – `GET /api/data/live`.

Osoite löytyy automaattisesti, mutta sen voi myös antaa käsin
(**Yhteydet → Testo Smart -lähde → IP-osoite**).

## Varavaihtoehto: lähiverkon skannaus

Broadcastit ovat usein estettyjä wLAN-ympäristöissä (AP-isolointi,
4G-modeemit, suuret yritysverkot). Siksi sovellus etsii palvelimen itse:

- jos discovery-broadcastia ei ole tullut 8 sekunnin aikana, tabletti
  skannaa oman /24-verkkonsa portin `54000` varalta ja tarkistaa, onko
  vastauksessa Testo Smart -dataa,
- skannaus toistuu 30 sekunnin välein, kunnes palvelin löytyy.

Skannaus tehdään vain, jos mitään muuta ei ole löytynyt, ja se lopetetaan
heti löydön jälkeen.

## Mittausarvot

Arvot ovat **merkkijonoja** ja desimaalierotin noudattaa Testo Smart
-sovelluksen kieltä (`21.4°C` englanniksi, `21,4°C` suomeksi). Siksi
jäsentäjä on omassa tiedostossa `testo/TestoLiveParser.kt`.

### 549i-paine: bar(g)

549i ilmoittaa kanavan **`PressureT549i`** yksiköllä **bar**. Anturin
mittausalue on −1…+60 bar, joten luku on **suhteellinen paine ilmanpaineeseen
nähden** (bar g) – juuri se mitä bc-smartappi odottaa kentissä `p_low_barg`
ja `p_high_barg`. Negatiivinen arvo on normaali (tyhjiö/low line).

Esimerkki oikeasta Testo Smart -asennuksesta (versio 32.1.8):

```json
{"47025034":{"DeviceId":"T549i","PressureT549i":"−0,13bar","Serial":"47025034"},
 "AppVersion":"32.1.8.108231"}
```

Kaksi huomiota tähän:

- miinus on **Unicode U+2212**, ei ASCII-hyphen (`−0,13bar`). Jäsentäjä
  normalisoi kaikki miinus- ja viivatyypit.
- 510i (ilmavirtaus) ilmoittaa eri kanavan: `DifferentialPressure` yksiköllä
  **hPa**. Se on paine-ero, ei absoluuttipaine, eikä sitä voi käyttää
  kylmäaineen paineena.

## Vianetsintä ilman tablettia

```powershell
# Kuuntele discovery-broadcastia ja hae data automaattisesti
.\tools\testo-diagnose.ps1

# Hae suoraan osoitteesta
.\tools\testo-diagnose.ps1 -Ip 127.0.0.1

# Ellisimoi Testo Smart (tabletilla anna IP 127.0.0.1)
.\tools\testo-diagnose.ps1 -Serve
```
