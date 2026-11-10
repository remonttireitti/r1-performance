import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { ApiError, createSite, listSites, type Site } from '../lib/api';
import { formatDate } from '../lib/format';
import { listRefrigerants } from '../lib/refrigerants';
import { ErrorBanner } from '../components/ErrorBanner';
import { EmptyState, LoadingState } from '../components/EmptyState';

export function SitesPage(): JSX.Element {
  const [sites, setSites] = useState<Site[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [isFormOpen, setIsFormOpen] = useState(false);

  const load = useCallback(async (): Promise<void> => {
    setIsLoading(true);
    setError(null);
    try {
      const result = await listSites();
      setSites(result);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Mittauskohteiden lataus epäonnistui.');
      setSites(null);
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  return (
    <div className="page">
      <div className="page__header">
        <div>
          <h1 className="page__title">Mittauskohteet</h1>
          <p className="page__subtitle">
            Hallinnoi asiakkaiden mittauskohteita ja niihin liittyviä mittausjaksoja.
          </p>
        </div>
        <button
          type="button"
          className="button button--primary"
          onClick={() => setIsFormOpen((open) => !open)}
        >
          {isFormOpen ? 'Sulje lomake' : 'Uusi kohde'}
        </button>
      </div>

      {isFormOpen ? (
        <CreateSiteForm
          onCreated={async () => {
            setIsFormOpen(false);
            await load();
          }}
          onCancel={() => setIsFormOpen(false)}
        />
      ) : null}

      {error ? <ErrorBanner message={error} onRetry={() => void load()} /> : null}

      {isLoading ? (
        <LoadingState label="Ladataan mittauskohteita…" />
      ) : sites && sites.length === 0 ? (
        <EmptyState
          title="Ei mittauskohteita"
          description="Luo ensimmäinen mittauskohde aloittaaksesi mittaukset."
          action={
            <button type="button" className="button button--primary" onClick={() => setIsFormOpen(true)}>
              Uusi kohde
            </button>
          }
        />
      ) : sites ? (
        <div className="card">
          <div className="table-wrap">
            <table className="data-table">
              <thead>
                <tr>
                  <th scope="col">Kohde</th>
                  <th scope="col">Asiakas</th>
                  <th scope="col">Kylmäaine</th>
                  <th scope="col">Lisätiedot</th>
                  <th scope="col">Luotu</th>
                  <th scope="col" aria-label="Toiminnot" />
                </tr>
              </thead>
              <tbody>
                {sites.map((site) => (
                  <tr key={site.id}>
                    <td>
                      <Link className="link" to={`/sites/${site.id}`}>
                        {site.name}
                      </Link>
                    </td>
                    <td>{site.customer}</td>
                    <td>
                      <span className="badge badge--neutral">{site.refrigerant}</span>
                    </td>
                    <td className="muted">{site.notes ?? '–'}</td>
                    <td className="nowrap">{formatDate(site.createdAt)}</td>
                    <td className="num">
                      <Link className="button button--small" to={`/sites/${site.id}`}>
                        Avaa
                      </Link>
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

function CreateSiteForm({
  onCreated,
  onCancel,
}: {
  onCreated: () => Promise<void>;
  onCancel: () => void;
}): JSX.Element {
  const [name, setName] = useState('');
  const [customer, setCustomer] = useState('');
  const [refrigerant, setRefrigerant] = useState('');
  const [notes, setNotes] = useState('');
  const [refrigerants, setRefrigerants] = useState<string[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [isSaving, setIsSaving] = useState(false);

  useEffect(() => {
    let cancelled = false;
    void listRefrigerants().then((list) => {
      if (cancelled) return;
      setRefrigerants(list);
      setRefrigerant((current) => current || (list[0] ?? ''));
    });
    return () => {
      cancelled = true;
    };
  }, []);

  async function handleSubmit(event: FormEvent<HTMLFormElement>): Promise<void> {
    event.preventDefault();
    setError(null);
    if (!name.trim() || !customer.trim() || !refrigerant) {
      setError('Täytä kohteen nimi, asiakas ja kylmäaine.');
      return;
    }
    setIsSaving(true);
    try {
      await createSite({
        name: name.trim(),
        customer: customer.trim(),
        refrigerant,
        notes: notes.trim(),
      });
      await onCreated();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Kohteen tallennus epäonnistui.');
    } finally {
      setIsSaving(false);
    }
  }

  return (
    <form className="card form-card" onSubmit={handleSubmit} noValidate>
      <h2 className="card__title">Uusi mittauskohde</h2>
      {error ? (
        <div className="banner banner--error" role="alert">
          {error}
        </div>
      ) : null}
      <div className="form-grid">
        <label className="field">
          <span className="field__label">Kohteen nimi *</span>
          <input
            className="field__input"
            value={name}
            onChange={(e) => setName(e.target.value)}
            placeholder="Kylmävarasto Oy, Lappi"
            disabled={isSaving}
          />
        </label>
        <label className="field">
          <span className="field__label">Asiakas *</span>
          <input
            className="field__input"
            value={customer}
            onChange={(e) => setCustomer(e.target.value)}
            placeholder="Kylmävarasto Oy"
            disabled={isSaving}
          />
        </label>
        <label className="field">
          <span className="field__label">Kylmäaine *</span>
          <select
            className="field__input"
            value={refrigerant}
            onChange={(e) => setRefrigerant(e.target.value)}
            disabled={isSaving || refrigerants.length === 0}
          >
            {refrigerants.length === 0 ? <option value="">Ladataan…</option> : null}
            {refrigerants.map((code) => (
              <option key={code} value={code}>
                {code}
              </option>
            ))}
          </select>
        </label>
        <label className="field field--wide">
          <span className="field__label">Lisätiedot</span>
          <textarea
            className="field__input"
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            rows={2}
            placeholder="Esim. 24 h testi 2026-11"
            disabled={isSaving}
          />
        </label>
      </div>
      <div className="form-actions">
        <button type="submit" className="button button--primary" disabled={isSaving}>
          {isSaving ? 'Tallennetaan…' : 'Tallenna kohde'}
        </button>
        <button type="button" className="button button--ghost" onClick={onCancel} disabled={isSaving}>
          Peruuta
        </button>
      </div>
    </form>
  );
}
