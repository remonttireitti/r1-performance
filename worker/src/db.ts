import type { Env } from './env';

/**
 * D1-tietokantakerros.
 *
 * VUOKRAERISTYS: D1 on SQLite eikä tue Postgresin ROW LEVEL SECURITY -mekanismia,
 * joten vuokraeristus toteutetaan täällä – mekaanisesti.
 *
 * Jokainen vuokralakohtainen kysely kirjoitetaan käyttäen merkkiä `:company_id`
 * yhtiön suodattimen arvona:
 *
 *     SELECT * FROM sites WHERE id = ? AND company_id = :company_id
 *
 * `TenantDb.scoped()` tarkistaa (a) että suodatin on mukana ja (b) että
 * parametrin arvo tulee JWT:n `cid`-arvosta – kutsujan ei ole mahdollista
 * ojentaa omaa company_id:tä. Suodatin puuttuva kysely on ohjelmavirhe, ei
 * hiljainen tietovuoto: siihen heitetään MissingCompanyScopeError.
 *
 * Poikkeus: jaetut referenssitiedot (compressors-taulu) eivät ole
 * vuokralakohtaisia. Niitä varten on erillinen, tarkasti rajattu
 * `sharedReferenceQuery()` (katso SHARED_REFERENCE_TABLES).
 */

/** Taulut, joissa ei ole company_id-saraketta (jaetut referenssitiedot). */
export const SHARED_REFERENCE_TABLES = ['compressors'] as const;

const COMPANY_MARKER = ':company_id';

export class MissingCompanyScopeError extends Error {
  readonly sql: string;

  constructor(sql: string) {
    super(`Turvallisuusvirhe: D1-kyselystä puuttuu company_id-suodatin: ${sql}`);
    this.name = 'MissingCompanyScopeError';
    this.sql = sql;
  }
}

export class SharedReferenceScopeError extends Error {
  readonly sql: string;

  constructor(sql: string) {
    super(`Turvallisuusvirhe: jaettu referenssikysely ei kohdistu sallittuun tauluun: ${sql}`);
    this.name = 'SharedReferenceScopeError';
    this.sql = sql;
  }
}

type BindingKind = 'company' | 'param';

export interface BindingPlan {
  /** SQL, jossa jokainen `:company_id` on korvattu `?`-parametrilla. */
  sql: string;
  /** Parametrien järjestys: 'company' = sidotaan JWT:n cid. */
  plan: BindingKind[];
}

/**
 * Lukee SQL:stä parametrisidonnan suunnitelman.
 * `?` = kutsujan parametri, `:company_id` = vuokra-id (sidotaan aina JWT:stä).
 */
export function planBinding(sql: string): BindingPlan {
  const plan: BindingKind[] = [];
  let out = '';
  let index = 0;

  while (index < sql.length) {
    if (sql.startsWith(COMPANY_MARKER, index)) {
      const next = sql[index + COMPANY_MARKER.length];
      if (next !== undefined && /[A-Za-z0-9_]/.test(next)) {
        // `:company_id_extra` on eri parametri – jätetään merkki koskematta.
        out += sql[index];
        index += 1;
        continue;
      }
      out += '?';
      plan.push('company');
      index += COMPANY_MARKER.length;
      continue;
    }
    if (sql[index] === '?') {
      out += '?';
      plan.push('param');
      index += 1;
      continue;
    }
    out += sql[index];
    index += 1;
  }

  return { sql: out, plan };
}

/**
 * Varmistaa, että kysely on vuokralakohtainen.
 * - SELECT/UPDATE/DELETE: vaatii `company_id = :company_id`
 * - INSERT: vaatii, että `company_id` on ensimmäinen sarake ja ensimmäinen arvo
 */
export function assertCompanyScoped(sql: string): void {
  const normalized = sql.replace(/\s+/g, ' ').trim();
  const isInsert = /^insert\s+into\s+[a-z_]+\s*\(/i.test(normalized);

  if (isInsert) {
    if (!/^insert\s+into\s+[a-z_]+\s*\(\s*company_id\s*,/i.test(normalized)) {
      throw new MissingCompanyScopeError(sql);
    }
    if (!/values\s*\(\s*:company_id\b/i.test(normalized)) {
      throw new MissingCompanyScopeError(sql);
    }
    return;
  }

  if (!/\bcompany_id\s*=\s*:company_id\b/i.test(normalized)) {
    throw new MissingCompanyScopeError(sql);
  }
}

/**
 * Varmistaa, että kysely kohdistuu jaettuun referenssitauluun.
 * Yritys-suodatin EI ole näissä tarkoituksellinen (ei company_id-saraketta).
 */
export function assertSharedReferenceQuery(sql: string): void {
  const normalized = sql.replace(/\s+/g, ' ').trim();
  const tableMatch =
    /\bfrom\s+([a-z_]+)/i.exec(normalized) ?? /\binsert\s+into\s+([a-z_]+)/i.exec(normalized);

  if (!tableMatch) {
    throw new SharedReferenceScopeError(sql);
  }
  const table = tableMatch[1].toLowerCase();
  if (!(SHARED_REFERENCE_TABLES as readonly string[]).includes(table)) {
    throw new SharedReferenceScopeError(sql);
  }
  if (normalized.includes(COMPANY_MARKER)) {
    throw new SharedReferenceScopeError(sql);
  }
}

/** Perustason D1-apurit. */
export class Db {
  constructor(protected readonly env: Env) {}

  protected prepareRaw(sql: string, params: unknown[] = []): D1PreparedStatement {
    return this.env.DB.prepare(sql).bind(...params);
  }

  async all<T>(sql: string, params: unknown[] = []): Promise<T[]> {
    const result = await this.prepareRaw(sql, params).all<T>();
    return result.results ?? [];
  }

  async first<T>(sql: string, params: unknown[] = []): Promise<T | null> {
    const row = await this.prepareRaw(sql, params).first<T>();
    return row ?? null;
  }

  async run(sql: string, params: unknown[] = []): Promise<D1Result> {
    return this.prepareRaw(sql, params).run();
  }

  /** Suorittaa useita kyselyjä yhtenä transaktiona (D1 batch). */
  async batch(statements: D1PreparedStatement[]): Promise<D1Result[]> {
    return this.env.DB.batch(statements);
  }
}

/**
 * Vuokralakohtainen D1-kysely. `company_id` sidotaan aina JWT:n cid-arvosta.
 */
export class TenantDb extends Db {
  readonly companyId: string;

  constructor(env: Env, companyId: string) {
    super(env);
    if (!companyId) {
      throw new Error('companyId puuttuu – vuokraeristys ei voi toimia');
    }
    this.companyId = companyId;
  }

  /** Valmistele vuokralakohtinen kysely. Heittää, jos company_id-suodatin puuttuu. */
  scoped(sql: string, params: unknown[] = []): D1PreparedStatement {
    assertCompanyScoped(sql);
    const { sql: finalSql, plan } = planBinding(sql);
    const values = bindValues(plan, params, this.companyId);
    return this.env.DB.prepare(finalSql).bind(...values);
  }

  /** Suorittaa vuokralakohtaisen kyselyn ja palauttaa kaikki rivit. */
  async scopedAll<T>(sql: string, params: unknown[] = []): Promise<T[]> {
    const result = await this.scoped(sql, params).all<T>();
    return result.results ?? [];
  }

  /** Suorittaa vuokralakohtaisen kyselyn ja palauttaa ensimmäisen rivin ( tai null). */
  async scopedFirst<T>(sql: string, params: unknown[] = []): Promise<T | null> {
    const row = await this.scoped(sql, params).first<T>();
    return row ?? null;
  }

  /** Suorittaa vuokralakohtaisen kirjoituksen. */
  async scopedRun(sql: string, params: unknown[] = []): Promise<D1Result> {
    return this.scoped(sql, params).run();
  }
}

/**
 * Jaetun referenssidata (compressors) kysely – ainoa tarkoituksellinen
 * poikkeus vuokraeristykseen. Sallii vain taulut SHARED_REFERENCE_TABLES-listassa.
 */
export class SharedReferenceDb extends Db {
  sharedReferenceQuery(sql: string, params: unknown[] = []): D1PreparedStatement {
    assertSharedReferenceQuery(sql);
    const { sql: finalSql, plan } = planBinding(sql);
    if (plan.some((kind) => kind === 'company')) {
      throw new SharedReferenceScopeError(sql);
    }
    return this.env.DB.prepare(finalSql).bind(...params);
  }

  async sharedReferenceAll<T>(sql: string, params: unknown[] = []): Promise<T[]> {
    const result = await this.sharedReferenceQuery(sql, params).all<T>();
    return result.results ?? [];
  }

  async sharedReferenceFirst<T>(sql: string, params: unknown[] = []): Promise<T | null> {
    const row = await this.sharedReferenceQuery(sql, params).first<T>();
    return row ?? null;
  }

  async sharedReferenceRun(sql: string, params: unknown[] = []): Promise<D1Result> {
    return this.sharedReferenceQuery(sql, params).run();
  }
}

/** Yhdistää kutsujan parametrit ja vuokra-id:n suunnitelman mukaan. */
export function bindValues(plan: BindingKind[], params: unknown[], companyId: string): unknown[] {
  const values: unknown[] = [];
  let paramIndex = 0;
  for (const kind of plan) {
    if (kind === 'company') {
      values.push(companyId);
    } else {
      if (paramIndex >= params.length) {
        throw new Error('D1-kyselyn parametrimäärä ei täsmää SQL-parametreihin');
      }
      values.push(params[paramIndex]);
      paramIndex += 1;
    }
  }
  if (paramIndex !== params.length) {
    throw new Error('D1-kyselyn parametrimäärä ei täsmää SQL-parametreihin');
  }
  return values;
}
