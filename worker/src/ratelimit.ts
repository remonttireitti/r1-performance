/**
 * Yksinkertainen token bucket -pohjainen rajoitin muistiin (per käyttäjä).
 *
 * Sopimuksen mukainen enimmäistahti näytteille on 1 näyte / 5 s. Puskuri
 * (capacity) sallii hetkellisen purskeen, mutta jatkuva tahti on rajoitettu.
 *
 * Rajoitin on tarkoituksella in-memory: se suojaa yksittäistä Workeria
 * väärinkäytöltä, ei ole jakautunut ratkaisu. Cloudflare Workers -isolointi
 * voi joskus käynnistää uudelleen, jolloin ääriarvo palautuu.
 */

export const RATE_LIMIT_CAPACITY = 60;
export const RATE_LIMIT_REFILL_MS = 5000; // 1 lippu / 5 s

interface Bucket {
  tokens: number;
  updatedAt: number;
}

type BucketStore = Map<string, Bucket>;

const GLOBAL_KEY = '__r1MittariRateLimitBuckets';

function store(): BucketStore {
  const globalObject = globalThis as unknown as Record<string, unknown>;
  let buckets = globalObject[GLOBAL_KEY] as BucketStore | undefined;
  if (!buckets) {
    buckets = new Map<string, Bucket>();
    globalObject[GLOBAL_KEY] = buckets;
  }
  return buckets;
}

export interface RateLimitResult {
  allowed: boolean;
  remaining: number;
  retryAfterSeconds: number;
}

/**
 * Kuluttaa `cost` lippua avaimelle. Palauttaa false, jos lippuja ei riitä.
 */
export function consumeRateLimit(
  key: string,
  cost = 1,
  now = Date.now(),
  capacity = RATE_LIMIT_CAPACITY,
  refillMs = RATE_LIMIT_REFILL_MS,
): RateLimitResult {
  const buckets = store();
  const bucket = buckets.get(key) ?? { tokens: capacity, updatedAt: now };

  const elapsed = Math.max(0, now - bucket.updatedAt);
  const refilled = Math.floor(elapsed / refillMs);
  if (refilled > 0) {
    bucket.tokens = Math.min(capacity, bucket.tokens + refilled);
    bucket.updatedAt += refilled * refillMs;
  }

  if (bucket.tokens < cost) {
    buckets.set(key, bucket);
    const missing = cost - bucket.tokens;
    const retryAfterSeconds = Math.max(1, Math.ceil((missing * refillMs) / 1000));
    return { allowed: false, remaining: bucket.tokens, retryAfterSeconds };
  }

  bucket.tokens -= cost;
  buckets.set(key, bucket);
  return { allowed: true, remaining: bucket.tokens, retryAfterSeconds: 0 };
}

/** Tyhjentää rajoittimen tilan (vain testejä varten). */
export function resetRateLimits(): void {
  store().clear();
}
