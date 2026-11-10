import type { Env } from './env';
import { ApiError, corsHeaders, errorResponse, jsonResponse } from './http';
import { authenticate, type AuthContext } from './context';
import { handleLogin } from './routes/auth';
import { handleMe } from './routes/me';
import {
  handleCreateSite,
  handleDeleteSite,
  handleGetSite,
  handleListSites,
  handleUpdateSite,
} from './routes/sites';
import {
  handleCreateSession,
  handleGetSession,
  handleListSessions,
  handleSessionReport,
  handleUpdateSession,
} from './routes/sessions';
import { handleCreateSamples, handleListSamples } from './routes/samples';
import { handleCreateCompressor, handleListCompressors } from './routes/compressors';
import { handleCreateCompanyUser, handleListCompanyUsers } from './routes/companies';

/**
 * R1 Mittari – API-Worker (Cloudflare Workers + D1).
 *
 * Reititys on käsin kirjoitettu (ei frameworkia). Jokainen /api-reitti
 * vaatii Bearer-tokenin, paitsi /api/auth/login ja /api/health.
 */
export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    return handleRequest(request, env);
  },
};

export async function handleRequest(request: Request, env: Env): Promise<Response> {
  const cors = corsHeaders(request.headers.get('Origin'), env.ALLOWED_ORIGIN);

  if (request.method.toUpperCase() === 'OPTIONS') {
    return withCors(new Response(null, { status: 204 }), cors);
  }

  try {
    const response = await route(request, env);
    return withCors(response, cors);
  } catch (error) {
    if (error instanceof ApiError) {
      return withCors(errorResponse(error), cors);
    }
    console.error('Käsittelemätön virhe:', error);
    return withCors(jsonResponse({ error: 'internal_error' }, 500), cors);
  }
}

function withCors(response: Response, cors: Headers): Response {
  const headers = new Headers(response.headers);
  cors.forEach((value, key) => {
    headers.set(key, value);
  });
  return new Response(response.body, {
    status: response.status,
    statusText: response.statusText,
    headers,
  });
}

function methodNotAllowed(): never {
  throw new ApiError(405, 'method_not_allowed');
}

async function route(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url);
  const segments = url.pathname.replace(/\/+$/, '').split('/').filter(Boolean);
  const method = request.method.toUpperCase();

  if (segments[0] !== 'api') {
    throw ApiError.notFound();
  }

  // -- Julkiset reitit ------------------------------------------------------
  if (segments.length === 2 && segments[1] === 'health') {
    if (method !== 'GET') {
      methodNotAllowed();
    }
    return jsonResponse({ status: 'ok' }, 200);
  }

  if (segments.length === 3 && segments[1] === 'auth' && segments[2] === 'login') {
    if (method !== 'POST') {
      methodNotAllowed();
    }
    return handleLogin(request, env);
  }

  // -- Kaikki muut reitit vaativat tokenin -----------------------------------
  const context = await authenticate(request, env);

  if (segments.length === 2 && segments[1] === 'me') {
    if (method !== 'GET') {
      methodNotAllowed();
    }
    return handleMe(context);
  }

  if (segments[1] === 'sites') {
    return routeSites(context, request, segments, method);
  }

  if (segments[1] === 'compressors') {
    return routeCompressors(context, request, segments, method, url);
  }

  if (segments[1] === 'sessions') {
    return routeSessions(context, request, segments, method, url);
  }

  if (segments[1] === 'companies' && segments[2] === 'users') {
    if (segments.length !== 3) {
      throw ApiError.notFound();
    }
    if (method === 'GET') {
      return handleListCompanyUsers(context);
    }
    if (method === 'POST') {
      return handleCreateCompanyUser(context, request);
    }
    methodNotAllowed();
  }

  throw ApiError.notFound();
}

async function routeSites(
  context: AuthContext,
  request: Request,
  segments: string[],
  method: string,
): Promise<Response> {
  if (segments.length === 2) {
    if (method === 'GET') {
      return handleListSites(context);
    }
    if (method === 'POST') {
      return handleCreateSite(context, request);
    }
    methodNotAllowed();
  }

  if (segments.length === 3) {
    const siteId = segments[2];
    if (method === 'GET') {
      return handleGetSite(context, siteId);
    }
    if (method === 'PATCH') {
      return handleUpdateSite(context, request, siteId);
    }
    if (method === 'DELETE') {
      return handleDeleteSite(context, siteId);
    }
    methodNotAllowed();
  }

  throw ApiError.notFound();
}

async function routeCompressors(
  context: AuthContext,
  request: Request,
  segments: string[],
  method: string,
  url: URL,
): Promise<Response> {
  if (segments.length !== 2) {
    throw ApiError.notFound();
  }
  if (method === 'GET') {
    return handleListCompressors(context, url);
  }
  if (method === 'POST') {
    return handleCreateCompressor(context, request);
  }
  methodNotAllowed();
}

async function routeSessions(
  context: AuthContext,
  request: Request,
  segments: string[],
  method: string,
  url: URL,
): Promise<Response> {
  if (segments.length === 2) {
    if (method === 'GET') {
      return handleListSessions(context, url);
    }
    if (method === 'POST') {
      return handleCreateSession(context, request);
    }
    methodNotAllowed();
  }

  const sessionId = segments[2];

  if (segments.length === 3) {
    if (method === 'GET') {
      return handleGetSession(context, sessionId);
    }
    if (method === 'PATCH') {
      return handleUpdateSession(context, request, sessionId);
    }
    methodNotAllowed();
  }

  if (segments.length === 4 && segments[3] === 'samples') {
    if (method === 'GET') {
      return handleListSamples(context, sessionId, url);
    }
    if (method === 'POST') {
      return handleCreateSamples(context, request, sessionId);
    }
    methodNotAllowed();
  }

  if (segments.length === 4 && segments[3] === 'report') {
    if (method !== 'GET') {
      methodNotAllowed();
    }
    return handleSessionReport(context, sessionId);
  }

  throw ApiError.notFound();
}
