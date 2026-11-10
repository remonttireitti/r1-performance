import { ApiError, jsonResponse } from '../http';
import { readJsonBody, requireRole, type AuthContext } from '../context';
import { parseSessionBody, parseSessionPatchBody } from '../validate';

interface SessionRow {
  id: string;
  site_id: string;
  name: string | null;
  started_at: string;
  ended_at: string | null;
  status: string;
  sample_count: number;
}

interface SiteRow {
  id: string;
  name: string;
  customer: string | null;
  refrigerant: string | null;
  notes: string | null;
  created_at: string;
}

interface SampleRow {
  id: number;
  session_id: string;
  recorded_at: string;
  refrigerant: string | null;
  electrical: string | null;
  calculated: string | null;
  flags: string | null;
}

function toSessionJson(row: SessionRow) {
  return {
    id: row.id,
    siteId: row.site_id,
    name: row.name,
    startedAt: row.started_at,
    endedAt: row.ended_at,
    status: row.status,
    // Sopimuksessa deviceCount on kenttä, mutta sovelluksessa ei ole
    // laite-taulua eikä näytteissä laite-id:tä (ks. README, poikkeamat).
    deviceCount: 0,
    sampleCount: Number(row.sample_count ?? 0),
  };
}

/** GET /api/sessions?siteId=<uuid> – mittausjaksot (uusin ensin). */
export async function handleListSessions(context: AuthContext, url: URL): Promise<Response> {
  const siteId = url.searchParams.get('siteId');
  const params: unknown[] = [];
  let filter = '';
  if (siteId !== null && siteId.trim().length > 0) {
    filter = ' AND s.site_id = ?';
    params.push(siteId.trim());
  }

  const rows = await context.db.scopedAll<SessionRow>(
    `SELECT s.id, s.site_id, s.name, s.started_at, s.ended_at, s.status,
            (SELECT COUNT(*) FROM samples x WHERE x.session_id = s.id AND x.company_id = s.company_id) AS sample_count
       FROM sessions s
      WHERE s.company_id = :company_id${filter}
      ORDER BY s.started_at DESC`,
    params,
  );
  return jsonResponse({ sessions: rows.map(toSessionJson) }, 200);
}

/** GET /api/sessions/:id – yksi mittausjakso. */
export async function handleGetSession(
  context: AuthContext,
  sessionId: string,
): Promise<Response> {
  const row = await context.db.scopedFirst<SessionRow>(
    `SELECT s.id, s.site_id, s.name, s.started_at, s.ended_at, s.status,
            (SELECT COUNT(*) FROM samples x WHERE x.session_id = s.id AND x.company_id = s.company_id) AS sample_count
       FROM sessions s
      WHERE s.id = ? AND s.company_id = :company_id`,
    [sessionId],
  );
  if (!row) {
    throw ApiError.notFound();
  }
  return jsonResponse(toSessionJson(row), 200);
}

/** POST /api/sessions – luo mittausjakso (owner | technician). */
export async function handleCreateSession(
  context: AuthContext,
  request: Request,
): Promise<Response> {
  requireRole(context, ['owner', 'technician']);
  const input = parseSessionBody(await readJsonBody(request));

  const site = await context.db.scopedFirst<{ id: string }>(
    'SELECT id FROM sites WHERE id = ? AND company_id = :company_id',
    [input.siteId],
  );
  if (!site) {
    throw ApiError.notFound();
  }

  const id = crypto.randomUUID();
  const startedAt = new Date().toISOString();

  await context.db.scopedRun(
    `INSERT INTO sessions (company_id, id, site_id, name, started_at, status)
     VALUES (:company_id, ?, ?, ?, ?, 'active')`,
    [id, input.siteId, input.name, startedAt],
  );

  return jsonResponse(
    {
      session: {
        id,
        siteId: input.siteId,
        name: input.name,
        startedAt,
        endedAt: null,
        status: 'active',
        deviceCount: 0,
        sampleCount: 0,
      },
    },
    201,
  );
}

/** PATCH /api/sessions/:id – päivitä mittausjaksoa (owner | technician). */
export async function handleUpdateSession(
  context: AuthContext,
  request: Request,
  sessionId: string,
): Promise<Response> {
  requireRole(context, ['owner', 'technician']);
  const patch = parseSessionPatchBody(await readJsonBody(request));

  const sets: string[] = [];
  const params: unknown[] = [];
  if (patch.name !== undefined) {
    sets.push('name = ?');
    params.push(patch.name);
  }
  if (patch.endedAt !== undefined) {
    sets.push('ended_at = ?');
    params.push(patch.endedAt);
  }
  if (patch.status !== undefined) {
    sets.push('status = ?');
    params.push(patch.status);
  }
  params.push(sessionId);

  const result = await context.db.scopedRun(
    `UPDATE sessions SET ${sets.join(', ')} WHERE id = ? AND company_id = :company_id`,
    params,
  );
  if (!result.meta.changes) {
    throw ApiError.notFound();
  }
  return handleGetSession(context, sessionId);
}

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

/**
 * GET /api/sessions/:id/report – PDF-raportin data JSON-muodossa.
 * (Web UI generoi PDF:n itse.)
 */
export async function handleSessionReport(
  context: AuthContext,
  sessionId: string,
): Promise<Response> {
  const session = await context.db.scopedFirst<SessionRow>(
    `SELECT s.id, s.site_id, s.name, s.started_at, s.ended_at, s.status,
            (SELECT COUNT(*) FROM samples x WHERE x.session_id = s.id AND x.company_id = s.company_id) AS sample_count
       FROM sessions s
      WHERE s.id = ? AND s.company_id = :company_id`,
    [sessionId],
  );
  if (!session) {
    throw ApiError.notFound();
  }

  const site = await context.db.scopedFirst<SiteRow>(
    'SELECT id, name, customer, refrigerant, notes, created_at FROM sites WHERE id = ? AND company_id = :company_id',
    [session.site_id],
  );

  const samples = await context.db.scopedAll<SampleRow>(
    `SELECT id, session_id, recorded_at, refrigerant, electrical, calculated, flags
       FROM samples
      WHERE session_id = ? AND company_id = :company_id
      ORDER BY recorded_at ASC`,
    [sessionId],
  );

  const copValues: number[] = [];
  const capacityValues: number[] = [];
  let energyKwh = 0;

  const parsedSamples = samples.map((row) => {
    const calculated = parseJsonObject(row.calculated);
    const electrical = parseJsonObject(row.electrical);
    const refrigerant = parseJsonObject(row.refrigerant);
    const cop = typeof calculated.cop === 'number' ? calculated.cop : null;
    const capacity = typeof calculated.coolingCapacityKw === 'number' ? calculated.coolingCapacityKw : null;

    if (cop !== null) {
      copValues.push(cop);
    }
    if (capacity !== null) {
      capacityValues.push(capacity);
    }

    return {
      id: row.id,
      sessionId: row.session_id,
      recordedAt: row.recorded_at,
      refrigerant,
      electrical,
      calculated,
      flags: row.flags ? (JSON.parse(row.flags) as string[]) : [],
    };
  });

  for (let i = 1; i < parsedSamples.length; i += 1) {
    const previous = parsedSamples[i - 1];
    const current = parsedSamples[i];
    const power =
      typeof current.electrical.totalPowerKw === 'number' ? current.electrical.totalPowerKw : null;
    if (power === null) {
      continue;
    }
    const hours =
      (new Date(current.recordedAt).getTime() - new Date(previous.recordedAt).getTime()) / 3_600_000;
    if (hours > 0 && hours < 24) {
      energyKwh += power * hours;
    }
  }

  const first = parsedSamples[0]?.recordedAt ?? session.started_at;
  const last = parsedSamples[parsedSamples.length - 1]?.recordedAt ?? session.ended_at ?? session.started_at;
  const durationHours = Math.max(0, (new Date(last).getTime() - new Date(first).getTime()) / 3_600_000);

  const average = (values: number[]): number | null =>
    values.length === 0
      ? null
      : Number((values.reduce((sum, value) => sum + value, 0) / values.length).toFixed(3));

  return jsonResponse(
    {
      session: toSessionJson(session),
      site: site
        ? {
            id: site.id,
            name: site.name,
            customer: site.customer,
            refrigerant: site.refrigerant,
            notes: site.notes,
            createdAt: site.created_at,
          }
        : null,
      sampleCount: parsedSamples.length,
      durationHours: Number(durationHours.toFixed(3)),
      statistics: {
        averageCop: average(copValues),
        minCop: copValues.length === 0 ? null : Math.min(...copValues),
        maxCop: copValues.length === 0 ? null : Math.max(...copValues),
        averageCoolingCapacityKw: average(capacityValues),
        totalEnergyKwh: Number(energyKwh.toFixed(3)),
      },
      samples: parsedSamples,
    },
    200,
  );
}
