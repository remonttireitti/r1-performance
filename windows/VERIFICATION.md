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
