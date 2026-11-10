import { ApiError, jsonResponse } from '../http';
import { readJsonBody, requireRole, type AuthContext } from '../context';
import { parseCompressorBody, SUPPORTED_REFRIGERANTS } from '../validate';

/**
 * Kompressoritietokanta.
 *
 * HUOM: tämä on JAETTUA referenssitietoa – taulussa ei ole company_id-saraketta
 * eikä sitä ole tarkoituksella. Kyselyt tehdään `sharedReferenceQuery()`-apulla,
 * joka sallii vain taulun `compressors`. Kirjoitusoikeus on rooleilla
 * owner | technician; viewer saa vain lukea.
 */

interface CompressorRow {
  id: string;
  manufacturer: string;
  model: string;
  refrigerant: string;
  displacement_m3h: number | null;
  nominal_mass_flow_kgh: number | null;
  rated_te_c: number | null;
  rated_tc_c: number | null;
  power_coefficients: string | null;
  capacity_coefficients: string | null;
  mass_flow_coefficients: string | null;
}

const COMPRESSOR_COLUMNS =
  'id, manufacturer, model, refrigerant, displacement_m3h, nominal_mass_flow_kgh, ' +
  'rated_te_c, rated_tc_c, power_coefficients, capacity_coefficients, mass_flow_coefficients';

function parseCoefficients(value: string | null): number[] | null {
  if (value === null) {
    return null;
  }
  try {
    const parsed = JSON.parse(value) as unknown;
    if (!Array.isArray(parsed)) {
      return null;
    }
    return parsed.map((entry) => Number(entry));
  } catch {
    return null;
  }
}

function toCompressorJson(row: CompressorRow) {
  return {
    id: row.id,
    manufacturer: row.manufacturer,
    model: row.model,
    refrigerant: row.refrigerant,
    displacementM3h: row.displacement_m3h,
    nominalMassFlowKgh: row.nominal_mass_flow_kgh,
    ratedTeC: row.rated_te_c,
    ratedTcC: row.rated_tc_c,
    powerCoefficients: parseCoefficients(row.power_coefficients),
    capacityCoefficients: parseCoefficients(row.capacity_coefficients),
    massFlowCoefficients: parseCoefficients(row.mass_flow_coefficients),
  };
}

function escapeLike(value: string): string {
  return value.replace(/[\\%_]/g, (character) => `\\${character}`);
}

/**
 * GET /api/compressors?q=<hakusana>&refrigerant=<kylmäaine>
 */
export async function handleListCompressors(context: AuthContext, url: URL): Promise<Response> {
  const params: unknown[] = [];
  const filters: string[] = [];

  const q = url.searchParams.get('q');
  if (q !== null && q.trim().length > 0) {
    const pattern = `%${escapeLike(q.trim())}%`;
    filters.push("(manufacturer LIKE ? ESCAPE '\\' OR model LIKE ? ESCAPE '\\')");
    params.push(pattern, pattern);
  }

  const refrigerant = url.searchParams.get('refrigerant');
  if (refrigerant !== null && refrigerant.trim().length > 0) {
    const canonical = SUPPORTED_REFRIGERANTS.find(
      (candidate) => candidate.toLowerCase() === refrigerant.trim().toLowerCase(),
    );
    if (!canonical) {
      return jsonResponse({ compressors: [] }, 200);
    }
    filters.push('refrigerant = ?');
    params.push(canonical);
  }

  const where = filters.length > 0 ? `WHERE ${filters.join(' AND ')}` : '';
  const rows = await context.shared.sharedReferenceAll<CompressorRow>(
    `SELECT ${COMPRESSOR_COLUMNS} FROM compressors ${where} ORDER BY manufacturer ASC, model ASC`,
    params,
  );
  return jsonResponse({ compressors: rows.map(toCompressorJson) }, 200);
}

/**
 * POST /api/compressors – lisää kompressori (owner | technician).
 */
export async function handleCreateCompressor(
  context: AuthContext,
  request: Request,
): Promise<Response> {
  requireRole(context, ['owner', 'technician']);
  const input = parseCompressorBody(await readJsonBody(request));

  const existing = await context.shared.sharedReferenceFirst<{ id: string }>(
    'SELECT id FROM compressors WHERE manufacturer = ? AND model = ? AND refrigerant = ? LIMIT 1',
    [input.manufacturer, input.model, input.refrigerant],
  );
  if (existing) {
    throw ApiError.conflict('duplicate_compressor');
  }

  const id = crypto.randomUUID();
  const createdAt = new Date().toISOString();

  try {
    await context.shared.sharedReferenceRun(
      `INSERT INTO compressors (id, manufacturer, model, refrigerant, displacement_m3h,
                                nominal_mass_flow_kgh, rated_te_c, rated_tc_c,
                                power_coefficients, capacity_coefficients, mass_flow_coefficients,
                                created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      [
        id,
        input.manufacturer,
        input.model,
        input.refrigerant,
        input.displacementM3h,
        input.nominalMassFlowKgh,
        input.ratedTeC,
        input.ratedTcC,
        input.powerCoefficients === null ? null : JSON.stringify(input.powerCoefficients),
        input.capacityCoefficients === null ? null : JSON.stringify(input.capacityCoefficients),
        input.massFlowCoefficients === null ? null : JSON.stringify(input.massFlowCoefficients),
        createdAt,
      ],
    );
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    if (message.includes('UNIQUE') || message.includes('constraint')) {
      throw ApiError.conflict('duplicate_compressor');
    }
    throw error;
  }

  return jsonResponse(
    {
      compressor: {
        id,
        manufacturer: input.manufacturer,
        model: input.model,
        refrigerant: input.refrigerant,
        displacementM3h: input.displacementM3h,
        nominalMassFlowKgh: input.nominalMassFlowKgh,
        ratedTeC: input.ratedTeC,
        ratedTcC: input.ratedTcC,
        powerCoefficients: input.powerCoefficients,
        capacityCoefficients: input.capacityCoefficients,
        massFlowCoefficients: input.massFlowCoefficients,
      },
    },
    201,
  );
}
