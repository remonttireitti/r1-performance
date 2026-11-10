import { jsonResponse } from '../http';
import { ApiError } from '../http';
import { toUserJson, type AuthContext, type UserRow } from '../context';

/**
 * GET /api/me – kirjautuneen käyttäjän tiedot.
 */
export async function handleMe(context: AuthContext): Promise<Response> {
  const user = await context.db.scopedFirst<UserRow>(
    'SELECT id, company_id, email, name, role, created_at FROM users WHERE id = ? AND company_id = :company_id',
    [context.userId],
  );
  if (!user) {
    throw ApiError.notFound();
  }
  return jsonResponse(toUserJson(user), 200);
}
