import { ApiError, jsonResponse } from '../http';
import { readJsonBody, requireRole, type AuthContext } from '../context';
import { parseSampleBatch } from '../validate';
import { consumeRateLimit } from '../ratelimit';

interface SampleRow {
  id: number;
  session_id: string;
  recorded_at: string;
  refrigerant: string | null;
  electrical: string | null;
  calculated: string | null;
  flags: string | null;
}

const DEFAULT_LIMIT = 1000;
const MAX_LIMIT = 5000;
const BATCH_CHUNK_SIZE = 50;

function parseJsonObject(value: string | null): Record<string, number | null> {
  if (!value) {
    return {};
  }
  try {
    const parsed = JSON.parse(value) as unknown;
    if (typeof parsed === 'object' && parsed !== null && !Array.isArray(parsed)) {
      return parsed as Record<string, number | null>;
    }
  } catch {
    return {};
  }
  return {};
}

function toSampleJson(row: SampleRow) {
  let flags: string[] = [];
  if (row.flags) {
    try {
      const parsed = JSON.parse(row.flags) as unknown;
      if (Array.isArray(parsed)) {
        flags = parsed.map((flag) => String(flag));
      }
    } catch {
      flags = [];
    }
  }
  return {
    id: row.id,
    sessionId: row.session_id,
    recordedAt: row.recorded_at,
    refrigerant: parseJsonObject(row.refrigerant),
    electrical: parseJsonObject(row.electrical),
    calculated: parseJsonObject(row.calculated),
    flags,
  };
}

/**
 * GET /api/sessions/:id/samples?from=<iso>&to=<iso>&limit=<n>
 * Näytteet aikajärjestyksessä (vanhin ensin).
 */
export async function handleListSamples(
  context: AuthContext,
  sessionId: string,
  url: URL,
): Promise<Response> {
  const session = await context.db.scopedFirst<{ id: string }>(
    'SELECT id FROM sessions WHERE id = ? AND company_id = :company_id',
    [sessionId],
  );
  if (!session) {
    throw ApiError.notFound();
  }

  const params: unknown[] = [sessionId];
  const filters: string[] = [];

  const from = url.searchParams.get('from');
  if (from !== null && from.trim().length > 0) {
    const parsed = new Date(from);
    if (Number.isNaN(parsed.getTime())) {
      throw ApiError.validation('parametri "from" ei ole validi ISO-8601-aikaleima');
    }
    filters.push('AND recorded_at >= ?');
    params.push(parsed.toISOString());
  }

  const to = url.searchParams.get('to');
  if (to !== null && to.trim().length > 0) {
    const parsed = new Date(to);
    if (Number.isNaN(parsed.getTime())) {
      throw ApiError.validation('parametri "to" ei ole validi ISO-8601-aikaleima');
    }
    filters.push('AND recorded_at <= ?');
    params.push(parsed.toISOString());
  }

  let limit = DEFAULT_LIMIT;
  const rawLimit = url.searchParams.get('limit');
  if (rawLimit !== null && rawLimit.trim().length > 0) {
    const parsed = Number.parseInt(rawLimit, 10);
    if (!Number.isInteger(parsed) || parsed <= 0) {
      throw ApiError.validation('parametri "limit" on oltava positiivinen kokonaisluku');
    }
    limit = Math.min(parsed, MAX_LIMIT);
  }
  params.push(limit);

  const rows = await context.db.scopedAll<SampleRow>(
    `SELECT id, session_id, recorded_at, refrigerant, electrical, calculated, flags
       FROM samples
      WHERE session_id = ? AND company_id = :company_id
      ${filters.join(' ')}
      ORDER BY recorded_at ASC
      LIMIT ?`,
    params,
  );

  return jsonResponse({ samples: rows.map(toSampleJson) }, 200);
}

/**
 * POST /api/sessions/:id/samples
 *
 * - Roolivaatimus: owner | technician (viewer saa vain lukea)
 * - Tahti enintään 1 näyte / 5 s (token bucket per käyttäjä)
 * - Enintään 500 näytettä erässä
 * - Idempotenssi: UNIQUE(session_id, recorded_at) + ON CONFLICT DO UPDATE
 */
export async function handleCreateSamples(
  context: AuthContext,
  request: Request,
  sessionId: string,
): Promise<Response> {
  requireRole(context, ['owner', 'technician']);

  const body = await readJsonBody(request);
  const samples = parseSampleBatch(body);

  const session = await context.db.scopedFirst<{ id: string }>(
    'SELECT id FROM sessions WHERE id = ? AND company_id = :company_id',
    [sessionId],
  );
  if (!session) {
    throw ApiError.notFound();
  }

  const limit = consumeRateLimit(`${context.companyId}:${context.userId}`, samples.length);
  if (!limit.allowed) {
    throw ApiError.rateLimited();
  }

  const statements = samples.map((sample) =>
    context.db.scoped(
      `INSERT INTO samples (company_id, session_id, recorded_at, refrigerant, electrical, calculated, flags)
       VALUES (:company_id, ?, ?, ?, ?, ?, ?)
       ON CONFLICT(session_id, recorded_at) DO UPDATE SET
         refrigerant = excluded.refrigerant,
         electrical  = excluded.electrical,
         calculated  = excluded.calculated,
         flags       = excluded.flags`,
      [
        sessionId,
        sample.recordedAt,
        JSON.stringify(sample.refrigerant),
        JSON.stringify(sample.electrical),
        JSON.stringify(sample.calculated),
        JSON.stringify(sample.flags),
      ],
    ),
  );

  for (let index = 0; index < statements.length; index += BATCH_CHUNK_SIZE) {
    await context.db.batch(statements.slice(index, index + BATCH_CHUNK_SIZE));
  }

  return jsonResponse({ accepted: samples.length }, 202);
}
