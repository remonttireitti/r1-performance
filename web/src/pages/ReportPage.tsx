import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useParams, useSearchParams } from 'react-router-dom';
import {
  ApiError,
  getSessionReport,
  listSamples,
  type Sample,
  type SessionSummary,
  type Site,
} from '../lib/api';
import { formatDateTime, formatDuration, formatNumber } from '../lib/format';
import { fetchSessionMeta } from '../lib/sessionMeta';
import { summarize } from '../lib/metrics';
import { ErrorBanner } from '../components/ErrorBanner';
import { LoadingState } from '../components/EmptyState';
import { buildTimeSeriesSvg, svgToDataUrl, type ChartPoint } from '../components/TimeSeriesChart';
import {
  gaugeToAbsoluteBar,
  getRefrigerantTable,
  saturationTemperatureC,
  type RefrigerantTable,
} from '../lib/refrigerants';

export function ReportPage(): JSX.Element {
  const { id } = useParams<{ id: string }>();
  const [searchParams] = useSearchParams();
  const siteIdHint = searchParams.get('siteId');
  const [samples, setSamples] = useState<Sample[] | null>(null);
  const [session, setSession] = useState<SessionSummary | null>(null);
  const [site, setSite] = useState<Site | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [reportNote, setReportNote] = useState<string | null>(null);
  const [refrigerantTable, setRefrigerantTable] = useState<RefrigerantTable | null>(null);

  const load = useCallback(async (): Promise<void> => {
    if (!id) return;
    setIsLoading(true);
    setError(null);
    try {
      const samplePromise = listSamples(id, { limit: 5000 });
      const metaPromise = fetchSessionMeta(id, siteIdHint);
      const reportPromise = getSessionReport(id).catch(() => null);

      const [sampleResult, meta, serverReport] = await Promise.all([
        samplePromise,
        metaPromise,
        reportPromise,
      ]);

      setSamples(sampleResult);
      setSession(meta.session);
      setSite(meta.site);

      if (serverReport) {
        const note =
          typeof serverReport.note === 'string'
            ? serverReport.note
            : typeof serverReport.comment === 'string'
              ? serverReport.comment
              : null;
        setReportNote(note);
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Raportin lataus epäonnistui.');
      setSamples(null);
    } finally {
      setIsLoading(false);
    }
  }, [id, siteIdHint]);

  useEffect(() => {
    void load();
  }, [load]);

  useEffect(() => {
    let cancelled = false;
    if (!site) return;
    void getRefrigerantTable(site.refrigerant).then((table) => {
      if (!cancelled) setRefrigerantTable(table);
    });
    return () => {
      cancelled = true;
    };
  }, [site]);

  const kpi = useMemo(() => summarize(samples ?? []), [samples]);

  const copImage = useMemo(() => {
    const points: ChartPoint[] = (samples ?? []).map((sample) => {
      const t = new Date(sample.recordedAt).getTime();
      const v = sample.calculated.cop;
      return { t: Number.isFinite(t) ? t : 0, v: v !== null && Number.isFinite(v) ? v : null };
    });
    if (points.length === 0) return null;
    const svg = buildTimeSeriesSvg({
      points,
      unit: '',
      title: 'COP',
      reference: { value: 3.0, label: 'COP 3,0' },
      width: 900,
      height: 300,
    });
    return svgToDataUrl(svg);
  }, [samples]);

  const coolingImage = useMemo(() => {
    const points: ChartPoint[] = (samples ?? []).map((sample) => {
      const t = new Date(sample.recordedAt).getTime();
      const v = sample.calculated.coolingCapacityKw;
      return { t: Number.isFinite(t) ? t : 0, v: v !== null && Number.isFinite(v) ? v : null };
    });
    if (points.length === 0) return null;
    const svg = buildTimeSeriesSvg({
      points,
      unit: 'kW',
      title: 'Kylmäteho',
      width: 900,
      height: 300,
    });
    return svgToDataUrl(svg);
  }, [samples]);

  const saturation = useMemo(() => {
    if (!site || !refrigerantTable || !samples || samples.length === 0) return null;
    const low = samples.map((s) => s.refrigerant.pLowBarG).filter((v): v is number => v !== null);
    const high = samples.map((s) => s.refrigerant.pHighBarG).filter((v): v is number => v !== null);
    if (low.length === 0 || high.length === 0) return null;
    const meanLow = low.reduce((a, b) => a + b, 0) / low.length;
    const meanHigh = high.reduce((a, b) => a + b, 0) / high.length;
    const lowTsat = saturationTemperatureC(refrigerantTable, gaugeToAbsoluteBar(meanLow));
    const highTsat = saturationTemperatureC(refrigerantTable, gaugeToAbsoluteBar(meanHigh));
    if (lowTsat === null && highTsat === null) return null;
    return { meanLow, meanHigh, lowTsat, highTsat };
  }, [site, refrigerantTable, samples]);

  if (isLoading) {
    return (
      <div className="page">
        <LoadingState label="Valmistellaan raporttia…" />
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

  const generatedAt = new Date();

  return (
    <div className="page">
      <div className="report-toolbar no-print">
        <Link className="link" to={id ? `/sessions/${id}${siteIdHint ? `?siteId=${encodeURIComponent(siteIdHint)}` : ''}` : '/'}>
          ← Takaisin mittausjaksoon
        </Link>
        <button type="button" className="button button--primary" onClick={() => window.print()}>
          Tulosta / Tallenna PDF
        </button>
      </div>

      <article className="report" id="report">
        <header className="report__header">
          <div className="report__brand">
            <span className="app-brand__mark" aria-hidden="true" />
            <div>
              <p className="report__brand-name">R1 Mittari</p>
              <p className="report__brand-sub">Kylmäteho- ja COP-mittausraportti</p>
            </div>
          </div>
          <dl className="report__meta">
            <div>
              <dt>Asiakas</dt>
              <dd>{site?.customer ?? '–'}</dd>
            </div>
            <div>
              <dt>Mittauskohde</dt>
              <dd>{site?.name ?? '–'}</dd>
            </div>
            <div>
              <dt>Mittausjakso</dt>
              <dd>{session?.name ?? '–'}</dd>
            </div>
            <div>
              <dt>Ajankohta</dt>
              <dd>
                {formatDateTime(session?.startedAt)} –{' '}
                {session?.endedAt ? formatDateTime(session.endedAt) : 'jatkuu'}
              </dd>
            </div>
            <div>
              <dt>Kesto</dt>
              <dd>{formatDuration(session?.startedAt, session?.endedAt)}</dd>
            </div>
            <div>
              <dt>Kylmäaine</dt>
              <dd>{site?.refrigerant ?? '–'}</dd>
            </div>
          </dl>
        </header>

        <section className="report__section">
          <h2 className="report__section-title">Mittaustulokset</h2>
          <table className="report-table">
            <tbody>
              <tr>
                <th scope="row">Nykyinen COP</th>
                <td className="num">{formatNumber(kpi.copLatest)}</td>
                <th scope="row">Keskiarvo-COP</th>
                <td className="num">{formatNumber(kpi.copAverage)}</td>
              </tr>
              <tr>
                <th scope="row">Alin COP</th>
                <td className="num">{formatNumber(kpi.copMin)}</td>
                <th scope="row">Ylin COP</th>
                <td className="num">{formatNumber(kpi.copMax)}</td>
              </tr>
              <tr>
                <th scope="row">Kylmäteho (keskiarvo)</th>
                <td className="num">{formatNumber(kpi.coolingAverage)} kW</td>
                <th scope="row">Sähköteho (keskiarvo)</th>
                <td className="num">{formatNumber(kpi.powerAverage)} kW</td>
              </tr>
              <tr>
                <th scope="row">Ylikuumen (keskiarvo)</th>
                <td className="num">{formatNumber(kpi.superheatAverage, 1)} K</td>
                <th scope="row">Alijäähdytys (keskiarvo)</th>
                <td className="num">{formatNumber(kpi.subcoolingAverage, 1)} K</td>
              </tr>
              <tr>
                <th scope="row">Mittausten määrä</th>
                <td className="num">{kpi.sampleCount}</td>
                <th scope="row">Varoitettuja näytteitä</th>
                <td className="num">{kpi.flaggedCount}</td>
              </tr>
            </tbody>
          </table>
        </section>

        {saturation ? (
          <section className="report__section">
            <h2 className="report__section-title">Kylmäaineen kyllennyslämpötila</h2>
            <p className="report__text">
              {site?.refrigerant}: imupuolella (keskiarvo {formatNumber(saturation.meanLow)} bar(g)) kyllennyslämpötila{' '}
              {saturation.lowTsat !== null ? `${formatNumber(saturation.lowTsat, 1)} °C` : '–'}, paineistumapuolella (
              {formatNumber(saturation.meanHigh)} bar(g)){' '}
              {saturation.highTsat !== null ? `${formatNumber(saturation.highTsat, 1)} °C` : '–'}.
            </p>
          </section>
        ) : null}

        <section className="report__section">
          <h2 className="report__section-title">COP ajan funktiona</h2>
          {copImage ? (
            <img className="report__chart" src={copImage} alt="COP ajan funktiona" />
          ) : (
            <p className="report__text">Ei mittausdataa raporttijakson aikana.</p>
          )}
        </section>

        <section className="report__section">
          <h2 className="report__section-title">Kylmäteho ajan funktiona</h2>
          {coolingImage ? (
            <img className="report__chart" src={coolingImage} alt="Kylmäteho ajan funktiona" />
          ) : (
            <p className="report__text">Ei mittausdataa raporttijakson aikana.</p>
          )}
        </section>

        <footer className="report__footer">
          <p>
            Raportti generoitu {formatDateTime(generatedAt.toISOString())} R1 Mittari -järjestelmässä. Mittaukset on
            kerätty Android-laitteelta Testo- ja PZEM-mittareilla.
          </p>
          {reportNote ? <p className="report__note">{reportNote}</p> : null}
          <p className="report__legal">
            Raportti on tarkoitettu tekniseen käyttöön. Bestcool Oy ei vastaa mittaustulosten soveltamisesta
            asiakkaan prosessiin ilman erillistä asiantuntija-arviota.
          </p>
        </footer>
      </article>
    </div>
  );
}
