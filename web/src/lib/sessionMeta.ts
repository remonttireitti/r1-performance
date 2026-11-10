import { listSessions, listSites, type SessionSummary, type Site } from './api';

/**
 * Resolves the metadata (session + site) for a session id.
 *
 * The API contract exposes `GET /api/sessions?siteId=<uuid>` but no
 * `GET /api/sessions/<id>`. The site id is therefore passed along as a hint
 * (query parameter `siteId`) when navigating from the site detail page. When
 * the hint is missing (e.g. a bookmarked /sessions/<id> URL) the session list
 * is fetched for the whole tenant and filtered client-side.
 *
 * Metadata resolution never fails the page: samples and KPIs are still shown
 * even if the session/site lookup is unavailable.
 */
export async function fetchSessionMeta(
  sessionId: string,
  siteIdHint?: string | null,
): Promise<{ session: SessionSummary | null; site: Site | null }> {
  let sessions: SessionSummary[];
  try {
    sessions = await listSessions(siteIdHint ?? undefined);
  } catch {
    return { session: null, site: null };
  }

  const session = sessions.find((s) => s.id === sessionId) ?? null;
  if (!session) {
    return { session: null, site: null };
  }

  let site: Site | null = null;
  try {
    const sites = await listSites();
    site = sites.find((s) => s.id === session.siteId) ?? null;
  } catch {
    site = null;
  }

  return { session, site };
}
