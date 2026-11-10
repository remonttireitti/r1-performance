-- R1 Mittari – perustaulut (D1 / SQLite)
-- HUOM: D1 ei tue Postgresin ROW LEVEL SECURITY -mekanismia.
-- Vuokraeristus toteutetaan Worker-layerissa: jokainen D1-kysely sisältää
-- company_id = :company_id -ehdon, joka sidotaan JWT:n cid-arvosta.

PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS companies (
  id         TEXT PRIMARY KEY,
  name       TEXT NOT NULL,
  created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);

CREATE TABLE IF NOT EXISTS users (
  id            TEXT PRIMARY KEY,
  company_id    TEXT NOT NULL REFERENCES companies(id),
  email         TEXT NOT NULL UNIQUE,
  password_hash TEXT NOT NULL,
  name          TEXT,
  role          TEXT NOT NULL DEFAULT 'viewer'
                CHECK (role IN ('owner', 'technician', 'viewer')),
  created_at    TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);

CREATE INDEX IF NOT EXISTS idx_users_company_id ON users (company_id);

CREATE TABLE IF NOT EXISTS sites (
  id          TEXT PRIMARY KEY,
  company_id  TEXT NOT NULL REFERENCES companies(id),
  name        TEXT NOT NULL,
  customer    TEXT,
  refrigerant TEXT,
  notes       TEXT,
  created_at  TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);

CREATE INDEX IF NOT EXISTS idx_sites_company_id ON sites (company_id);

CREATE TABLE IF NOT EXISTS sessions (
  id         TEXT PRIMARY KEY,
  company_id TEXT NOT NULL REFERENCES companies(id),
  site_id    TEXT NOT NULL REFERENCES sites(id),
  name       TEXT,
  started_at TEXT NOT NULL,
  ended_at   TEXT,
  status     TEXT NOT NULL DEFAULT 'active'
             CHECK (status IN ('active', 'finished'))
);

CREATE INDEX IF NOT EXISTS idx_sessions_company_id ON sessions (company_id);
CREATE INDEX IF NOT EXISTS idx_sessions_site_id    ON sessions (site_id);

CREATE TABLE IF NOT EXISTS samples (
  id          INTEGER PRIMARY KEY AUTOINCREMENT,
  company_id  TEXT NOT NULL REFERENCES companies(id),
  session_id  TEXT NOT NULL REFERENCES sessions(id),
  recorded_at TEXT NOT NULL,
  refrigerant TEXT,
  electrical  TEXT,
  calculated  TEXT,
  flags       TEXT,
  UNIQUE (session_id, recorded_at)
);

CREATE INDEX IF NOT EXISTS idx_samples_company_id ON samples (company_id);
CREATE INDEX IF NOT EXISTS idx_samples_session_id ON samples (session_id);
CREATE INDEX IF NOT EXISTS idx_samples_recorded_at ON samples (recorded_at);

-- ---------------------------------------------------------------------------
-- Kompressoritietokanta (JAETTUA referenssitietoa – EI vuokralakohtaista)
-- ---------------------------------------------------------------------------
-- Tämä taulu on tarkoituksella ilman company_id-saraketta: kompressoritiedot
-- ovat laite- ja valmistajakohtaisia referenssitietoja, joita kaikki vuokraat
-- käyttävät yhteisesti. Siksi Workerin vuokraeristys ei koske tätä taulua,
-- eikä sen puuttuminen ole tietovuoto.
--
-- Worker-layerissa kyselyt tehdään erillisellä sharedReferenceQuery()-apulla,
-- joka sallii kyselyn vain tauluun "compressors" (ks. src/db.ts).
-- Kirjoitusoikeus on rooleilla owner | technician; viewer saa vain lukea.
--
-- Kerroinsarjat (power/capacity/mass_flow_coefficients) ovat EN12900-standardin
-- 10 kerrointa. Jos sarja on NULL, kompressori toimii yleistilassa
-- (pyyhkäisytilavuus + arvioitu volumetrinen hyötysuhde).
CREATE TABLE IF NOT EXISTS compressors (
  id                    TEXT PRIMARY KEY,
  manufacturer          TEXT NOT NULL,
  model                 TEXT NOT NULL,
  refrigerant           TEXT NOT NULL,
  displacement_m3h      REAL,
  nominal_mass_flow_kgh REAL,
  rated_te_c            REAL,
  rated_tc_c            REAL,
  power_coefficients    TEXT,
  capacity_coefficients TEXT,
  mass_flow_coefficients TEXT,
  created_at            TEXT NOT NULL,
  UNIQUE (manufacturer, model, refrigerant)
);

CREATE INDEX IF NOT EXISTS idx_compressors_manufacturer ON compressors (manufacturer);
