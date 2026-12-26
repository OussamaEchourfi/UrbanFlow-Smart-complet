export const STEP_MINUTES = 5;
export const STEP_MS = STEP_MINUTES * 60 * 1000;
export const SYNTHETIC_ORIGIN_ISO = "2012-05-01T00:00:00Z";
export const SYNTHETIC_ORIGIN_MS = Date.parse(SYNTHETIC_ORIGIN_ISO);

export const MIN_REFERENCE_INDEX = 47;
export const TEST_ZONE_START_INDEX = 10771;
export const DEFAULT_TEST_REFERENCE_INDEX = 10818; // 10771 + 47 -> 2012-06-07T13:30:00Z

export function indexToInstant(index: number): string {
  if (!Number.isInteger(index) || index < 0) {
    throw new RangeError("L'indice temporel doit être un entier positif ou nul.");
  }
  return new Date(SYNTHETIC_ORIGIN_MS + index * STEP_MS).toISOString().replace(".000Z", "Z");
}

export function instantToIndex(isoOrDate: string | Date): number {
  const ms = typeof isoOrDate === "string" ? Date.parse(isoOrDate) : isoOrDate.getTime();
  if (Number.isNaN(ms)) {
    throw new RangeError("Horodatage invalide.");
  }
  const diff = ms - SYNTHETIC_ORIGIN_MS;
  if (diff < 0 || diff % STEP_MS !== 0) {
    throw new RangeError("L'horodatage n'est pas aligné sur un pas de 5 minutes depuis l'origine.");
  }
  return diff / STEP_MS;
}

export function isAlignedTo5Min(isoOrDate: string | Date): boolean {
  const ms = typeof isoOrDate === "string" ? Date.parse(isoOrDate) : isoOrDate.getTime();
  if (Number.isNaN(ms)) {
    return false;
  }
  return (ms - SYNTHETIC_ORIGIN_MS) % STEP_MS === 0;
}

export function alignTo5Min(isoOrDate: string | Date): string {
  const ms = typeof isoOrDate === "string" ? Date.parse(isoOrDate) : isoOrDate.getTime();
  if (Number.isNaN(ms)) {
    throw new RangeError("Horodatage invalide.");
  }
  const rounded = Math.round((ms - SYNTHETIC_ORIGIN_MS) / STEP_MS) * STEP_MS + SYNTHETIC_ORIGIN_MS;
  return new Date(rounded).toISOString().replace(".000Z", "Z");
}

export function addMinutes(iso: string, minutes: number): string {
  const ms = Date.parse(iso);
  if (Number.isNaN(ms)) {
    throw new RangeError("Horodatage invalide.");
  }
  return new Date(ms + minutes * 60 * 1000).toISOString().replace(".000Z", "Z");
}

export function formatUtcDateTime(iso: string | null | undefined): string {
  if (!iso) {
    return "—";
  }
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) {
    return iso;
  }
  const dd = String(d.getUTCDate()).padStart(2, "0");
  const mm = String(d.getUTCMonth() + 1).padStart(2, "0");
  const yyyy = d.getUTCFullYear();
  const hh = String(d.getUTCHours()).padStart(2, "0");
  const min = String(d.getUTCMinutes()).padStart(2, "0");
  return `${dd}/${mm}/${yyyy} ${hh}:${min} UTC`;
}

export function formatUtcShort(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) {
    return iso;
  }
  const hh = String(d.getUTCHours()).padStart(2, "0");
  const min = String(d.getUTCMinutes()).padStart(2, "0");
  return `${hh}:${min}`;
}

export function toDatetimeLocalUtc(iso: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) {
    return "2012-06-07T13:30";
  }
  return d.toISOString().slice(0, 16);
}

export function fromDatetimeLocalUtc(value: string): string | null {
  if (!value || !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2})?$/.test(value.trim())) {
    return null;
  }
  const normalized = value.trim().length === 16 ? `${value.trim()}:00Z` : `${value.trim()}Z`;
  const ms = Date.parse(normalized);
  if (Number.isNaN(ms)) {
    return null;
  }
  return new Date(ms).toISOString().replace(".000Z", "Z");
}

export function getReferenceBounds(maxTimestampIso?: string | null): {
  minIso: string;
  maxIso: string;
  maxComparisonIso: string;
} {
  const minIso = indexToInstant(MIN_REFERENCE_INDEX);
  const fallbackMax = indexToInstant(12671);
  const rawMax = maxTimestampIso && !Number.isNaN(Date.parse(maxTimestampIso)) ? maxTimestampIso : fallbackMax;
  const maxIso = alignTo5Min(rawMax);
  const maxComparisonIso = addMinutes(maxIso, -15);
  return { minIso, maxIso, maxComparisonIso };
}
