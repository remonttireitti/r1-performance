# R1 Mittari PC

Windows 10/11 x64 -mittausasema, .NET 8 WPF. Käännetään asennetulla .NET SDK 10.0.303:lla .NET 8 -kohteeksi. Julkaisu on yksi itsenäinen exe; käyttäjä ei tarvitse SDK:ta tai erillistä .NET-asennusta. Ei muuta Android-sovellusta tai laiteavainta. Ei automaattista tuotantorekisteröintiä kehitystestissä.

## Käynnistä

Avaa `windows\dist\R1 Mittari PC.exe` kaksoisnapsauttamalla. PowerShell:

```powershell
& 'C:\Users\Administrator\projects\r1-performance\windows\dist\R1 Mittari PC.exe'
```

- Pidä iPhone/iPadin **Testo Smart auki**, anturit yhdistettyinä ja lähiverkkolupa sallittuna. PC ja ESP32 samaan lähiverkkoon. WLAN-asiakaseristys/guest-verkko estää laitteiden välisen liikenteen.
- `Yhteydet ja projektit`: Testo IPv4, oletus `192.168.50.61`, **Yhdistä osoitteeseen**. IP voi muuttua. Valitse PC:n lähiverkon etuliite ja **Etsi tästä /24-verkosta**, valitse löytynyt osoite. Haku koskee vain yksityisen verkon porttia 54000, 24 rinnakkaista yhteyttä, ei koko verkkoavaruuden pyyhkäisyä.
- iPhone-hotspotissa osoite voi olla `172.20.10.1`; muuta osoite tai hae PC:n hotspot-verkon /24. Toimivuus riippuu iOS:n lähiverkkoliikenteen sallimisesta.
- UDP kuuntelee **oikeasti porttia 47811** (ei satunnaista socket-porttia). Windows voi pyytää palomuurilupaa: salli tarvittaessa vain yksityisessä verkossa. Ohjelma ei muuta palomuuria automaattisesti.
- `Anturiasetukset`: aseta paineiden, imu-/kuuma-/nestelinjan ja ilma-/vesipuolen roolit. Ei lämpötilaroolien arvausta. Yksi rooli kuuluu yhdelle kanavalle. T405i:n lämpötilalla ja ilman nopeudella voi olla eri roolit.
- Roolit muistetaan **DeviceId + Serial + kanava** -identiteetillä, ei iPhonen IP:llä tai havaitsemisjärjestyksellä. Paikallinen `probe-roles.json` on sarjanumerolla indeksoitu; DeviceId on mallin tarkiste. `IProbeRoleStore` eristää tallennuksen myöhempää palvelinsynkkaa varten. Myös poissa oleva anturi säilyttää roolinsa; uusi anturi ei varasta sitä automaattiarvauksella.
- Ilman nopeuden muuttaminen virtaukseksi vaatii ilmakanavan poikkipinta-alan m². Kompressorin laskenta-asetuksissa valitaan kylmäaine ja 1/3-vaihesyöttö. Kylmäpiirin COP vaatii 2 painetta, 3 lämpötilaa, kompressorin valmistajan ja suoritusarvot sekä sähkötehon. Puuttuvaa COP:ia ei keksitä.
- **Live-näkymä on mittaus.** Tallennus alkaa ensimmäisestä tuoreesta anturi- tai sähkömittausarvosta automaattisesti, oletuksena 2 s välein, myös osittaisin tiedoin. Mittausväli on muutettavissa Yhteydet-välilehdellä (0,5–60 s). Testo luetaan noin 1 s välein. Lähetysjono lähetetään tehokkaasti erissä 10 s välein, alkuperäiset näytteiden UTC-aikaleimat säilyttäen. Paritetun PC:n lähetysjono lähtee automaattisesti bc-smartappiin; aloituspainiketta tai lähetysvalintaa ei ole. Yhteydet-välilehden pieni **Tauota mittaus** pysäyttää tallennuksen ja lähetyksen vain tämän käynnistyskerran ajaksi. Uusi käynnistys on aina päällä. Ilman paritusta näytteet säilyvät paikallisessa jonossa.

## Mittaus / projekti -valinta (valmisteltu seuraavaa web-rajapintaa varten)

Mittaus luodaan jatkossa bc-smartappissa. Päänäkymän **Mittaus / projekti** -valitsin on valmisteltu näyttämään asiakas, kohde, laitetyyppi ja mittauksen nimi. `IOpenMeasurementProvider` eristää avoimien mittausten haun, `IMeasurementSelectionStore` valinnan pysyvyyden (`measurement-selection.json`). Haku on tarkoituksella tyhjä `PendingOpenMeasurementProvider`-stub: uuden laiteavainrajapinnan URL:ia tai sopimusta ei ole arvattu eikä käyttäjäistuntoa korvattu salaisilla palvelinavaimilla. Kun web-PR dokumentoi rajapinnan, vaihdetaan vain sovitin ja lisätään dokumentoitu projektikenttä ingest-pakettiin. Nykyinen lähetys käyttää yhä nykyistä laitereitityssopimusta, eikä valitsin muuta palvelinlinkkiä.

Näytteenoton ajastus on monotoninen, 0,5 s perustikillä; valittavissa 0,5–60 s, oletus 2 s. Aikaleima on oikea UTC-näytteen muodostushetki, ei lähetyshetki. Viivästyneitä ajastintikkejä ei täytetä keksityillä historiallisilla arvoilla. Teston HTTP-luku tapahtuu normaalisti noin 1 s välein, joten 0,5 s tallennuksessa peräkkäiset Testo-arvot voivat olla sama viimeisin havainto. Tulevan ESP32:n nopeat UDP-lukemat voidaan näytteistää samalla 0,5 s syklillä.

Ingest ottaa jo vastaan `readings`-taulukon, **1–100 näytettä/pyyntö** (tarkistettu nykyisestä `r1-monitor-ingest/index.ts`:stä ja todellisista hyväksytyistä moninäyte-eristä). 0,5 s näytteillä 10 s erä on noin 20 näytettä, joten nykyinen palvelin riittää tähän; palvelinkoodia ei muutettu. Pysyvä jono ja näytteiden omat aikaleimat säilyvät, vaikka lähetys viivästyy.

## PC:n paritus – käyttäjän tehtävä ennen ensimmäistä pilvilähetystä

PC:n oma hardware_id näkyy ikkunan yläreunassa ja Yhteydet-välilehdellä. Se on `PC-` + Windows MachineGuidin SHA-256-tiivisteen 16 ensimmäistä heksamerkkiä (konekohtainen; uudelleenasennus voi muuttaa tunnusta).

**Ensisijainen, sama RPC kuin Androidissa:**
1. Avaa **Yhteydet ja projektit**.
2. Syötä omat bc-smartappin sähköposti ja salasana. Paina **Kirjaudu ja parita PC** ja hyväksy PC:n rekisteröintivahvistus.
3. Sovellus kirjautuu Supabase Authiin ja kutsuu `r1_register_device`-RPC:tä tämän PC:n hardware_id:llä. Käyttäjältä ei vaadita yritystä. Tabletin tunnuksia tai avainta ei kopioida.
4. Mittaus ja lähetys alkavat automaattisesti anturidatasta. Yhteystilassa näkyy onnistuneen vastauksen HTTP 200 / hyväksyttyjen näytteiden määrä tai suomenkielinen syy virheeseen. Mittauksen tiivis tila kertoo ajan viimeisimmästä onnistuneesta lähetyksestä.

**Vaihtoehto, jos RPC ei ole saatavilla tai käyttäjä ei halua kirjautua PC-sovelluksessa:**
1. Kirjaudu normaaliin web-sovellukseen `https://bestcool.eu/etaseuranta/r1`.
2. Avaa R1-laitteen lisääminen (laitelista), anna nimi `R1 Mittari PC` ja **täsmälleen PC-sovelluksen näyttämä hardware_id**. Älä käytä TAB-/R1-laitteen tunnusta.
3. Kopioi webin kerran näyttämä 64-merkkinen laiteavain PC-sovelluksen **PC:n laiteavain** -kenttään, paina **Tallenna PC:n laiteavain**. Älä lähetä avainta keskusteluun tai tallenna repoon.
4. Pelkkä laiteavain riittää ingest-lähetykseen, mutta projektien ja laitteiden listaus vaatii PC-sovelluksessa käyttäjäkirjautumisen.

Jos PC-avain on uusittu webissä ja vanha hylätään, tauota mittaus Yhteydet-välilehdeltä ja syötä uusi PC-avain tai käytä **Uusi PC:n paritus** -painiketta kirjautuneena. Tämä uusii vain PC:n avaimen käyttäjän vahvistuksen jälkeen. Jono säilyy, eikä tabletin avain vaihdu. Automaattista avainten kierrätystä ei tehdä.

Projektivalinta on **vain katseluvalinta**. Nykyinen ingest-sopimus ei sisällä projektikenttää: palvelin reitittää hardware_id:n ja laitelinkkien perusteella (webin automaattilinkitys voi muuttaa tätä myöhemmin). Älä tulkitse alasvetovalintaa palvelinlinkin muutokseksi. Projektikoodi on erillään `Cloud.Ingest`-sovittimesta, joten myöhempi valinnainen projektikenttä voidaan lisätä siihen ilman mittausmoottorin muutosta. **Avaa webissä** avaa valitun projektin tai R1-listan bestcool.eu:ssa.

## Tietojen suojaus ja paikallinen tallennus

`%LOCALAPPDATA%\R1 Mittari PC\`:
- `settings.json`: Testo-osoite, kanava-alat, laskenta-asetukset ja mittausväli (oletus 2 s); ei salaisuuksia.
- `probe-roles.json`: paikalliset, sarjanumerokohtaiset roolit (`IProbeRoleStore`).
- `latest-ingest.json`: viimeisin ingest-vastauksen HTTP-tila, alkuperäinen vastausrunko ja tämän käynnistyskerran onnistuneet lähetysmäärät. Ei sisällä avaimia tai pyyntöotsakkeita.
- `auth.dpapi`: laitteen avain ja kirjautumisistunto, Windows CurrentUser DPAPI -salattu. Salasanaa ei tallenneta, tunnuksia ei tulosteta lokiin.
- `pending.json`: atomisesti tallennettu lähetysjono, enintään 50 000 näytettä. Saavutettaessa mittaus pysähtyy näkyvällä virheellä eikä vanhoja näytteitä poisteta.
- `measurements-YYYY-MM-DD.jsonl`: paikallisen mittauksen raakadata-arkisto. Päivänimi käyttää PC:n paikallista päivää; jokainen näyte sisältää UTC-aikaleiman. UI:n kello on Europe/Kiev (Kyiv).

Jono säilyy uudelleenkäynnistyksessä. Lähetys tapahtuu enintään 100 näytteen erissä, idempotentilla sample_id:llä. Palvelimen `accepted`-vahvistuksen jälkeen erä poistetaan jonosta. HTTP-virheessä erä säilytetään ja yritys toistuu aikaisintaan 10 sekunnin kuluttua, kun mittaus ei ole tauolla ja PC on paritettu. Pelkkää viimeisintä arvoa ei pudoteta virheessä. Sovellus käynnistyy aina automaattiseen mittaukseen ja lähetykseen. Tuoretta lähdedataa odotettaessa ei luoda tyhjiä näytteitä; aiemmin kertynyt lähetysjono voidaan silti lähettää.

Älä jaa auth.dpapi-tiedostoa. Roolit ja mittausarkistot eivät ole salattuja; käsittele niitä mittausasiakkaan tietoina. DPAPI suojaa levossa, ei saman Windows-käyttäjän jo valtuutettua prosessia vastaan.

## Yhteensopivuus ja rajaukset

- Testo `GET http://<IPv4>:54000/api/data/live`, UTF-8/virheellinen astemerkki, pilkkudesimaalit, Unicode-miinus ja yksikkömuunnokset. Kanava-avain vastaa Androidin sarja#kanava-mallia, mutta pysyvä roolitallennus sisältää myös DeviceId-tarkisteen.
- ESP32:n `p`/`tp`/`p1..3` ovat kW, webille `electrical_power_w` on W. 3-vaiheessa tp (tai p), 1-vaiheessa p1. Viallista UDP-pakettia tai puuttuvaa kenttää ei korvata tekaistulla nollalla.
- Lukema vanhenee 15 s:ssa. Poissa olevat ja vanhat kanavat jäävät näkyviin harmaana, mutta niiden mittausrooli saa payloadissa null-arvon. Yhteyden katko lasketaan kerran/gap, paluut lasketaan erikseen, vähintään 2 katkoa = epävakaa.
- **Ikä/vakaus on HTTP:n havaintoaika, ei Teston BLE-anturin oma näyteaika**. Teston rajapinta ei tässä näytteessä sisällä lähdeaikaleimaa, joten sen välimuistin tuoreutta ei voida todistaa. Mittauksen arvojen muuttumattomuus ei ole sama asia kuin yhteyskatko.
- Ingest: `https://qvqmemeexberatbqxivw.supabase.co/functions/v1/r1-monitor-ingest`, `x-device-key`, julkinen apikey, `{hardware_id, firmware_version, readings:[{sample_id, recorded_at, payload, calculated}]}`. Payloadissa enintään 64 numeerista/null-kenttää, äärelliset arvot ja palvelimen ±1 000 000 -raja; puuttuvat mittaukset ovat null, ei hiljaista pudotusta.
- Kylmäainetaulukko linkitetään suoraan Androidin samaan assettiin, ei erillistä toisinnettua taulua. COP, ylikuumeneminen, alijäähdytys, geneerinen tilavuushyötysuhde ja EN12900-polynomi seuraavat Android-laskentaa. Valmistaja pakollinen. Geneerinen massavirta on **arvio**. Taulukon ulkopuolisista paineista varoitetaan; taulukko rajataan Androidin tavoin. Laskenta ei ole tämän työn yhteydessä validoitu referenssikalorimetrillä tai sertifioitu Climacheck-vastaavuus.
- Tämä versio keskittyy live-mittaukseen, roolitukseen, laskentaan ja ingest-lähetykseen. Androidin erillisiä huoltoraportteja/PDF-vientiä, tiiveys-/tyhjiöraportteja tai kylmäainetäytön tapahtumalomaketta ei ole portattu. Niiden payload-kentät ovat null.
- Tuotantotietokannan schemaa tai laiterivejä ei muuteta kehitystestin aikana. Todellinen lähetyksen onnistuminen vaatii käyttäjän PC-parituksen.

## Kääntö ja testit

```powershell
# Pieni riippuvuudeton yksikkötestiohjelma (ei NuGet-testikehyksiä)
& 'C:\Program Files\dotnet\dotnet.exe' run --project windows\R1.Tests\R1.Tests.csproj -c Release
# Samat testit + todellinen iPhone-luku ja vain yhden /24-verkon haku
& 'C:\Program Files\dotnet\dotnet.exe' run --project windows\R1.Tests\R1.Tests.csproj -c Release -- --live 192.168.50.61 --scan 192.168.50
# Testit + yksi self-contained single-file julkaisu
.\windows\build.ps1
```

Testit: iOS-näytteen kaikki kanavat, numerot/yksiköt, väärät arvot, roolien pysyvyys/tyyppirajaus/yksinomaisuus, monikanavainen serial, 15 s stale/dropout/reconnect, 1/3-vaihe, osittainen näyte, JSON/null- ja W-sopimus, 64 kentän raja, EN12900, kompressoritietojen vaatimus, mock-lähetyksen otsakkeet ja HTTP-virhe. Mukana automaattikäynnistyksen, tilapäisen tauon, diagnostiikan lähetyskiellon ja 0,5–60 s mittausvälin regressiotestit. Mock-lähetykset eivät ota yhteyttä tuotantoon.

`R1 Mittari PC.exe --smoke <kansio>` avaa oikean ikkunan 9 sekunniksi vain luku -diagnostiikkaan (automaattinen tallennus ja lähetys erikseen estetty tässä testitilassa), tallentaa `r1pc-window.png` ja `live-window-check.json`, sitten sulkee sen. **Ei käynnistä mittausta, parita eikä lähetä mitään.** `windows/artifacts` ja `windows/dist` eivät kuulu gitiin.
