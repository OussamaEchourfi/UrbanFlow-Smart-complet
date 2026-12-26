"use client";

import { useEffect, useState } from "react";
import { api } from "@/lib/api";
import { RequireRole } from "@/lib/auth";
import { ApiError } from "@/lib/errors";
import { formatUtcDateTime } from "@/lib/time";
import type {
  ComparisonResponse,
  ModelType,
  PageResponse,
  PredictionResponse,
  PredictionStatus,
  PredictionSummary,
} from "@/lib/types";
import { ErrorBanner } from "@/components/ErrorBanner";
import { LoadingSkeleton } from "@/components/LoadingSkeleton";

function PredictionsHistoryContent() {
  const [sensorFilter, setSensorFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState<"" | PredictionStatus>("");
  const [modelFilter, setModelFilter] = useState<"" | ModelType>("");
  const [page, setPage] = useState(0);

  const [data, setData] = useState<PageResponse<PredictionSummary> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);

  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [detailPrediction, setDetailPrediction] = useState<PredictionResponse | null>(null);
  const [detailComparison, setDetailComparison] = useState<ComparisonResponse | null>(null);
  const [detailNotice, setDetailNotice] = useState<string | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError(null);

    const parsedSensor = sensorFilter.trim() ? Number.parseInt(sensorFilter.trim(), 10) : undefined;
    const sensorId = parsedSensor !== undefined && !Number.isNaN(parsedSensor) ? parsedSensor : undefined;

    api
      .listPredictions(
        {
          sensorId,
          status: statusFilter || undefined,
          modelType: modelFilter || undefined,
          page,
          size: 20,
        },
        controller.signal
      )
      .then((res) => setData(res))
      .catch((err) => {
        if (!controller.signal.aborted) {
          setError(err);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoading(false);
        }
      });

    return () => controller.abort();
  }, [sensorFilter, statusFilter, modelFilter, page]);

  useEffect(() => {
    if (selectedId === null) {
      return;
    }
    const controller = new AbortController();
    setDetailLoading(true);
    setDetailPrediction(null);
    setDetailComparison(null);
    setDetailNotice(null);

    api
      .getPrediction(selectedId, controller.signal)
      .then(async (pred) => {
        if (controller.signal.aborted) return;
        setDetailPrediction(pred);
        if (pred.status === "FAILED") {
          setDetailNotice("Prévision en échec : aucune comparaison disponible.");
          return;
        }
        try {
          const comp = await api.getPredictionComparison(selectedId, controller.signal);
          if (!controller.signal.aborted) {
            setDetailComparison(comp);
          }
        } catch (err) {
          if (!controller.signal.aborted && err instanceof ApiError) {
            if (err.code === "OBSERVATIONS_MISSING") {
              setDetailNotice(
                "Observations réelles futures manquantes (409 OBSERVATIONS_MISSING) : comparaison indisponible."
              );
            } else {
              setDetailNotice(`Comparaison indisponible (${err.code}).`);
            }
          }
        }
      })
      .catch((err) => {
        if (!controller.signal.aborted) {
          setError(err);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setDetailLoading(false);
        }
      });

    return () => controller.abort();
  }, [selectedId]);

  const totalPages = data ? Math.max(1, Math.ceil(data.totalElements / data.size)) : 1;

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-xl font-bold text-slate-900">Historique des prévisions</h1>
          <p className="text-xs text-slate-500">
            Consultez les prévisions archivées et cliquez sur une ligne pour voir le détail et la comparaison.
          </p>
        </div>
      </div>

      {/* Filtres */}
      <div className="grid grid-cols-1 gap-3 rounded-xl border border-slate-200 bg-white p-4 shadow-sm sm:grid-cols-3">
        <div>
          <label htmlFor="filter-sensor" className="block text-xs font-semibold uppercase text-slate-600">
            Capteur (ID)
          </label>
          <input
            id="filter-sensor"
            type="number"
            min={1}
            max={50}
            placeholder="Tous (1..50)"
            value={sensorFilter}
            onChange={(e) => {
              setSensorFilter(e.target.value);
              setPage(0);
            }}
            className="mt-1 w-full rounded-lg border border-slate-300 px-3 py-1.5 text-sm focus:border-blue-600 focus:outline-none focus:ring-2 focus:ring-blue-600"
          />
        </div>

        <div>
          <label htmlFor="filter-status" className="block text-xs font-semibold uppercase text-slate-600">
            Statut
          </label>
          <select
            id="filter-status"
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value as "" | PredictionStatus);
              setPage(0);
            }}
            className="mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm focus:border-blue-600 focus:outline-none focus:ring-2 focus:ring-blue-600"
          >
            <option value="">Tous</option>
            <option value="SUCCESS">SUCCESS</option>
            <option value="FAILED">FAILED</option>
          </select>
        </div>

        <div>
          <label htmlFor="filter-model" className="block text-xs font-semibold uppercase text-slate-600">
            Modèle
          </label>
          <select
            id="filter-model"
            value={modelFilter}
            onChange={(e) => {
              setModelFilter(e.target.value as "" | ModelType);
              setPage(0);
            }}
            className="mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm focus:border-blue-600 focus:outline-none focus:ring-2 focus:ring-blue-600"
          >
            <option value="">Tous</option>
            <option value="GCN_LSTM">GCN_LSTM</option>
            <option value="LSTM">LSTM</option>
          </select>
        </div>
      </div>

      <ErrorBanner error={error} onDismiss={() => setError(null)} />

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* Tableau */}
        <div className="rounded-2xl border border-slate-200 bg-white shadow-sm lg:col-span-8">
          {loading ? (
            <div className="p-4">
              <LoadingSkeleton heightClass="h-80" label="Chargement de l'historique..." />
            </div>
          ) : (
            <>
              <div className="overflow-x-auto">
                <table className="min-w-full divide-y divide-slate-200 text-left text-xs">
                  <thead className="bg-slate-50 font-semibold text-slate-700">
                    <tr>
                      <th className="px-3 py-2.5">ID</th>
                      <th className="px-3 py-2.5">Capteur</th>
                      <th className="px-3 py-2.5">Modèle</th>
                      <th className="px-3 py-2.5">Version</th>
                      <th className="px-3 py-2.5">Référence</th>
                      <th className="px-3 py-2.5">Demandée le</th>
                      <th className="px-3 py-2.5">Lat. modèle</th>
                      <th className="px-3 py-2.5">Lat. totale</th>
                      <th className="px-3 py-2.5">Statut</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {data && data.content.length > 0 ? (
                      data.content.map((row) => {
                        const selected = selectedId === row.id;
                        return (
                          <tr
                            key={row.id}
                            onClick={() => setSelectedId(row.id)}
                            className={`cursor-pointer transition-colors hover:bg-blue-50/50 ${
                              selected ? "bg-blue-50" : ""
                            }`}
                          >
                            <td className="px-3 py-2 font-semibold text-slate-900">{row.id}</td>
                            <td className="px-3 py-2">#{row.sensorId}</td>
                            <td className="px-3 py-2 font-medium">{row.modelType}</td>
                            <td className="px-3 py-2 font-mono text-slate-600">{row.modelVersion ?? "—"}</td>
                            <td className="px-3 py-2 text-slate-600">{formatUtcDateTime(row.referenceTime)}</td>
                            <td className="px-3 py-2 text-slate-600">{formatUtcDateTime(row.requestedAt)}</td>
                            <td className="px-3 py-2 text-slate-600">
                              {row.latencyMs !== null ? `${row.latencyMs.toFixed(1)} ms` : "—"}
                            </td>
                            <td className="px-3 py-2 text-slate-600">
                              {row.totalLatencyMs !== null ? `${row.totalLatencyMs.toFixed(1)} ms` : "—"}
                            </td>
                            <td className="px-3 py-2">
                              {row.status === "SUCCESS" ? (
                                <span className="rounded bg-emerald-100 px-2 py-0.5 font-semibold text-emerald-800">
                                  SUCCESS
                                </span>
                              ) : (
                                <span className="rounded bg-red-100 px-2 py-0.5 font-semibold text-red-800">
                                  {row.errorCode || "FAILED"}
                                </span>
                              )}
                            </td>
                          </tr>
                        );
                      })
                    ) : (
                      <tr>
                        <td colSpan={9} className="px-4 py-8 text-center text-slate-500">
                          Aucune prévision ne correspond aux critères.
                        </td>
                      </tr>
                    )}
                  </tbody>
                </table>
              </div>

              {data && (
                <div className="flex items-center justify-between border-t border-slate-200 px-4 py-3 text-xs text-slate-600">
                  <span>
                    Page {data.page + 1} / {totalPages} ({data.totalElements} résultats)
                  </span>
                  <div className="flex gap-2">
                    <button
                      type="button"
                      disabled={page <= 0}
                      onClick={() => setPage((p) => Math.max(0, p - 1))}
                      className="rounded border border-slate-300 px-2.5 py-1 font-medium hover:bg-slate-50 disabled:opacity-50"
                    >
                      Précédent
                    </button>
                    <button
                      type="button"
                      disabled={page + 1 >= totalPages}
                      onClick={() => setPage((p) => p + 1)}
                      className="rounded border border-slate-300 px-2.5 py-1 font-medium hover:bg-slate-50 disabled:opacity-50"
                    >
                      Suivant
                    </button>
                  </div>
                </div>
              )}
            </>
          )}
        </div>

        {/* Volet de détail */}
        <aside className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm lg:col-span-4">
          <h2 className="text-base font-bold text-slate-900">Détail de la prévision</h2>
          {selectedId === null ? (
            <p className="mt-3 text-xs text-slate-500">
              Sélectionnez une ligne dans le tableau pour afficher les 3 valeurs prédites et la comparaison avec le réel.
            </p>
          ) : detailLoading ? (
            <div className="mt-3">
              <LoadingSkeleton heightClass="h-48" label="Chargement du détail..." />
            </div>
          ) : detailPrediction ? (
            <div className="mt-3 space-y-4 text-xs">
              <div className="rounded-lg bg-slate-50 p-3">
                <p className="font-semibold text-slate-900">
                  Prévision #{detailPrediction.id} — Capteur #{detailPrediction.sensorId} ({detailPrediction.modelType})
                </p>
                <p className="mt-1 text-slate-600">
                  Référence : {formatUtcDateTime(detailPrediction.referenceTime)}
                </p>
                <p className="text-slate-600">Demandée par : {detailPrediction.requestedBy}</p>
              </div>

              {detailPrediction.values.length > 0 && (
                <div>
                  <h3 className="mb-1.5 font-semibold text-slate-800">Valeurs prédites</h3>
                  <table className="w-full divide-y divide-slate-200 rounded border border-slate-200">
                    <thead className="bg-slate-50 text-slate-700">
                      <tr>
                        <th className="px-2 py-1.5">Horizon</th>
                        <th className="px-2 py-1.5">Prédit</th>
                        <th className="px-2 py-1.5">Observé</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {detailPrediction.values.map((val) => {
                        const match = detailComparison?.points.find(
                          (pt) => pt.targetTime === val.targetTime
                        );
                        return (
                          <tr key={val.stepIndex}>
                            <td className="px-2 py-1.5">+{val.minutesAhead} min</td>
                            <td className="px-2 py-1.5 font-semibold text-blue-700">
                              {val.speed.toFixed(3)}
                            </td>
                            <td className="px-2 py-1.5 text-slate-800">
                              {match ? match.observed.toFixed(3) : "—"}
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              )}

              {detailComparison && (
                <div className="rounded-lg border border-emerald-200 bg-emerald-50 p-3 text-emerald-900">
                  <p className="font-semibold">Métriques de comparaison (3 points)</p>
                  <p className="mt-1">
                    MAE : <span className="font-bold">{detailComparison.mae.toFixed(3)}</span> — RMSE :{" "}
                    <span className="font-bold">{detailComparison.rmse.toFixed(3)}</span>
                  </p>
                </div>
              )}

              {detailNotice && (
                <div className="rounded-lg border border-amber-200 bg-amber-50 p-3 text-amber-900">
                  {detailNotice}
                </div>
              )}
            </div>
          ) : null}
        </aside>
      </div>
    </div>
  );
}

export default function PredictionsPage() {
  return (
    <RequireRole roles={["ANALYSTE", "ADMIN"]}>
      <PredictionsHistoryContent />
    </RequireRole>
  );
}
