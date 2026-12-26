"use client";

import {
  addMinutes,
  alignTo5Min,
  DEFAULT_TEST_REFERENCE_INDEX,
  formatUtcDateTime,
  fromDatetimeLocalUtc,
  indexToInstant,
  TEST_ZONE_START_INDEX,
  toDatetimeLocalUtc,
} from "@/lib/time";

interface ReferenceTimePickerProps {
  valueIso: string;
  minIso: string;
  maxIso: string;
  onChange: (nextIso: string) => void;
  disabled?: boolean;
}

export function ReferenceTimePicker({
  valueIso,
  minIso,
  maxIso,
  onChange,
  disabled = false,
}: ReferenceTimePickerProps) {
  const minMs = Date.parse(minIso);
  const maxMs = Date.parse(maxIso);
  const currentMs = Date.parse(valueIso);
  const outOfBounds = Number.isNaN(currentMs) || currentMs < minMs || currentMs > maxMs;

  const clampAndEmit = (candidateIso: string) => {
    const aligned = alignTo5Min(candidateIso);
    const ms = Date.parse(aligned);
    if (ms < minMs) {
      onChange(minIso);
    } else if (ms > maxMs) {
      onChange(maxIso);
    } else {
      onChange(aligned);
    }
  };

  const handleTestZoneStart = () => {
    onChange(indexToInstant(DEFAULT_TEST_REFERENCE_INDEX));
  };

  const handleRandomTestInstant = () => {
    const maxIndex = Math.floor((maxMs - Date.parse("2012-05-01T00:00:00Z")) / (5 * 60 * 1000));
    const minTestRef = TEST_ZONE_START_INDEX + 47;
    const upper = Math.max(minTestRef, maxIndex - 3);
    const randIndex = minTestRef + Math.floor(Math.random() * (upper - minTestRef + 1));
    onChange(indexToInstant(randIndex));
  };

  return (
    <div>
      <div className="flex items-center justify-between gap-2">
        <label
          htmlFor="reference-time-input"
          className="block text-xs font-semibold uppercase tracking-wide text-slate-600"
        >
          Instant de référence (UTC, pas de 5 min)
        </label>
        <span className="text-[11px] font-medium text-slate-500">{formatUtcDateTime(valueIso)}</span>
      </div>

      <div className="mt-1.5 flex items-center gap-2">
        <button
          type="button"
          disabled={disabled || currentMs <= minMs}
          onClick={() => clampAndEmit(addMinutes(valueIso, -5))}
          aria-label="Reculer de 5 minutes"
          className="rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50 focus:outline-none focus:ring-2 focus:ring-blue-600 disabled:opacity-50"
        >
          -5 min
        </button>

        <input
          id="reference-time-input"
          type="datetime-local"
          step={300}
          disabled={disabled}
          aria-label="Instant de référence UTC"
          value={toDatetimeLocalUtc(valueIso)}
          min={toDatetimeLocalUtc(minIso)}
          max={toDatetimeLocalUtc(maxIso)}
          onChange={(e) => {
            const parsed = fromDatetimeLocalUtc(e.target.value);
            if (parsed) {
              clampAndEmit(parsed);
            }
          }}
          className="w-full rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm text-slate-900 shadow-sm focus:border-blue-600 focus:outline-none focus:ring-2 focus:ring-blue-600 disabled:bg-slate-100"
        />

        <button
          type="button"
          disabled={disabled || currentMs >= maxMs}
          onClick={() => clampAndEmit(addMinutes(valueIso, 5))}
          aria-label="Avancer de 5 minutes"
          className="rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50 focus:outline-none focus:ring-2 focus:ring-blue-600 disabled:opacity-50"
        >
          +5 min
        </button>
      </div>

      <div className="mt-2 flex flex-wrap gap-2">
        <button
          type="button"
          disabled={disabled}
          onClick={handleTestZoneStart}
          className="rounded-md border border-slate-300 bg-slate-50 px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-100 focus:outline-none focus:ring-2 focus:ring-blue-600"
        >
          Début de la zone de test
        </button>
        <button
          type="button"
          disabled={disabled}
          onClick={handleRandomTestInstant}
          className="rounded-md border border-slate-300 bg-slate-50 px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-100 focus:outline-none focus:ring-2 focus:ring-blue-600"
        >
          Instant aléatoire
        </button>
      </div>

      {outOfBounds && (
        <p className="mt-1.5 text-xs font-medium text-red-700">
          L&apos;instant doit être compris entre {formatUtcDateTime(minIso)} et {formatUtcDateTime(maxIso)}.
        </p>
      )}
    </div>
  );
}
