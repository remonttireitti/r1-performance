import { describe, expect, it } from 'vitest';
import {
  constantTimeEqual,
  hashPassword,
  signJwt,
  verifyJwt,
  verifyPassword,
} from '../src/auth';

const SECRET = 'test-secret-key-for-jwt-signing-0123456789';

describe('JWT (HS256)', () => {
  it('allekirjoitus ja varmennus kiertää (roundtrip)', async () => {
    const token = await signJwt(
      { sub: 'user-1', cid: 'company-1', role: 'technician', email: 'kayttaja@bestcool.eu' },
      SECRET,
      3600,
    );

    expect(token.split('.')).toHaveLength(3);

    const payload = await verifyJwt(token, SECRET);
    expect(payload).not.toBeNull();
    expect(payload?.sub).toBe('user-1');
    expect(payload?.cid).toBe('company-1');
    expect(payload?.role).toBe('technician');
    expect(payload?.email).toBe('kayttaja@bestcool.eu');
    expect(payload?.exp).toBeGreaterThan(Math.floor(Date.now() / 1000));
  });

  it('vanhentunut token hylätään', async () => {
    const expired = await signJwt(
      { sub: 'user-1', cid: 'company-1', role: 'owner', email: 'a@b.fi', exp: 1000 },
      SECRET,
      3600,
    );
    expect(await verifyJwt(expired, SECRET)).toBeNull();
  });

  it('väärällä avaimella allekirjoitettu token hylätään', async () => {
    const token = await signJwt(
      { sub: 'user-1', cid: 'company-1', role: 'owner', email: 'a@b.fi' },
      'täysin-eri-avain-0123456789',
      3600,
    );
    expect(await verifyJwt(token, SECRET)).toBeNull();
  });

  it('väärän muotoinen token hylätään', async () => {
    expect(await verifyJwt('ei-tokenia', SECRET)).toBeNull();
    expect(await verifyJwt('a.b.c', SECRET)).toBeNull();
  });

  it('algoritmi "none" hylätään', async () => {
    const header = btoa(JSON.stringify({ alg: 'none', typ: 'JWT' })).replace(/=+$/, '');
    const payload = btoa(
      JSON.stringify({ sub: 'u', cid: 'c', role: 'owner', email: 'a@b.fi', exp: 9999999999 }),
    ).replace(/=+$/, '');
    expect(await verifyJwt(`${header}.${payload}.`, SECRET)).toBeNull();
  });
});

describe('Salasanat (PBKDF2-SHA256)', () => {
  it('hash ja tarkistus toimii oikealla salasanalla', async () => {
    const stored = await hashPassword('demo1234');
    expect(stored.startsWith('pbkdf2_sha256$100000$')).toBe(true);
    expect(stored.split('$')).toHaveLength(4);
    expect(await verifyPassword('demo1234', stored)).toBe(true);
  });

  it('väärä salasana ei täsmää', async () => {
    const stored = await hashPassword('demo1234');
    expect(await verifyPassword('demo12345', stored)).toBe(false);
    expect(await verifyPassword('', stored)).toBe(false);
  });

  it('suola on satunnainen eli hashit eroavat toisistaan', async () => {
    const first = await hashPassword('demo1234');
    const second = await hashPassword('demo1234');
    expect(first).not.toBe(second);
    expect(await verifyPassword('demo1234', first)).toBe(true);
    expect(await verifyPassword('demo1234', second)).toBe(true);
  });

  it('vääränmuotoinen tallennettu hash hylätään', async () => {
    expect(await verifyPassword('demo1234', 'not-a-hash')).toBe(false);
    expect(await verifyPassword('demo1234', 'pbkdf2_sha256$100000$zz$zz')).toBe(false);
  });

  it('vakioaikainen vertailu toimii', () => {
    expect(constantTimeEqual(new Uint8Array([1, 2, 3]), new Uint8Array([1, 2, 3]))).toBe(true);
    expect(constantTimeEqual(new Uint8Array([1, 2, 3]), new Uint8Array([1, 2, 4]))).toBe(false);
    expect(constantTimeEqual(new Uint8Array([1, 2]), new Uint8Array([1, 2, 3]))).toBe(false);
  });
});
