"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { api } from "@/lib/api";
import { RequireRole } from "@/lib/auth";
import { ApiError } from "@/lib/errors";
import { computeMae, computePersistencePredictions, computeRmse } from "@/lib/metrics";
import {
  addMinutes,
  DEFAULT_TEST_REFERENCE_INDEX,
  getReferenceBounds,
  indexToInstant,
} from "@/lib/time";
import type {
  ComparisonPoint,
  ComparisonResponse,
  GraphResponse,
  ModelChoice,
  ModelType,
  ObservationItem,
  ObservationSummary,
  PredictionResponse,
} from "@/lib/types";
import { ErrorBanner } from "@/components/ErrorBanner";
import { ForecastChart } from "@/components/ForecastChart";
import { LoadingSkeleton } from "@/components/LoadingSkeleton";
import { MetricsTable } from "@/components/MetricsTable";
import { ModelSelector } from "@/components/ModelSelector";
import { NetworkGraph } from "@/components/NetworkGraph";
import { ReferenceTimePicker } from "@/components/ReferenceTimePicker";
import { SensorPicker } from "@/components/SensorPicker";

interface ModelRunResult {
  prediction: PredictionResponse;
  comparison: ComparisonResponse | null;
}

function DashboardContent() {
  const [graph, setGraph] = useState<GraphResponse | null>(null);
  const [summary, setSummary] = useState<ObservationSummary | null>(null);
  const [loadingInit, setLoadingInit] = useState(true);
  const [initError, setInitError] = useState<unknown>(null);

  const [selectedSensorId, setSelectedSensorId] = useState<number | null>(1);
  const [referenceTime, setReferenceTime] = useState<string>(() =>
    indexToInstant(DEFAULT_TEST_REFERENCE_INDEX)
  );
  const [modelChoice, setModelChoice] = useState<ModelChoice>("GCN_LSTM");

  const [windowSpeeds, setWindowSpeeds] = useState<Map<number, number>>(new Map());
  const [historyObs, setHistoryObs] = useState<ObservationItem[]>([]);
  const [loadingContext, setLoadingContext] = useState(false);

  const [runningForecast, setRunningForecast] = useState(false);
  const [forecastError, setForecastError] = useState<unknown>(null);
  const [gcnResult, setGcnResult] = useState<ModelRunResult | null>(null);
  const [lstmResult, setLstmResult] = useState<ModelRunResult | null>(null);
  const [missingObservationsNotice, setMissingObservationsNotice] = useState(false);

  const contextAbortRef = useRef<AbortController | null>(null);
  const forecastAbortRef = useRef<AbortController | null>(null);

  const bounds = useMemo(() => getReferenceBounds(summary?.maxTimestamp), [summary?.maxTimestamp]);

  // Chargement initial unique du graphe et du résumé des observations
  useEffect(() => {
    const controller = new AbortController();
    setLoadingInit(true);
    setInitError(null);

    Promise.all([
      api.getGraph(controller.signal),
      api.getObservationsSummary(controller.signal),
    ])
      .then(([graphResp, summaryResp]) => {
        setGraph(graphResp);
        setSummary(summaryResp);
        if (graphResp.sensors.length > 0) {
          setSelectedSensorId((prev) =>
            prev !== null && graphResp.sensors.some((s) => s.id === prev)
              ? prev
              : graphResp.sensors[0].id
          );
        }
      })
      .catch((err) => {
        if (!controller.signal.aborted) {
          setInitError(err);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoadingInit(false);
        }
      });

    return () => controller.abort();
  }, []);

  // Chargement des vitesses du graphe et des 60 dernières minutes du capteur sélectionné
  useEffect(() => {
    if (selectedSensorId === null || !graph) {
      return;
    }

    contextAbortRef.current?.abort();
    const controller = new AbortController();
    contextAbortRef.current = controller;

    // Réinitialiser les prévisions affichées lorsque la sélection change
    forecastAbortRef.current?.abort();
    setRunningForecast(false);
    setForecastError(null);
    setGcnResult(null);
    setLstmResult(null);
    setMissingObservationsNotice(false);
    setLoadingContext(true);

    const fromIso = addMinutes(referenceTime, -55); // 12 pas de 5 min : [ref - 55m, ref]

    Promise.all([
      api.getObservationsWindow(1, referenceTime, controller.signal),
      api.getSensorObservations(selectedSensorId, fromIso, referenceTime, 50, controller.signal),
    ])
      .then(([win, obsPage]) => {
        const speedMap = new Map<number, number>();
        if (win.values.length > 0) {
          const row = win.values[win.values.length - 1];
          win.sensorIds.forEach((id, idx) => {
            if (row[idx] !== undefined) {
              speedMap.set(id, row[idx]);
            }
          });
        }
        setWindowSpeeds(speedMap);
        setHistoryObs(obsPage.content);
      })
      .catch((err) => {
        if (!controller.signal.aborted) {
          setForecastError(err);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoadingContext(false);
        }
      });

    return () => controller.abort();
  }, [selectedSensorId, referenceTime, graph]);

  const executeSingleModel = useCallback(
    async (
      sensorId: number,
      modelType: ModelType,
      refIso: string,
      signal: AbortSignal
    ): Promise<ModelRunResult> => {
      const prediction = await api.createPrediction(sensorId, modelType, refIso, signal);
      let comparison: ComparisonResponse | null = null;
      try {
        comparison = await api.getPredictionComparison(prediction.id, signal);
      } catch (err) {
        if (err instanceof ApiError && err.code === "OBSERVATIONS_MISSING") {
          comparison = null;
        } else {
          throw err;
        }
      }
      return { prediction, comparison };
    },
    []
  );

  const handleLaunchForecast = async () => {
    if (selectedSensorId === null || runningForecast) {
      return;
    }

    forecastAbortRef.current?.abort();
    const controller = new AbortController();
    forecastAbortRef.current = controller;

    setRunningForecast(true);
    setForecastError(null);
    setGcnResult(null);
    setLstmResult(null);
    setMissingObservationsNotice(false);

    try {
      if (modelChoice === "BOTH") {
        const [gcnSettled, lstmSettled] = await Promise.allSettled([
          executeSingleModel(selectedSensorId, "GCN_LSTM", referenceTime, controller.signal),
          executeSingleModel(selectedSensorId, "LSTM", referenceTime, controller.signal),
        ]);

        if (controller.signal.aborted) return;

        let anyMissingObs = false;
        const errors: unknown[] = [];

        if (gcnSettled.status === "fulfilled") {
          setGcnResult(gcnSettled.value);
          if (gcnSettled.value.comparison === null) anyMissingObs = true;
        } else {
          errors.push(gcnSettled.reason);
        }

        if (lstmSettled.status === "fulfilled") {
          setLstmResult(lstmSettled.value);
          if (lstmSettled.value.comparison === null) anyMissingObs = true;
        } else {
          errors.push(lstmSettled.reason);
        }

        setMissingObservationsNotice(anyMissingObs);
        if (errors.length > 0) {
          setForecastError(errors[0]);
        }
      } else {
        const res = await executeSingleModel(
          selectedSensorId,
          modelChoice,
          referenceTime,
          controller.signal
        );
        if (controller.signal.aborted) return;

        if (modelChoice === "GCN_LSTM") {
          setGcnResult(res);
        } else {
          setLstmResult(res);
        }
        setMissingObservationsNotice(res.comparison === null);
      }
    } catch (err) {
      if (!controller.signal.aborted) {
        setForecastError(err);
      }
    } finally {
      if (!controller.signal.aborted) {
        setRunningForecast(false);
      }
    }
  };

  const futureObservedPoints: ComparisonPoint[] = useMemo(() => {
    return gcnResult?.comparison?.points ?? lstmResult?.comparison?.points ?? [];
  }, [gcnResult, lstmResult]);

  const persistenceMetrics = useMemo(() => {
    if (!gcnResult && !lstmResult) {
      return null;
    }
    const refObs = historyObs.find((o) => o.timestamp === referenceTime);
    if (!refObs || futureObservedPoints.length === 0) {
      return { mae: null, rmse: null };
    }
    const observed = futureObservedPoints.map((p) => p.observed);
    const predicted = computePersistencePredictions(refObs.speed, observed.length);
    return {
      mae: computeMae(observed, predicted),
      rmse: computeRmse(observed, predicted),
    };
  }, [gcnResult, lstmResult, historyObs, referenceTime, futureObservedPoints]);

  if (loadingInit) {
    return (
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        <div className="lg:col-span-6">
          <LoadingSkeleton heightClass="h-[520px]" label="Chargement du graphe routier..." />
        </div>
        <div className="lg:col-span-6">
          <LoadingSkeleton heightClass="h-[520px]" label="Chargement du panneau de prévision..." />
        </div>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <ErrorBanner error={initError} />

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* Colonne gauche : Réseau routier */}
        <section
          aria-labelledby="network-heading"
          className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm lg:col-span-6"
        >
          <div className="mb-4 flex items-center justify-between gap-2">
            <div>
              <h1 id="network-heading" className="text-lg font-bold text-slate-900">
                Réseau routier
              </h1>
              <p className="text-xs text-slate-500">
                50 capteurs PeMSD7 — cliquez sur un nœud pour inspecter ses voisins et lancer une prévision.
              </p>
            </div>
            {loadingContext && (
              <span className="rounded-full bg-blue-50 px-2.5 py-1 text-[11px] font-medium text-blue-700">
                Actualisation...
              </span>
            )}
          </div>

          {graph ? (
            <NetworkGraph
              sensors={graph.sensors}
              edges={graph.edges}
              selectedSensorId={selectedSensorId}
              speedBySensorId={windowSpeeds}
              onSelectSensor={(id) => setSelectedSensorId(id)}
            />
          ) : (
            <p className="text-sm text-slate-500">Graphe indisponible.</p>
          )}
        </section>

        {/* Colonne droite : Prévision */}
        <section
          aria-labelledby="forecast-heading"
          className="space-y-5 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm lg:col-span-6"
        >
          <div>
            <h2 id="forecast-heading" className="text-lg font-bold text-slate-900">
              Prévision
            </h2>
            <p className="text-xs text-slate-500">
              Horizons +5, +10 et +15 minutes à partir d&apos;une fenêtre historique de 48 pas (4 h).
            </p>
          </div>

          <div className="space-y-4 rounded-xl border border-slate-200 bg-slate-50/70 p-4">
            <SensorPicker
              sensors={graph?.sensors ?? []}
              selectedSensorId={selectedSensorId}
              onChange={(id) => setSelectedSensorId(id)}
              disabled={runningForecast}
            />

            <ReferenceTimePicker
              valueIso={referenceTime}
              minIso={bounds.minIso}
              maxIso={bounds.maxIso}
              onChange={(nextIso) => setReferenceTime(nextIso)}
              disabled={runningForecast}
            />

            <ModelSelector
              value={modelChoice}
              onChange={(choice) => setModelChoice(choice)}
              disabled={runningForecast}
            />

            <button
              type="button"
              disabled={runningForecast || selectedSensorId === null}
              onClick={handleLaunchForecast}
              className="w-full rounded-lg bg-blue-600 px-4 py-2.5 text-sm font-semibold text-white shadow-sm hover:bg-blue-700 focus:outline-none focus:ring-2 focus:ring-blue-600 focus:ring-offset-2 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {runningForecast ? "Calcul de prévision en cours..." : "Lancer la prévision"}
            </button>
          </div>

          <ErrorBanner error={forecastError} onDismiss={() => setForecastError(null)} />

          {runningForecast ? (
            <LoadingSkeleton heightClass="h-80" label="Exécution du modèle et comparaison..." />
          ) : (
            <div className="space-y-4">
              <ForecastChart
                referenceTime={referenceTime}
                historyObservations={historyObs}
                futureObservedPoints={futureObservedPoints}
                gcnLstmPrediction={gcnResult?.prediction ?? null}
                lstmPrediction={lstmResult?.prediction ?? null}
              />

              {(gcnResult || lstmResult) && (
                <MetricsTable
                  gcnLstm={gcnResult}
                  lstm={lstmResult}
                  persistence={persistenceMetrics}
                  missingObservationsNotice={missingObservationsNotice}
                />
              )}
            </div>
          )}
        </section>
      </div>

      <footer className="border-t border-slate-200 pt-4 text-center text-xs text-slate-500">
        Données PeMSD7 (50 capteurs). Horodatages synthétiques : convention de démonstration (pas de 5 min depuis le 01/05/2012 00:00 UTC). Vitesses dans l&apos;unité du jeu de données.
      </footer>
    </div>
  );
}

export default function DashboardPage() {
  return (
    <RequireRole roles={["ANALYSTE", "ADMIN"]}>
      <DashboardContent />
    </RequireRole>
  );
}
