/**
 * Typed API client for the R1 Mittari Worker API.
 * Contract: docs/api-contract.md
 *
 * Base URL:
 *  - Development: same origin (`/api/...`) → Vite proxies to VITE_API_PROXY_TARGET.
 *  - Production:  VITE_API_BASE (e.g. https://r1-mittari.example.workers.dev) + `/api/...`.
 */

export type Role = 'owner' | 'technician' | 'viewer';

export interface User {
  id: string;
  email: string;
  name: string;
  companyId: string;
  role: Role;
}

export interface Site {
  id: string;
  name: string;
  customer: string;
  refrigerant: string;
  notes: string | null;
  createdAt: string;
}

export interface SessionSummary {
  id: string;
  siteId: string;
  name: string;
  startedAt: string;
  endedAt: string | null;
  status: 'active' | 'finished';
  deviceCount: number;
  sampleCount: number;
}

export interface SampleRefrigerant {
  pLowBarG: number | null;
  pHighBarG: number | null;
  tSuctionC: number | null;
  tDischargeC: number | null;
  tLiquidC: number | null;
}

export interface SampleElectrical {
  powerKw: number | null;
  totalPowerKw: number | null;
  voltageL1: number | null;
  voltageL2: number | null;
  voltageL3: number | null;
  currentL1: number | null;
  currentL2: number | null;
  currentL3: number | null;
  powerFactorL1: number | null;
  powerFactorL2: number | null;
  powerFactorL3: number | null;
}

export interface SampleCalculated {
  coolingCapacityKw: number | null;
  cop: number | null;
  superheatK: number | null;
  subcoolingK: number | null;
  massFlowKgS: number | null;
}

export interface Sample {
  id: number | string;
  sessionId: string;
  recordedAt: string;
  refrigerant: SampleRefrigerant;
  electrical: SampleElectrical;
  calculated: SampleCalculated;
  flags: string[];
}

export interface LoginResponse {
  token: string;
  expiresAt: string;
  user: User;
}

/** Error body as defined in the API contract. */
export interface ApiErrorBody {
  error: string;
  details?: string;
}

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly details: string | undefined;

  constructor(status: number, code: string, message: string, details?: string) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.details = details;
  }

  /** True when the failure was caused by the network / the backend being unreachable. */
  get isNetworkError(): boolean {
    return this.status === 0;
  }
}

const RAW_BASE = (import.meta.env.VITE_API_BASE ?? '').trim();

/**
 * Base URL without trailing slash. Empty string = same origin.
 * A trailing `/api` is stripped because every request path already starts
 * with `/api`.
 */
export const API_BASE = RAW_BASE.replace(/\/+$/, '').replace(/\/api$/, '');

let tokenGetter: () => string | null = () => null;
let unauthorizedHandler: (() => void) | null = null;

/** Used by the auth provider to attach the JWT to every request. */
export function setTokenProvider(fn: () => string | null): void {
  tokenGetter = fn;
}

/** Called when the backend answers 401 so the app can log the user out. */
export function setUnauthorizedHandler(fn: (() => void) | null): void {
  unauthorizedHandler = fn;
}

function errorMessage(code: string, details?: string, status = 0): string {
  switch (code) {
    case 'invalid_credentials':
      return 'Sähköposti tai salasana on väärin.';
    case 'unauthorized':
      return 'Istunto on vanhentunut. Kirjaudu uudelleen sisään.';
    case 'forbidden':
      return 'Sinulla ei ole oikeutta tähän toimintoon.';
    case 'not_found':
      return 'Pyydettyä tietoa ei löytynyt.';
    case 'validation_error':
      return details ? `Syötteessä on virhe: ${details}` : 'Syötteessä on virhe.';
    case 'rate_limited':
      return 'Liikaa pyyntöjä. Yritä hetken kuluttua uudelleen.';
    case 'network_error':
      return 'Palvelimeen ei saada yhteyttä. Tarkista verkkoyhteys ja Worker-palvelimen tila.';
    default:
      break;
  }
  if (status >= 500) {
    return 'Palvelimeen ei saada yhteyttä. Tarkista verkkoyhteys ja Worker-palvelimen tila.';
  }
  return details ? `${code}: ${details}` : `Palvelinvirhe (${code}).`;
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  headers.set('Accept', 'application/json');
  if (init.body !== undefined && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  const token = tokenGetter();
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }

  let response: Response;
  try {
    response = await fetch(`${API_BASE}${path}`, { ...init, headers });
  } catch {
    throw new ApiError(0, 'network_error', errorMessage('network_error'));
  }

  const raw = await response.text();
  let parsed: unknown = null;
  if (raw.length > 0) {
    try {
      parsed = JSON.parse(raw) as unknown;
    } catch {
      parsed = null;
    }
  }

  if (!response.ok) {
    const body = (parsed ?? {}) as ApiErrorBody;
    const code = typeof body.error === 'string' ? body.error : `http_${response.status}`;
    const details = typeof body.details === 'string' ? body.details : undefined;
    if (response.status === 401) {
      unauthorizedHandler?.();
    }
    throw new ApiError(response.status, code, errorMessage(code, details, response.status), details);
  }

  return (parsed ?? {}) as T;
}

function num(value: unknown): number | null {
  return typeof value === 'number' && Number.isFinite(value) ? value : null;
}

function str(value: unknown): string | null {
  return typeof value === 'string' ? value : null;
}

function normalizeUser(raw: unknown): User {
  const o = (raw ?? {}) as Record<string, unknown>;
  const role = o.role === 'owner' || o.role === 'viewer' ? o.role : 'technician';
  return {
    id: String(o.id ?? ''),
    email: String(o.email ?? ''),
    name: String(o.name ?? o.email ?? ''),
    companyId: String(o.companyId ?? ''),
    role,
  };
}

function normalizeSite(raw: unknown): Site {
  const o = (raw ?? {}) as Record<string, unknown>;
  return {
    id: String(o.id ?? ''),
    name: String(o.name ?? ''),
    customer: String(o.customer ?? ''),
    refrigerant: String(o.refrigerant ?? ''),
    notes: str(o.notes),
    createdAt: String(o.createdAt ?? ''),
  };
}

function normalizeSession(raw: unknown): SessionSummary {
  const o = (raw ?? {}) as Record<string, unknown>;
  const status = o.status === 'active' ? 'active' : 'finished';
  return {
    id: String(o.id ?? ''),
    siteId: String(o.siteId ?? ''),
    name: String(o.name ?? ''),
    startedAt: String(o.startedAt ?? ''),
    endedAt: str(o.endedAt),
    status,
    deviceCount: num(o.deviceCount) ?? 0,
    sampleCount: num(o.sampleCount) ?? 0,
  };
}

function normalizeSample(raw: unknown): Sample {
  const o = (raw ?? {}) as Record<string, unknown>;
  const r = (o.refrigerant ?? {}) as Record<string, unknown>;
  const e = (o.electrical ?? {}) as Record<string, unknown>;
  const c = (o.calculated ?? {}) as Record<string, unknown>;
  const flags = Array.isArray(o.flags) ? o.flags.filter((f): f is string => typeof f === 'string') : [];
  return {
    id: typeof o.id === 'number' || typeof o.id === 'string' ? o.id : '',
    sessionId: String(o.sessionId ?? ''),
    recordedAt: String(o.recordedAt ?? ''),
    refrigerant: {
      pLowBarG: num(r.pLowBarG),
      pHighBarG: num(r.pHighBarG),
      tSuctionC: num(r.tSuctionC),
      tDischargeC: num(r.tDischargeC),
      tLiquidC: num(r.tLiquidC),
    },
    electrical: {
      powerKw: num(e.powerKw),
      totalPowerKw: num(e.totalPowerKw),
      voltageL1: num(e.voltageL1),
      voltageL2: num(e.voltageL2),
      voltageL3: num(e.voltageL3),
      currentL1: num(e.currentL1),
      currentL2: num(e.currentL2),
      currentL3: num(e.currentL3),
      powerFactorL1: num(e.powerFactorL1),
      powerFactorL2: num(e.powerFactorL2),
      powerFactorL3: num(e.powerFactorL3),
    },
    calculated: {
      coolingCapacityKw: num(c.coolingCapacityKw),
      cop: num(c.cop),
      superheatK: num(c.superheatK),
      subcoolingK: num(c.subcoolingK),
      massFlowKgS: num(c.massFlowKgS),
    },
    flags,
  };
}

/** POST /api/auth/login */
export async function login(email: string, password: string): Promise<LoginResponse> {
  const raw = await request<Record<string, unknown>>('/api/auth/login', {
    method: 'POST',
    body: JSON.stringify({ email, password }),
  });
  return {
    token: String(raw.token ?? ''),
    expiresAt: String(raw.expiresAt ?? ''),
    user: normalizeUser(raw.user),
  };
}

/** GET /api/me */
export async function getMe(): Promise<User> {
  return normalizeUser(await request<unknown>('/api/me'));
}

/** GET /api/sites */
export async function listSites(): Promise<Site[]> {
  const raw = await request<{ sites?: unknown }>('/api/sites');
  const list = Array.isArray(raw.sites) ? raw.sites : [];
  return list.map(normalizeSite);
}

/** POST /api/sites */
export async function createSite(input: {
  name: string;
  customer: string;
  refrigerant: string;
  notes?: string;
}): Promise<Site> {
  const raw = await request<Record<string, unknown>>('/api/sites', {
    method: 'POST',
    body: JSON.stringify({ name: input.name, customer: input.customer, refrigerant: input.refrigerant, notes: input.notes ?? '' }),
  });
  const candidate = (raw.site ?? raw) as unknown;
  return normalizeSite(candidate);
}

/** GET /api/sessions?siteId=<uuid> (siteId optional → all sessions of the tenant) */
export async function listSessions(siteId?: string): Promise<SessionSummary[]> {
  const query = siteId ? `?siteId=${encodeURIComponent(siteId)}` : '';
  const raw = await request<{ sessions?: unknown }>(`/api/sessions${query}`);
  const list = Array.isArray(raw.sessions) ? raw.sessions : [];
  return list.map(normalizeSession);
}

/** POST /api/sessions */
export async function createSession(siteId: string, name: string): Promise<SessionSummary> {
  const raw = await request<Record<string, unknown>>('/api/sessions', {
    method: 'POST',
    body: JSON.stringify({ siteId, name }),
  });
  const candidate = (raw.session ?? raw) as unknown;
  return normalizeSession(candidate);
}

/** GET /api/sessions/<id>/samples?from=&to=&limit= */
export async function listSamples(
  sessionId: string,
  options: { from?: string; to?: string; limit?: number } = {},
): Promise<Sample[]> {
  const params = new URLSearchParams();
  if (options.from) params.set('from', options.from);
  if (options.to) params.set('to', options.to);
  if (typeof options.limit === 'number') params.set('limit', String(options.limit));
  const query = params.toString();
  const raw = await request<{ samples?: unknown }>(
    `/api/sessions/${encodeURIComponent(sessionId)}/samples${query ? `?${query}` : ''}`,
  );
  const list = Array.isArray(raw.samples) ? raw.samples : [];
  return list.map(normalizeSample);
}

/**
 * GET /api/sessions/<id>/report
 * The contract does not pin the response body down, so the payload is returned
 * as a loosely typed record. The report page falls back to client-side KPI
 * calculation when this endpoint is unavailable.
 */
export async function getSessionReport(sessionId: string): Promise<Record<string, unknown>> {
  const raw = await request<Record<string, unknown>>(
    `/api/sessions/${encodeURIComponent(sessionId)}/report`,
  );
  return raw ?? {};
}
