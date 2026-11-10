import { useMemo } from 'react';
import { formatNumber } from '../lib/format';

export interface ChartPoint {
  /** Unix epoch milliseconds */
  t: number;
  v: number | null;
}

export interface ChartOptions {
  points: ChartPoint[];
  unit: string;
  title?: string;
  /** Optional horizontal reference line (e.g. COP 3.0) */
  reference?: { value: number; label: string } | null;
  width?: number;
  height?: number;
  color?: string;
}

const DEFAULT_WIDTH = 960;
const DEFAULT_HEIGHT = 360;

function escapeXml(value: string): string {
  return value
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;');
}

function formatTickTime(t: number, spanMs: number): string {
  const d = new Date(t);
  const time = new Intl.DateTimeFormat('fi-FI', { hour: '2-digit', minute: '2-digit' }).format(d);
  if (spanMs > 36 * 3600 * 1000) {
    const date = new Intl.DateTimeFormat('fi-FI', { day: '2-digit', month: '2-digit' }).format(d);
    return `${date} ${time}`;
  }
  return time;
}

function niceDomain(min: number, max: number): [number, number] {
  if (!Number.isFinite(min) || !Number.isFinite(max)) return [0, 1];
  if (min === max) {
    const pad = Math.abs(min) > 1 ? Math.abs(min) * 0.1 : 1;
    return [min - pad, max + pad];
  }
  const pad = (max - min) * 0.1;
  return [min - pad, max + pad];
}

/**
 * Builds a standalone SVG string for the time series. The same builder is used
 * for the interactive chart and for the printable report image, so the printed
 * output is identical to what the user sees on screen.
 */
export function buildTimeSeriesSvg(options: ChartOptions): string {
  const width = options.width ?? DEFAULT_WIDTH;
  const height = options.height ?? DEFAULT_HEIGHT;
  const color = options.color ?? '#12508c';
  const margin = { top: 24, right: 20, bottom: 42, left: 64 };
  const innerW = width - margin.left - margin.right;
  const innerH = height - margin.top - margin.bottom;

  const points = options.points;
  const valid = points.filter((p): p is { t: number; v: number } => p.v !== null && Number.isFinite(p.v));

  if (valid.length === 0) {
    return [
      `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${width} ${height}" width="100%" height="${height}" role="img" aria-label="${escapeXml(options.title ?? 'Kaavio')}">`,
      `<rect x="0" y="0" width="${width}" height="${height}" fill="#ffffff" />`,
      `<text x="${width / 2}" y="${height / 2}" text-anchor="middle" font-family="system-ui, sans-serif" font-size="16" fill="#6b7280">Ei mittausdataa valitulla aikavälillä</text>`,
      '</svg>',
    ].join('');
  }

  const tMin = Math.min(...valid.map((p) => p.t));
  const tMax = Math.max(...valid.map((p) => p.t));
  const tSpan = tMax - tMin || 1;

  let vMin = Math.min(...valid.map((p) => p.v));
  let vMax = Math.max(...valid.map((p) => p.v));
  if (options.reference) {
    vMin = Math.min(vMin, options.reference.value);
    vMax = Math.max(vMax, options.reference.value);
  }
  const [dMin, dMax] = niceDomain(vMin, vMax);

  const x = (t: number): number => margin.left + ((t - tMin) / tSpan) * innerW;
  const y = (v: number): number => margin.top + innerH - ((v - dMin) / (dMax - dMin || 1)) * innerH;

  const yTicks = 5;
  const gridParts: string[] = [];
  const yLabelParts: string[] = [];
  for (let i = 0; i <= yTicks; i += 1) {
    const value = dMin + ((dMax - dMin) * i) / yTicks;
    const yy = y(value);
    gridParts.push(
      `<line x1="${margin.left}" y1="${yy.toFixed(2)}" x2="${margin.left + innerW}" y2="${yy.toFixed(2)}" stroke="#e5e7eb" stroke-width="1" />`,
    );
    yLabelParts.push(
      `<text x="${margin.left - 10}" y="${(yy + 4).toFixed(2)}" text-anchor="end" font-family="system-ui, sans-serif" font-size="12" fill="#6b7280">${escapeXml(formatNumber(value, 1))}</text>`,
    );
  }

  const xTickCount = Math.min(6, Math.max(2, valid.length));
  const xLabelParts: string[] = [];
  for (let i = 0; i < xTickCount; i += 1) {
    const t = tMin + (tSpan * i) / (xTickCount - 1 || 1);
    const xx = x(t);
    xLabelParts.push(
      `<line x1="${xx.toFixed(2)}" y1="${margin.top + innerH}" x2="${xx.toFixed(2)}" y2="${margin.top + innerH + 5}" stroke="#9ca3af" stroke-width="1" />`,
      `<text x="${xx.toFixed(2)}" y="${margin.top + innerH + 20}" text-anchor="middle" font-family="system-ui, sans-serif" font-size="12" fill="#6b7280">${escapeXml(formatTickTime(t, tSpan))}</text>`,
    );
  }

  // Build path segments; gaps in data become separate segments.
  const segments: string[] = [];
  let current: string[] = [];
  for (const p of points) {
    if (p.v === null || !Number.isFinite(p.v)) {
      if (current.length > 1) segments.push(current.join(' '));
      current = [];
      continue;
    }
    current.push(`${current.length === 0 ? 'M' : 'L'}${x(p.t).toFixed(2)},${y(p.v).toFixed(2)}`);
  }
  if (current.length > 1) segments.push(current.join(' '));

  const path = segments.length > 0 ? segments.join(' ') : '';

  const referenceParts: string[] = [];
  if (options.reference) {
    const ry = y(options.reference.value);
    referenceParts.push(
      `<line x1="${margin.left}" y1="${ry.toFixed(2)}" x2="${margin.left + innerW}" y2="${ry.toFixed(2)}" stroke="#b45309" stroke-width="1.5" stroke-dasharray="6 4" />`,
      `<text x="${margin.left + innerW - 4}" y="${(ry - 6).toFixed(2)}" text-anchor="end" font-family="system-ui, sans-serif" font-size="12" fill="#b45309">${escapeXml(options.reference.label)}</text>`,
    );
  }

  const title = options.title
    ? `<text x="${margin.left}" y="14" font-family="system-ui, sans-serif" font-size="13" font-weight="600" fill="#111827">${escapeXml(options.title)}</text>`
    : '';
  const unitLabel = `<text x="${margin.left - 10}" y="${margin.top - 8}" text-anchor="end" font-family="system-ui, sans-serif" font-size="12" fill="#6b7280">${escapeXml(options.unit)}</text>`;

  return [
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${width} ${height}" width="100%" height="${height}" preserveAspectRatio="xMidYMid meet" role="img" aria-label="${escapeXml(options.title ?? 'Aikasarja')}">`,
    `<rect x="0" y="0" width="${width}" height="${height}" fill="#ffffff" />`,
    title,
    unitLabel,
    ...gridParts,
    ...yLabelParts,
    ...xLabelParts,
    `<line x1="${margin.left}" y1="${margin.top}" x2="${margin.left}" y2="${margin.top + innerH}" stroke="#9ca3af" stroke-width="1" />`,
    `<line x1="${margin.left}" y1="${margin.top + innerH}" x2="${margin.left + innerW}" y2="${margin.top + innerH}" stroke="#9ca3af" stroke-width="1" />`,
    ...referenceParts,
    path ? `<path d="${path}" fill="none" stroke="${color}" stroke-width="1.8" stroke-linejoin="round" stroke-linecap="round" />` : '',
    '</svg>',
  ].join('');
}

/** Converts a generated SVG into a data URL usable in an <img> tag and in print. */
export function svgToDataUrl(svg: string): string {
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
}

export function TimeSeriesChart({ options }: { options: ChartOptions }): JSX.Element {
  const svg = useMemo(() => buildTimeSeriesSvg(options), [options]);
  return (
    <div
      className="chart"
      // eslint-disable-next-line react/no-danger
      dangerouslySetInnerHTML={{ __html: svg }}
    />
  );
}
