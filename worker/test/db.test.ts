import { describe, expect, it } from 'vitest';
import type { Env } from '../src/env';
import {
  assertCompanyScoped,
  assertSharedReferenceQuery,
  bindValues,
  MissingCompanyScopeError,
  planBinding,
  SharedReferenceDb,
  SharedReferenceScopeError,
  TenantDb,
} from '../src/db';

class RecordingD1 {
  readonly prepared: string[] = [];
  readonly bound: unknown[][] = [];

  prepare(sql: string): D1PreparedStatement {
    this.prepared.push(sql);
    const self = this;
    const statement = {
      bind(...values: unknown[]): D1PreparedStatement {
        self.bound.push(values);
        return statement as unknown as D1PreparedStatement;
      },
      async all<T>(): Promise<D1Result<T>> {
        return { success: true, results: [], meta: {} } as unknown as D1Result<T>;
      },
      async first<T>(): Promise<T | null> {
        return null;
      },
      async run(): Promise<D1Result> {
        return { success: true, results: [], meta: {} } as unknown as D1Result;
      },
      raw: () => [],
    };
    return statement as unknown as D1PreparedStatement;
  }
}

function makeDb(companyId = 'company-42') {
  const fake = new RecordingD1();
  const env = { DB: fake as unknown as D1Database, JWT_SECRET: 'x' } as Env;
  return { fake, db: new TenantDb(env, companyId), env };
}

describe('Vuokraeristys: company_id-suodatin on pakollinen', () => {
  it('hylkää kyselyn, jossa company_id puuttuu kokonaan', () => {
    const { db } = makeDb();
    expect(() => db.scoped('SELECT * FROM sites')).toThrow(MissingCompanyScopeError);
    expect(() => db.scoped('SELECT * FROM samples WHERE id = ?', [1])).toThrow(
      MissingCompanyScopeError,
    );
  });

  it('hylkää UPDATE-, DELETE- ja INSERT-kyselyn ilman company_id-suodatinta', () => {
    const { db } = makeDb();
    expect(() => db.scoped('UPDATE sites SET name = ? WHERE id = ?', ['a', 'b'])).toThrow(
      MissingCompanyScopeError,
    );
    expect(() => db.scoped('DELETE FROM sites WHERE id = ?', ['b'])).toThrow(
      MissingCompanyScopeError,
    );
    expect(() => db.scoped('INSERT INTO sites (id, name) VALUES (?, ?)', ['a', 'b'])).toThrow(
      MissingCompanyScopeError,
    );
  });

  it('hyväksyy kyselyn, jossa company_id = :company_id', () => {
    expect(() =>
      assertCompanyScoped('SELECT * FROM sites WHERE id = ? AND company_id = :company_id'),
    ).not.toThrow();
    expect(() =>
      assertCompanyScoped(
        'INSERT INTO samples (company_id, session_id) VALUES (:company_id, ?)',
      ),
    ).not.toThrow();
  });

  it('company_id sidotaan aina JWT:n cid-arvosta, ei kutsujan arvosta', () => {
    const { fake, db } = makeDb('company-42');
    db.scoped('SELECT * FROM sites WHERE id = ? AND company_id = :company_id', ['site-1']);
    expect(fake.bound).toHaveLength(1);
    expect(fake.bound[0]).toEqual(['site-1', 'company-42']);
    expect(fake.prepared[0]).toBe('SELECT * FROM sites WHERE id = ? AND company_id = ?');
  });

  it('kutsija ei voi ohittaa yrityssuodatinta omalla parametrillaan', () => {
    const { fake, db } = makeDb('company-42');
    // Yrityssuodattimen parametri ei ole kutsujan kättelyssä lainkaan:
    // yritys id tulee aina JWT:stä. Ylimääräinen parametri on virhe.
    expect(() =>
      db.scoped('SELECT * FROM sites WHERE id = ? AND company_id = :company_id', [
        'site-1',
        'company-hack',
      ]),
    ).toThrow();
    expect(fake.bound).toHaveLength(0);
  });

  it('parametrimäärän virhe on kovaa virhettä, ei hiljainen vuoto', () => {
    const { db } = makeDb();
    expect(() =>
      db.scoped('SELECT * FROM sites WHERE id = ? AND company_id = :company_id'),
    ).toThrow();
  });

  it('merkkisuunnitelma korvaa :company_id-merkin kysymysmerkillä', () => {
    const { sql, plan } = planBinding(
      'SELECT * FROM sites WHERE id = ? AND company_id = :company_id',
    );
    expect(sql).toBe('SELECT * FROM sites WHERE id = ? AND company_id = ?');
    expect(plan).toEqual(['param', 'company']);
    expect(bindValues(plan, ['site-1'], 'company-42')).toEqual(['site-1', 'company-42']);
  });
});

describe('Jaettu referenssitieto (compressors) – tarkoituksellinen poikkeus', () => {
  it('sallii compressors-taulun kyselyt ilman company_id:tä', () => {
    const fake = new RecordingD1();
    const env = { DB: fake as unknown as D1Database, JWT_SECRET: 'x' } as Env;
    const shared = new SharedReferenceDb(env);
    expect(() =>
      shared.sharedReferenceQuery('SELECT id FROM compressors WHERE manufacturer = ?', ['Copeland']),
    ).not.toThrow();
  });

  it('estää jaetun referenssikyselyn muihin tauluihin', () => {
    const fake = new RecordingD1();
    const env = { DB: fake as unknown as D1Database, JWT_SECRET: 'x' } as Env;
    const shared = new SharedReferenceDb(env);
    expect(() => shared.sharedReferenceQuery('SELECT id FROM sites WHERE id = ?', ['x'])).toThrow(
      SharedReferenceScopeError,
    );
    expect(() =>
      shared.sharedReferenceQuery('SELECT id FROM users WHERE id = ? AND company_id = :company_id', [
        'x',
      ]),
    ).toThrow(SharedReferenceScopeError);
  });

  it('assertSharedReferenceQuery hyväksyy vain sallitut taulut', () => {
    expect(() => assertSharedReferenceQuery('SELECT * FROM compressors')).not.toThrow();
    expect(() => assertSharedReferenceQuery('INSERT INTO compressors (id) VALUES (?)')).not.toThrow();
    expect(() => assertSharedReferenceQuery('SELECT * FROM sessions')).toThrow(
      SharedReferenceScopeError,
    );
  });
});
