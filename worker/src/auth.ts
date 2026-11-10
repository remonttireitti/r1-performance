/**
 * Autentikointi: JWT (HS256) + PBKDF2-SHA256 -salasanatiiv.
 *
 * JWT:t allekirjoitetaan ja varmennetaan WebCryptolla (subtle) – ei ulkoista
 * kirjastoa. Payload: { sub, cid, role, email, exp }.
 *
 * HUOM: `cid` on ainoa vuokraeristyksen avain. Se otetaan aina allekirjoitetusta
 * tokenista – ei koskaan URI:sta eikä request bodysta.
 */

const textEncoder = new TextEncoder();

export const PBKDF2_ITERATIONS = 100000;
export const PBKDF2_KEY_LENGTH_BYTES = 32;
export const PBKDF2_SALT_BYTES = 16;

export interface JwtPayload {
  sub: string;
  cid: string;
  role: string;
  email: string;
  exp: number;
  iat?: number;
}

export type Role = 'owner' | 'technician' | 'viewer';

export function isRole(value: unknown): value is Role {
  return value === 'owner' || value === 'technician' || value === 'viewer';
}

// ---------------------------------------------------------------------------
// Base64URL
// ---------------------------------------------------------------------------

function bytesToBase64Url(bytes: Uint8Array): string {
  let binary = '';
  const chunkSize = 0x8000;
  for (let i = 0; i < bytes.length; i += chunkSize) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunkSize));
  }
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function base64UrlToBytes(value: string): Uint8Array {
  const normalized = value.replace(/-/g, '+').replace(/_/g, '/');
  const padded = normalized + '='.repeat((4 - (normalized.length % 4)) % 4);
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function encodeJson(value: unknown): string {
  return bytesToBase64Url(textEncoder.encode(JSON.stringify(value)));
}

function decodeJson(value: string): unknown {
  return JSON.parse(new TextDecoder().decode(base64UrlToBytes(value))) as unknown;
}

// ---------------------------------------------------------------------------
// JWT (HS256)
// ---------------------------------------------------------------------------

async function hmacKey(secret: string): Promise<CryptoKey> {
  return crypto.subtle.importKey(
    'raw',
    textEncoder.encode(secret) as unknown as BufferSource,
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign', 'verify'],
  );
}

export async function signJwt(
  payload: Omit<JwtPayload, 'exp' | 'iat'> & { exp?: number; iat?: number },
  secret: string,
  ttlSeconds = 86400,
): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const body: JwtPayload = {
    sub: payload.sub,
    cid: payload.cid,
    role: payload.role,
    email: payload.email,
    exp: payload.exp ?? now + ttlSeconds,
    iat: payload.iat ?? now,
  };
  const header = { alg: 'HS256', typ: 'JWT' };
  const signingInput = `${encodeJson(header)}.${encodeJson(body)}`;
  const signature = new Uint8Array(
    await crypto.subtle.sign(
      'HMAC',
      await hmacKey(secret),
      textEncoder.encode(signingInput) as unknown as BufferSource,
    ),
  );
  return `${signingInput}.${bytesToBase64Url(signature)}`;
}

/**
 * Varmennetaan token. Palauttaa payloadin tai nullin (virheellinen allekirjoitus,
 * vanhentunut exp, väärä algoritmi tms.).
 */
export async function verifyJwt(token: string, secret: string): Promise<JwtPayload | null> {
  const parts = token.split('.');
  if (parts.length !== 3) {
    return null;
  }
  const [encodedHeader, encodedPayload, encodedSignature] = parts;

  let header: { alg?: unknown; typ?: unknown };
  try {
    header = decodeJson(encodedHeader) as { alg?: unknown; typ?: unknown };
  } catch {
    return null;
  }
  if (header.alg !== 'HS256') {
    return null;
  }

  const signingInput = `${encodedHeader}.${encodedPayload}`;
  let valid = false;
  try {
    valid = await crypto.subtle.verify(
      'HMAC',
      await hmacKey(secret),
      base64UrlToBytes(encodedSignature) as unknown as BufferSource,
      textEncoder.encode(signingInput) as unknown as BufferSource,
    );
  } catch {
    return null;
  }
  if (!valid) {
    return null;
  }

  let payload: JwtPayload;
  try {
    payload = decodeJson(encodedPayload) as JwtPayload;
  } catch {
    return null;
  }
  if (
    typeof payload.sub !== 'string' ||
    typeof payload.cid !== 'string' ||
    typeof payload.email !== 'string' ||
    typeof payload.role !== 'string' ||
    typeof payload.exp !== 'number' ||
    !Number.isFinite(payload.exp)
  ) {
    return null;
  }
  if (payload.exp <= Math.floor(Date.now() / 1000)) {
    return null;
  }
  return payload;
}

// ---------------------------------------------------------------------------
// Salasanat (PBKDF2-SHA256)
// ---------------------------------------------------------------------------

function toHex(bytes: Uint8Array): string {
  let hex = '';
  for (const byte of bytes) {
    hex += byte.toString(16).padStart(2, '0');
  }
  return hex;
}

function fromHex(hex: string): Uint8Array {
  if (hex.length % 2 !== 0 || !/^[0-9a-f]*$/i.test(hex)) {
    throw new Error('virheellinen heksadesimaali');
  }
  const bytes = new Uint8Array(hex.length / 2);
  for (let i = 0; i < bytes.length; i += 1) {
    bytes[i] = Number.parseInt(hex.slice(i * 2, i * 2 + 2), 16);
  }
  return bytes;
}

async function derivePasswordKey(
  password: string,
  salt: Uint8Array,
  iterations: number,
): Promise<Uint8Array> {
  const baseKey = await crypto.subtle.importKey(
    'raw',
    textEncoder.encode(password) as unknown as BufferSource,
    'PBKDF2',
    false,
    ['deriveBits'],
  );
  const bits = await crypto.subtle.deriveBits(
    { name: 'PBKDF2', salt: salt as unknown as BufferSource, iterations, hash: 'SHA-256' },
    baseKey,
    PBKDF2_KEY_LENGTH_BYTES * 8,
  );
  return new Uint8Array(bits);
}

/** Vakioaikainen vertailu (XOR-akkumulaattori). */
export function constantTimeEqual(a: Uint8Array, b: Uint8Array): boolean {
  const length = Math.max(a.length, b.length);
  let diff = a.length ^ b.length;
  for (let i = 0; i < length; i += 1) {
    diff |= (a[i] ?? 0) ^ (b[i] ?? 0);
  }
  return diff === 0;
}

/**
 * Luo tallennettava salasana-hash:
 *   pbkdf2_sha256$<iterations>$<salt_hex>$<hash_hex>
 */
export async function hashPassword(
  password: string,
  iterations = PBKDF2_ITERATIONS,
): Promise<string> {
  const salt = crypto.getRandomValues(new Uint8Array(PBKDF2_SALT_BYTES));
  const hash = await derivePasswordKey(password, salt, iterations);
  return `pbkdf2_sha256$${iterations}$${toHex(salt)}$${toHex(hash)}`;
}

/** Tarkistaa salasanan tallennetusta hashista. */
export async function verifyPassword(password: string, stored: string): Promise<boolean> {
  const parts = stored.split('$');
  if (parts.length !== 4 || parts[0] !== 'pbkdf2_sha256') {
    return false;
  }
  const iterations = Number.parseInt(parts[1], 10);
  if (!Number.isInteger(iterations) || iterations <= 0) {
    return false;
  }
  try {
    const salt = fromHex(parts[2]);
    const expected = fromHex(parts[3]);
    const actual = await derivePasswordKey(password, salt, iterations);
    return constantTimeEqual(actual, expected);
  } catch {
    return false;
  }
}
