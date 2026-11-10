import { describe, expect, it } from 'vitest';
import { handleRequest } from '../src/index';
import { signJwt } from '../src/auth';
import { FakeD1, makeEnv, SEED_COMPRESSORS } from './helpers/fake-d1';

const SECRET = 'test-secret-key-for-jwt-signing-0123456789';

async function request(
  method: string,
  path: string,
  options: { body?: unknown; role?: 'owner' | 'technician' | 'viewer'; token?: string | null } = {},
): Promise<Response> {
  const token =
    options.token === null
      ? null
      : (options.token ??
        (await signJwt(
          { sub: 'user-1', cid: 'company-1', role: options.role ?? 'owner', email: 'a@b.fi' },
          SECRET,
        )));

  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  return handleRequest(
    new Request(`https://worker.test${path}`, {
      method,
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
    }),
    makeEnv(new FakeD1(SEED_COMPRESSORS), SECRET),
  );
}

describe('GET /api/compressors', () => {
  it('palauttaa kaikki kompressorit ja parsii kertoimet (null, kun NULL)', async () => {
    const response = await request('GET', '/api/compressors');
    expect(response.status).toBe(200);

    const body = (await response.json()) as {
      compressors: Array<{
        id: string;
        manufacturer: string;
        model: string;
        refrigerant: string;
        displacementM3h: number | null;
        powerCoefficients: number[] | null;
      }>;
    };

    expect(body.compressors).toHaveLength(4);
    const copeland = body.compressors.find((row) => row.model === 'ZB45KCE');
    expect(copeland?.manufacturer).toBe('Copeland');
    expect(copeland?.displacementM3h).toBe(11.7);
    expect(copeland?.powerCoefficients).toBeNull();
  });

  it('q-hakusano osuu valmistajaan (case-insensitive)', async () => {
    const response = await request('GET', '/api/compressors?q=copeland');
    const body = (await response.json()) as { compressors: Array<{ model: string }> };
    expect(body.compressors.map((row) => row.model)).toEqual(['ZB45KCE', 'ZB58KCE']);
  });

  it('q-hakusano osuu malliin', async () => {
    const response = await request('GET', '/api/compressors?q=kce2');
    const body = (await response.json()) as { compressors: Array<{ model: string }> };
    expect(body.compressors.map((row) => row.model)).toEqual(['KCE2-12H-40']);
  });

  it('refrigerant-suodatus on tarkka', async () => {
    const response = await request('GET', '/api/compressors?refrigerant=R134a');
    const body = (await response.json()) as { compressors: Array<{ model: string }> };
    expect(body.compressors.map((row) => row.model)).toEqual(['LGE-25']);

    const empty = await request('GET', '/api/compressors?refrigerant=R407C');
    const emptyBody = (await empty.json()) as { compressors: unknown[] };
    expect(emptyBody.compressors).toHaveLength(0);
  });

  it('vaatii autentikoinnin', async () => {
    const response = await request('GET', '/api/compressors', { token: null });
    expect(response.status).toBe(401);
    expect(await response.json()).toEqual({ error: 'unauthorized' });
  });
});

describe('POST /api/compressors', () => {
  const validBody = {
    manufacturer: 'Copeland',
    model: 'ZB30KCE',
    refrigerant: 'R410A',
    displacementM3h: 8.4,
    powerCoefficients: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10],
  };

  it('virheellinen kylmäaine → 400 validation_error', async () => {
    const response = await request('POST', '/api/compressors', {
      body: { ...validBody, refrigerant: 'R600a' },
    });
    expect(response.status).toBe(400);
    const body = (await response.json()) as { error: string; details: string };
    expect(body.error).toBe('validation_error');
    expect(body.details).toContain('refrigerant');
  });

  it('väärä kertointen määrä → 400 validation_error', async () => {
    const response = await request('POST', '/api/compressors', {
      body: { ...validBody, powerCoefficients: [1, 2, 3] },
    });
    expect(response.status).toBe(400);
    const body = (await response.json()) as { error: string; details: string };
    expect(body.error).toBe('validation_error');
    expect(body.details).toContain('10');
  });

  it('viewer ei saa kirjoittaa → 403 forbidden', async () => {
    const response = await request('POST', '/api/compressors', {
      body: validBody,
      role: 'viewer',
    });
    expect(response.status).toBe(403);
    expect(await response.json()).toEqual({ error: 'forbidden' });
  });

  it('owner voi luoda kompressorin', async () => {
    const response = await request('POST', '/api/compressors', { body: validBody });
    expect(response.status).toBe(201);
    const body = (await response.json()) as {
      compressor: { id: string; model: string; powerCoefficients: number[] };
    };
    expect(body.compressor.model).toBe('ZB30KCE');
    expect(body.compressor.powerCoefficients).toEqual([1, 2, 3, 4, 5, 6, 7, 8, 9, 10]);
  });

  it('duplikaatti → 409 duplicate_compressor', async () => {
    const response = await request('POST', '/api/compressors', {
      body: { ...validBody, model: 'ZB45KCE' },
    });
    expect(response.status).toBe(409);
    expect(await response.json()).toEqual({ error: 'duplicate_compressor' });
  });
});
