# 1.0.5 – mittausnäkymä ja R32-interpolointikorjaus

11.11.2026, Europe/Kiev (UTC+2). Päänäkymä on nyt kaavio + laskentapaneeli + alapuolinen suomenkielinen arvio; muut tiedot ovat pienissä otsakekontrolleissa tai Asetukset-sivuilla. Kaikkien mittauspisteiden piirikaavio ja R1-ikoni ovat mukana.

- 54 yksikkö-/sopimustestiä hyväksytty. Lisäksi aiempi saman ajon live-iPhone varmisti 3 anturia / 4 kanavaa. WPF-kääntö: 0 virhettä, 0 varoitusta.
- R32:n virhe toistettu ja korjattu: 4,41 bar(g) = 5,42325 bar(a). Vanha poiminta käytti 5,0 bar(a):n riviä −14,3306 °C. Korjattu interpolointi −12,061726 °C, riippumaton CoolProp 8.0.0 −12,049269 °C. Tulistus 18,4 °C imukaasulla 30,461726 K (ei vanha 32,7306 K). Oikea vertailu ei ole −3…−4 °C.
- Vaihtimien ilma/nestepisteet piilotetaan projektin laitetyypin mukaan. PZEM:n e on Wh → kWh / 1000. Fyysistä ESP32:ta ei saatu testissä; per-vaihe/yksikkösopimus on mock-testattu.
- Käyttäjän oma tallennettu istunto palautui ja refresh onnistui, PC-avain säilyi. Omat 5 avointa projektia ja valitun rivin kylmäaine/circuit luettiin RLS-istunnolla. Tuotantoon ei tehty suoria tietokantamuutoksia.
- describe_tables vahvisti: r1_projects sisältää circuit, mutta ei vaihemäärä- tai kompressorikenttiä. Näitä ei täytetä paikallisilla oletuksilla. Lopullinen palvelinsopimus on vielä web-työn vastuulla; ingest on edelleen hardware_id-reititetty.
- Käsinarvot ovat nimenomaisesti analyysiarvoja, eivät anturidataa: ne täydentävät puuttuvat arvot kaavioon/laskentaan/arvioon, mutta alkuperäinen anturipaketti ja sen arkisto/lähetys säilyvät erillään.
- 1.0.4:n tuotantovarmennus 08.10.14 Europe/Kiev: HTTP 200, accepted=5, tämän käynnistyskerran yhteensä 8 hyväksyttyä, pending=0, saved_user=true, pairing_unchanged=true. 1.0.5:n lopullinen ajo ja kuvakaappaukset kirjataan erikseen tämän tarkistuksen jälkeen.

## Historialliset varmennukset (alla)
# Lopullinen versio 1.0.3 – automaattinen mittaus, 0,5 s -valmius ja projektivalitsimen sovitin

- **41/41 testiä hyväksytty** (40 yksikkö-/sopimustestiä ja live-iPhone). Oletusväli 2 s, sallittu 0,5–60 s. Monotoninen 0,5 s ajastin, todellinen UTC-recorded_at, ei takautuvia keinotekoisia näytteitä. Testo-pollauksen aloitukset ajastetaan noin 1 s välein (ei HTTP-kesto + 1 s).
- Tuotantoon lähtee 10 s erinä nykyisellä PC:n omalla avaimella; vanha paritus säilytetty. Ingest tukee jo 1–100 näytteen eriä; 0,5 s / 10 s = noin 20 näytettä/erä. Palvelinkoodiin ei tehty muutoksia.
- Teston päivityshavainnointi: 20 HTTP-lukua noin 0,5 s välein, kaikki 3 anturia mukana. Paine oli 4,91 bar alussa, 4,90 bar kohdassa 2,695 s, 4,91 bar kohdassa 3,629 s ja 4,90 bar kohdassa 4,172 s. Näkyviä arvonmuutoksia siis havaittiin **0,543–0,934 s välein** tässä osassa testiä. Se ei todista tasavälistä sisäistä BLE-päivitystaajuutta: JSON:ssa ei ole lähdeaikaleimaa ja hidas paineen muutos / 0,01 bar resoluutio voi jättää monta päivitystä samanarvoisiksi. Tarkka anturin oma päivitysjakso ei tästä rajapinnasta yksin varmistu; HTTP-vastausviive ja mittausresoluutio vaikuttavat havaittuihin muutosväleihin.
- **Mittaus / projekti** -valitsin on valmisteltu asiakas / kohde / laitetyyppi / nimi -listalle. Valinta tallentuu `IMeasurementSelectionStore`-sovittimen kautta. Uuden laiteavainrajapinnan haku on tarkoituksella stub (`IOpenMeasurementProvider`); uusi project_id-kenttä lisätään vasta web-PR:n dokumentoimaan sopimukseen. Nykyinen lähetys pysyy yhteensopivana.

Lopullinen 1.0.3 varmennettu 07.44.43 (Europe/Kiev, UTC+2): **HTTP 200**, alkuperäinen runko `{"accepted":5,"hardware_id":"PC-D24CC202DE1073F7","projects":5}`, error=null. Ilman painalluksia 4 onnistunutta erälähetystä / 21 hyväksyttyä näytettä (sisältää ennen uudelleenkäynnistystä kertyneen jonon), jonossa 0. Tuoreiden näytteiden välit olivat noin 2,005–2,041 s. Olemassa oleva PC-avain säilytettiin, tuotantoon ei tehty suoria tietokantakirjoituksia.

Aiemmat todelliset HTTP 200 -vastaukset ja ajastusmittaukset alla. Sovelluksen jatkuvuus näkyy myös `%LOCALAPPDATA%\R1 Mittari PC\latest-ingest.json`-tiedostossa.

---

# Automaattitila ja 2 sekunnin näytteet – 1.0.2

11.11.2026 noin 07.38–07.39 (Europe/Kiev, UTC+2): julkaistu exe 1.0.2 käynnistettiin normaalisti uudelleen. Aloituspainiketta tai lähetysvalintaa ei painettu, koska niitä ei enää ole. Käyttäjän olemassa oleva PC-paritus ja auth.dpapi säilyivät koskemattomina (avaintiedoston viimeisin muutos yhä 07.26.33 Europe/Kiev).

- 36 yksikkö-/sopimustestiä + live-iPhone: **37 hyväksytty, 0 hylätty**. Julkaisu onnistui.
- Näyte oletuksena **2 s**, asetuksissa **1–60 s**. Testo-luku noin **1 s**. Pysyvä lähetysjono siirretään erissä **10 s** välein, jokaisen näytteen alkuperäinen `recorded_at` säilyttäen. Kuljetusviive ei muuta näytteen aikaleimaa.
- Uudelleenkäynnistyksen jälkeinen automaattinen HTTP-vastaus 07.38.39 (Europe/Kiev): **HTTP 200**, runko täsmälleen `{"accepted":4,"hardware_id":"PC-D24CC202DE1073F7","projects":4}`; error=null.
- Tämän käynnistyskerran 2 ensimmäistä automaattista lähetystä hyväksyivät yhteensä 5 näytettä; seuraavan erän yksi näyte oli pysyvässä jonossa. Lähetys tapahtui vain r1-monitor-ingest-rajapinnan kautta, ei suoraan tietokantaan.
- Diagnostiikan tuoreet näyteajat olivat 07.38.28,829; 30,907; 32,910; 35,166; 37,219; 39,223 (Europe/Kiev). Mitatut välit noin 2,00–2,26 s. Nämä ovat samat alkuperäiset UTC-aikaleimat, jotka lähtevät payloadin `recorded_at`-kentässä.
- Testo-HTTP:tä luettiin lisäksi 10 kertaa noin 1 s välein: kaikki 3 anturia / 4 kanavaa mukana. Paine muuttui havainnointijaksolla 5,11 → 5,10 bar. Teston JSON ei sisällä anturin omaa lähdeaikaleimaa: sen sisäistä BLE-/välimuistin päivitysjaksoa ei voi päätellä varmasti näin hitaasti muuttuvasta arvosta. 4 s muuttumaton lukema ei todista 4 s päivitysjaksoa.
- Mahdollinen ingest-virheen alkuperäinen vastausrunko säilytetään latest-ingest.json-diagnostiikassa; sen verbatim-säilyminen on testattu mock 403 -vastauksella. Tässä tuotantotestissä ei ilmennyt ingest-virhettä.

Alla ensimmäisten versioiden historialliset varmennukset; yllä oleva 1.0.2 korvaa vanhat manuaalisen käynnistyksen ohjeet.

---

# Automaattitilan varmennus 1.0.1

11.11.2026 noin 07.35 (Europe/Kiev, UTC+2): julkaistu exe vaihdettiin ja sovellus käynnistettiin uudelleen normaalisti ilman valintoja tai painalluksia. Nykyinen PC-paritus ja auth.dpapi säilytettiin koskemattomina.

- 35 yksikkö-/sopimustestiä + live-iPhone: **36 hyväksytty, 0 hylätty**. Kääntö onnistui.
- Mittaus ja lähetys käynnistyvät automaattisesti; tuore anturidata käynnistää tallennuksen. Tauko on vain Yhteydet-asetuksissa ja koskee tätä käynnistyskertaa. Diagnostiikan --smoke-tilassa ei edelleenkään lähetetä.
- PC-D24CC202DE1073F7: **HTTP 200**, vastauksen alkuperäinen runko: `{"accepted":1,"hardware_id":"PC-D24CC202DE1073F7","projects":1}`.
- Sovelluksen oma latest-ingest.json vahvisti 2 onnistunutta automaattista lähetystä 07.35.16 mennessä (Europe/Kiev), hyväksyttyjä näytteitä 2, jonossa 0, error=null. Lähetyksiä ei tehty suoraan tietokantaan vaan nykyisen r1-monitor-ingest-rajapinnan kautta.
- Ingestin virhevastaus säilytetään diagnostiikassa alkuperäisenä, ja sen säilyminen on regressiotestattu mock 403 -vastauksella.

---

# Windows-version varmennus

Varmennettu 11.11.2026 noin 07.23 (Europe/Kiev, UTC+2), DESKTOP-V52NF2O.

- SDK 10.0.303; .NET 8 WPF -kohde. Build: 0 virhettä, 0 varoitusta.
- 30 riippumatonta yksikkö-/sopimustestiä + live-iPhone ja LAN-haku: **32 hyväksytty, 0 hylätty**.
- `192.168.50.0/24`-haku löysi Testo Smartin osoitteesta `192.168.50.61:54000`.
- Todellinen iPhone-vastaus, Testo Smart 32.1.8.108231, myös julkaistun exe:n oikeassa WPF-ikkunassa:
  - T115i / 45948031 / LineTemperature: 19,0 °C.
  - T549i / 47025034 / PressureT549i: −0,06 bar(g).
  - T405i / 48917836 / Temperature: 19,9 °C.
  - T405i / 48917836 / Velocity: 0,00 m/s.
- Julkaistu single-file self-contained exe: `windows\dist\R1 Mittari PC.exe`, 71 687 021 tavua. Julkaisukansiossa ei ole vaadittuja sivutiedostoja.
- Julkaistu exe käynnistettiin `--smoke`-tilassa, luki kaikki 3 anturia / 4 kanavaa ja sulkeutui onnistuneesti (exit 0). Kuvakaappaus: `windows\artifacts\r1pc-window.png`. Tarkistusyhteenveto: `windows\artifacts\live-window-check.json`.
- PC:n hardware_id: `PC-D24CC202DE1073F7`.
- **ESP32:n oikeaa broadcast-pakettia ei saatu testijakson aikana.** UDP-parseri ja 1/3-vaihetehon valinta on testattu synteettisellä testidatalla, ei fyysisellä PZEM-kuormalla.
- **Tuotantolähetystä ei tehty:** PC ei ole vielä paritettu. Mitään laiteavainta ei lainattu tabletilta eikä tuotantoon lisätty laitetta kehitysvaiheessa. Mock HTTP -testi varmisti ingest-otsakkeet, JSON-sopimuksen ja suomenkielisen 403-virheen. HTTP 200 / r1_device_readings-riviä ei siten vielä ole todennettu oikeassa palvelussa.
- Käyttäjän seuraava vaihe: Yhteydet ja projektit → Kirjaudu ja parita PC (tai webin laitelisäys tällä hardware_id:llä ja avaimen syöttö). Valitse sen jälkeen anturiroolit, salli lähetys ja aloita mittaus. Katso tarkka vaihtoehtoinen web-paritus README:stä.

Huomio: testiarvot ovat reaaliaikaista esikatselua, eivät hyväksytty kylmäkoneen suorituskykymittaus. Paineanturin oletusrooli on Androidin tavoin korkeapaine; käyttäjän pitää vahvistaa anturien todelliset paikat. Lämpötiloja ei asetettu arvaamalla imuun tai nestelinjaan.
