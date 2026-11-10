import { ApiError, jsonResponse } from '../http';
import { readJsonBody, requireRole, type AuthContext } from '../context';
import { parseSiteBody, parseSitePatchBody } from '../validate';

interface SiteRow {
  id: string;
  name: string;
  customer: string | null;
  refrigerant: string | null;
  notes: string | null;
  created_at: string;
}

function toSiteJson(row: SiteRow) {
  return {
    id: row.id,
    name: row.name,
    customer: row.customer,
    refrigerant: row.refrigerant,
    notes: row.notes,
    createdAt: row.created_at,
  };
}

const SITE_COLUMNS =
  'id, name, customer, refrigerant, notes, created_at';

/** GET /api/sites – yrityksen mittauskohteet. */
export async function handleListSites(context: AuthContext): Promise<Response> {
  const rows = await context.db.scopedAll<SiteRow>(
    `SELECT ${SITE_COLUMNS} FROM sites WHERE company_id = :company_id ORDER BY created_at DESC, name ASC`,
  );
  return jsonResponse({ sites: rows.map(toSiteJson) }, 200);
}

/** GET /api/sites/:id – yksi mittauskohde. */
export async function handleGetSite(context: AuthContext, siteId: string): Promise<Response> {
  const row = await context.db.scopedFirst<SiteRow>(
    `SELECT ${SITE_COLUMNS} FROM sites WHERE id = ? AND company_id = :company_id`,
    [siteId],
  );
  if (!row) {
    throw ApiError.notFound();
  }
  return jsonResponse(toSiteJson(row), 200);
}

/** POST /api/sites – luo mittauskohteen (owner | technician). */
export async function handleCreateSite(context: AuthContext, request: Request): Promise<Response> {
  requireRole(context, ['owner', 'technician']);
  const input = parseSiteBody(await readJsonBody(request));

  const id = crypto.randomUUID();
  const createdAt = new Date().toISOString();

  await context.db.scopedRun(
    `INSERT INTO sites (company_id, id, name, customer, refrigerant, notes, created_at)
     VALUES (:company_id, ?, ?, ?, ?, ?, ?)`,
    [id, input.name, input.customer, input.refrigerant, input.notes, createdAt],
  );

  return jsonResponse(
    {
      site: {
        id,
        name: input.name,
        customer: input.customer,
        refrigerant: input.refrigerant,
        notes: input.notes,
        createdAt,
      },
    },
    201,
  );
}

/** PATCH /api/sites/:id – päivitä mittauskohdetta (owner | technician). */
export async function handleUpdateSite(
  context: AuthContext,
  request: Request,
  siteId: string,
): Promise<Response> {
  requireRole(context, ['owner', 'technician']);
  const patch = parseSitePatchBody(await readJsonBody(request));

  const sets: string[] = [];
  const params: unknown[] = [];
  if (patch.name !== undefined) {
    sets.push('name = ?');
    params.push(patch.name);
  }
  if (patch.customer !== undefined) {
    sets.push('customer = ?');
    params.push(patch.customer);
  }
  if (patch.refrigerant !== undefined) {
    sets.push('refrigerant = ?');
    params.push(patch.refrigerant);
  }
  if (patch.notes !== undefined) {
    sets.push('notes = ?');
    params.push(patch.notes);
  }
  params.push(siteId);

  const result = await context.db.scopedRun(
    `UPDATE sites SET ${sets.join(', ')} WHERE id = ? AND company_id = :company_id`,
    params,
  );
  if (!result.meta.changes) {
    throw ApiError.notFound();
  }
  return handleGetSite(context, siteId);
}

/** DELETE /api/sites/:id – poista mittauskohde ja sen sessiot/näytteet (owner). */
export async function handleDeleteSite(context: AuthContext, siteId: string): Promise<Response> {
  requireRole(context, ['owner']);

  const existing = await context.db.scopedFirst<{ id: string }>(
    'SELECT id FROM sites WHERE id = ? AND company_id = :company_id',
    [siteId],
  );
  if (!existing) {
    throw ApiError.notFound();
  }

  await context.db.scopedRun(
    `DELETE FROM samples
      WHERE company_id = :company_id
        AND session_id IN (SELECT id FROM sessions WHERE site_id = ? AND company_id = :company_id)`,
    [siteId],
  );
  await context.db.scopedRun('DELETE FROM sessions WHERE site_id = ? AND company_id = :company_id', [
    siteId,
  ]);
  await context.db.scopedRun('DELETE FROM sites WHERE id = ? AND company_id = :company_id', [siteId]);

  return new Response(null, { status: 204 });
}
