import type { Sample } from './api';

export interface MetricDefinition {
  key: string;
  label: string;
  unit: string;
  /** Number of decimals used when the value is formatted. */
  decimals: 0 | 1 | 2;
  reference?: { value: number; label: string } | null;
  extract: (sample: Sample) => number | null;
}

export const METRICS: MetricDefinition[] = [
  {
    key: 'coolingCapacityKw',
    label: 'Kylmäteho',
    unit: 'kW',
    decimals: 2,
    reference: null,
    extract: (s) => s.calculated.coolingCapacityKw,
  },
  {
    key: 'powerKw',
    label: 'Sähköteho',
    unit: 'kW',
    decimals: 2,
    reference: null,
    extract: (s) => s.electrical.totalPowerKw ?? s.electrical.powerKw,
  },
  {
    key: 'cop',
    label: 'COP',
    unit: '',
    decimals: 2,
    reference: { value: 3.0, label: 'COP 3,0' },
    extract: (s) => s.calculated.cop,
  },
  {
    key: 'pLowBarG',
    label: 'Imupaine',
    unit: 'bar(g)',
    decimals: 2,
    reference: null,
    extract: (s) => s.refrigerant.pLowBarG,
  },
  {
    key: 'pHighBarG',
    label: 'Korkeapaine',
    unit: 'bar(g)',
    decimals: 2,
    reference: null,
    extract: (s) => s.refrigerant.pHighBarG,
  },
  {
    key: 'tSuctionC',
    label: 'Imukaasun lämpö',
    unit: '°C',
    decimals: 1,
    reference: null,
    extract: (s) => s.refrigerant.tSuctionC,
  },
  {
    key: 'tDischargeC',
    label: 'Paineistuuman lämpö',
    unit: '°C',
    decimals: 1,
    reference: null,
    extract: (s) => s.refrigerant.tDischargeC,
  },
  {
    key: 'tLiquidC',
    label: 'Tulistus',
    unit: '°C',
    decimals: 1,
    reference: null,
    extract: (s) => s.refrigerant.tLiquidC,
  },
  {
    key: 'subcoolingK',
    label: 'Alijäähdytys',
    unit: 'K',
    decimals: 1,
    reference: null,
    extract: (s) => s.calculated.subcoolingK,
  },
];

export const DEFAULT_METRIC_KEY = 'cop';

export function getMetric(key: string): MetricDefinition {
  return METRICS.find((m) => m.key === key) ?? METRICS[0];
}

export interface KpiSummary {
  copLatest: number | null;
  copAverage: number | null;
  copMin: number | null;
  copMax: number | null;
  coolingAverage: number | null;
  powerAverage: number | null;
  superheatAverage: number | null;
  subcoolingAverage: number | null;
  sampleCount: number;
  flaggedCount: number;
}

function average(values: number[]): number | null {
  if (values.length === 0) return null;
  const sum = values.reduce((acc, v) => acc + v, 0);
  return sum / values.length;
}

function compact(values: number[]): number[] {
  return values.filter((v) => Number.isFinite(v));
}

export function summarize(samples: Sample[]): KpiSummary {
  const cops = compact(samples.map((s) => s.calculated.cop).filter((v): v is number => v !== null));
  const cooling = compact(
    samples.map((s) => s.calculated.coolingCapacityKw).filter((v): v is number => v !== null),
  );
  const power = compact(
    samples
      .map((s) => s.electrical.totalPowerKw ?? s.electrical.powerKw)
      .filter((v): v is number => v !== null),
  );
  const superheat = compact(
    samples.map((s) => s.calculated.superheatK).filter((v): v is number => v !== null),
  );
  const subcooling = compact(
    samples.map((s) => s.calculated.subcoolingK).filter((v): v is number => v !== null),
  );

  const withCop = samples.filter((s) => s.calculated.cop !== null);
  const latest = withCop.length > 0 ? withCop[withCop.length - 1] : null;

  return {
    copLatest: latest?.calculated.cop ?? null,
    copAverage: average(cops),
    copMin: cops.length > 0 ? Math.min(...cops) : null,
    copMax: cops.length > 0 ? Math.max(...cops) : null,
    coolingAverage: average(cooling),
    powerAverage: average(power),
    superheatAverage: average(superheat),
    subcoolingAverage: average(subcooling),
    sampleCount: samples.length,
    flaggedCount: samples.filter((s) => s.flags.length > 0).length,
  };
}
