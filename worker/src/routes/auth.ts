import type { Env } from '../env';
import { Db } from '../db';
import { ApiError, jsonResponse } from '../http';
import { signJwt, verifyPassword } from '../auth';
import { parseLoginBody } from '../validate';
import { readJsonBody } from '../context';

/**
 * POST /api/auth/login
 *
 * Ainoa pÃ¤Ã¤sy D1-tauluun ilman company_id-suodatinta: kÃ¤yttÃ¤jÃ¤ haetaan
 * sÃ¤hkÃ¶postilla (email on UNIQUE koko taulussa). Kaikki muut kyselyt ovat
 * vuokralakohtaisia.
 */
export const JWT_TTL_SECONDS = 60 * 60 * 24; // 24 h

interface LoginUserRow {
  id: string;
  company_id: string;
  email: string;
  name: string | null;
  role: string;
  password_hash: string;
}

export async function handleLogin(request: Request, env: Env): Promise<Response> {
  const body = await readJsonBody(request);
  const { email, password } = parseLoginBody(body);

  const db = new Db(env);
  const user = await db.first<LoginUserRow>(
    'SELECT id, company_id, email, name, role, password_hash FROM users WHERE email = ? LIMIT 1',
    [email],
  );

  if (!user) {
    throw ApiError.invalidCredentials();
  }
  const passwordOk = await verifyPassword(password, user.password_hash);
  if (!passwordOk) {
    throw ApiError.invalidCredentials();
  }

  const token = await signJwt(
    {
      sub: user.id,
      cid: user.company_id,
      role: user.role,
      email: user.email,
    },
    env.JWT_SECRET,
    JWT_TTL_SECONDS,
  );

  const expiresAt = new Date(Date.now() + JWT_TTL_SECONDS * 1000).toISOString();

  return jsonResponse(
    {
      token,
      expiresAt,
      user: {
        id: user.id,
        email: user.email,
        name: user.name,
        companyId: user.company_id,
        role: user.role,
      },
    },
    200,
  );
}
