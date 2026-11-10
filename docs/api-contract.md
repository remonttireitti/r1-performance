# R1 Mittari – API-sopimus (Worker ↔ Android ↔ Web)

Yhteinen totuus kaikille kolmelle osalle. Muutokset tähän tiedostoon ensin,
sitten toteutus.

## Yleiset

- Perusta: `https://<worker-domain>` (esim. `r1-mittari.<subdomain>.workers.dev`)
- Sisältötüyppi: `application/json`
- Aikaleima: ISO-8601 UTC (`2026-11-10T12:34:56.789Z`)
- Paineyksikkö API:ssa: **bar(g)**. Entalpiat: **kJ/kg**. Tehot: **kW**.

## Autentikointi

`POST /api/auth/login`

```json
{ "email": "kayttaja@bestcool.eu", "password": "salasana" }
```

Vastaus 200:

```json
{
  "token": "<JWT>",
  "expiresAt": "2026-11-11T12:34:56Z",
  "user": {
    "id": "uuid",
    "email": "kayttaja@bestcool.eu",
    "name": "Matti Meikäläinen",
    "companyId": "uuid",
    "role": "owner" | "technician" | "viewer"
  }
}
```

Virhe 401: `{ "error": "invalid_credentials" }`

JWT:n payload (HS256, allekirjoitettu `JWT_SECRET`illä):

```json
{
  "sub": "<user uuid>",
  "cid": "<company uuid>",
  "role": "technician",
  "email": "kayttaja@bestcool.eu",
  "exp": 1795000000
}
```

`cid` (company id) on **ainoa vuokraeristuksen avain**: jokainen D1-kysely
suodattaa aina `company_id = ?` -parametrilla, joka otetaan JWT:stä. Asiakasta
ei koskaan hyväksytä URI:sta tulevasta arvosta.

Otsake: `Authorization: Bearer <JWT>`

## Pääte-endpointit

### `GET /api/me`

Palauttaa kirjautuneen käyttäjän (kuten login-vastauksen `user`).

### `GET /api/sites`

Käyttäjän yrityksen mittauskohteet.

```json
{
  "sites": [
    {
      "id": "uuid",
      "name": "Kylmävarasto Oy, Lappi",
      "customer": "Kylmävarasto Oy",
      "refrigerant": "R410A",
      "notes": "24 h testi 2026-11",
      "createdAt": "2026-10-01T08:00:00Z"
    }
  ]
}
```

### `POST /api/sites`

Luo mittauskohteen. Roolvaatimus: `owner` tai `technician`.

```json
{ "name": "...", "customer": "...", "refrigerant": "R410A", "notes": "..." }
```

### `GET /api/compressors?q=<hakusana>&refrigerant=<kylmäaine>`

Kompressoritietokanta. **Yhteinen kaikille vuokraille** (referenssitieto, ei
vuokralakohtaista dataa) – siksi tässä ei ole company_id-suodatinta.

```json
{
  "compressors": [
    {
      "id": "uuid",
      "manufacturer": "Copeland",
      "model": "ZB45KCE",
      "refrigerant": "R410A",
      "displacementM3h": 11.7,
      "nominalMassFlowKgh": 32.1,
      "ratedTeC": -10.0,
      "ratedTcC": 40.0,
      "powerCoefficients": [0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0],
      "capacityCoefficients": [0.0],
      "massFlowCoefficients": [0.0]
    }
  ]
}
```

Kertoimet ovat EN12900-standardin 10 kerrointa:
`C1 + C2·te + C3·tc + C4·te² + C5·te·tc + C6·tc² + C7·te³ + C8·tc·te² + C9·te·tc² + C10·tc³`

Kerroinsarjat: sähköteho (kW), jäähdytysteho (kW), massavirta (kg/h).
Jos sarja on tyhjä tai null, kompressori toimii yleistilassa
(pyyhkäisytilavuus + arvioitu volumetrinen hyötysuhde).

### `POST /api/compressors`

Lisää kompressori. Roolivaatimus: `owner` tai `technician`.

```json
{
  "manufacturer": "Copeland",
  "model": "ZB45KCE",
  "refrigerant": "R410A",
  "displacementM3h": 11.7,
  "nominalMassFlowKgh": 32.1,
  "ratedTeC": -10,
  "ratedTcC": 40,
  "powerCoefficients": [/* 10 lukua */],
  "capacityCoefficients": [/* 10 lukua */],
  "massFlowCoefficients": [/* 10 lukua */]
}
```

### `GET /api/sessions?siteId=<uuid>`
Mittausjaksot (session) kohteelle, uusin ensin.

```json
{
  "sessions": [
    {
      "id": "uuid",
      "siteId": "uuid",
      "name": "24 h testi 2026-11-10",
      "startedAt": "2026-11-10T08:00:00Z",
      "endedAt": null,
      "status": "active" | "finished",
      "deviceCount": 3,
      "sampleCount": 412
    }
  ]
}
```

### `POST /api/sessions`

```json
{ "siteId": "uuid", "name": "24 h testi" }
```

### `GET /api/sessions/<id>/samples?from=<iso>&to=<iso>&limit=<n>`

Mittausnäytteet aikajärjestyksessä (vanhin ensin).

```json
{
  "samples": [
    {
      "id": 123,
      "sessionId": "uuid",
      "recordedAt": "2026-11-10T08:00:00Z",
      "refrigerant": {
        "pLowBarG": 3.42,
        "pHighBarG": 28.9,
        "tSuctionC": 4.1,
        "tDischargeC": 62.0,
        "tLiquidC": 38.2
      },
      "electrical": {
        "powerKw": 12.4,
        "voltageL1": 231.0, "voltageL2": 229.5, "voltageL3": 230.8,
        "currentL1": 18.2, "currentL2": 17.9, "currentL3": 18.4,
        "powerFactorL1": 0.94, "powerFactorL2": 0.93, "powerFactorL3": 0.94,
        "totalPowerKw": 12.4
      },
      "calculated": {
        "coolingCapacityKw": 41.2,
        "cop": 3.32,
        "superheatK": 6.1,
        "subcoolingK": 3.4,
        "massFlowKgS": 0.0521
      },
      "flags": ["low_superheat"]
    }
  ]
}
```

### `POST /api/sessions/<id>/samples`

Android-sovellus lähettää näytteet. Tahti on enintään 1 näyte / 5 s.

```json
{
  "samples": [
    {
      "recordedAt": "2026-11-10T08:00:00Z",
      "refrigerant": { "pLowBarG": 3.42, "...": 0 },
      "electrical": { "powerKw": 12.4, "...": 0 },
      "calculated": { "coolingCapacityKw": 41.2, "cop": 3.32 }
    }
  ]
}
```

Vastaus 202: `{ "accepted": 12 }`

Idempotenssi: `POST` uudelleen samalla `sessionId` + `recordedAt` ei
duplikoi (UNIQUE-rajoitus).

### `GET /api/sessions/<id>/report`

PDF-raportin data JSON-muodossa (Web UI generoi PDF:n itse).

## Virheet

```json
{ "error": "unauthorized" }      // 401 - puuttuu/vanhentunut token
{ "error": "forbidden" }         // 403 - rooli ei salli toimintoa
{ "error": "not_found" }         // 404 - ei löyty (myös väärestä vuokrasta)
{ "error": "validation_error", "details": "..." }  // 400
{ "error": "rate_limited" }      // 429
```

## Vuokraeristus (RLS)

D1 on SQLite eikä tue Postgresin kutsuja `ROW LEVEL SECURITY` -mekanismia.
Sama vaikutus toteutetaan **Worker-layerissa**:

1. Jokainen pyyntö validoidaan (`JWT_SECRET` + `exp`).
2. `cid` otetaan JWT:stä – ei koskaan URI:sta tai bodysta.
3. **Jokainen** D1-kysely sisältää `company_id = ?` -ehdon ja parametrina
   käytetään JWT:n `cid`-arvoa.
4. `SELECT`-lausekkeet palauttavat vain oman vuokran rivit, koska suodatus
   on pakotettu kyselyyn – ei vain sovelluskoodin tarkistukseen.

Apurakyselyt (esim. "onko tämä session oma?") tehdään aina muodossa
`WHERE id = ? AND company_id = ?` – pelkkä `WHERE id = ?` on kielletty.

## Roolit

| Rooli | Oikeudet |
|---|---|
| `owner` | Kaikki, myös kohteen ja käyttäjien hallinta |
| `technician` | Lue kaikki, luo kohteita/sessioita, lähetä näytteitä |
| `viewer` | Vain luku (mittaukset, raportit) |
