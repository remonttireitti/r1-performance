/**
 * HTTP-virheapu: kaikki API-virheet palautetaan sopimuksen muotoisina JSON-runkoina.
 *
 *   { "error": "unauthorized" }                             401
 *   { "error": "forbidden" }                                403
 *   { "error": "not_found" }                                404
 *   { "error": "validation_error", "details": "..." }       400
 *   { "error": "rate_limited" }                             429
 *   { "error": "duplicate_compressor" }                     409
 */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly details?: string;

  constructor(status: number, code: string, details?: string) {
    super(code);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.details = details;
  }

  static unauthorized(): ApiError {
    return new ApiError(401, 'unauthorized');
  }

  static invalidCredentials(): ApiError {
    return new ApiError(401, 'invalid_credentials');
  }

  static forbidden(): ApiError {
    return new ApiError(403, 'forbidden');
  }

  static notFound(): ApiError {
    return new ApiError(404, 'not_found');
  }

  static validation(details: string): ApiError {
    return new ApiError(400, 'validation_error', details);
  }

  static rateLimited(): ApiError {
    return new ApiError(429, 'rate_limited');
  }

  static conflict(code: string): ApiError {
    return new ApiError(409, code);
  }
}

export function jsonResponse(data: unknown, status = 200, extraHeaders?: HeadersInit): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      ...(extraHeaders as Record<string, string> | undefined),
    },
  });
}

export function errorResponse(error: ApiError): Response {
  const body: Record<string, unknown> = { error: error.code };
  if (error.details !== undefined) {
    body.details = error.details;
  }
  return jsonResponse(body, error.status);
}

/**
 * CORS-otsakkeet Pages-originille.
 * ALLOWED_ORIGIN voi olla "*" (dev) tai pilkullinen luettelo sallituista origeneista.
 */
export function corsHeaders(requestOrigin: string | null, allowedOrigin: string | undefined): Headers {
  const headers = new Headers();
  const allowed = (allowedOrigin ?? '*')
    .split(',')
    .map((value) => value.trim())
    .filter((value) => value.length > 0);

  if (allowed.length === 0 || allowed.includes('*')) {
    headers.set('Access-Control-Allow-Origin', '*');
  } else if (requestOrigin && allowed.includes(requestOrigin)) {
    headers.set('Access-Control-Allow-Origin', requestOrigin);
    headers.set('Access-Control-Allow-Credentials', 'true');
    headers.append('Vary', 'Origin');
  }
  headers.set('Access-Control-Allow-Methods', 'GET, POST, PATCH, DELETE, OPTIONS');
  headers.set('Access-Control-Allow-Headers', 'Authorization, Content-Type');
  headers.set('Access-Control-Max-Age', '86400');
  return headers;
}
