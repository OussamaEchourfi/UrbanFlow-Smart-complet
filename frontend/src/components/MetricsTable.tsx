"use client";

import type { ComparisonResponse, PredictionResponse } from "@/lib/types";

export interface ModelMetricRow {
  key: string;
  label: string;
  predictionId: number | null;
  modelVersion: string;
  mae: number | null;
  rmse: number | null;
  latencyMs: number | null;
  totalLatencyMs: number | null;
}

interface MetricsTableProps {
  gcnLstm: { prediction: PredictionResponse; comparison: ComparisonResponse | null } | null;
  lstm: { prediction: PredictionResponse; comparison: ComparisonResponse | null } | null;
  persistence: { mae: number | null; rmse: number | null } | null;
  missingObservationsNotice: boolean;
}

export function MetricsTable({
  gcnLstm,
  lstm,
  persistence,
  missingObservationsNotice,
}: MetricsTableProps) {
  const rows: ModelMetricRow[] = [];

  if (gcnLstm) {
    rows.push({
      key: "GCN_LSTM",
      label: "GCN-LSTM",
      predictionId: gcnLstm.prediction.id,
      modelVersion: gcnLstm.prediction.modelVersion ?? "—",
      mae: gcnLstm.comparison?.mae ?? null,
      rmse: gcnLstm.comparison?.rmse ?? null,
      latencyMs: gcnLstm.prediction.latencyMs,
      totalLatencyMs: gcnLstm.prediction.totalLatencyMs,
    });
  }

  if (lstm) {
    rows.push({
      key: "LSTM",
      label: "LSTM",
      predictionId: lstm.prediction.id,
      modelVersion: lstm.prediction.modelVersion ?? "—",
      mae: lstm.comparison?.mae ?? null,
      rmse: lstm.comparison?.rmse ?? null,
      latencyMs: lstm.prediction.latencyMs,
      totalLatencyMs: lstm.prediction.totalLatencyMs,
    });
  }

  if (persistence) {
    rows.push({
      key: "PERSISTENCE",
      label: "Persistance",
      predictionId: null,
      modelVersion: "Référence naïve",
      mae: persistence.mae,
      rmse: persistence.rmse,
      latencyMs: null,
      totalLatencyMs: null,
    });
  }

  const numericMaes = rows.map((r) => r.mae).filter((v): v is number => v !== null && !Number.isNaN(v));
  const bestMae = numericMaes.length > 0 ? Math.min(...numericMaes) : null;

  return (
    <div className="space-y-2">
      {missingObservationsNotice && (
        <div
          role="status"
          className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-900"
        >
          Les observations futures (+5, +10, +15 min) ne sont pas disponibles à cet instant : la prévision est affichée sans calcul d&apos;erreur MAE/RMSE.
        </div>
      )}

      <div className="overflow-x-auto rounded-lg border border-slate-200">
        <table className="min-w-full divide-y divide-slate-200 text-left text-xs">
          <thead className="bg-slate-50 font-semibold text-slate-700">
            <tr>
              <th className="px-3 py-2">Modèle</th>
              <th className="px-3 py-2">ID</th>
              <th className="px-3 py-2">Version</th>
              <th className="px-3 py-2">MAE</th>
              <th className="px-3 py-2">RMSE</th>
              <th className="px-3 py-2">Latence modèle</th>
              <th className="px-3 py-2">Latence totale</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100 bg-white">
            {rows.map((row) => {
              const isBest =
                bestMae !== null && row.mae !== null && Math.abs(row.mae - bestMae) < 1e-9;
              return (
                <tr key={row.key} className={isBest ? "bg-emerald-50/70" : undefined}>
                  <td className="px-3 py-2 font-semibold text-slate-900">
                    {row.label}
                    {isBest && (
                      <span className="ml-2 rounded bg-emerald-100 px-1.5 py-0.5 text-[10px] font-semibold text-emerald-800">
                        Meilleur MAE
                      </span>
                    )}
                  </td>
                  <td className="px-3 py-2 text-slate-600">{row.predictionId ?? "—"}</td>
                  <td className="px-3 py-2 font-mono text-slate-600">{row.modelVersion}</td>
                  <td className={`px-3 py-2 font-semibold ${isBest ? "text-emerald-800" : "text-slate-900"}`}>
                    {row.mae !== null ? row.mae.toFixed(3) : "—"}
                  </td>
                  <td className="px-3 py-2 text-slate-800">
                    {row.rmse !== null ? row.rmse.toFixed(3) : "—"}
                  </td>
                  <td className="px-3 py-2 text-slate-600">
                    {row.latencyMs !== null ? `${row.latencyMs.toFixed(1)} ms` : "—"}
                  </td>
                  <td className="px-3 py-2 text-slate-600">
                    {row.totalLatencyMs !== null ? `${row.totalLatencyMs.toFixed(1)} ms` : "—"}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>

      <p className="text-[11px] text-slate-500">
        Une comparaison sur un seul instant (3 points) n&apos;est pas statistiquement significative ; l&apos;évaluation complète sur le jeu de test figure dans le rapport d&apos;entraînement.
      </p>
    </div>
  );
}
