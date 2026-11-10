import { ApiError } from './http';

/**
 * Käsin kirjoitetut validoijat (ei zod-riippuvuutta).
 * Kaikki virheet heitetään ApiError(400, 'validation_error', details).
 */

export const MAX_SAMPLES_PER_BATCH = 500;
export const MAX_SAMPLE_AGE_MS = 7 * 24 * 60 * 60 * 1000;
export const MAX_SAMPLE_FUTURE_MS = 60 * 60 * 1000;

export const SUPPORTED_REFRIGERANTS = ['R410A', 'R32', 'R407C', 'R134a', 'R290'] as const;

export const REFRIGERANT_FIELDS = [
  'pLowBarG',
  'pHighBarG',
  'tSuctionC',
  'tDischargeC',
  'tLiquidC',
] as const;

export const ELECTRICAL_FIELDS = [
  'powerKw',
  'voltageL1',
  'voltageL2',
  'voltageL3',
  'currentL1',
  'currentL2',
  'currentL3',
  'powerFactorL1',
  'powerFactorL2',
  'powerFactorL3',
  'totalPowerKw',
] as const;

export const CALCULATED_FIELDS = [
  'coolingCapacityKw',
  'cop',
  'superheatK',
  'subcoolingK',
  'massFlowKgS',
] as const;

export const EN12900_COEFFICIENT_COUNT = 10;

export type NumericRecord = Record<string, number | null>;

export interface SampleInput {
  recordedAt: string;
  refrigerant: NumericRecord;
  electrical: NumericRecord;
  calculated: NumericRecord;
  flags: string[];
}

export interface SiteInput {
  name: string;
  customer: string | null;
  refrigerant: string | null;
  notes: string | null;
}

export interface SessionInput {
  siteId: string;
  name: string | null;
}

export interface CompressorInput {
  manufacturer: string;
  model: string;
  refrigerant: string;
  displacementM3h: number | null;
  nominalMassFlowKgh: number | null;
  ratedTeC: number | null;
  ratedTcC: number | null;
  powerCoefficients: number[] | null;
  capacityCoefficients: number[] | null;
  massFlowCoefficients: number[] | null;
}

function fail(details: string): never {
  throw ApiError.validation(details);
}

export function asObject(value: unknown, label: string): Record<string, unknown> {
  if (typeof value !== 'object' || value === null || Array.isArray(value)) {
    fail(`${label} täytyy olla JSON-objekti`);
  }
  return value as Record<string, unknown>;
}

export function requireString(
  source: Record<string, unknown>,
  field: string,
  maxLength = 500,
): string {
  const value = source[field];
  if (typeof value !== 'string') {
    fail(`kenttä "${field}" on pakollinen ja sen on oltava merkkijono`);
  }
  const trimmed = value.trim();
  if (trimmed.length === 0) {
    fail(`kenttä "${field}" ei voi olla tyhjä`);
  }
  if (trimmed.length > maxLength) {
    fail(`kenttä "${field}" on liian pitkä (max ${maxLength})`);
  }
  return trimmed;
}

export function optionalString(
  source: Record<string, unknown>,
  field: string,
  maxLength = 2000,
): string | null {
  const value = source[field];
  if (value === undefined || value === null) {
    return null;
  }
  if (typeof value !== 'string') {
    fail(`kenttä "${field}" on oltava merkkijono`);
  }
  const trimmed = value.trim();
  if (trimmed.length === 0) {
    return null;
  }
  if (trimmed.length > maxLength) {
    fail(`kenttä "${field}" on liian pitkä (max ${maxLength})`);
  }
  return trimmed;
}

export function optionalNumber(source: Record<string, unknown>, field: string): number | null {
  const value = source[field];
  if (value === undefined || value === null) {
    return null;
  }
  if (typeof value !== 'number' || !Number.isFinite(value)) {
    fail(`kenttä "${field}" on oltava luku`);
  }
  return value;
}

export function optionalPositiveNumber(source: Record<string, unknown>, field: string): number | null {
  const value = optionalNumber(source, field);
  if (value !== null && value <= 0) {
    fail(`kenttä "${field}" on oltava suurempi kuin nolla`);
  }
  return value;
}

export function parseIsoDate(value: unknown, field: string): Date {
  if (typeof value !== 'string' || value.trim().length === 0) {
    fail(`kenttä "${field}" on pakollinen ISO-8601-aikaleima`);
  }
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) {
    fail(`kenttä "${field}" ei ole validi ISO-8601-aikaleima`);
  }
  return parsed;
}

export function normalizeNumberObject(
  source: Record<string, unknown>,
  fields: readonly string[],
  label: string,
): NumericRecord {
  const result: NumericRecord = {};
  for (const field of fields) {
    const value = source[field];
    if (value === undefined || value === null) {
      result[field] = null;
      continue;
    }
    if (typeof value !== 'number' || !Number.isFinite(value)) {
      fail(`kenttä "${label}.${field}" on oltava luku`);
    }
    result[field] = value;
  }
  return result;
}

export function parseLoginBody(body: unknown): { email: string; password: string } {
  const source = asObject(body, 'body');
  const email = requireString(source, 'email', 320).toLowerCase();
  const password = source.password;
  if (typeof password !== 'string' || password.length === 0) {
    fail('kenttä "password" on pakollinen');
  }
  if (password.length > 512) {
    fail('kenttä "password" on liian pitkä');
  }
  return { email, password };
}

export function parseSiteBody(body: unknown): SiteInput {
  const source = asObject(body, 'body');
  return {
    name: requireString(source, 'name', 200),
    customer: optionalString(source, 'customer', 200),
    refrigerant: optionalString(source, 'refrigerant', 50),
    notes: optionalString(source, 'notes', 2000),
  };
}

export function parseSitePatchBody(body: unknown): Partial<SiteInput> {
  const source = asObject(body, 'body');
  const patch: Partial<SiteInput> = {};
  if (source.name !== undefined) {
    patch.name = requireString(source, 'name', 200);
  }
  if (source.customer !== undefined) {
    patch.customer = optionalString(source, 'customer', 200);
  }
  if (source.refrigerant !== undefined) {
    patch.refrigerant = optionalString(source, 'refrigerant', 50);
  }
  if (source.notes !== undefined) {
    patch.notes = optionalString(source, 'notes', 2000);
  }
  if (Object.keys(patch).length === 0) {
    fail('päivityksessä on oltava vähintään yksi kenttä');
  }
  return patch;
}

export function parseSessionBody(body: unknown): SessionInput {
  const source = asObject(body, 'body');
  return {
    siteId: requireString(source, 'siteId', 64),
    name: optionalString(source, 'name', 200),
  };
}

export function parseSessionPatchBody(body: unknown): {
  name?: string | null;
  endedAt?: string | null;
  status?: 'active' | 'finished';
} {
  const source = asObject(body, 'body');
  const patch: {
    name?: string | null;
    endedAt?: string | null;
    status?: 'active' | 'finished';
  } = {};

  if (source.name !== undefined) {
    patch.name = optionalString(source, 'name', 200);
  }
  if (source.endedAt !== undefined && source.endedAt !== null) {
    const date = parseIsoDate(source.endedAt, 'endedAt');
    patch.endedAt = date.toISOString();
  } else if (source.endedAt === null) {
    patch.endedAt = null;
  }
  if (source.status !== undefined && source.status !== null) {
    if (source.status !== 'active' && source.status !== 'finished') {
      fail('kenttä "status" on oltava "active" tai "finished"');
    }
    patch.status = source.status;
  }
  if (Object.keys(patch).length === 0) {
    fail('päivityksessä on oltava vähintään yksi kenttä');
  }
  return patch;
}

export function parseSampleBatch(body: unknown, now = Date.now()): SampleInput[] {
  const source = asObject(body, 'body');
  const rawSamples = source.samples;
  if (!Array.isArray(rawSamples)) {
    fail('kenttä "samples" on oltava taulukko');
  }
  if (rawSamples.length === 0) {
    fail('kenttä "samples" ei voi olla tyhjä');
  }
  if (rawSamples.length > MAX_SAMPLES_PER_BATCH) {
    fail(`näytteitä saa olla enintään ${MAX_SAMPLES_PER_BATCH} kerralla`);
  }

  return rawSamples.map((raw, index) => {
    const sample = asObject(raw, `samples[${index}]`);
    const recordedAt = parseIsoDate(sample.recordedAt, `samples[${index}].recordedAt`);
    const timestamp = recordedAt.getTime();

    if (timestamp < now - MAX_SAMPLE_AGE_MS) {
      fail(`samples[${index}].recordedAt on yli 7 päivää vanha`);
    }
    if (timestamp > now + MAX_SAMPLE_FUTURE_MS) {
      fail(`samples[${index}].recordedAt on yli 1 tunnin päässä tulevaisuudessa`);
    }

    const refrigerantSource =
      sample.refrigerant === undefined || sample.refrigerant === null
        ? {}
        : asObject(sample.refrigerant, `samples[${index}].refrigerant`);
    const electricalSource =
      sample.electrical === undefined || sample.electrical === null
        ? {}
        : asObject(sample.electrical, `samples[${index}].electrical`);
    const calculatedSource =
      sample.calculated === undefined || sample.calculated === null
        ? {}
        : asObject(sample.calculated, `samples[${index}].calculated`);

    let flags: string[] = [];
    if (sample.flags !== undefined && sample.flags !== null) {
      if (!Array.isArray(sample.flags)) {
        fail(`samples[${index}].flags on oltava taulukko`);
      }
      flags = sample.flags.map((flag) => {
        if (typeof flag !== 'string') {
          fail(`samples[${index}].flags sisältää ei-merkkijonoja`);
        }
        return flag;
      });
    }

    return {
      recordedAt: recordedAt.toISOString(),
      refrigerant: normalizeNumberObject(
        refrigerantSource,
        REFRIGERANT_FIELDS,
        `samples[${index}].refrigerant`,
      ),
      electrical: normalizeNumberObject(
        electricalSource,
        ELECTRICAL_FIELDS,
        `samples[${index}].electrical`,
      ),
      calculated: normalizeNumberObject(
        calculatedSource,
        CALCULATED_FIELDS,
        `samples[${index}].calculated`,
      ),
      flags,
    };
  });
}

export function parseCoefficientArray(
  source: Record<string, unknown>,
  field: string,
): number[] | null {
  const value = source[field];
  if (value === undefined || value === null) {
    return null;
  }
  if (!Array.isArray(value)) {
    fail(`kenttä "${field}" on oltava taulukko`);
  }
  if (value.length !== EN12900_COEFFICIENT_COUNT) {
    fail(
      `kenttä "${field}" on oltava taulukko, jossa on täsmälleen ${EN12900_COEFFICIENT_COUNT} lukua (EN12900)`,
    );
  }
  return value.map((entry) => {
    if (typeof entry !== 'number' || !Number.isFinite(entry)) {
      fail(`kenttä "${field}" sisältää kelvottomia lukuja`);
    }
    return entry;
  });
}

export function parseCompressorBody(body: unknown): CompressorInput {
  const source = asObject(body, 'body');
  const refrigerantRaw = requireString(source, 'refrigerant', 20);
  const refrigerant = SUPPORTED_REFRIGERANTS.find(
    (candidate) => candidate.toLowerCase() === refrigerantRaw.toLowerCase(),
  );
  if (!refrigerant) {
    fail(
      `kenttä "refrigerant" on oltava yksi seuraavista: ${SUPPORTED_REFRIGERANTS.join(', ')}`,
    );
  }

  return {
    manufacturer: requireString(source, 'manufacturer', 120),
    model: requireString(source, 'model', 120),
    refrigerant,
    displacementM3h: optionalPositiveNumber(source, 'displacementM3h'),
    nominalMassFlowKgh: optionalPositiveNumber(source, 'nominalMassFlowKgh'),
    ratedTeC: optionalNumber(source, 'ratedTeC'),
    ratedTcC: optionalNumber(source, 'ratedTcC'),
    powerCoefficients: parseCoefficientArray(source, 'powerCoefficients'),
    capacityCoefficients: parseCoefficientArray(source, 'capacityCoefficients'),
    massFlowCoefficients: parseCoefficientArray(source, 'massFlowCoefficients'),
  };
}
