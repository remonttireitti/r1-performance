import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError, createSession, listSessions, listSites, type SessionSummary, type Site } from '../lib/api';
import { formatDate, formatDateTime, formatDuration } from '../lib/format';
import { ErrorBanner } from '../components/ErrorBanner';
import { EmptyState, LoadingState } from '../components/EmptyState';

export function SiteDetailPage(): JSX.Element {
  const { id } = useParams<{ id: string }>();
  const [site, setSite] = useState<Site | null>(null);
  const [sessions, setSessions] = useState<SessionSummary[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [isFormOpen, setIsFormOpen] = useState(false);

  const load = useCallback(async (): Promise<void> => {
    if (!id) return;
    setIsLoading(true);
    setError(null);
    try {
      // The API contract has no GET /api/sites/<id>, so the site is resolved
      // from the tenant site list.
      const [allSites, allSessions] = await Promise.all([
        listSites(),
        listSessions(id),
      ]);
      setSite(allSites.find((s) => s.id === id) ?? null);
      setSessions(allSessions);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Kohteen lataus epäonnistui.');
      setSite(null);
      setSessions(null);
    } finally {
      setIsLoading(false);
    }
  }, [id]);

  useEffect(() => {
    void load();
  }, [load]);

  if (isLoading) {
    return (
      <div className="page">
        <LoadingState label="Ladataan mittauskohdetta…" />
      </div>
    );
  }

  if (error) {
    return (
      <div className="page">
        <ErrorBanner message={error} onRetry={() => void load()} />
        <Link className="link" to="/">
          ← Takaisin mittauskohteisiin
        </Link>
      </div>
    );
  }

  if (!site) {
    return (
      <div className="page">
        <EmptyState
          title="Kohdetta ei löytynyt"
          description="Kohde on poistettu tai sinulla ei ole oikeutta siihen."
          action={
            <Link className="button button--primary" to="/">
              Takaisin mittauskohteisiin
            </Link>
          }
        />
      </div>
    );
  }

  return (
    <div className="page">
      <nav className="breadcrumb no-print" aria-label="Murupolku">
        <Link className="link" to="/">
          Mittauskohteet
        </Link>
        <span aria-hidden="true">/</span>
        <span className="muted">{site.name}</span>
      </nav>

      <div className="page__header">
        <div>
          <h1 className="page__title">{site.name}</h1>
          <p className="page__subtitle">
            {site.customer} · <span className="badge badge--neutral">{site.refrigerant}</span>
          </p>
        </div>
        <button
          type="button"
          className="button button--primary"
          onClick={() => setIsFormOpen((open) => !open)}
        >
          {isFormOpen ? 'Sulje lomake' : 'Uusi mittausjakso'}
        </button>
      </div>

      <div className="card meta-card">
        <dl className="meta-list">
          <div className="meta-list__item">
            <dt>Asiakas</dt>
            <dd>{site.customer}</dd>
          </div>
          <div className="meta-list__item">
            <dt>Kylmäaine</dt>
            <dd>{site.refrigerant}</dd>
          </div>
          <div className="meta-list__item">
            <dt>Luotu</dt>
            <dd>{formatDate(site.createdAt)}</dd>
          </div>
          <div className="meta-list__item">
            <dt>Lisätiedot</dt>
            <dd>{site.notes ?? '–'}</dd>
          </div>
        </dl>
      </div>

      {isFormOpen ? (
        <CreateSessionForm
          siteId={site.id}
          onCreated={async () => {
            setIsFormOpen(false);
            await load();
          }}
          onCancel={() => setIsFormOpen(false)}
        />
      ) : null}

      <h2 className="section-title">Mittausjaksot</h2>

      {sessions && sessions.length === 0 ? (
        <EmptyState
          title="Ei mittausjaksoja"
          description="Käynnistä mittausjakso Android-laitteella tai luo uusi jakso tähän kohteeseen."
          action={
            <button type="button" className="button button--primary" onClick={() => setIsFormOpen(true)}>
              Uusi mittausjakso
            </button>
          }
        />
      ) : sessions ? (
        <div className="card">
          <div className="table-wrap">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">Jakso</th>
                  <th scope="col">Tila</th>
                  <th scope="col">Alkoi</th>
                  <th scope="col">Loppi</th>
                  <th scope="col">Kesto</th>
                  <th scope="col" className="num">Laitteita</th>
                  <th scope="col" className="num">Näytteitä</th>
                  <th scope="col" aria-label="Toiminnot" />
                </tr>
              </thead>
              <tbody>
                {sessions.map((session) => (
                  <tr key={session.id}>
                    <td>
                      <Link className="link" to={`/sessions/${session.id}?siteId=${encodeURIComponent(site.id)}`}>
                        {session.name}
                      </Link>
                    </td>
                    <td>
                      <span className={`badge ${session.status === 'active' ? 'badge--ok' : 'badge--neutral'}`}>
                        {session.status === 'active' ? 'Käynnissä' : 'Päättynyt'}
                      </span>
                    </td>
                    <td className="nowrap">{formatDateTime(session.startedAt)}</td>
                    <td className="nowrap">{session.endedAt ? formatDateTime(session.endedAt) : '–'}</td>
                    <td className="nowrap">{formatDuration(session.startedAt, session.endedAt)}</td>
                    <td className="num">{session.deviceCount}</td>
                    <td className="num">{session.sampleCount}</td>
                    <td className="num">
                      <div className="row-actions">
                        <Link
                          className="button button--small"
                          to={`/sessions/${session.id}?siteId=${encodeURIComponent(site.id)}`}
                        >
                          Avaa
                        </Link>
                        <Link
                          className="button button--small button--ghost"
                          to={`/sessions/${session.id}/report?siteId=${encodeURIComponent(site.id)}`}
                        >
                          Raportti
                        </Link>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      ) : null}
    </div>
  );
}

function CreateSessionForm({
  siteId,
  onCreated,
  onCancel,
}: {
  siteId: string;
  onCreated: () => Promise<void>;
  onCancel: () => void;
}): JSX.Element {
  const [name, setName] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [isSaving, setIsSaving] = useState(false);

  async function handleSubmit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    setError(null);
    const finalName = name.trim() || defaultSessionName();
    setIsSaving(true);
    try {
      await createSession(siteId, finalName);
      await onCreated();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Mittausjakson tallennus epäonnistui.');
    } finally {
      setIsSaving(false);
    }
  }

  return (
    <form className="card form-card" onSubmit={handleSubmit} noValidate>
      <h2 className="card__title">Uusi mittausjakso</h2>
      {error ? (
        <div className="banner banner--error" role="alert">
          {error}
        </div>
      ) : null}
      <div className="form-grid">
        <label className="field field--wide">
          <span className="field__label">Jakson nimi</span>
          <input
            className="field__input"
            value={name}
            onChange={(e) => setName(e.target.value)}
            placeholder={defaultSessionName()}
            disabled={isSaving}
          />
        </label>
      </div>
      <div className="form-actions">
        <button type="submit" className="button button--primary" disabled={isSaving}>
          {isSaving ? 'Tallennetaan…' : 'Luo mittausjakso'}
        </button>
        <button type="button" className="button button--ghost" onClick={onCancel} disabled={isSaving}>
          Peruuta
        </button>
      </div>
    </form>
  );
}

function defaultSessionName(): string {
  const now = new Date();
  const date = new Intl.DateTimeFormat('fi-FI', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(now);
  return `Mittausjakso ${date}`;
}
