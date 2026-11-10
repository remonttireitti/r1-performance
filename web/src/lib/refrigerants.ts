/**
 * Refrigerant helpers backed by the pre-generated CoolProp tables
 * (src/data/refrigerant-tables.json). The JSON is loaded lazily so the table
 * data does not block the first render of the login screen.
 */

export interface RefrigerantTable {
  name: string;
  pBarAbs: number[];
  bubbleC: number[];
  dewC: number[];
  hVapKjKg: number[];
  hLiqKjKg: number[];
  rhoVapKgM3: number[];
  superheatC: number[];
  hSuperKjKg: (number | null)[][];
  rhoSuperKgM3: (number | null)[][];
}

export interface RefrigerantTables {
  generatedBy?: string;
  fluids: Record<string, RefrigerantTable>;
}

/** Used if the generated table file cannot be loaded at runtime. */
export const FALLBACK_REFRIGERANTS = ['R134a', 'R290', 'R32', 'R407C', 'R410A'];

let cached: RefrigerantTables | null = null;

export async function loadRefrigerantTables(): Promise<RefrigerantTables> {
  if (cached) return cached;
  const mod = (await import('../data/refrigerant-tables.json')) as unknown as RefrigerantTables;
  cached = mod;
  return mod;
}

/** Refrigerant codes available for new measurement sites. */
export async function listRefrigerants(): Promise<string[]> {
  try {
    const tables = await loadRefrigerantTables();
    const keys = Object.keys(tables.fluids).sort((a, b) => a.localeCompare(b, 'fi-FI'));
    return keys.length > 0 ? keys : FALLBACK_REFRIGERANTS;
  } catch {
    return FALLBACK_REFRIGERANTS;
  }
}

export async function getRefrigerantTable(code: string): Promise<RefrigerantTable | null> {
  const tables = await loadRefrigerantTables();
  return tables.fluids[code] ?? null;
}

/**
 * Linear interpolation of the bubble (saturation) temperature at a given
 * absolute pressure. Returns null when the pressure is out of range.
 */
export function saturationTemperatureC(table: RefrigerantTable, pBarAbs: number): number | null {
  const pressures = table.pBarAbs;
  const temps = table.bubbleC;
  if (pressures.length === 0 || pressures.length !== temps.length) return null;
  if (pBarAbs < pressures[0] || pBarAbs > pressures[pressures.length - 1]) return null;
  for (let i = 1; i < pressures.length; i += 1) {
    const p1 = pressures[i];
    const p0 = pressures[i - 1];
    if (pBarAbs <= p1) {
      const t1 = temps[i];
      const t0 = temps[i - 1];
      if (p1 === p0) return t1;
      return t0 + ((pBarAbs - p0) / (p1 - p0)) * (t1 - t0);
    }
  }
  return temps[temps.length - 1];
}

/** Converts a gauge pressure (bar(g)) to absolute pressure (bar abs) at sea level. */
export function gaugeToAbsoluteBar(pBarG: number): number {
  return pBarG + 1.01325;
}
