# R1 Mittari – Web-käyttöliittymä

Web-käyttöliittymä R1 Mittari -järjestelmään. Käyttöliittymässä katsotaan
mittausjaksoja (esim. 24 h mittaukset), seurataan COP-arvoja ja luodaan asiakkaalle
printattava PDF-raportti.

Teknologia: Vite + React 18 + TypeScript (strict) + react-router. Ei UI-kirjastoja –
ulkonäkö on toteutettu käsinkirjoitetulla CSS:llä (`src/index.css`).

## Asennus

```bash
cd web
npm install
```

## Kehitystyö Worker-palvelinta vasten

Käyttöliittymä kutsuu Workerin HTTP-APIa polussa `/api`. Kehitystyössä Vite
välittää nämä pyynnöt Workerin kehityspalvelimelle.

1. Käynnistä Worker (eri terminaalissa, Worker-projektin juuressa):

   ```bash
   npm run dev
   ```

   Workerin oletusosoite on `http://127.0.0.1:8787`.

2. Kopioi `.env.example` tiedostoksi `.env` ja aseta haluamasi kohde:

   ```
   VITE_API_PROXY_TARGET=http://127.0.0.1:8787
   ```

3. Käynnistä web-käyttöliittymä:

   ```bash
   npm run dev
   ```

  Selain: <http://localhost:5173>

Kun Workerin osoite on muu (esim. `http://192.168.1.20:8787`), aseta
`VITE_API_PROXY_TARGET` uudelleen ja käynnistä Vite uudelleen.

### Komennot

| Komento | Kuvaus |
| --- | --- |
| `npm run dev` | Kehityspalvelin (portti 5173) |
| `npm run build` | Tuotantokoonti hakemistoon `dist/` |
| `npm run preview` | Esikatselee tuotantokoontia (portti 4173) |
| `npm run typecheck` | TypeScript-tarkistus (`tsc --noEmit`) |

## Julkaisu Cloudflare Pagesille

Rakenna ensin paikallisesti tai anna build-komennon suoraan Pagesille.

**Cloudflare Pages -asetukset:**

| Asetus | Arvo |
| --- | --- |
| Framework preset | Vite |
| Build command | `npm run build` |
| Build output directory | `dist` |
| Root directory | `web` (jos repo sisältää vain `web/`-hakemiston) |
| Node.js-versio | 18 tai uudempi (esim. `NODE_VERSION=20`) |

**Ympäristömuuttujat (Pages → Settings → Environment variables):**

- `VITE_API_BASE` – Workerin julkinen osoite, esim.
  `https://r1-mittari.example.workers.dev`. Aseta tämä **jos** Worker ei ole
  samalla domainilla kuin Pages. Jos Worker palvelee `/api`-polussa suoraan
  Pagesin domainilla (esim. route `/api/*` → Worker), jätä `VITE_API_BASE`
  tyhjäksi – pyynnyt lähtevät samasta originista.
- `VITE_API_PROXY_TARGET` – ei tarvita tuotannossa (proxy toimii vain
  `npm run dev` -komennolla).

`VITE_API_BASE` arvo on compile-aikainen: muutokset vaativat uudelleenbuildin
(Pagesissa: Deployments → uusi deploy). Tyhjä arvo tarkoittaa "samasta
originista", mikä on oletus myös kehitystyössä (Vite proxy hoitaa `/api`).

### SPA-reititys

Sovellus käyttää client-side-reititystä (`/login`, `/sites/:id`, ...).
Cloudflare Pagesille on lisättävä fallback, jotta syvemmät reitit eivät
palauta 404:ää. Luo tiedosto `public/_redirects`:

```
/* /index.html 200
```

(Jos Worker on samalla domainilla ja `/api/*` reititetty Pagesissa, varmista
että `/api`-reitti ohjataan ennen tätä fallbackia.)

## Tietoturva ja istunnon tallennus

- Kirjautuminen tehdään `POST /api/auth/login` -kutsulla. Palvelin palauttaa
  JWT-tunnisteen ja vanhenemisajan.
- Tunniste tallennetaan selaimen `localStorage`-muistiin avaimilla
  `r1mitari.token` (käyttäjätiedot: `r1mitari.user`, vanheneminen:
  `r1mitari.expiresAt`). Vaihtoehto olisi HttpOnly-eväste, mutta nykyinen
  Worker-API palauttaa tokenin JSON-vastauksessa, joten evästettä ei voi
  asettaa kirjautumispyynnön yhteydessä.
- Tunniste lähetetään jokaisessa pyynnössä otsakkeella `Authorization: Bearer <JWT>`.
- Kun API palauttaa `401 unauthorized`, käyttäjä kirjataan ulos automaattisesti.
- **Frontend ei sisällä salaisuuksia** – ainoa salaisuus (`JWT_SECRET`) elää
  Worker-puolella. `localStorage`-säilytys on hyväksytty tapa, koska käyttäjät
  ovat Bestcoolin omaa henkilöstöä ja laite on yrityksen omistama tabletti.
  Yhteisellä selaimella käytettäessä on logout-tarkistus tehtävä käytön jälkeen.

## Käyttöliittymän rakenne

```
web/
├── index.html
├── package.json
├── tsconfig.json / tsconfig.node.json
├── vite.config.ts
├── .env.example
└── src/
    ├── main.tsx          – sovelluksen käynnistys
    ├── App.tsx           – reitit ja reitityksen suojaus
    ├── index.css         – koko ulkonäkö + @media print (A4)
    ├── auth/
    │   ├── AuthContext.tsx – kirjautuminen, tokenin tallennus, auto-logout 401:lle
    │   └── LoginPage.tsx   – kirjautumisnäkymä
    ├── lib/
    │   ├── api.ts         – typed API -asiakas
    │   ├── format.ts      – suomalainen numeron- ja päivämäärämuotoilu
    │   ├── metrics.ts     – mittarit ja KPI-laskenta
    │   ├── refrigerants.ts– kylmäainetaulukot (CoolProp)
    │   └── sessionMeta.ts – mittausjakson ja kohteen metatietojen haku
    ├── components/
    │   ├── Layout.tsx
    │   ├── KpiTile.tsx
    │   ├── TimeSeriesChart.tsx  – SVG-kaavio (+ data URL raporttia varten)
    │   ├── SamplesTable.tsx
    │   ├── ErrorBanner.tsx
    │   └── EmptyState.tsx
    └── pages/
        ├── SitesPage.tsx
        ├── SiteDetailPage.tsx
        ├── SessionDetailPage.tsx
        └── ReportPage.tsx
```

## Käytetyt API-endpointit

| Endpoint | Käyttötarkoitus | Tiedosto |
| --- | --- | --- |
| `POST /api/auth/login` | Kirjautuminen | `src/auth/AuthContext.tsx` → `src/lib/api.ts` |
| `GET /api/me` | Kirjautuneen käyttäjän tiedot (ei vielä kytketty näkymään) | `src/lib/api.ts` |
| `GET /api/sites` | Mittauskohteen lista | `src/pages/SitesPage.tsx`, `src/lib/sessionMeta.ts` |
| `POST /api/sites` | Uuden mittauskohteen luonti | `src/pages/SitesPage.tsx` |
| `GET /api/sessions?siteId=<id>` | Mittausjaksot | `src/pages/SiteDetailPage.tsx`, `src/lib/sessionMeta.ts` |
| `POST /api/sessions` | Uuden mittausjakson luonti | `src/pages/SiteDetailPage.tsx` |
| `GET /api/sessions/<id>/samples?from&to&limit` | Mittausnäytteet | `src/pages/SessionDetailPage.tsx`, `src/pages/ReportPage.tsx` |
| `GET /api/sessions/<id>/report` | Palvelimen laskenta raporttia varten (valinnainen) | `src/pages/ReportPage.tsx` |

Kaikki virheet näytetään suomalaisella virheruudulla. Jos Worker ei ole
tavoitettavissa, käyttöliittymä näyttää yksiselitteisen virheen eikä jää
valkoiseksi ruuduksi.
