-- R1 Mittari – demodata (D1 / SQLite)
-- Kirjautuminen: demo@bestcool.eu / demo1234
-- Salasana: PBKDF2-SHA256, 100000 iteraatiota, satunnainen 16 tavun suola.
-- Muoto: pbkdf2_sha256$iterations$salt_hex$hash_hex

PRAGMA foreign_keys = ON;

INSERT OR IGNORE INTO companies (id, name, created_at)
VALUES ('11111111-1111-4111-8111-111111111111',
        'Best Cool Oy',
        '2026-01-02T07:00:00.000Z');

INSERT OR IGNORE INTO users (id, company_id, email, password_hash, name, role, created_at)
VALUES ('22222222-2222-4222-8222-222222222222',
        '11111111-1111-4111-8111-111111111111',
        'demo@bestcool.eu',
        'pbkdf2_sha256$100000$440b3f2c014e9283d44ba8eb54a29ae7$069c5346115b0a0aa3ee4c4bca635a718e09a53e2057b93fa783909a525f6a5a',
        'Demo Käyttäjä',
        'owner',
        '2026-01-02T07:00:00.000Z');

INSERT OR IGNORE INTO sites (id, company_id, name, customer, refrigerant, notes, created_at)
VALUES ('33333333-3333-4333-8333-333333333333',
        '11111111-1111-4111-8111-111111111111',
        'Kylmävarasto Oy, Lappi',
        'Kylmävarasto Oy',
        'R410A',
        '24 h testi 2026-11',
        '2026-01-02T07:05:00.000Z');

-- ---------------------------------------------------------------------------
-- Kompressoritietokannan demodata (jaettu referenssitieto, ei company_id:tä)
-- ---------------------------------------------------------------------------
-- HUOM: pyyhkäisytilavuudet ovat luettelon tasoisia arvioita (placeholders).
-- Tarkista ja korjaa ne valmistajan omasta datalehdestä ennen tuotantokäyttöä.
--
-- Kertoinsarjat (power/capacity/mass_flow_coefficients) JÄTETÄÄN TARKOITUKSELLA
-- NULL: EN12900-kertoimet on siirrettävä valmistajan datalehden taulukosta
-- (ks. README, kohta "Kompressoritietokanta"). Keinottuja kertoimia ei saa
-- käyttää, koska ne tuottaisivat hiljaisesti väärän COP-arvon. Näillä riveillä
-- kompressori toimii yleistilassa (pyyhkäisytilavuus + arvioitu hyötysuhde).

INSERT OR IGNORE INTO compressors (id, manufacturer, model, refrigerant, displacement_m3h,
                                   nominal_mass_flow_kgh, rated_te_c, rated_tc_c,
                                   power_coefficients, capacity_coefficients, mass_flow_coefficients,
                                   created_at)
VALUES ('44444444-4444-4444-8444-444444444441', 'Copeland', 'ZB45KCE', 'R410A', 11.7,
        NULL, NULL, NULL, NULL, NULL, NULL, '2026-01-02T07:10:00.000Z');

INSERT OR IGNORE INTO compressors (id, manufacturer, model, refrigerant, displacement_m3h,
                                   nominal_mass_flow_kgh, rated_te_c, rated_tc_c,
                                   power_coefficients, capacity_coefficients, mass_flow_coefficients,
                                   created_at)
VALUES ('44444444-4444-4444-8444-444444444442', 'Copeland', 'ZB58KCE', 'R410A', 14.9,
        NULL, NULL, NULL, NULL, NULL, NULL, '2026-01-02T07:10:00.000Z');

INSERT OR IGNORE INTO compressors (id, manufacturer, model, refrigerant, displacement_m3h,
                                   nominal_mass_flow_kgh, rated_te_c, rated_tc_c,
                                   power_coefficients, capacity_coefficients, mass_flow_coefficients,
                                   created_at)
VALUES ('44444444-4444-4444-8444-444444444443', 'Bitzer', 'KCE2-12H-40', 'R410A', 8.2,
        NULL, NULL, NULL, NULL, NULL, NULL, '2026-01-02T07:10:00.000Z');

INSERT OR IGNORE INTO compressors (id, manufacturer, model, refrigerant, displacement_m3h,
                                   nominal_mass_flow_kgh, rated_te_c, rated_tc_c,
                                   power_coefficients, capacity_coefficients, mass_flow_coefficients,
                                   created_at)
VALUES ('44444444-4444-4444-8444-444444444444', 'Bitzer', 'KCE4-16H-40', 'R410A', 11.0,
        NULL, NULL, NULL, NULL, NULL, NULL, '2026-01-02T07:10:00.000Z');

INSERT OR IGNORE INTO compressors (id, manufacturer, model, refrigerant, displacement_m3h,
                                   nominal_mass_flow_kgh, rated_te_c, rated_tc_c,
                                   power_coefficients, capacity_coefficients, mass_flow_coefficients,
                                   created_at)
VALUES ('44444444-4444-4444-8444-444444444445', 'Danfoss', 'SM8', 'R410A', 12.1,
        NULL, NULL, NULL, NULL, NULL, NULL, '2026-01-02T07:10:00.000Z');

INSERT OR IGNORE INTO compressors (id, manufacturer, model, refrigerant, displacement_m3h,
                                   nominal_mass_flow_kgh, rated_te_c, rated_tc_c,
                                   power_coefficients, capacity_coefficients, mass_flow_coefficients,
                                   created_at)
VALUES ('44444444-4444-4444-8444-444444444446', 'Danfoss', 'SM12', 'R410A', 18.1,
        NULL, NULL, NULL, NULL, NULL, NULL, '2026-01-02T07:10:00.000Z');

INSERT OR IGNORE INTO compressors (id, manufacturer, model, refrigerant, displacement_m3h,
                                   nominal_mass_flow_kgh, rated_te_c, rated_tc_c,
                                   power_coefficients, capacity_coefficients, mass_flow_coefficients,
                                   created_at)
VALUES ('44444444-4444-4444-8444-444444444447', 'Secon', 'LGE-25', 'R134a', 6.2,
        NULL, NULL, NULL, NULL, NULL, NULL, '2026-01-02T07:10:00.000Z');
