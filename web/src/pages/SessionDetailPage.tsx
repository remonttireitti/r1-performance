import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import { ApiError, listSamples, type Sample, type SessionSummary, type Site } from '../lib/api';
import { formatDateTime, formatDuration, formatNumber } from '../lib/format';
import { fetchSessionMeta } from '../lib/sessionMeta';
import { DEFAULT_METRIC_KEY, METRICS, getMetric, summarize } from '../lib/metrics';
import { ErrorBanner } from '../components/ErrorBanner';
import { EmptyState, LoadingState } from '../components/EmptyState';
import { KpiTile } from '../components/KpiTile';
import { SamplesTable } from '../components/SamplesTable';
import { TimeSeriesChart, type ChartPoint } from '../components/TimeSeriesChart';

type RangeKey = '1h' | '6h' | '24h' | 'all';

const RANGES: { key: RangeKey; label: string; hours: number | null }[] = [
  { key: '1h', label: 'Viimeisin 1 h', hours: 1 },
  { key: '6h', label: 'Viimeisin 6 h', hours: 6 },
  { key: '24h', label: 'Viimeisin 24 h', hours: 24 },
  { key: 'all', label: 'Kaikki', hours: null },
];

const SAMPLE_LIMIT = 5000;

export function SessionDetailPage(): JSX.Element {
  const { id } = useParams<{ id: string }>();
  const [searchParams] = useSearchParams();
  const siteIdHint = searchParams.get('siteId');
  const [samples, setSamples] = useState<Sample[] | null>(null);
  const [session, setSession] = useState<SessionSummary | null>(null);
  const [site, setSite] = useState<Site | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [metricKey, setMetricKey] = useState<string>(DEFAULT_METRIC_KEY);
  const [range, setRange] = useState<RangeKey>('all');

  const load = useCallback(async (): Promise<void> => {
    if (!id) return;
    setIsLoading(true);
    setError(null);
    try {
      const hours = RANGES.find((r) => r.key === range)?.hours ?? null;
      const from = hours ? new Date(Date.now() - hours * 3600 * 1000).toISOString() : undefined;

      const samplePromise = listSamples(id, { from, limit: SAMPLE_LIMIT });
      const metaPromise = fetchSessionMeta(id, siteIdHint);

      const [sampleResult, meta] = await Promise.all([samplePromise, metaPromise]);

      setSamples(sampleResult);
      setSession(meta.session);
      setSite(meta.site);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Mittausjakson lataus epäonnistui.');
      setSamples(null);
    } finally {
      setIsLoading(false);
    }
  }, [id, range, siteIdHint]);

  useEffect(() => {
    void load();
  }, [load]);

  const metric = useMemo(() => getMetric(metricKey), [metricKey]);

  const chartPoints = useMemo<ChartPoint[]>(
    () =>
      (samples ?? []).map((sample) => {
        const t = new Date(sample.recordedAt).getTime();
        const v = metric.extract(sample);
        return { t: Number.isFinite(t) ? t : 0, v: v !== null && Number.isFinite(v) ? v : null };
      }),
    [samples, metric],
  );

  const kpi = useMemo(() => summarize(samples ?? []), [samples]);

  if (isLoading) {
    return (
      <div className="page">
        <LoadingState label="Ladataan mittausjaksoa…" />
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

  return (
    <div className="page">
      <nav className="breadcrumb no-print" aria-label="Murupolku">
        <Link className="link" to="/">
          Mittauskohteet
        </Link>
        <span aria-hidden="true">/</span>
        {site ? (
          <>
            <Link className="link" to={`/sites/${site.id}`}>
              {site.name}
            </Link>
            <span aria-hidden="true">/</span>
          </>
        ) : null}
        <span className="muted">{session?.name ?? 'Mittausjakso'}</span>
      </nav>

      <div className="page__header">
        <div>
          <h1 className="page__title">{session?.name ?? 'Mittausjakso'}</h1>
          <p className="page__subtitle">
            {site ? `${site.name} · ${site.customer}` : 'Mittauskohteen tiedot eivät ole saatavilla'}
          </p>
        </div>
        <Link
          className="button button--primary no-print"
          to={`/sessions/${id}/report${site ? `?siteId=${encodeURIComponent(site.id)}` : ''}`}
        >
          Luo raportti
        </Link>
      </div>

      <div className="card meta-card">
        <dl className="meta-list">
          <div className="meta-list__item">
            <dt>Tila</dt>
            <dd>
              <span className={`badge ${session?.status === 'active' ? 'badge--ok' : 'badge--neutral'}`}>
                {session?.status === 'active' ? 'Käynnissä' : 'Päättynyt'}
              </span>
            </dd>
          </div>
          <div className="meta-list__item">
            <dt>Alkoi</dt>
            <dd>{formatDateTime(session?.startedAt)}</dd>
          </div>
          <div className="meta-list__item">
            <dt>Loppi</dt>
            <dd>{session?.endedAt ? formatDateTime(session.endedAt) : 'Käynnissä'}</dd>
          </div>
          <div className="meta-list__item">
            <dt>Kesto</dt>
            <dd>{formatDuration(session?.startedAt, session?.endedAt)}</dd>
          </div>
          <div className="meta-list__item">
            <dt>Näytteitä</dt>
            <dd>{kpi.sampleCount}</dd>
          </div>
        </dl>
      </div>

      <section className="section">
        <h2 className="section-title">Avainmittarit</h2>
        <div className="kpi-grid">
          <KpiTile
            label="Nykyinen COP"
            value={formatNumber(kpi.copLatest)}
            tone={kpi.copLatest !== null && kpi.copLatest < 3 ? 'warn' : 'good'}
          />
          <KpiTile label="Keskiarvo-COP" value={formatNumber(kpi.copAverage)} />
          <KpiTile
            label="Alin COP"
            value={formatNumber(kpi.copMin)}
            tone={kpi.copMin !== null && kpi.copMin < 3 ? 'warn' : 'neutral'}
          />
          <KpiTile label="Ylin COP" value={formatNumber(kpi.copMax)} tone="good" />
          <KpiTile label="Kylmäteho (keskiarvo)" value={formatNumber(kpi.coolingAverage)} unit="kW" />
          <KpiTile label="Sähköteho (keskiarvo)" value={formatNumber(kpi.powerAverage)} unit="kW" />
          <KpiTile label="Ylikuumen (keskiarvo)" value={formatNumber(kpi.superheatAverage, 1)} unit="K" />
          <KpiTile label="Alijäähdytys (keskiarvo)" value={formatNumber(kpi.subcoolingAverage, 1)} unit="K" />
          <KpiTile label="Mittausten määrä" value={String(kpi.sampleCount)} />
        </div>
      </section>

      <section className="section">
        <div className="section__header">
          <h2 className="section-title">Aikasarja</h2>
          <div className="controls no-print">
            <div className="segmented" role="group" aria-label="Aikaväli">
              {RANGES.map((r) => (
                <button
                  key={r.key}
                  type="button"
                  className={`segmented__item${range === r.key ? ' is-active' : ''}`}
                  onClick={() => setRange(r.key)}
                >
                  {r.label}
                </button>
              ))}
            </div>
            <label className="select-inline">
              <span className="select-inline__label">Suure</span>
              <select
                className="field__input field__input--compact"
                value={metricKey}
                onChange={(e) => setMetricKey(e.target.value)}
              >
                {METRICS.map((m) => (
                  <option key={m.key} value={m.key}>
                    {m.label}
                    {m.unit ? ` (${m.unit})` : ''}
                  </option>
                ))}
              </select>
            </label>
          </div>
        </div>

        <div className="card chart-card">
          {samples && samples.length > 0 ? (
            <TimeSeriesChart
              options={{
                points: chartPoints,
                unit: metric.unit,
                title: `${metric.label}${metric.unit ? ` (${metric.unit})` : ''}`,
                reference: metric.reference ?? null,
              }}
            />
          ) : (
            <EmptyState
              title="Ei mittausdataa"
              description="Valitulla aikavälillä ei ole näytteitä. Kokeile toista aikaväliä tai odota mittauksen käynnistymistä."
            />
          )}
        </div>
      </section>

      <section className="section">
        <div className="section__header">
          <h2 className="section-title">Viimeisimmät näytteet</h2>
          {kpi.flaggedCount > 0 ? (
            <span className="badge badge--warn">{kpi.flaggedCount} näytettä sisältää varoituksen</span>
          ) : null}
        </div>
        <div className="card">
          {samples && samples.length > 0 ? (
            <SamplesTable samples={samples} maxRows={50} />
          ) : (
            <EmptyState title="Ei näytteitä" description="Mittausjaksoon ei ole vielä tallennettu näytteitä." />
          )}
        </div>
      </section>
    </div>
  );
}
