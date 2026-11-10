# R1 Mittari – Worker (Cloudflare Workers + D1)

Taustajärjestelmä teollisuuden jäähdytysjärjestelmien COP- ja suorituskykymittauksiin.
Tämä hakemisto sisältää ** vain** Worker-osuuden: API-reitit, D1-skeeman ja migraatiot.
(Android- ja Web-osuudet ovat eri hakemistoissa.)

- API-sopimus: `../docs/api-contract.md` (toteutus noudattaa sitä)
- Stack: Cloudflare Workers (TypeScript, ei frameworkia) + D1 (SQLite) + Cloudflare Pages

---

## 1. Pikakuva

```
worker/
├─ migrations/
│  ├─ 0001_init.sql      # taulut ja indeksit
│  └─ 0002_seed.sql      # demodata (yritys, käyttäjä, kohde, kompressorit)
├─ src/
│  ├─ index.ts           # reititys, CORS, virheenkäsittely
│  ├─ auth.ts            # JWT (HS256, WebCrypto) + PBKDF2-SHA256 -salasanat
│  ├─ db.ts              # D1-apurit + vuokraeristyksen pakotus
│  ├─ validate.ts        # käsin kirjoitetut validoijat
│  ├─ ratelimit.ts       # token bucket -näytekrajoitus
│  ├─ context.ts         # autentikointi + roolitarkistus
│  └─ routes/            # auth, me, sites, sessions, samples, compressors, companies
└─ test/                 # vitest-testit
```

---

## 2. Käyttöönotto

### 2.1 Asennukset

```bash
cd worker
npm install
cp .dev.vars.example .dev.vars   # täytä JWT_SECRET ja ALLOWED_ORIGIN
```

### 2.2 Luo D1-tietokanta

```bash
npx wrangler d1 create r1-mittari
```

Komennon tulostama `database_id` kopioidaan tiedostoon `worker/wrangler.toml`
(`[[d1_databases]] database_id`). Tuotantoympäristöön oma tietokanta ja
oma `database_id` kohtaan `[env.production.d1_databases]`.

### 2.3 Tietokannan rakenne ja demodata

```bash
# paikallinen dev-tietokanta (.wrangler/state)
npm run db:migrate:local
npm run db:seed:local

# oikea tietokanta
npm run db:migrate
npm run db:seed
```

Migraatiot voi asentaa myös suoraan:

```bash
npx wrangler d1 migrations apply DB --remote
npx wrangler d1 execute DB --remote --file=./migrations/0002_seed.sql
```

**Demokirjautuminen:** `demo@bestcool.eu` / `demo1234` (rooli `owner`).

### 2.4 Julkaisu

```bash
npm run deploy                       # oletusympäristö
npx wrangler deploy --env production  # tuotantoympäristö
```

> Ennen ensimmäistä julkaisua varmista, että `JWT_SECRET` on vaihdettu
> oikeaksi salaisuudeksi (`wrangler secret put JWT_SECRET`) ja että
> `ALLOWED_ORIGIN` on asetettu Pages-originille (esim. `https://r1-mittari.pages.dev`).

### 2.5 Tarkistukset

```bash
npx tsc --noEmit   # tyyppitarkistus
npm test           # vitest-testit (30 kpl)
npm run dev        # paikallinen Worker (portti 8787)
```

---

## 3. JWT_SECRET ja avaimen vaihtaminen (rotation)

- `JWT_SECRET` on HS256-allekirjoituksen avain. Se on **Workerin salaisuus**:
  devissä `.dev.vars`-tiedostossa, tuotannossa Workerin salaisuutena.
- Avaimen vaihtaminen (rotation):
  1. `wrangler secret put JWT_SECRET` (uusi satunnainen arvo, vähintään 32 merkkiä)
  2. `wrangler deploy` (uusi versio ottaa salaisuuden käyttöön)
  3. Käyttäjät kirjautuvat uudelleen – vanhat tokenit vanhenevat heti, koska
     vanhaa avainta ei enää ole voimassa.
- Avainta ei saa vaihtaa ilman että tiedostossa `wrangler.toml` oleva
  `JWT_SECRET`-paikkamerkki korvataan aidolla salaisuudella
  (muuten deploy ylikirjoittaa salaisuuden paikkamerkillä).
- Sama avain vaaditaan kaikilta instansseilta; vaihda kaikki yhtä aikaa.

---

## 4. Vuokraeristus (RLS) – **D1 ei tue natiivia RLS:ää**

> **Tärkeää:** D1 on SQLite eikä tue Postgresin `ROW LEVEL SECURITY` -mekanismia.
> Vuokraeristus **ei siis** ole tietokannan sisällä – se toteutetaan Worker-layerissa
> ja se on pakotettu kyselytasolla, ei vain sovelluskoodin tarkistuksena.

Näin toimitaan:

1. Jokainen pyyntö (paitsi `/api/auth/login` ja `/api/health`) validoidaan:
   allekirjoitus `JWT_SECRET`:llä + `exp`-tarkistus.
2. Vuokran tunniste (`cid`) otetaan **aina allekirjoitetusta JWT:stä** – ei
   koskaan URI:sta, bodystä tai kyselyparametrista.
3. Jokainen vuokralakohtainen D1-kysely kirjoitetaan muodossa
   `... WHERE id = ? AND company_id = :company_id`. Worker korvaa
   `:company_id`-merkin sidotulla `cid`-arvolla.
4. Kysely, josta `company_id`-suodatin puuttuu, **kaatuu** poikkeukseen
   (`MissingCompanyScopeError`) – se ei ole hiljainen tietovuoto.

Mekanismi (`src/db.ts`):

```ts
// EI sallittu – heittää MissingCompanyScopeError
db.scoped('SELECT * FROM sites WHERE id = ?', [id]);

// sallittu – cid tulee JWT:stä, kutsuja ei voi ojentaa sitä
db.scoped('SELECT * FROM sites WHERE id = ? AND company_id = :company_id', [id]);
```

Poikkeukset, joissa `company_id`-suodatinta ei ole:

| Tapaus | Perustelu |
|---|---|
| `POST /api/auth/login` – käyttäjän haku sähköpostilla | `email` on UNIQUE koko taulussa; kirjautuminen tapahtuu ennen vuokran tiedetusta |
| `compressors`-taulu | Jaettu referenssitieto, ei vuokralakohtaista (ks. kohta 6) |

> Uusia tauluja lisätessä: jos taulu ei ole vuokralakohtainen, se on
> **kirjoitettava** `src/db.ts`:n `SHARED_REFERENCE_TABLES`-listaan ja
> kyselyt tehtävä `sharedReferenceQuery()`-apulla. Muuten suodatinta
> sääntö estää kyselyn kokonaan.

---

## 5. Tietokantakaavat (lyhennelmä)

| Taulu | Sarakkeet | Huomautukset |
|---|---|---|
| `companies` | `id` PK, `name`, `created_at` | vuokra |
| `users` | `id` PK, `company_id` FK, `email` UNIQUE, `password_hash`, `name`, `role` (owner/technician/viewer), `created_at` | indeksi `company_id` |
| `sites` | `id` PK, `company_id` FK, `name`, `customer`, `refrigerant`, `notes`, `created_at` | indeksi `company_id` |
| `sessions` | `id` PK, `company_id` FK, `site_id` FK, `name`, `started_at`, `ended_at`, `status` (active/finished) | indeksit `company_id`, `site_id` |
| `samples` | `id` INTEGER PK AUTOINCREMENT, `company_id` FK, `session_id` FK, `recorded_at`, `refrigerant`, `electrical`, `calculated`, `flags`, `UNIQUE(session_id, recorded_at)` | JSON-tekstit, indeksit `company_id`, `session_id`, `recorded_at` |
| `compressors` | `id` PK, `manufacturer`, `model`, `refrigerant`, `displacement_m3h`, `nominal_mass_flow_kgh`, `rated_te_c`, `rated_tc_c`, `power_coefficients`, `capacity_coefficients`, `mass_flow_coefficients`, `created_at`, `UNIQUE(manufacturer, model, refrigerant)` | **jaettu referenssitieto – ei company_id:tä** |

Aikaleimat tallennetaan ISO-8601 UTC -muodossa (`2026-11-10T08:00:00.000Z`).
Näytteen `refrigerant`, `electrical` ja `calculated` tallennetaan JSON-teksteinä.

---

## 6. Kompressoritietokanta (EN12900)

### 6.1 Mikä se on

`compressors`-taulu sisältää kompressorien valmistaja- ja mallitiedot sekä
mahdolliset **EN12900-kertoimet**. Taulu on **jaettu referenssitietoa**: se ei
sisällä `company_id`-saraketta, eikä sen puuttuminen ole virhe – kaikki vuokraat
käyttävät samaa referenssidataa.

Siksi:

- `GET /api/compressors` vaatii autentikoinnin, mutta ei company_id-suodatinta.
- Kyselyt tehdään `SharedReferenceDb.sharedReferenceQuery()` -apulla, joka sallii
  kyselyn **vain** tauluun `compressors`. Yleinen vuokraeristys on koskematon.
- **Kirjoitus** (`POST /api/compressors`) on rajoitettu rooleille `owner` ja
  `technician`; `viewer` saa vain lukea → 403.

### 6.2 Kertointen semanttiikka

EN12900-standardin mukaan teho, jäähdytysteho ja massavirta ovat **10 kerrointa**
sisältävä polynomi hajuttamistemperatureista (`te`, °C) ja lauhdutustemperatureista
(`tc`, °C):

```
C1  + C2·te   + C3·tc   + C4·te²   + C5·te·tc   + C6·tc²
    + C7·te³  + C8·tc·te² + C9·te·tc² + C10·tc³
```

Kerroinsarjat tallennetaan JSON-taulukkoina (täsmälleen 10 lukua):

| Sarja | Yksikkö | Käyttö |
|---|---|---|
| `powerCoefficients` | kW | kompressorin sähköteho |
| `capacityCoefficients` | kW | jäähdytysteho |
| `massFlowCoefficients` | kg/h | massavirta (mass flow) |

Massavirtaa ei voi mitata putkesta – COP-laskenta perustuu siihen. Siksi
kertoimilla on suuri merkitys: **väärät kertoimet tuottavat hiljaisesti väärän
COP-arvon.**

### 6.3 Kertointen lisääminen valmistajan datalehdestä

1. Ota valmistajan EN12900-taulukko (esim. Copeland ZB-sarja, Bitzer KCE-sarja,
   Danfoss SM-sarja). Tauluko antaa kerroinpolynomiot teholle ja jäähdytysteholle;
   massavirran kertoimet saadaan valmistajan massavirran käyrästä tai
   jäähdytystehon ja entalpiaeron perusteella.
2. Syötä kerroimet järjestyksessä `C1 … C10` API:lle (JSON-taulukko, 10 lukua):

   ```bash
   curl -X POST https://<worker>/api/compressors \
     -H "Authorization: Bearer <JWT>" -H "Content-Type: application/json" \
     -d '{
       "manufacturer": "Copeland", "model": "ZB45KCE", "refrigerant": "R410A",
       "displacementM3h": 11.7, "ratedTeC": -10, "ratedTcC": 40,
       "powerCoefficients":    [C1, C2, C3, C4, C5, C6, C7, C8, C9, C10],
       "capacityCoefficients": [C1, C2, C3, C4, C5, C6, C7, C8, C9, C10],
       "massFlowCoefficients": [C1, C2, C3, C4, C5, C6, C7, C8, C9, C10]
     }'
   ```

   tai suoraan tietokantaan (`wrangler d1 execute`).

3. **Demodataa koskeva varoitus:** `migrations/0002_seed.sql` sisältää seitsemän
   kompressoria, mutta niiden **kerroinsarjat ovat tarkoituksella NULL** ja
   pyyhkäisytilavuudet ovat luettelon tasoisia arvioita (placeholders).
   Kertoimia **ei ole keksitty**, koska ne antaisivat väärän COP-arvon.
   Täydennä ne valmistajan datalehdestä ennen tuotantokäyttöä.

4. Jos kerroinsarja on NULL, kompressori toimii **yleistilassa**: massavirta
   arvioidaan pyyhkäisytilavuudesta ja arvioidusta volumetrisestä hyötysuhdeesta.

### 6.4 Hyväksytyt kylmäaineet

`R410A`, `R32`, `R407C`, `R134a`, `R290`. Muu arvo → 400 `validation_error`.

---

## 7. Roolit ja oikeudet

| Rooli | Oikeudet |
|---|---|
| `owner` | Kaikki: kohteet, sessiot, näytteet, kompressorit sekä yrityksen käyttäjät (`/api/companies/users`) |
| `technician` | Lukee kaikki, luo kohteita/sessioita, lähettää näytteitä, lisää kompressoreita |
| `viewer` | Vain luku. POST/PATCH/DELETE → 403 `forbidden` |

Rooli tarkistetaan JWT:n `role`-kentästä.

---

## 8. Rajoitukset ja virhevastaukset

- **Näytetahti:** `POST /api/sessions/<id>/samples` on rajoitettu token bucketilla:
  pysyvä tahti enintään 1 näyte / 5 s (purske 60 näytettä).
  Rajoitus on in-memory ja per käyttäjä (`src/ratelimit.ts`).
- **Eräkoko:** enintään 500 näytettä kerralla.
- **Aikaleimat:** näyte ei saa olla yli 7 päivää vanha eikä yli 1 tunnin päässä
  tulevaisuudessa.
- **Idempotenssi:** `UNIQUE(session_id, recorded_at)` + `ON CONFLICT ... DO UPDATE`
  → saman näytteen uudelleenlähetys päivittää, ei monista.
- Virherungot: `{"error": "unauthorized"}` (401), `{"error": "invalid_credentials"}` (401),
  `{"error": "forbidden"}` (403), `{"error": "not_found"}` (404),
  `{"error": "validation_error", "details": "..."}` (400),
  `{"error": "rate_limited"}` (429), `{"error": "duplicate_compressor"}` (409),
  `{"error": "duplicate_user"}` (409), `{"error": "method_not_allowed"}` (405),
  `{"error": "internal_error"}` (500).

---

## 9. Poikkeamat API-sopimuksesta

- `deviceCount` palautetaan aina `0`: sopimuksessa kenttä on, mutta sovelluksessa
  ei ole laite-taulua eikä näytteissä laite-tunnusta, joten sitä ei voi laskea.
- `POST`/muutos-operaatioiden onnistumisen statuskoodi on `201` (sopimusta ei
  määritellä); `POST /api/sessions/<id>/samples` palauttaa `202` sopimuksen mukaan.
- Sopimuksessa nimeätyt `PATCH`/`DELETE`-operaatiot on toteutettu
  (`PATCH/DELETE /api/sites/<id>`, `PATCH /api/sessions/<id>`), koska
  roolitaulukko mainitsee ne. Lisäksi `GET /api/sessions/<id>` ja
  `GET /api/health` ovat apureittejä.
- Kirjautumisen tokenin voimassaolo on 24 h (`expiresAt`).
