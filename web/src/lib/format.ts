/** Finnish locale formatting helpers (decimal comma, fi-FI dates). */

const numberFmt = new Intl.NumberFormat('fi-FI', {
  minimumFractionDigits: 0,
  maximumFractionDigits: 2,
});

const numberFmt1 = new Intl.NumberFormat('fi-FI', {
  minimumFractionDigits: 0,
  maximumFractionDigits: 1,
});

const dateTimeFmt = new Intl.DateTimeFormat('fi-FI', {
  dateStyle: 'short',
  timeStyle: 'short',
});

const dateFmt = new Intl.DateTimeFormat('fi-FI', {
  dateStyle: 'short',
});

const timeFmt = new Intl.DateTimeFormat('fi-FI', {
  timeStyle: 'short',
});

export function isValidDate(value: unknown): value is Date {
  return value instanceof Date && !Number.isNaN(value.getTime());
}

/** e.g. 3,42 */
export function formatNumber(value: number | null | undefined, decimals: 0 | 1 | 2 = 2): string {
  if (typeof value !== 'number' || !Number.isFinite(value)) return '–';
  if (decimals === 0) return numberFmt.format(Math.round(value));
  if (decimals === 1) return numberFmt1.format(value);
  return numberFmt.format(value);
}

/** e.g. 3,42 kW */
export function formatWithUnit(value: number | null | undefined, unit: string, decimals: 0 | 1 | 2 = 2): string {
  const text = formatNumber(value, decimals);
  return text === '–' ? text : `${text} ${unit}`;
}

/** e.g. 10.11.2026 klo 14.03 */
export function formatDateTime(value: string | null | undefined): string {
  if (!value) return '–';
  const d = new Date(value);
  if (!isValidDate(d)) return '–';
  return dateTimeFmt.format(d);
}

/** e.g. 10.11.2026 */
export function formatDate(value: string | null | undefined): string {
  if (!value) return '–';
  const d = new Date(value);
  if (!isValidDate(d)) return '–';
  return dateFmt.format(d);
}

/** e.g. 14.03 */
export function formatTime(value: string | null | undefined): string {
  if (!value) return '–';
  const d = new Date(value);
  if (!isValidDate(d)) return '–';
  return timeFmt.format(d);
}

/** Duration in Finnish: "3 h 12 min", "45 min", "12 s" */
export function formatDuration(startIso: string | null | undefined, endIso: string | null | undefined): string {
  if (!startIso) return '–';
  const start = new Date(startIso);
  if (!isValidDate(start)) return '–';
  const end = endIso ? new Date(endIso) : new Date();
  if (!isValidDate(end)) return '–';
  const totalSeconds = Math.max(0, Math.round((end.getTime() - start.getTime()) / 1000));
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;
  if (hours > 0) return `${hours} h ${minutes} min`;
  if (minutes > 0) return `${minutes} min`;
  return `${seconds} s`;
}

/** ISO timestamp for API query parameters. */
export function toIso(date: Date): string {
  return date.toISOString();
}

/** Human readable flag label. */
export function flagLabel(flag: string): string {
  switch (flag) {
    case 'low_superheat':
      return 'Alainen ylikuumen';
    case 'high_superheat':
      return 'Korkea ylikuumen';
    case 'low_subcooling':
      return 'Alainen alijäähdytys';
    case 'high_subcooling':
      return 'Korkea alijäähdytys';
    case 'low_cop':
      return 'Matala COP';
    case 'high_cop':
      return 'Korkea COP';
    case 'low_flow':
      return 'Alainen massavirta';
    default:
      return flag;
  }
}
