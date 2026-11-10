import type { Env } from './env';
import { SharedReferenceDb, TenantDb } from './db';
import { ApiError } from './http';
import { isRole, verifyJwt, type JwtPayload, type Role } from './auth';

/**
 * Pyynnön konteksti: JWT:stä johdetut tiedot + vuokralakohtaiset D1-apurit.
 */
export interface AuthContext {
  claims: JwtPayload;
  role: Role;
  companyId: string;
  userId: string;
  db: TenantDb;
  shared: SharedReferenceDb;
}

/** Lukee ja validoi Bearer-tokenin. */
export async function authenticate(request: Request, env: Env): Promise<AuthContext> {
  const header = request.headers.get('Authorization') ?? '';
  const match = /^Bearer\s+(.+)$/i.exec(header.trim());
  if (!match) {
    throw ApiError.unauthorized();
  }
  const claims = await verifyJwt(match[1].trim(), env.JWT_SECRET);
  if (!claims) {
    throw ApiError.unauthorized();
  }
  return {
    claims,
    role: isRole(claims.role) ? claims.role : 'viewer',
    companyId: claims.cid,
    userId: claims.sub,
    db: new TenantDb(env, claims.cid),
    shared: new SharedReferenceDb(env),
  };
}

/** Roolitarkistus: viewer saa vain lukea. */
export function requireRole(context: AuthContext, allowed: readonly Role[]): void {
  if (!allowed.includes(context.role)) {
    throw ApiError.forbidden();
  }
}

/** Lukee JSON-rungon. */
export async function readJsonBody(request: Request): Promise<unknown> {
  const text = await request.text();
  if (text.trim().length === 0) {
    throw ApiError.validation('request body puuttuu');
  }
  try {
    return JSON.parse(text) as unknown;
  } catch {
    throw ApiError.validation('request body ei ole validi JSON');
  }
}

export interface UserRow {
  id: string;
  company_id: string;
  email: string;
  name: string | null;
  role: string;
  created_at: string;
}

export function toUserJson(row: UserRow): {
  id: string;
  email: string;
  name: string | null;
  companyId: string;
  role: string;
} {
  return {
    id: row.id,
    email: row.email,
    name: row.name,
    companyId: row.company_id,
    role: row.role,
  };
}
