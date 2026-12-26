"use client";

import type { ModelChoice } from "@/lib/types";

interface ModelSelectorProps {
  value: ModelChoice;
  onChange: (value: ModelChoice) => void;
  disabled?: boolean;
}

const OPTIONS: { value: ModelChoice; label: string }[] = [
  { value: "GCN_LSTM", label: "GCN-LSTM" },
  { value: "LSTM", label: "LSTM" },
  { value: "BOTH", label: "Comparer les deux" },
];

export function ModelSelector({ value, onChange, disabled = false }: ModelSelectorProps) {
  return (
    <fieldset disabled={disabled}>
      <legend className="block text-xs font-semibold uppercase tracking-wide text-slate-600">
        Modèle de prévision
      </legend>
      <div className="mt-1.5 grid grid-cols-3 gap-2">
        {OPTIONS.map((opt) => {
          const active = value === opt.value;
          return (
            <button
              key={opt.value}
              type="button"
              onClick={() => onChange(opt.value)}
              aria-pressed={active}
              className={`rounded-lg border px-2.5 py-2 text-xs font-semibold transition-colors focus:outline-none focus:ring-2 focus:ring-blue-600 ${
                active
                  ? "border-blue-600 bg-blue-600 text-white shadow-sm"
                  : "border-slate-300 bg-white text-slate-700 hover:bg-slate-50"
              }`}
            >
              {opt.label}
            </button>
          );
        })}
      </div>
    </fieldset>
  );
}
