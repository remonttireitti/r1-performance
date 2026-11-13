# R1 Mittari PC 1.0.5

Windows 10/11 x64, .NET 8 WPF. Julkaisu `windows\dist\R1 Mittari PC.exe` on yksi itsenäinen exe; SDK:ta ei tarvita käyttäjällä. Nykyinen PC-identiteetti, paritus, jono ja anturiroolit säilyvät päivityksessä. Tuotantotietokantaan ei tehdä suoria kehityskirjoituksia.

## Päänäkymä

Piirikaavio, sen oikealla puolella olevat laskentatulokset ja kaavion alla oleva **Arvio / diagnoosi** käyttävät pääosan ikkunasta. Yhteydet ovat pienet klikattavat Testo / ESP32 / Pilvi -tilat yläreunassa; lisätiedot avautuvat asetuksiin. Projektivalitsin on otsakkeessa, sen hiiren oikean painikkeen valikossa on **Päivitä mittaukset**.

Kaavion vektorisymbolit ja komponenttien virtausjärjestys on portattu bc-smartappin `r1Schematic` / `r1Circuit`-toteutuksesta. Projektin `circuit` ohjaa TXV/EEV:tä, nestesäiliötä, kuivainta, magneettiventtiiliä ja imusuodatinta. Paineissa on asteikko, osoitin ja kylmäaineen kyllästysasteikko. Paineiden ja kylmäainelämpöjen lisäksi näkyvät kummankin vaihtimen kennolämpö, ilma- tai nesteporttien tulo/lähtö, kosteus/kastepiste, virtaama/nopeus ja kompressorin ESP32/PZEM-mittari. Projektin laitetyyppi piilottaa siihen kuulumattomat pisteet. Puuttuva arvo on **ei mitattu**, ei nolla.

PZEM-mittari näyttää kW, vaihekohtaiset V/A/PF ja kWh. Firmwaren `e` on **Wh**, joten näyttö muuntaa sen jakamalla 1000:lla. Fyysistä ESP32-dataa ei saatu tämän varmennuksen aikana; sen parseri/yksiköt on regressiotestattu synteettisillä paketeilla.

## Asetukset

- **Yhteydet:** tallennettu Testo-osoite ja rajattu /24-haku, ESP32 UDP 47811, PC:n paritus / laiteavain. Tallennetut tiedot ovat tiiviitä yhteenvetoja; avaa **Muuta** vasta tarvittaessa. Testo Smart on pidettävä auki samassa lähiverkossa, lähiverkkolupa sallittuna. Oletusosoite on 192.168.50.61; hotspotissa osoite voi muuttua. Ohjelma ei muuta palomuuria.
- **Anturit:** roolit muistetaan sarjanumero + malli + kanava -identiteetillä, ei IP:llä. Höyrystin- ja lauhdutinkennolle on erilliset roolit; vanhaa CH4-roolia ei siirretä arvaamalla. T405i:n nopeuden muuttaminen m³/h:ksi tarvitsee kanavan pinta-alan m².
- **Mittaus:** tauko, mittausväli, käsinarvot ja projektin vain luku -asetukset. Kelvollinen väli 0,5–60 s päivittyy ja tallentuu heti; pilkku ja piste hyväksytään, virheellinen luonnos ei muuta viimeistä kelvollista väliä. Olemassa oleva käyttäjän väli säilytetään (uuden asennuksen oletus 2 s). Testo luetaan noin 1 s välein, lähetys tehdään 10 s erissä.
- **Käyttäjä:** kirjaudu kerran. Istunto ja vaihtuva refresh token säilyvät Windows CurrentUser DPAPI -salattuina ja uusiutuvat automaattisesti. Salasanaa ei tallenneta. **Kirjaudu ulos / poista käyttäjä** poistaa paikallisen käyttäjäistunnon ja lopettaa pilvilähetyksen; paritus ja paikalliset mittaukset säilyvät. Parituksen muuttaminen vaatii tauon ja erillisen vahvistuksen; tavallinen käynnistys ei uusi laiteavainta.

Mittaus ja lähetys alkavat automaattisesti tuoreesta anturidatasta. Tauko koskee vain nykyistä käynnistyskertaa. Osittainen näyte säilytetään; puuttuvia antureita ei korvata arvatulla arvolla. Vain yksi sovellusprosessi saa käyttää samaa jonoa/istuntoa kerrallaan.

## Projektiasetukset ja nykyinen palvelinsopimus

Avoimet projektit luetaan tallennetun käyttäjän bearer-istunnolla ja Supabasen RLS-oikeuksilla (`r1_projects`, status=active). Valitusta projektista luetaan rivi `select=*`, mukaan lukien kylmäaine, laitetyyppi, vaihtimien puolet, electrical_enabled ja circuit. Valinta säilyy `measurement-selection.json`:ssa. Projektin asetuksia ei muuteta PC:llä; **Muokkaa webissä** avaa projektin. Paikallinen kylmäaine / sähkö / kompressorivaraeditori näkyy vain ilman projektia, ja kylmäaine valitaan siinä vain kerran.

**Palvelinrajaus varmistettu 11.11.2026:** r1_projects sisältää circuit-sarakkeen, mutta ei vielä sähkösyötön vaihemäärän eikä kompressorin valmistaja/malli/tilavuus/hyötysuhde/suoritusarvokenttiä. Näitä puuttuvia projektitietoja ei oteta paikallisista asetuksista eikä arvata. Tämän vuoksi projektin massavirta/COP jää puuttuvaksi, kun suoritusarvot puuttuvat. Tuleva web-PR tarvitsee kentät ja sovitun kenttäsopimuksen; nykyinen valinnainen lukusovitin tukee supply_phase- ja compressor-objektia, mutta niitä ei luotu tuotantoon tässä työssä.

Ingest käyttää edelleen nykyistä laitereititystä, ei projektivalintaa: `x-device-key`, `{hardware_id, firmware_version, readings:[{sample_id,recorded_at,payload,calculated}]}`. Näytteitä 1–100/pyyntö, enintään 64 numeerista/null-payloadkenttää. Uutta device-key-projektilista-/project_id-sopimusta ei ole arvattu. `IOpenMeasurementProvider` erottaa nykyisen käyttäjä-RLS-sovittimen myöhemmästä laiteavainsovittimesta. Projektivalinta ei muuta webin laitelinkkejä.

## Projektin automaattinen päivitys (13.11.2026)

Mittausasema hakee valitun projektin rivin pilvestä noin **viiden sekunnin** välein (`projectTimer`). Näin verkkokäyttöliittymässä syötetyt käsinarvot ja asetukset näkyvät PC:ssa ilman käyttäjän toimia. Web ei voi pakottaa päivitystä, koska mittausasema avaa yhteyden ulospäin eikä palvelin lähetä sille käskyjä. Päivityksen tila näkyy kohdassa ASETUKSET → MITTAUS: "Projekti päivitetty HH:mm:ss · väli 5 s".

Projektin `manual_points`-avaimet ovat samat kuin verkkokäyttöliittymässä, ja ne mappautuvat mittausrooleiksi: `evap_flow` → Nestevirtaus (höyrystin), `cond_flow` → Nestevirtaus (lauhdutin), `heat_supply_c` ja `heat_return_c` → lämmityspiiri, `heat_circuit_flow` ja `heat_flow` → lämmitys- ja keruupiirin virtaama, `dhw_supply_c` → käyttövesi. Käsinarvot täydentävät antureita: mitattu arvo on aina ensisijainen, ja kaaviossa arvo on merkitty **KÄSIN** tai tähdellä. Lämmitys- ja keruupiirin pisteet huomioidaan vain piireissä, jotka kuuluvat kohteen kokoonpanoon.

Nestevirtaus on kaikilla alustoilla **l/min** (samoin kuin verkkokäyttöliittymässä ja Android-sovelluksessa). Teston tilavirtakanavat raportoivat m³/h, joten kanavan yksikkö normalisoidaan roolin mukaan (×60). Vesipuolen lämpöteho lasketaan näin: l/min / 60 (kg/s) · 4,18 kJ/kgK · ΔT.

## Analyysi lasketaan palvelimella (13.11.2026)

Mittausasema hakee arvion **palvelimelta** (`/functions/v1/r1-monitor-assess`) kymmenen sekunnin välein. Palvelin käyttää samaa analyysikoodia kuin verkkokäyttöliittymä (kompressorikatalogi ja kylmäaineen fyysiset ominaisuudet mukaan lukien), joten kaikkialla näytetään sama havainnon samaan sanamuotoon: **yksi totuus**, ei kolmea eri laskentaa.

Palvelin yhdistää viimeisimmän laitteen lukeman, projektin käsinsyötetyt arvot ja projektin kokoonpanon (laitetyyppi, puolet, kylmäaine, sähkömittaus). Tasoittamaton havainto näkyy verkkokäyttöliittymän raportissa, koska raportti käyttää samoja havaintoja.

Jos palvelinta ei ole tavoitettavissa, mittausasema näyttää oman **pikakartoituksensa** ja merkitsee sen rajauksena ("Analyysi ei ole palvelimelta"). Pikakartoitus ei ole täydellinen analyysi, eikä sitä pidä lukea sellaisena. Mittausaseman omat tarkistukset (anturin epävakaa/katkennut lukema) näytetään aina erikseen, koska ne koskevat mittauspäätettä eivätkä laskentaa.

Haku vaatii kirjautuneen käyttäjän ja rekisteröidyn laitteen: pyyntö lähetetään laitteen avaimella ja käyttäjän tunnuksella, ja palvelin tarkistaa, että laitteella on oikeus kyseiseen projektiin.

## Arvio ja käsinarvot

Arvio käyttää saatavilla olevia mittauksia: tulistus, alijäähdytys, absoluuttipaineista laskettu painesuhde ja puuttuvien tietojen rajoitukset. EEV/TXV:n tulistusvertailut erotetaan. Nämä ovat **suuntaa antavia tarkistuksia, eivät valmistajan säätö- tai täyttöohjeita**, eivätkä yksin osoita komponenttivikaa tai oikeaa kylmäainetäyttöä.

**Käsinarvot**-painike avaa analyysin syöttöeditorin. Kelvollinen käsinarvo täydentää vain puuttuvaa anturiarvoa. Anturi on ensisijainen; käsinarvo näkyy tähdellä kaaviossa ja erikseen arvion lähderajauksena. Arvot ovat vain tämän käynnistyskerran analyysissä, ja ne voi tyhjentää. **Niitä ei lähetetä anturimittauksina pilveen eikä sekoiteta laitteen raakadata-arkistoon.** Tämä välttää manuaaliarvojen väärän merkitsemisen device-lähteeksi nykyisessä ingest-sopimuksessa.

## R32-korjaus ja tarkkuus

Vanhassa laskennassa kyllästyslämpö poimittiin 0,5 bar -taulukon alemmalta riviltä. R32:n 4,41 bar(g) muutettiin oikein 5,42325 bar(a):ksi, mutta laskenta valitsi 5,0 bar(a):n rivin −14,3306 °C. Nyt sekä mittari että laskenta interpoloivat samaa projektin kylmäainetaulukkoa: **−12,0617 °C**, jolloin 18,4 °C imukaasulla tulistus on **30,4617 K**.

Riippumaton CoolProp 8.0.0 / R32:n Tillner-Roth–Yokozeki-EOS antaa samassa pisteessä **−12,0493 °C**. −3…−4 °C ei vastaa tätä painetta; esimerkiksi R32:n −4 °C kyllästyspaine on noin 7,139 bar(a). Regressiotesti sallii taulukon interpolointivirheen 0,05 K. Lähde: https://coolprop.org/fluid_properties/fluids/R32.html . Taulukon ulkopuolelle ei ekstrapoloida. Massavirran tilavuusperusteinen laskenta on edelleen arvio, ei varmennettu valmistajamittaus tai Climacheck-sertifiointi.

## Tallennus ja testit

`%LOCALAPPDATA%\R1 Mittari PC\`: settings.json (ei salaisuuksia), probe-roles.json, measurement-selection.json, auth.dpapi (älä jaa), pending.json, measurements-YYYY-MM-DD.jsonl, latest-ingest.json (ei tunnuksia). Jono tallennetaan atomisesti ja poistuu erissä vasta palvelimen accepted-vahvistuksen jälkeen; HTTP-virheessä se säilyy. 15 s vanha anturikanava ei mene tuoreena payloadiin. Ikä/vakaus koskee HTTP-havaintoa, ei Teston BLE-näytteen todistettua aikaleimaa.

```powershell
.\windows\build.ps1
& 'C:\Program Files\dotnet\dotnet.exe' run --project windows\R1.Tests\R1.Tests.csproj -c Release -- --live 192.168.50.61
# Sulje normaali asema ensin. Diagnostiikka ei tallenna/lähetä mittauksia:
& '.\windows\dist\R1 Mittari PC.exe' --smoke '.\windows\verification-v1.0.5' --verify-settings
```

Tarkistus testaa oikean WPF-sidonnan (pilkku/piste, välitön tallennus, virheellisen luonnoksen säilyminen), muistetun istunnon uusiutumisen, omien projektien RLS-luvun sekä käsinarvon käytön analyysissä ilman sen lähettämistä anturidatana. Alkuperäinen mittausväli palautetaan. Kuvakaappaukset ja yhteenveto jäävät paikalliseen tarkistuskansioon, eivät gitiin.

Ikoni: ohjelmallinen `Assets/R1.svg` → 16/24/32/48/64/128/256 px ICO, sekä exe:n ApplicationIcon että ikkunan/taskbarin ikoni. 256 px esikatselu on boxissa `/workspace/r1pc/icon.png`.
