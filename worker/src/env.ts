/**
 * Workerin runtime-ympäristö.
 *
 * - DB: D1-tietokanta (sidonta "DB" wrangler.toml:sta)
 * - JWT_SECRET: HS256-avain, jolla kirjautumistokenit allekirjoitetaan
 * - ALLOWED_ORIGIN: sallittu CORS-origini (erotettu pilkillä); "*" sallii kaiken (dev)
 */
export interface Env {
  DB: D1Database;
  JWT_SECRET: string;
  ALLOWED_ORIGIN?: string;
}
