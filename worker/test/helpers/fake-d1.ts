import type { Env } from '../../src/env';

/**
 * Kevyt D1-väärennös testejä varten.
 * Toteuttaa vain testien tarvitsemat toiminnot (compressors-taulu).
 */

export interface FakeCompressorRow {
  id: string;
  manufacturer: string;
  model: string;
  refrigerant: string;
  displacement_m3h: number | null;
  nominal_mass_flow_kgh: number | null;
  rated_te_c: number | null;
  rated_tc_c: number | null;
  power_coefficients: string | null;
  capacity_coefficients: string | null;
  mass_flow_coefficients: string | null;
  created_at: string;
}

export interface RecordedCall {
  sql: string;
  params: unknown[];
}

function likePatternToRegExp(pattern: string): RegExp {
  let source = '';
  let index = 0;
  while (index < pattern.length) {
    const character = pattern[index];
    if (character === '\\') {
      index += 1;
      source += escapeRegExp(pattern[index] ?? '');
      index += 1;
      continue;
    }
    if (character === '%') {
      source += '.*';
      index += 1;
      continue;
    }
    if (character === '_') {
      source += '.';
      index += 1;
      continue;
    }
    source += escapeRegExp(character);
    index += 1;
  }
  return new RegExp(source, 'i');
}

function escapeRegExp(value: string): string {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

export class FakeD1 {
  readonly calls: RecordedCall[] = [];
  readonly compressors: FakeCompressorRow[] = [];

  constructor(compressors: FakeCompressorRow[] = []) {
    this.compressors.push(...compressors);
  }

  prepare(sql: string): D1PreparedStatement {
    const self = this;
    let params: unknown[] = [];

    const statement = {
      bind(...values: unknown[]): D1PreparedStatement {
        params = values;
        return statement as unknown as D1PreparedStatement;
      },
      async all<T>(): Promise<D1Result<T>> {
        self.calls.push({ sql, params });
        return {
          success: true,
          results: self.execute(sql, params) as T[],
          meta: {},
        } as unknown as D1Result<T>;
      },
      async first<T>(): Promise<T | null> {
        self.calls.push({ sql, params });
        const rows = self.execute(sql, params);
        return (rows[0] ?? null) as T | null;
      },
      async run(): Promise<D1Result> {
        self.calls.push({ sql, params });
        const rows = self.execute(sql, params);
        return {
          success: true,
          results: rows,
          meta: { changes: rows.length },
        } as unknown as D1Result;
      },
      raw: () => [],
    };

    return statement as unknown as D1PreparedStatement;
  }

  private execute(sql: string, params: unknown[]): unknown[] {
    if (/^\s*INSERT\s+INTO\s+compressors/i.test(sql)) {
      const row: FakeCompressorRow = {
        id: String(params[0]),
        manufacturer: String(params[1]),
        model: String(params[2]),
        refrigerant: String(params[3]),
        displacement_m3h: (params[4] as number | null) ?? null,
        nominal_mass_flow_kgh: (params[5] as number | null) ?? null,
        rated_te_c: (params[6] as number | null) ?? null,
        rated_tc_c: (params[7] as number | null) ?? null,
        power_coefficients: (params[8] as string | null) ?? null,
        capacity_coefficients: (params[9] as string | null) ?? null,
        mass_flow_coefficients: (params[10] as string | null) ?? null,
        created_at: String(params[11]),
      };
      const duplicate = this.compressors.some(
        (existing) =>
          existing.manufacturer === row.manufacturer &&
          existing.model === row.model &&
          existing.refrigerant === row.refrigerant,
      );
      if (duplicate) {
        throw new Error('UNIQUE constraint failed: compressors.manufacturer, compressors.model');
      }
      this.compressors.push(row);
      return [];
    }

    if (/manufacturer\s*=\s*\?\s*AND\s*model\s*=\s*\?/i.test(sql)) {
      const [manufacturer, model, refrigerant] = params as string[];
      const match = this.compressors.find(
        (row) =>
          row.manufacturer === manufacturer &&
          row.model === model &&
          row.refrigerant === refrigerant,
      );
      return match ? [{ id: match.id }] : [];
    }

    if (/FROM\s+compressors/i.test(sql)) {
      let rows = [...this.compressors];
      let index = 0;
      const likeCount = (sql.match(/LIKE\s*\?/gi) ?? []).length;
      for (let i = 0; i < likeCount; i += 1) {
        const pattern = String(params[index]);
        index += 1;
        const regex = likePatternToRegExp(pattern);
        rows = rows.filter((row) => regex.test(row.manufacturer) || regex.test(row.model));
      }
      if (/refrigerant\s*=\s*\?/i.test(sql)) {
        const refrigerant = String(params[index]);
        index += 1;
        rows = rows.filter((row) => row.refrigerant === refrigerant);
      }
      return rows;
    }

    return [];
  }
}

export function makeEnv(db: FakeD1, jwtSecret = 'test-secret'): Env {
  return {
    DB: db as unknown as D1Database,
    JWT_SECRET: jwtSecret,
    ALLOWED_ORIGIN: '*',
  };
}

export const SEED_COMPRESSORS: FakeCompressorRow[] = [
  {
    id: 'c-1',
    manufacturer: 'Copeland',
    model: 'ZB45KCE',
    refrigerant: 'R410A',
    displacement_m3h: 11.7,
    nominal_mass_flow_kgh: 32.1,
    rated_te_c: -10,
    rated_tc_c: 40,
    power_coefficients: null,
    capacity_coefficients: null,
    mass_flow_coefficients: null,
    created_at: '2026-01-02T07:10:00.000Z',
  },
  {
    id: 'c-2',
    manufacturer: 'Copeland',
    model: 'ZB58KCE',
    refrigerant: 'R410A',
    displacement_m3h: 14.9,
    nominal_mass_flow_kgh: null,
    rated_te_c: null,
    rated_tc_c: null,
    power_coefficients: null,
    capacity_coefficients: null,
    mass_flow_coefficients: null,
    created_at: '2026-01-02T07:10:00.000Z',
  },
  {
    id: 'c-3',
    manufacturer: 'Bitzer',
    model: 'KCE2-12H-40',
    refrigerant: 'R410A',
    displacement_m3h: 8.2,
    nominal_mass_flow_kgh: null,
    rated_te_c: null,
    rated_tc_c: null,
    power_coefficients: null,
    capacity_coefficients: null,
    mass_flow_coefficients: null,
    created_at: '2026-01-02T07:10:00.000Z',
  },
  {
    id: 'c-4',
    manufacturer: 'Secon',
    model: 'LGE-25',
    refrigerant: 'R134a',
    displacement_m3h: 6.2,
    nominal_mass_flow_kgh: null,
    rated_te_c: null,
    rated_tc_c: null,
    power_coefficients: null,
    capacity_coefficients: null,
    mass_flow_coefficients: null,
    created_at: '2026-01-02T07:10:00.000Z',
  },
];
