import { ApiError, jsonResponse } from '../http';
import { readJsonBody, requireRole, type AuthContext } from '../context';
import { hashPassword, isRole } from '../auth';
import { asObject, optionalString, requireString } from '../validate';

/**
 * GET /api/companies/users – yrityksen käyttäjät (vain owner).
 * POST /api/companies/users – luo käyttäjä (vain owner).
 */

interface CompanyUserRow {
  id: string;
  email: string;
  name: string | null;
  role: string;
  created_at: string;
}

export async function handleListCompanyUsers(context: AuthContext): Promise<Response> {
  requireRole(context, ['owner']);
  const rows = await context.db.scopedAll<CompanyUserRow>(
    `SELECT id, email, name, role, created_at FROM users
      WHERE company_id = :company_id
      ORDER BY created_at ASC`,
  );
  return jsonResponse(
    {
      users: rows.map((row) => ({
        id: row.id,
        email: row.email,
        name: row.name,
        role: row.role,
        companyId: context.companyId,
        createdAt: row.created_at,
      })),
    },
    200,
  );
}

export async function handleCreateCompanyUser(
  context: AuthContext,
  request: Request,
): Promise<Response> {
  requireRole(context, ['owner']);
  const body = asObject(await readJsonBody(request), 'body');

  const email = requireString(body, 'email', 320).toLowerCase();
  const name = optionalString(body, 'name', 200);
  const password = body.password;
  if (typeof password !== 'string' || password.length < 8) {
    throw ApiError.validation('kenttä "password" on pakollinen ja vähintään 8 merkkiä pitkä');
  }
  const role = body.role === undefined || body.role === null ? 'technician' : body.role;
  if (!isRole(role)) {
    throw ApiError.validation('kenttä "role" on oltava owner, technician tai viewer');
  }

  const existing = await context.db.scopedFirst<{ id: string }>(
    'SELECT id FROM users WHERE company_id = :company_id AND email = ? LIMIT 1',
    [email],
  );
  if (existing) {
    throw ApiError.conflict('duplicate_user');
  }

  const id = crypto.randomUUID();
  const createdAt = new Date().toISOString();
  const passwordHash = await hashPassword(password);

  await context.db.scopedRun(
    `INSERT INTO users (company_id, id, email, password_hash, name, role, created_at)
     VALUES (:company_id, ?, ?, ?, ?, ?, ?)`,
    [id, email, passwordHash, name, role, createdAt],
  );

  return jsonResponse(
    {
      user: {
        id,
        email,
        name,
        companyId: context.companyId,
        role,
        createdAt,
      },
    },
    201,
  );
}
